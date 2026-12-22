const std = @import("std");
const platform = @import("../platform/probe.zig");
const security = @import("security.zig");
const progress = @import("../bridge/progress.zig");
const enc_io = @import("zip_enc_io.zig");
const ensureDir = platform.ensureDir;

pub const ZIP_MAGIC: u32 = 0x4152434C; // "ARCL"
pub const FORMAT_ZIP: u32 = 1;

pub fn listZip(fd: platform.sys.fd_t, out_buf: []u8) platform.CoreError!usize {
    var read_buf: [4096]u8 = undefined;
    var file = try platform.fileReader(fd, &read_buf);
    var iter = enc_io.ZipCdIter.init(&file) catch return error.ERR_INVALID_ARG;

    var name_buf: [std.posix.PATH_MAX]u8 = undefined;
    var count: u32 = 0;
    var total_uncomp: u64 = 0;
    var off: usize = 24;

    while (iter.next() catch return error.ERR_INVALID_ARG) |entry| {
        if (entry.filename_len > name_buf.len) continue;

        const name = name_buf[0..entry.filename_len];
        file.seekTo(entry.header_zip_offset + @sizeOf(std.zip.CentralDirectoryFileHeader)) catch return error.ERR_IO;
        file.interface.readSliceAll(name) catch return error.ERR_IO;

        const is_dir = name.len > 0 and (name[name.len - 1] == '/' or name[name.len - 1] == '\\');
        var flags: u32 = 0;
        if (is_dir) flags |= 1;
        if (entry.encrypted) flags |= 4;

        const needed = off + 2 + name.len + 8 + 8 + 8 + 4;
        if (needed > out_buf.len) break;
        total_uncomp +|= entry.uncompressed_size;
        count += 1;
        {
            std.mem.writeInt(u16, out_buf[off..][0..2], @intCast(name.len), .little);
            off += 2;
            @memcpy(out_buf[off .. off + name.len], name);
            off += name.len;
            std.mem.writeInt(u64, out_buf[off..][0..8], entry.uncompressed_size, .little);
            off += 8;
            std.mem.writeInt(u64, out_buf[off..][0..8], entry.compressed_size, .little);
            off += 8;
            std.mem.writeInt(i64, out_buf[off..][0..8], 0, .little); // mtime
            off += 8;
            std.mem.writeInt(u32, out_buf[off..][0..4], flags, .little);
            off += 4;
        }
    }

    if (out_buf.len < 24) return error.ERR_INVALID_ARG;
    std.mem.writeInt(u32, out_buf[0..4], ZIP_MAGIC, .little);
    std.mem.writeInt(u32, out_buf[4..8], FORMAT_ZIP, .little);
    std.mem.writeInt(u32, out_buf[8..12], count, .little);
    std.mem.writeInt(u32, out_buf[12..16], 0, .little);
    std.mem.writeInt(u64, out_buf[16..24], total_uncomp, .little);

    return off;
}

pub fn extractZip(
    fd: platform.sys.fd_t,
    dest_root: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    return extractZipWithPassword(fd, dest_root, null, cancel_flag, slab);
}

pub fn extractZipWithPassword(
    fd: platform.sys.fd_t,
    dest_root: []const u8,
    password: ?[]const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    ensureDir(dest_root);
    var read_buf: [4096]u8 = undefined;
    var file = try platform.fileReader(fd, &read_buf);
    var iter = enc_io.ZipCdIter.init(&file) catch return error.ERR_INVALID_ARG;

    var name_buf: [std.posix.PATH_MAX]u8 = undefined;
    var resolved_buf: [std.posix.PATH_MAX]u8 = undefined;
    var extracted_count: u64 = 0;

    // The central directory gives the total before anything is written.
    var total: u64 = 0;
    while (iter.next() catch return error.ERR_INVALID_ARG) |entry| total +|= entry.uncompressed_size;
    iter = enc_io.ZipCdIter.init(&file) catch return error.ERR_INVALID_ARG;
    var report = progress.Reporter.start(slab, total);

    while (iter.next() catch return error.ERR_INVALID_ARG) |entry| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;

        if (entry.filename_len > name_buf.len) return error.ERR_INVALID_ARG;
        const name = name_buf[0..entry.filename_len];
        file.seekTo(entry.header_zip_offset + @sizeOf(std.zip.CentralDirectoryFileHeader)) catch return error.ERR_IO;
        file.interface.readSliceAll(name) catch return error.ERR_IO;

        // Security check: inv:SEC-001 Zip-Slip Traversal rejection
        const full_path = try security.validateAndResolvePath(dest_root, name, &resolved_buf);

        const is_dir = name.len > 0 and (name[name.len - 1] == '/' or name[name.len - 1] == '\\');
        if (is_dir) {
            platform.ensureDirBeneath(dest_root.len, full_path);
        } else {
            if (entry.encrypted and (password == null or password.?.len == 0)) return error.ERR_ACCES;
            const out_fd = try platform.createBeneath(dest_root.len, full_path);
            defer platform.sys.close(out_fd);
            _ = writeZipEntryToFd(&file, entry, out_fd, password, cancel_flag, &report) catch |e| {
                platform.removeFile(full_path);
                return e;
            };
            extracted_count += 1;
            report.fileDone();
        }
    }

    report.finish();
    return extracted_count;
}

pub fn extractZipEntry(
    fd: platform.sys.fd_t,
    entry_path: []const u8,
    dest_file: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
) platform.CoreError!u64 {
    return extractZipEntryWithPassword(fd, entry_path, dest_file, null, cancel_flag);
}

pub fn extractZipEntryWithPassword(
    fd: platform.sys.fd_t,
    entry_path: []const u8,
    dest_file: []const u8,
    password: ?[]const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
) platform.CoreError!u64 {
    const target = std.mem.trim(u8, entry_path, "/\\");
    if (target.len == 0) return error.ERR_INVALID_ARG;
    var resolved_buf: [std.posix.PATH_MAX]u8 = undefined;
    _ = try security.validateAndResolvePath("/p", target, &resolved_buf);

    var read_buf: [4096]u8 = undefined;
    var file = try platform.fileReader(fd, &read_buf);
    var iter = enc_io.ZipCdIter.init(&file) catch return error.ERR_INVALID_ARG;
    var name_buf: [std.posix.PATH_MAX]u8 = undefined;

    while (iter.next() catch return error.ERR_INVALID_ARG) |entry| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        if (entry.filename_len > name_buf.len) continue;
        const name = name_buf[0..entry.filename_len];
        file.seekTo(entry.header_zip_offset + @sizeOf(std.zip.CentralDirectoryFileHeader)) catch return error.ERR_IO;
        file.interface.readSliceAll(name) catch return error.ERR_IO;

        const norm = std.mem.trim(u8, name, "/\\");
        if (!std.mem.eql(u8, norm, target)) continue;
        const is_dir = name.len > 0 and (name[name.len - 1] == '/' or name[name.len - 1] == '\\');
        if (is_dir) return error.ERR_INVALID_ARG;
        if (entry.encrypted and (password == null or password.?.len == 0)) return error.ERR_ACCES;

        if (std.fs.path.dirname(dest_file)) |parent_dir| ensureDir(parent_dir);
        const out_fd = try platform.createTruncate(dest_file);
        defer platform.sys.close(out_fd);
        return writeZipEntryToFd(&file, entry, out_fd, password, cancel_flag, null) catch |e| {
            platform.removeFile(dest_file);
            return e;
        };
    }
    return error.ERR_NOENT;
}

fn writeZipEntryToFd(
    file: anytype,
    entry: anytype,
    out_fd: platform.sys.fd_t,
    password: ?[]const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    report: ?*progress.Reporter,
) platform.CoreError!u64 {
    const local_hdr_off = entry.file_offset;
    file.seekTo(local_hdr_off) catch return error.ERR_IO;
    const loc = file.interface.takeStruct(std.zip.LocalFileHeader, .little) catch return error.ERR_IO;
    const data_offset = local_hdr_off + @sizeOf(std.zip.LocalFileHeader) + loc.filename_len + loc.extra_len;
    if (entry.encrypted) {
        return enc_io.writeEncryptedEntryToFd(file, entry, loc, local_hdr_off, data_offset, out_fd, password, cancel_flag, report);
    }

    file.seekTo(data_offset) catch return error.ERR_IO;
    var lim_buf: [4096]u8 = undefined;
    var lim = file.interface.limited(.limited64(entry.compressed_size), &lim_buf);
    var written: u64 = 0;
    var crc = std.hash.Crc32.init();

    switch (entry.compression_method) {
        .store => {
            var chunk: [65536]u8 = undefined;
            var rem = entry.uncompressed_size;
            while (rem > 0) {
                if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
                const to_read: usize = @intCast(@min(rem, chunk.len));
                const n = lim.interface.readSliceShort(chunk[0..to_read]) catch return error.ERR_IO;
                if (n == 0) break;
                platform.sys.writeAll(out_fd, chunk[0..n]) catch |e| return platform.mapOpenError(e);
                crc.update(chunk[0..n]);
                rem -= n;
                written += n;
                if (report) |r| r.add(n);
            }
        },
        .deflate => {
            var window: [std.compress.flate.max_window_len]u8 = undefined;
            var inflate = std.compress.flate.Decompress.init(&lim.interface, .raw, &window);
            var chunk: [65536]u8 = undefined;
            while (true) {
                if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
                const n = inflate.reader.readSliceShort(&chunk) catch return error.ERR_IO;
                if (n == 0) break;
                if (n > entry.uncompressed_size - written) return error.ERR_IO;
                platform.sys.writeAll(out_fd, chunk[0..n]) catch |e| return platform.mapOpenError(e);
                crc.update(chunk[0..n]);
                written += n;
                if (report) |r| r.add(n);
            }
        },
        else => return error.ERR_UNSUPPORTED,
    }
    // Truncated or damaged data must not pass as a good file.
    if (written != entry.uncompressed_size or crc.final() != entry.crc32) return error.ERR_IO;
    return written;
}

pub const createZip = @import("zip_write.zig").createZip;
pub const createZipWithPassword = @import("zip_write.zig").createZipWithPassword;
