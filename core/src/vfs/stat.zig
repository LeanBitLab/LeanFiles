const std = @import("std");
const proto = @import("../generated/proto.zig");
const platform = @import("../platform/probe.zig");

pub const STAT_MAGIC: u32 = 0x53544154; // "STAT"

pub const StatFlags = struct {
    pub const IS_SYMLINK: u32 = 1 << 0;
    pub const IS_DIR: u32 = 1 << 1;
    pub const HAS_EXIF: u32 = 1 << 2;
};

fn detectMime(basename: []const u8, is_dir: bool) []const u8 {
    if (is_dir) return "inode/directory";
    const dot = std.mem.lastIndexOfScalar(u8, basename, '.') orelse return "application/octet-stream";
    const ext = basename[dot..];
    if (std.ascii.eqlIgnoreCase(ext, ".pdf")) return "application/pdf";
    if (std.ascii.eqlIgnoreCase(ext, ".png")) return "image/png";
    if (std.ascii.eqlIgnoreCase(ext, ".jpg") or std.ascii.eqlIgnoreCase(ext, ".jpeg")) return "image/jpeg";
    if (std.ascii.eqlIgnoreCase(ext, ".webp")) return "image/webp";
    if (std.ascii.eqlIgnoreCase(ext, ".txt")) return "text/plain";
    if (std.ascii.eqlIgnoreCase(ext, ".zip")) return "application/zip";
    if (std.ascii.eqlIgnoreCase(ext, ".tar") or std.ascii.eqlIgnoreCase(ext, ".tar.gz")) return "application/x-tar";
    if (std.ascii.eqlIgnoreCase(ext, ".mp4")) return "video/mp4";
    if (std.ascii.eqlIgnoreCase(ext, ".mp3")) return "audio/mpeg";
    return "application/octet-stream";
}

fn hasExifSupport(basename: []const u8) bool {
    const dot = std.mem.lastIndexOfScalar(u8, basename, '.') orelse return false;
    const ext = basename[dot..];
    return std.ascii.eqlIgnoreCase(ext, ".jpg") or
        std.ascii.eqlIgnoreCase(ext, ".jpeg") or
        std.ascii.eqlIgnoreCase(ext, ".png") or
        std.ascii.eqlIgnoreCase(ext, ".webp") or
        std.ascii.eqlIgnoreCase(ext, ".dng") or
        std.ascii.eqlIgnoreCase(ext, ".heic");
}

pub fn statPath(path_bytes: []const u8, out_buf: []u8) platform.CoreError!usize {
    if (out_buf.len < 64) return error.ERR_INVALID_ARG;
    var res = try platform.resolveParentOat(path_bytes);
    defer res.parent.close(platform.io);

    var name_z: [std.posix.PATH_MAX]u8 = undefined;
    _ = try platform.toZ(&name_z, res.basename);

    const st = platform.sys.fstatatZ(res.parent.handle, @ptrCast(&name_z), std.posix.AT.SYMLINK_NOFOLLOW) catch |e| return platform.mapOpenError(e);

    const is_dir = (st.st_mode & std.posix.S.IFMT) == std.posix.S.IFDIR;
    const is_symlink = (st.st_mode & std.posix.S.IFMT) == std.posix.S.IFLNK;
    const has_exif = !is_dir and hasExifSupport(res.basename);

    var flags: u32 = 0;
    if (is_symlink) flags |= StatFlags.IS_SYMLINK;
    if (is_dir) flags |= StatFlags.IS_DIR;
    if (has_exif) flags |= StatFlags.HAS_EXIF;

    var symlink_buf: [std.posix.PATH_MAX]u8 = undefined;
    var symlink_target: []const u8 = "";
    if (is_symlink) {
        symlink_target = platform.sys.readlinkatZ(res.parent.handle, @ptrCast(&name_z), &symlink_buf) catch "";
    }

    var mode_buf: [8]u8 = undefined;
    const octal_mode = std.fmt.bufPrint(&mode_buf, "0{o:0>3}", .{st.st_mode & 0o7777}) catch "0755";
    const mime = detectMime(res.basename, is_dir);

    const total_needed = 56 + 2 + octal_mode.len + 2 + symlink_target.len + 2 + mime.len;
    if (out_buf.len < total_needed) return error.ERR_INVALID_ARG;

    // Header (56 bytes)
    std.mem.writeInt(u32, out_buf[0..4], STAT_MAGIC, .little);
    std.mem.writeInt(u32, out_buf[4..8], flags, .little);
    std.mem.writeInt(u64, out_buf[8..16], @intCast(st.st_size), .little);
    const blk: u64 = @intCast(st.st_blocks);
    std.mem.writeInt(u64, out_buf[16..24], blk * 512, .little);
    std.mem.writeInt(u32, out_buf[24..28], @intCast(st.st_uid), .little);
    std.mem.writeInt(u32, out_buf[28..32], @intCast(st.st_gid), .little);
    std.mem.writeInt(i64, out_buf[32..40], @intCast(st.st_mtim.tv_sec), .little);
    std.mem.writeInt(i64, out_buf[40..48], @intCast(st.st_atim.tv_sec), .little);
    std.mem.writeInt(i64, out_buf[48..56], @intCast(st.st_ctim.tv_sec), .little);

    // Variable fields
    var off: usize = 56;
    std.mem.writeInt(u16, out_buf[off..][0..2], @intCast(octal_mode.len), .little);
    off += 2;
    @memcpy(out_buf[off .. off + octal_mode.len], octal_mode);
    off += octal_mode.len;

    std.mem.writeInt(u16, out_buf[off..][0..2], @intCast(symlink_target.len), .little);
    off += 2;
    if (symlink_target.len > 0) {
        @memcpy(out_buf[off .. off + symlink_target.len], symlink_target);
        off += symlink_target.len;
    }

    std.mem.writeInt(u16, out_buf[off..][0..2], @intCast(mime.len), .little);
    off += 2;
    @memcpy(out_buf[off .. off + mime.len], mime);
    off += mime.len;

    return off;
}

pub fn hashFile(path_bytes: []const u8, cancel_flag: ?*const std.atomic.Value(bool), out_digest: []u8) platform.CoreError!usize {
    if (out_digest.len < 32) return error.ERR_INVALID_ARG;
    var res = try platform.resolveParentOat(path_bytes);
    defer res.parent.close(platform.io);

    const fd = platform.openAtNoFollow(res.parent.handle, res.basename, .{ .ACCMODE = .RDONLY }, 0) catch |e| return platform.mapOpenError(e);
    defer platform.sys.close(fd);

    var hasher = std.crypto.hash.Blake3.init(.{});
    var buf: [65536]u8 = undefined;

    while (true) {
        if (cancel_flag) |cf| {
            if (cf.load(.acquire)) return error.ERR_CANCELLED;
        }
        const n = std.posix.read(fd, &buf) catch return error.ERR_IO;
        if (n == 0) break;
        hasher.update(buf[0..n]);
    }

    hasher.final(out_digest[0..32]);
    return 32;
}

pub fn dirSize(path_bytes: []const u8, cancel_flag: ?*const std.atomic.Value(bool), out_stats: []u8) platform.CoreError!usize {
    if (out_stats.len < 24) return error.ERR_INVALID_ARG;
    var res = try platform.resolveParentOat(path_bytes);
    defer res.parent.close(platform.io);

    const fd = platform.openAtNoFollow(res.parent.handle, res.basename, .{ .ACCMODE = .RDONLY, .DIRECTORY = true }, 0) catch |e| return platform.mapOpenError(e);
    var d = std.Io.Dir{ .handle = fd };
    defer d.close(platform.io);

    var total_bytes: u64 = 0;
    var file_count: u64 = 0;
    var dir_count: u64 = 0;

    try calcDirInternal(d, cancel_flag, &total_bytes, &file_count, &dir_count);

    std.mem.writeInt(u64, out_stats[0..8], total_bytes, .little);
    std.mem.writeInt(u64, out_stats[8..16], file_count, .little);
    std.mem.writeInt(u64, out_stats[16..24], dir_count, .little);
    return 24;
}

fn calcDirInternal(
    dir: std.Io.Dir,
    cancel_flag: ?*const std.atomic.Value(bool),
    total_bytes: *u64,
    file_count: *u64,
    dir_count: *u64,
) platform.CoreError!void {
    var iter = dir.iterate();
    var check_counter: usize = 0;

    while (iter.next(platform.io) catch return error.ERR_IO) |entry| {
        check_counter += 1;
        if ((check_counter & 15) == 0) { // Check every 16 entries
            if (cancel_flag) |cf| {
                if (cf.load(.acquire)) return error.ERR_CANCELLED;
            }
        }

        var kind = entry.kind;
        if (kind == .unknown) {
            const st = platform.fstatAtRaw(dir.handle, entry.name, false) catch continue;
            kind = if (st.is_dir) .directory else if (st.is_symlink) .sym_link else .file;
        }
        if (kind == .directory) {
            dir_count.* += 1;
            var sub_dir = dir.openDir(platform.io, entry.name, .{ .iterate = true }) catch continue;
            defer sub_dir.close(platform.io);
            try calcDirInternal(sub_dir, cancel_flag, total_bytes, file_count, dir_count);
        } else if (kind == .file) {
            file_count.* += 1;
            const st = platform.fstatAtRaw(dir.handle, entry.name, true) catch continue;
            total_bytes.* += @intCast(@max(st.size, 0));
        }
    }
}

test "oracle_stat_and_blake3_properties" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base_path = base_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &base_buf)];

    var file_buf: [std.fs.max_path_bytes]u8 = undefined;
    const file_path = try std.fmt.bufPrint(&file_buf, "{s}/test_file.txt", .{base_path});
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "test_file.txt", .data = "hello world leanfiles2 properties" });

    var out_buf: [512]u8 = undefined;
    const written = try statPath(file_path, &out_buf);
    try std.testing.expect(written > 56);

    const magic = std.mem.readInt(u32, out_buf[0..4], .little);
    try std.testing.expectEqual(STAT_MAGIC, magic);

    const size = std.mem.readInt(u64, out_buf[8..16], .little);
    try std.testing.expectEqual(@as(u64, 33), size);

    var digest: [32]u8 = undefined;
    const h_len = try hashFile(file_path, null, &digest);
    try std.testing.expectEqual(@as(usize, 32), h_len);

    // Oracle Blake3 calculation
    var oracle_hasher = std.crypto.hash.Blake3.init(.{});
    oracle_hasher.update("hello world leanfiles2 properties");
    var oracle_digest: [32]u8 = undefined;
    oracle_hasher.final(&oracle_digest);
    try std.testing.expectEqualSlices(u8, &oracle_digest, &digest);

    // Test directory sizing
    var dir_buf: [std.fs.max_path_bytes]u8 = undefined;
    const sub_dir_path = try std.fmt.bufPrint(&dir_buf, "{s}/test_dir", .{base_path});
    try tmp.dir.createDir(std.testing.io, "test_dir", .default_dir);
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "test_dir/sub1.txt", .data = "12345" });
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "test_dir/sub2.txt", .data = "67890" });

    var dir_stats: [24]u8 = undefined;
    const s_len = try dirSize(sub_dir_path, null, &dir_stats);
    try std.testing.expectEqual(@as(usize, 24), s_len);

    const total = std.mem.readInt(u64, dir_stats[0..8], .little);
    const files = std.mem.readInt(u64, dir_stats[8..16], .little);
    try std.testing.expectEqual(@as(u64, 10), total);
    try std.testing.expectEqual(@as(u64, 2), files);
}
