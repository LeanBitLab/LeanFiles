const std = @import("std");
const platform = @import("../platform/probe.zig");
const security = @import("security.zig");
const deflate = @import("deflate.zig");
const progress = @import("../bridge/progress.zig");
const CountingReader = @import("counting_reader.zig").CountingReader;
const sources = @import("sources.zig");
const ensureDir = platform.ensureDir;

pub const TAR_MAGIC: u32 = 0x4152434C; // "ARCL"

/// Runs `consumer.run` over the (optionally decompressed) tar stream in `fd`.
fn withTarReader(fd: platform.sys.fd_t, is_gzip: bool, is_xz: bool, consumer: anytype) platform.CoreError!u64 {
    var read_buf: [4096]u8 = undefined;
    var file = try platform.fileReader(fd, &read_buf);

    if (is_gzip) {
        var window: [std.compress.flate.max_window_len]u8 = undefined;
        var gz = std.compress.flate.Decompress.init(&file.interface, .gzip, &window);
        return consumer.run(&gz.reader);
    } else if (is_xz) {
        const gpa = std.heap.page_allocator;
        const buffer = gpa.alloc(u8, 4096) catch return error.ERR_NOSPC;
        var xz = std.compress.xz.Decompress.init(&file.interface, gpa, buffer) catch {
            gpa.free(buffer);
            return error.ERR_INVALID_ARG;
        };
        defer xz.deinit();
        return consumer.run(&xz.reader);
    } else {
        return consumer.run(&file.interface);
    }
}

pub fn listTar(fd: platform.sys.fd_t, is_gzip: bool, is_xz: bool, out_buf: []u8) platform.CoreError!usize {
    const List = struct {
        format_id: u32,
        out: []u8,
        fn run(self: @This(), reader: *std.Io.Reader) platform.CoreError!u64 {
            return try listTarGeneric(reader, self.format_id, self.out);
        }
    };
    const format_id: u32 = if (is_gzip) 3 else if (is_xz) 4 else 2;
    return @intCast(try withTarReader(fd, is_gzip, is_xz, List{ .format_id = format_id, .out = out_buf }));
}

fn listTarGeneric(reader: *std.Io.Reader, format_id: u32, out_buf: []u8) platform.CoreError!usize {
    var name_buf: [std.posix.PATH_MAX]u8 = undefined;
    var link_buf: [std.posix.PATH_MAX]u8 = undefined;
    var iter = std.tar.Iterator.init(reader, .{ .file_name_buffer = &name_buf, .link_name_buffer = &link_buf });
    var count: u32 = 0;
    var total_uncomp: u64 = 0;
    var off: usize = 24;

    while (iter.next() catch return error.ERR_INVALID_ARG) |entry| {
        var flags: u32 = 0;
        if (entry.kind == .directory) flags |= 1;
        if (entry.kind == .sym_link) flags |= 2;

        const needed = off + 2 + entry.name.len + 8 + 8 + 8 + 4;
        if (needed > out_buf.len) break;
        total_uncomp +|= entry.size;
        count += 1;
        {
            std.mem.writeInt(u16, out_buf[off..][0..2], @intCast(entry.name.len), .little);
            off += 2;
            @memcpy(out_buf[off .. off + entry.name.len], entry.name);
            off += entry.name.len;
            std.mem.writeInt(u64, out_buf[off..][0..8], entry.size, .little);
            off += 8;
            std.mem.writeInt(u64, out_buf[off..][0..8], entry.size, .little);
            off += 8;
            std.mem.writeInt(i64, out_buf[off..][0..8], 0, .little); // mtime
            off += 8;
            std.mem.writeInt(u32, out_buf[off..][0..4], flags, .little);
            off += 4;
        }
    }

    if (out_buf.len < 24) return error.ERR_INVALID_ARG;
    std.mem.writeInt(u32, out_buf[0..4], TAR_MAGIC, .little);
    std.mem.writeInt(u32, out_buf[4..8], format_id, .little);
    std.mem.writeInt(u32, out_buf[8..12], count, .little);
    std.mem.writeInt(u32, out_buf[12..16], 0, .little);
    std.mem.writeInt(u64, out_buf[16..24], total_uncomp, .little);
    return off;
}

pub fn extractTar(
    fd: platform.sys.fd_t,
    dest_root: []const u8,
    is_gzip: bool,
    is_xz: bool,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    ensureDir(dest_root);
    const Extract = struct {
        dest_root: []const u8,
        cancel_flag: ?*const std.atomic.Value(bool),
        slab: ?[]u8,
        fn run(self: @This(), reader: *std.Io.Reader) platform.CoreError!u64 {
            return extractTarGeneric(reader, self.dest_root, self.cancel_flag, self.slab);
        }
    };
    return withTarReader(fd, is_gzip, is_xz, Extract{ .dest_root = dest_root, .cancel_flag = cancel_flag, .slab = slab });
}

fn extractTarGeneric(
    reader: *std.Io.Reader,
    dest_root: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    var name_buf: [std.posix.PATH_MAX]u8 = undefined;
    var link_buf: [std.posix.PATH_MAX]u8 = undefined;
    var iter = std.tar.Iterator.init(reader, .{ .file_name_buffer = &name_buf, .link_name_buffer = &link_buf });
    var resolved_buf: [std.posix.PATH_MAX]u8 = undefined;
    var extracted_count: u64 = 0;
    var report = progress.Reporter.start(slab, 0);

    while (iter.next() catch return error.ERR_INVALID_ARG) |entry| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;

        // Security check: inv:SEC-001 Zip-Slip Traversal rejection
        const full_path = try security.validateAndResolvePath(dest_root, entry.name, &resolved_buf);

        if (entry.kind == .directory) {
            platform.ensureDirBeneath(dest_root.len, full_path);
        } else if (entry.kind == .sym_link) {
            // Security check: inv:SEC-002 Symlink escape prevention
            try security.validateSymlinkTarget(entry.link_name);
            var parent_res = try platform.openParentBeneath(dest_root.len, full_path);
            defer parent_res.parent.close(platform.io);
            var target_z: [std.posix.PATH_MAX]u8 = undefined;
            const tz = try platform.toZ(&target_z, entry.link_name);
            var base_z: [std.posix.PATH_MAX]u8 = undefined;
            const bz = try platform.toZ(&base_z, parent_res.basename);
            // FAT/exFAT cannot hold symlinks: skip the entry instead of counting it.
            _ = platform.sys.symlinkatZ(tz, parent_res.parent.handle, bz) catch continue;
            extracted_count += 1;
            report.fileDone();
        } else {
            const out_fd = try platform.createBeneath(dest_root.len, full_path);
            defer platform.sys.close(out_fd);
            errdefer platform.removeFile(full_path);
            _ = try copyTarEntryToFd(reader, &iter, entry.size, out_fd, cancel_flag, &report);
            extracted_count += 1;
            report.fileDone();
        }
    }

    report.finish();
    return extracted_count;
}

pub fn extractTarEntry(
    fd: platform.sys.fd_t,
    entry_path: []const u8,
    dest_file: []const u8,
    is_gzip: bool,
    is_xz: bool,
    cancel_flag: ?*const std.atomic.Value(bool),
) platform.CoreError!u64 {
    const target = std.mem.trim(u8, entry_path, "/\\");
    if (target.len == 0) return error.ERR_INVALID_ARG;
    var resolved_buf: [std.posix.PATH_MAX]u8 = undefined;
    _ = try security.validateAndResolvePath("/p", target, &resolved_buf);

    const ExtractOne = struct {
        target: []const u8,
        dest_file: []const u8,
        cancel_flag: ?*const std.atomic.Value(bool),
        fn run(self: @This(), reader: *std.Io.Reader) platform.CoreError!u64 {
            return extractTarEntryGeneric(reader, self.target, self.dest_file, self.cancel_flag);
        }
    };
    return withTarReader(fd, is_gzip, is_xz, ExtractOne{ .target = target, .dest_file = dest_file, .cancel_flag = cancel_flag });
}

fn extractTarEntryGeneric(
    reader: *std.Io.Reader,
    target: []const u8,
    dest_file: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
) platform.CoreError!u64 {
    var name_buf: [std.posix.PATH_MAX]u8 = undefined;
    var link_buf: [std.posix.PATH_MAX]u8 = undefined;
    var iter = std.tar.Iterator.init(reader, .{ .file_name_buffer = &name_buf, .link_name_buffer = &link_buf });
    while (iter.next() catch return error.ERR_INVALID_ARG) |entry| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        const norm = std.mem.trim(u8, entry.name, "/\\");
        if (!std.mem.eql(u8, norm, target)) continue;
        if (entry.kind != .file) return error.ERR_INVALID_ARG;
        if (std.fs.path.dirname(dest_file)) |parent_dir| ensureDir(parent_dir);
        const out_fd = try platform.createTruncate(dest_file);
        defer platform.sys.close(out_fd);
        errdefer platform.removeFile(dest_file);
        return try copyTarEntryToFd(reader, &iter, entry.size, out_fd, cancel_flag, null);
    }
    return error.ERR_NOENT;
}

fn copyTarEntryToFd(
    reader: *std.Io.Reader,
    iter: anytype,
    size: u64,
    out_fd: platform.sys.fd_t,
    cancel_flag: ?*const std.atomic.Value(bool),
    report: ?*progress.Reporter,
) platform.CoreError!u64 {
    var chunk: [65536]u8 = undefined;
    var rem = size;
    var written: u64 = 0;
    while (rem > 0) {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        const to_read: usize = @intCast(@min(rem, chunk.len));
        const n = reader.readSliceShort(chunk[0..to_read]) catch return error.ERR_IO;
        if (n == 0) return error.ERR_IO; // truncated archive
        iter.unread_file_bytes -= n;
        platform.sys.writeAll(out_fd, chunk[0..n]) catch |e| return platform.mapOpenError(e);
        rem -= n;
        written += n;
        if (report) |r| r.add(n);
    }
    return written;
}

pub fn createTar(
    items: []const []const u8,
    dest_path: []const u8,
    is_gzip: bool,
    level: u32,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    const dest_fd = try platform.createTruncate(dest_path);
    defer platform.sys.close(dest_fd);
    errdefer if (cancel_flag == null or !cancel_flag.?.load(.acquire)) platform.removeFile(dest_path);
    const dest: std.Io.File = .{ .handle = dest_fd, .flags = .{ .nonblocking = false } };
    var out_buf: [4096]u8 = undefined;
    var out = dest.writerStreaming(platform.io, &out_buf);

    if (is_gzip) {
        const flate = std.compress.flate;
        var window: [flate.max_window_len]u8 = undefined;
        var gz = flate.Compress.init(&out.interface, &window, .gzip, deflate.options(level)) catch return error.ERR_IO;
        _ = createTarGeneric(items, try platform.fstatFd(dest_fd), &gz.writer, cancel_flag, slab) catch |e| return if (out.err) |we| platform.mapOpenError(we) else e;
        gz.finish() catch return error.ERR_IO;
    } else {
        _ = createTarGeneric(items, try platform.fstatFd(dest_fd), &out.interface, cancel_flag, slab) catch |e| return if (out.err) |we| platform.mapOpenError(we) else e;
    }
    out.interface.flush() catch return error.ERR_IO;

    const st = try platform.fstatFd(dest_fd);
    return @intCast(st.size);
}

fn createTarGeneric(
    items: []const []const u8,
    dest: platform.PosixStat,
    writer: *std.Io.Writer,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    var tar_w: std.tar.Writer = .{ .underlying_writer = writer };
    var processed: u32 = 0;
    var arena = std.heap.ArenaAllocator.init(std.heap.page_allocator);
    defer arena.deinit();
    const list = try sources.collect(arena.allocator(), items, dest);
    var report = progress.Reporter.start(slab, sources.totalBytes(list));

    for (list) |source| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;

        if (source.is_dir) {
            tar_w.writeDir(source.name, .{}) catch return error.ERR_IO;
            continue;
        }
        const src_fd = try platform.openRead(source.path);
        defer platform.sys.close(src_fd);

        var read_buf: [4096]u8 = undefined;
        var src = try platform.fileReader(src_fd, &read_buf);
        const size = src.size orelse return error.ERR_IO;
        var counted = CountingReader.init(&src.interface, &report);
        tar_w.writeFileStream(source.name, size, &counted.reader, .{}) catch return error.ERR_IO;

        processed += 1;
        report.fileDone();
    }

    tar_w.finishPedantically() catch return error.ERR_IO;

    report.finish();
    return processed;
}
