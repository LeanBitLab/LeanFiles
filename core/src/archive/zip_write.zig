//! ZIP creation.
const std = @import("std");
const platform = @import("../platform/probe.zig");
const deflate = @import("deflate.zig");
const progress = @import("../bridge/progress.zig");
const enc_io = @import("zip_enc_io.zig");
const sources = @import("sources.zig");

pub fn createZip(
    items: []const []const u8,
    dest_path: []const u8,
    level: u32,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    return createZipWithPassword(items, dest_path, level, null, cancel_flag, slab);
}

pub fn createZipWithPassword(
    items: []const []const u8,
    dest_path: []const u8,
    level: u32,
    password: ?[]const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    const use_enc = if (password) |pw| pw.len > 0 else false;
    const dest_fd = try platform.createTruncate(dest_path);
    defer platform.sys.close(dest_fd);
    errdefer if (cancel_flag == null or !cancel_flag.?.load(.acquire)) platform.removeFile(dest_path);

    const gpa = std.heap.page_allocator;
    var entries: std.ArrayList(ZipCdEntry) = .empty;
    defer entries.deinit(gpa);

    var pos: u64 = 0;
    var processed_count: u32 = 0;
    var arena = std.heap.ArenaAllocator.init(gpa);
    defer arena.deinit();
    const list = try sources.collect(arena.allocator(), items, try platform.fstatFd(dest_fd));
    // The classic ZIP records written here hold 16-bit counts and 32-bit sizes.
    // 0xFFFF in the end record means ZIP64.
    if (list.len >= std.math.maxInt(u16)) return error.ERR_UNSUPPORTED;
    var report = progress.Reporter.start(slab, sources.totalBytes(list));

    // Bodies are streamed through this buffer: memory stays flat whatever the file size.
    const io_buf = gpa.alloc(u8, 64 * 1024) catch return error.ERR_NOSPC;
    defer gpa.free(io_buf);
    const dest: std.Io.File = .{ .handle = dest_fd, .flags = .{ .nonblocking = false } };
    // Encryption reads each finished body back from the file it is writing.
    const read_fd: platform.sys.fd_t = if (use_enc) try platform.openRead(dest_path) else -1;
    defer if (use_enc) platform.sys.close(read_fd);
    var out_buf: [4096]u8 = undefined;
    var out = dest.writerStreaming(platform.io, &out_buf);

    for (list) |source| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;

        // A folder is an empty entry whose name ends in a slash.
        const base_name = if (source.is_dir)
            std.mem.concat(arena.allocator(), u8, &.{ source.name, "/" }) catch return error.ERR_NOSPC
        else
            source.name;
        const uncomp_size = std.math.cast(u32, source.size) orelse return error.ERR_UNSUPPORTED;
        const encrypt = use_enc and !source.is_dir;
        const entry_off = std.math.cast(u32, pos) orelse return error.ERR_UNSUPPORTED;
        const extra_len: u64 = if (encrypt) 11 else 0;
        const data_start = pos + 30 + base_name.len + extra_len;
        const gap: u64 = if (encrypt) 18 else 0; // salt and check value, filled in after the body

        // Placeholder header; rewritten below once method, size and checksum are known.
        try writeHeader(dest_fd, entry_off, base_name, encrypt, 0, 0, 0, uncomp_size);
        if (gap > 0) platform.sys.writeAll(dest_fd, &@as([18]u8, @splat(0))) catch return error.ERR_IO;

        var crc = std.hash.Crc32.init();
        var method: u16 = 0; // 0=store, 8=deflate
        var body_len: u64 = 0;
        if (!source.is_dir and uncomp_size > 0) {
            method = if (level == 0) 0 else 8;
            try copyFile(source.path, method, level, &out.interface, io_buf, &crc, uncomp_size, cancel_flag, &report);
            out.interface.flush() catch return error.ERR_IO;
            body_len = @as(u64, @intCast((try platform.fstatFd(dest_fd)).size)) - data_start - gap;
            if (method == 8 and body_len >= uncomp_size) {
                // Deflate did not help: write the file again, stored.
                platform.sys.ftruncate(dest_fd, data_start + gap) catch return error.ERR_IO;
                platform.sys.seekTo(dest_fd, data_start + gap) catch return error.ERR_IO;
                var again = std.hash.Crc32.init();
                try copyFile(source.path, 0, level, &out.interface, io_buf, &again, uncomp_size, cancel_flag, null);
                out.interface.flush() catch return error.ERR_IO;
                method = 0;
                body_len = uncomp_size;
            }
        }
        if (encrypt) try enc_io.encryptFdRegion(dest_fd, read_fd, data_start, body_len, password.?, io_buf);
        const final_comp_size = std.math.cast(u32, body_len + @as(u64, if (encrypt) 28 else 0)) orelse return error.ERR_UNSUPPORTED;
        const write_method: u16 = if (encrypt) 99 else method;
        const write_crc: u32 = if (encrypt) 0 else crc.final();
        try writeHeader(dest_fd, entry_off, base_name, encrypt, method, write_crc, final_comp_size, uncomp_size);
        platform.sys.seekEnd(dest_fd) catch return error.ERR_IO;
        const write_flags: u16 = if (encrypt) 1 else 0;
        const write_ver: u16 = if (encrypt) 51 else 20;
        const actual_method = method;

        const entry = ZipCdEntry{
            .name = base_name,
            .offset = entry_off,
            .crc = write_crc,
            .comp_size = final_comp_size,
            .uncomp_size = uncomp_size,
            .method = write_method,
            .flags = write_flags,
            .ver = write_ver,
            .actual_method = actual_method,
        };
        entries.append(gpa, entry) catch return error.ERR_NOSPC;

        pos = data_start + final_comp_size;
        processed_count += 1;
        report.fileDone();
    }

    // Write Central Directory
    var current_offset = std.math.cast(u32, pos) orelse return error.ERR_UNSUPPORTED;
    const cd_start = current_offset;
    for (entries.items) |e| {
        var cd_extra_buf: [11]u8 = undefined;
        const cd_extra: []const u8 = if (e.flags != 0) blk: {
            cd_extra_buf = enc_io.buildAe2Extra(e.actual_method);
            break :blk &cd_extra_buf;
        } else &.{};
        var cdh: [46]u8 = undefined;
        @memcpy(cdh[0..4], &std.zip.central_file_header_sig);
        std.mem.writeInt(u16, cdh[4..6], e.ver, .little);
        std.mem.writeInt(u16, cdh[6..8], e.ver, .little);
        std.mem.writeInt(u16, cdh[8..10], e.flags, .little);
        std.mem.writeInt(u16, cdh[10..12], e.method, .little);
        std.mem.writeInt(u16, cdh[12..14], 0, .little);
        std.mem.writeInt(u16, cdh[14..16], 0, .little);
        std.mem.writeInt(u32, cdh[16..20], e.crc, .little);
        std.mem.writeInt(u32, cdh[20..24], e.comp_size, .little);
        std.mem.writeInt(u32, cdh[24..28], e.uncomp_size, .little);
        std.mem.writeInt(u16, cdh[28..30], @intCast(e.name.len), .little);
        std.mem.writeInt(u16, cdh[30..32], @intCast(cd_extra.len), .little);
        std.mem.writeInt(u16, cdh[32..34], 0, .little);
        std.mem.writeInt(u16, cdh[34..36], 0, .little);
        std.mem.writeInt(u16, cdh[36..38], 0, .little);
        std.mem.writeInt(u32, cdh[38..42], 0, .little);
        std.mem.writeInt(u32, cdh[42..46], e.offset, .little);

        platform.sys.writeAll(dest_fd, &cdh) catch return error.ERR_IO;
        platform.sys.writeAll(dest_fd, e.name) catch return error.ERR_IO;
        if (cd_extra.len > 0) platform.sys.writeAll(dest_fd, cd_extra) catch return error.ERR_IO;
        current_offset += 46 + @as(u32, @intCast(e.name.len)) + @as(u32, @intCast(cd_extra.len));
    }

    const cd_len = current_offset - cd_start;
    // End of central directory record (22 bytes)
    var eocd: [22]u8 = undefined;
    @memcpy(eocd[0..4], &std.zip.end_record_sig);
    std.mem.writeInt(u16, eocd[4..6], 0, .little);
    std.mem.writeInt(u16, eocd[6..8], 0, .little);
    std.mem.writeInt(u16, eocd[8..10], @intCast(entries.items.len), .little);
    std.mem.writeInt(u16, eocd[10..12], @intCast(entries.items.len), .little);
    std.mem.writeInt(u32, eocd[12..16], cd_len, .little);
    std.mem.writeInt(u32, eocd[16..20], cd_start, .little);
    std.mem.writeInt(u16, eocd[20..22], 0, .little);

    platform.sys.writeAll(dest_fd, &eocd) catch return error.ERR_IO;

    report.finish();
    return current_offset + 22;
}

/// Writes (or rewrites in place) the local header, name and AE-2 extra of an entry at `off`.
fn writeHeader(fd: platform.sys.fd_t, off: u32, name: []const u8, encrypt: bool, method: u16, crc: u32, comp_size: u32, uncomp_size: u32) platform.CoreError!void {
    const write_method: u16 = if (encrypt) 99 else method;
    var lfh: [30]u8 = undefined;
    @memcpy(lfh[0..4], &std.zip.local_file_header_sig);
    std.mem.writeInt(u16, lfh[4..6], if (encrypt) 51 else 20, .little);
    std.mem.writeInt(u16, lfh[6..8], if (encrypt) 1 else 0, .little);
    std.mem.writeInt(u16, lfh[8..10], write_method, .little);
    std.mem.writeInt(u16, lfh[10..12], 0, .little);
    std.mem.writeInt(u16, lfh[12..14], 0, .little);
    std.mem.writeInt(u32, lfh[14..18], crc, .little);
    std.mem.writeInt(u32, lfh[18..22], comp_size, .little);
    std.mem.writeInt(u32, lfh[22..26], uncomp_size, .little);
    std.mem.writeInt(u16, lfh[26..28], @intCast(name.len), .little);
    std.mem.writeInt(u16, lfh[28..30], if (encrypt) 11 else 0, .little);
    platform.sys.seekTo(fd, off) catch return error.ERR_IO;
    platform.sys.writeAll(fd, &lfh) catch return error.ERR_IO;
    platform.sys.writeAll(fd, name) catch return error.ERR_IO;
    if (encrypt) platform.sys.writeAll(fd, &enc_io.buildAe2Extra(method)) catch return error.ERR_IO;
}

/// Streams one source file into `out`, stored (method 0) or deflated (method 8), updating `crc`.
fn copyFile(
    path: []const u8,
    method: u16,
    level: u32,
    out: *std.Io.Writer,
    buf: []u8,
    crc: *std.hash.Crc32,
    expect: u32,
    cancel_flag: ?*const std.atomic.Value(bool),
    report: ?*progress.Reporter,
) platform.CoreError!void {
    const fd = try platform.openRead(path);
    defer platform.sys.close(fd);
    const flate = std.compress.flate;
    var window: [flate.max_window_len]u8 = undefined;
    var comp: flate.Compress = undefined;
    if (method == 8) comp = flate.Compress.init(out, &window, .raw, deflate.options(level)) catch return error.ERR_IO;
    const sink: *std.Io.Writer = if (method == 8) &comp.writer else out;
    var total: u64 = 0;
    while (true) {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        const n = platform.sys.read(fd, buf) catch return error.ERR_IO;
        if (n == 0) break;
        crc.update(buf[0..n]);
        sink.writeAll(buf[0..n]) catch return error.ERR_IO;
        if (report) |r| r.add(n);
        total += n;
    }
    // The file changed size while it was being read.
    if (total != expect) return error.ERR_IO;
    if (method == 8) comp.finish() catch return error.ERR_IO;
}

const ZipCdEntry = struct {
    name: []const u8,
    offset: u32,
    crc: u32,
    comp_size: u32,
    uncomp_size: u32,
    method: u16,
    flags: u16,
    ver: u16,
    actual_method: u16,
};
