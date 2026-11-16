const std = @import("std");
const platform = @import("../platform/probe.zig");
const zip_mod = @import("zip.zig");
const tar_mod = @import("tar.zig");

pub const ArchiveFormat = enum(u32) {
    unknown = 0,
    zip = 1,
    tar = 2,
    tar_gz = 3,
    tar_xz = 4,
};

pub fn detectFormat(path: []const u8) ArchiveFormat {
    const file = std.fs.openFileAbsolute(path, .{ .mode = .read_only }) catch {
        return detectFromExtension(path);
    };
    defer file.close();

    var header: [512]u8 = undefined;
    const n = file.read(&header) catch 0;
    if (n >= 4 and std.mem.eql(u8, header[0..4], &std.zip.local_file_header_sig)) return .zip;
    if (n >= 2 and header[0] == 0x1F and header[1] == 0x8B) return .tar_gz;
    if (n >= 6 and std.mem.eql(u8, header[0..6], "\xFD7zXZ\x00")) return .tar_xz;
    if (n >= 262 and std.mem.eql(u8, header[257..262], "ustar")) return .tar;

    return detectFromExtension(path);
}

fn detectFromExtension(path: []const u8) ArchiveFormat {
    if (std.mem.endsWith(u8, path, ".zip")) return .zip;
    if (std.mem.endsWith(u8, path, ".tar.gz") or std.mem.endsWith(u8, path, ".tgz")) return .tar_gz;
    if (std.mem.endsWith(u8, path, ".tar.xz") or std.mem.endsWith(u8, path, ".txz")) return .tar_xz;
    if (std.mem.endsWith(u8, path, ".tar")) return .tar;
    return .unknown;
}

pub fn dispatchArchiveList(payload: []const u8, out_buf: []u8) platform.CoreError!u64 {
    if (payload.len < 8) return error.ERR_INVALID_ARG;
    const path_len = std.mem.readInt(u32, payload[4..8], .little);
    if (payload.len < 8 + path_len) return error.ERR_INVALID_ARG;
    const path = payload[8 .. 8 + path_len];

    const fmt = detectFormat(path);
    const file = std.fs.openFileAbsolute(path, .{ .mode = .read_only }) catch |e| return platform.mapOpenError(e);
    defer file.close();

    const len = try switch (fmt) {
        .zip => zip_mod.listZip(file, out_buf),
        .tar => tar_mod.listTar(file, false, false, out_buf),
        .tar_gz => tar_mod.listTar(file, true, false, out_buf),
        .tar_xz => tar_mod.listTar(file, false, true, out_buf),
        .unknown => error.ERR_UNSUPPORTED,
    };
    return @as(u64, @intCast(len));
}

pub fn dispatchArchiveExtract(
    payload: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    if (payload.len < 12) return error.ERR_INVALID_ARG;
    const a_len = std.mem.readInt(u32, payload[4..8], .little);
    if (payload.len < 8 + a_len + 4) return error.ERR_INVALID_ARG;
    const archive_path = payload[8 .. 8 + a_len];
    const d_len = std.mem.readInt(u32, payload[8 + a_len ..][0..4], .little);
    if (payload.len < 12 + a_len + d_len) return error.ERR_INVALID_ARG;
    const dest_dir = payload[12 + a_len .. 12 + a_len + d_len];

    const fmt = detectFormat(archive_path);
    const file = std.fs.openFileAbsolute(archive_path, .{ .mode = .read_only }) catch |e| return platform.mapOpenError(e);
    defer file.close();

    return switch (fmt) {
        .zip => zip_mod.extractZip(file, dest_dir, cancel_flag, slab),
        .tar => tar_mod.extractTar(file, dest_dir, false, false, cancel_flag, slab),
        .tar_gz => tar_mod.extractTar(file, dest_dir, true, false, cancel_flag, slab),
        .tar_xz => tar_mod.extractTar(file, dest_dir, false, true, cancel_flag, slab),
        .unknown => error.ERR_UNSUPPORTED,
    };
}

pub fn dispatchArchiveCreate(
    payload: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    if (payload.len < 16) return error.ERR_INVALID_ARG;
    const fmt_raw = std.mem.readInt(u32, payload[0..4], .little);
    const level = std.mem.readInt(u32, payload[4..8], .little);
    const dest_len = std.mem.readInt(u32, payload[8..12], .little);
    if (payload.len < 12 + dest_len + 4) return error.ERR_INVALID_ARG;
    const dest_path = payload[12 .. 12 + dest_len];

    // Amendment A2: XZ compression is unsupported
    if (fmt_raw == 4) return error.ERR_UNSUPPORTED;

    const item_count = std.mem.readInt(u32, payload[12 + dest_len ..][0..4], .little);
    var off = 16 + dest_len;

    var items = std.ArrayList([]const u8).init(std.heap.page_allocator);
    defer items.deinit();

    var c: u32 = 0;
    while (c < item_count) : (c += 1) {
        if (off + 4 > payload.len) return error.ERR_INVALID_ARG;
        const i_len = std.mem.readInt(u32, payload[off..][0..4], .little);
        off += 4;
        if (off + i_len > payload.len) return error.ERR_INVALID_ARG;
        items.append(payload[off .. off + i_len]) catch return error.ERR_NOSPC;
        off += i_len;
    }

    return switch (fmt_raw) {
        1 => zip_mod.createZip(items.items, dest_path, level, cancel_flag, slab),
        2 => tar_mod.createTar(items.items, dest_path, false, level, cancel_flag, slab),
        3 => tar_mod.createTar(items.items, dest_path, true, level, cancel_flag, slab),
        else => error.ERR_UNSUPPORTED,
    };
}

test "oracle_archive_zip_and_tar_roundtrip" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    var base_buf: [std.posix.PATH_MAX]u8 = undefined;
    const base_path = try tmp.dir.realpath(".", &base_buf);

    var f1_buf: [std.posix.PATH_MAX]u8 = undefined;
    const f1_path = try std.fmt.bufPrint(&f1_buf, "{s}/file1.txt", .{base_path});
    try tmp.dir.writeFile(.{ .sub_path = "file1.txt", .data = "hello leanfiles2 archive world" });

    var zip_buf: [std.posix.PATH_MAX]u8 = undefined;
    const zip_path = try std.fmt.bufPrint(&zip_buf, "{s}/test.zip", .{base_path});

    const items = [_][]const u8{f1_path};
    const zip_bytes = try zip_mod.createZip(&items, zip_path, 6, null, null);
    try std.testing.expect(zip_bytes > 0);

    // List ZIP
    const zip_file = try std.fs.openFileAbsolute(zip_path, .{ .mode = .read_only });
    defer zip_file.close();
    var list_buf: [1024]u8 = undefined;
    const listed_len = try zip_mod.listZip(zip_file, &list_buf);
    try std.testing.expect(listed_len > 24);
    const count = std.mem.readInt(u32, list_buf[8..12], .little);
    try std.testing.expectEqual(@as(u32, 1), count);

    // Extract ZIP
    var ext_dir_buf: [std.posix.PATH_MAX]u8 = undefined;
    const ext_dir_path = try std.fmt.bufPrint(&ext_dir_buf, "{s}/ext_zip", .{base_path});
    try tmp.dir.makeDir("ext_zip");
    const extracted = try zip_mod.extractZip(zip_file, ext_dir_path, null, null);
    try std.testing.expectEqual(@as(u64, 1), extracted);

    var read_buf: [64]u8 = undefined;
    const read_content = try tmp.dir.readFile("ext_zip/file1.txt", &read_buf);
    try std.testing.expectEqualStrings("hello leanfiles2 archive world", read_content);

    // Test TAR.GZ roundtrip
    var tgz_buf: [std.posix.PATH_MAX]u8 = undefined;
    const tgz_path = try std.fmt.bufPrint(&tgz_buf, "{s}/test.tar.gz", .{base_path});
    const tgz_bytes = try tar_mod.createTar(&items, tgz_path, true, 6, null, null);
    try std.testing.expect(tgz_bytes > 0);

    const tgz_file = try std.fs.openFileAbsolute(tgz_path, .{ .mode = .read_only });
    defer tgz_file.close();
    var tgz_ext_buf: [std.posix.PATH_MAX]u8 = undefined;
    const tgz_ext_path = try std.fmt.bufPrint(&tgz_ext_buf, "{s}/ext_tgz", .{base_path});
    try tmp.dir.makeDir("ext_tgz");
    const tgz_ext = try tar_mod.extractTar(tgz_file, tgz_ext_path, true, false, null, null);
    try std.testing.expectEqual(@as(u64, 1), tgz_ext);

    var tgz_read_buf: [64]u8 = undefined;
    const tgz_content = try tmp.dir.readFile("ext_tgz/file1.txt", &tgz_read_buf);
    try std.testing.expectEqualStrings("hello leanfiles2 archive world", tgz_content);
}
