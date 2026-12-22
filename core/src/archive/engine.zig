const std = @import("std");
const platform = @import("../platform/probe.zig");
const zip_mod = @import("zip.zig");
const tar_mod = @import("tar.zig");
const sevenz_mod = @import("sevenz.zig");

pub const ArchiveFormat = enum(u32) {
    unknown = 0,
    zip = 1,
    tar = 2,
    tar_gz = 3,
    tar_xz = 4,
    seven_z = 5,
};

pub noinline fn detectFormat(path: []const u8) ArchiveFormat {
    const fd = platform.openRead(path) catch return detectFromExtension(path);
    defer platform.sys.close(fd);

    var header: [512]u8 = undefined;
    const n = platform.sys.read(fd, &header) catch 0;
    if (n >= 4 and std.mem.eql(u8, header[0..4], &std.zip.local_file_header_sig)) return .zip;
    if (n >= 2 and header[0] == 0x1F and header[1] == 0x8B) return .tar_gz;
    if (n >= 6 and std.mem.eql(u8, header[0..6], "\xFD7zXZ\x00")) return .tar_xz;
    if (n >= 6 and std.mem.eql(u8, header[0..6], "\x37\x7A\xBC\xAF\x27\x1C")) return .seven_z;
    if (n >= 262 and std.mem.eql(u8, header[257..262], "ustar")) return .tar;

    return detectFromExtension(path);
}

fn detectFromExtension(path: []const u8) ArchiveFormat {
    if (std.mem.endsWith(u8, path, ".zip")) return .zip;
    if (std.mem.endsWith(u8, path, ".tar.gz") or std.mem.endsWith(u8, path, ".tgz")) return .tar_gz;
    if (std.mem.endsWith(u8, path, ".tar.xz") or std.mem.endsWith(u8, path, ".txz")) return .tar_xz;
    if (std.mem.endsWith(u8, path, ".tar")) return .tar;
    if (std.mem.endsWith(u8, path, ".7z")) return .seven_z;
    return .unknown;
}

pub noinline fn dispatchArchiveList(payload: []const u8, out_buf: []u8) platform.CoreError!u64 {
    if (payload.len < 8) return error.ERR_INVALID_ARG;
    const flags = std.mem.readInt(u32, payload[0..4], .little);
    const path_len = std.mem.readInt(u32, payload[4..8], .little);
    if (payload.len < 8 + path_len) return error.ERR_INVALID_ARG;
    const path = payload[8 .. 8 + path_len];
    var pw_buf: [256]u8 = undefined;
    defer std.crypto.secureZero(u8, &pw_buf);
    const password = try readTrailingPassword(payload, 8 + path_len, (flags & 1) != 0, &pw_buf);

    const fmt = detectFormat(path);
    const fd = try platform.openRead(path);
    defer platform.sys.close(fd);

    const len = try switch (fmt) {
        .zip => zip_mod.listZip(fd, out_buf),
        .tar => tar_mod.listTar(fd, false, false, out_buf),
        .tar_gz => tar_mod.listTar(fd, true, false, out_buf),
        .tar_xz => tar_mod.listTar(fd, false, true, out_buf),
        .seven_z => sevenz_mod.list7z(fd, password, out_buf),
        .unknown => error.ERR_UNSUPPORTED,
    };
    return @as(u64, @intCast(len));
}

pub noinline fn dispatchArchiveExtract(
    payload: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    if (payload.len < 12) return error.ERR_INVALID_ARG;
    const flags = std.mem.readInt(u32, payload[0..4], .little);
    const a_len = std.mem.readInt(u32, payload[4..8], .little);
    if (payload.len < 8 + a_len + 4) return error.ERR_INVALID_ARG;
    const archive_path = payload[8 .. 8 + a_len];
    const d_len = std.mem.readInt(u32, payload[8 + a_len ..][0..4], .little);
    if (payload.len < 12 + a_len + d_len) return error.ERR_INVALID_ARG;
    const dest_dir = payload[12 + a_len .. 12 + a_len + d_len];
    var pw_buf: [256]u8 = undefined;
    defer std.crypto.secureZero(u8, &pw_buf);
    const password = try readTrailingPassword(payload, 12 + a_len + d_len, (flags & 1) != 0, &pw_buf);

    const fmt = detectFormat(archive_path);
    const fd = try platform.openRead(archive_path);
    defer platform.sys.close(fd);

    return switch (fmt) {
        .zip => zip_mod.extractZipWithPassword(fd, dest_dir, password, cancel_flag, slab),
        .tar => tar_mod.extractTar(fd, dest_dir, false, false, cancel_flag, slab),
        .tar_gz => tar_mod.extractTar(fd, dest_dir, true, false, cancel_flag, slab),
        .tar_xz => tar_mod.extractTar(fd, dest_dir, false, true, cancel_flag, slab),
        .seven_z => sevenz_mod.extract7z(fd, dest_dir, password, cancel_flag, slab),
        .unknown => error.ERR_UNSUPPORTED,
    };
}

pub noinline fn dispatchArchiveExtractEntry(
    payload: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
) platform.CoreError!u64 {
    if (payload.len < 16) return error.ERR_INVALID_ARG;
    const flags = std.mem.readInt(u32, payload[0..4], .little);
    const a_len = std.mem.readInt(u32, payload[4..8], .little);
    if (payload.len < 8 + a_len + 4) return error.ERR_INVALID_ARG;
    const archive_path = payload[8 .. 8 + a_len];
    const e_len = std.mem.readInt(u32, payload[8 + a_len ..][0..4], .little);
    const e_off = 12 + a_len;
    if (payload.len < e_off + e_len + 4) return error.ERR_INVALID_ARG;
    const entry_path = payload[e_off .. e_off + e_len];
    const d_len = std.mem.readInt(u32, payload[e_off + e_len ..][0..4], .little);
    const d_off = e_off + e_len + 4;
    if (payload.len < d_off + d_len) return error.ERR_INVALID_ARG;
    const dest_file = payload[d_off .. d_off + d_len];
    var pw_buf: [256]u8 = undefined;
    defer std.crypto.secureZero(u8, &pw_buf);
    const password = try readTrailingPassword(payload, d_off + d_len, (flags & 1) != 0, &pw_buf);

    const fmt = detectFormat(archive_path);
    const fd = try platform.openRead(archive_path);
    defer platform.sys.close(fd);

    return switch (fmt) {
        .zip => zip_mod.extractZipEntryWithPassword(fd, entry_path, dest_file, password, cancel_flag),
        .tar => tar_mod.extractTarEntry(fd, entry_path, dest_file, false, false, cancel_flag),
        .tar_gz => tar_mod.extractTarEntry(fd, entry_path, dest_file, true, false, cancel_flag),
        .tar_xz => tar_mod.extractTarEntry(fd, entry_path, dest_file, false, true, cancel_flag),
        .seven_z => sevenz_mod.extract7zEntry(fd, entry_path, dest_file, password, cancel_flag),
        .unknown => error.ERR_UNSUPPORTED,
    };
}

pub noinline fn dispatchArchiveCreate(
    payload: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    if (payload.len < 16) return error.ERR_INVALID_ARG;
    const fmt_raw = std.mem.readInt(u32, payload[0..4], .little);
    const fmt_id = fmt_raw & 0xFF;
    const has_pw = (fmt_raw & 0x100) != 0;
    const level = std.mem.readInt(u32, payload[4..8], .little);
    const dest_len = std.mem.readInt(u32, payload[8..12], .little);
    if (payload.len < 12 + dest_len + 4) return error.ERR_INVALID_ARG;
    const dest_path = payload[12 .. 12 + dest_len];

    // Amendment A2 / SEVENZIP-001: XZ and 7z creation are unsupported
    if (fmt_id == 4 or fmt_id == 5) return error.ERR_UNSUPPORTED;
    if (has_pw and fmt_id != 1) return error.ERR_UNSUPPORTED;

    const item_count = std.mem.readInt(u32, payload[12 + dest_len ..][0..4], .little);
    var off = 16 + dest_len;

    var items: std.ArrayList([]const u8) = .empty;
    defer items.deinit(std.heap.page_allocator);

    var c: u32 = 0;
    while (c < item_count) : (c += 1) {
        if (off + 4 > payload.len) return error.ERR_INVALID_ARG;
        const i_len = std.mem.readInt(u32, payload[off..][0..4], .little);
        off += 4;
        if (off + i_len > payload.len) return error.ERR_INVALID_ARG;
        items.append(std.heap.page_allocator, payload[off .. off + i_len]) catch return error.ERR_NOSPC;
        off += i_len;
    }

    var pw_buf: [256]u8 = undefined;
    defer std.crypto.secureZero(u8, &pw_buf);
    const password = try readTrailingPassword(payload, off, has_pw, &pw_buf);

    return createArchive(fmt_id, items.items, dest_path, level, password, cancel_flag, slab);
}

/// Builds beside `dest_path` and renames into place: a failed or cancelled run leaves an existing file alone.
pub fn createArchive(fmt_id: u32, items: []const []const u8, dest_path: []const u8, level: u32, password: ?[]const u8, cancel_flag: ?*const std.atomic.Value(bool), slab: ?[]u8) platform.CoreError!u64 {
    var buf: [std.posix.PATH_MAX]u8 = undefined;
    const tmp = std.fmt.bufPrint(&buf, "{s}.lf_tmp", .{dest_path}) catch return error.ERR_INVALID_ARG;
    errdefer platform.removeFile(tmp);
    const bytes = switch (fmt_id) {
        1 => try zip_mod.createZipWithPassword(items, tmp, level, password, cancel_flag, slab),
        2, 3 => try tar_mod.createTar(items, tmp, fmt_id == 3, level, cancel_flag, slab),
        else => return error.ERR_UNSUPPORTED,
    };
    try platform.renameAtRaw(std.posix.AT.FDCWD, tmp, std.posix.AT.FDCWD, dest_path);
    return bytes;
}

noinline fn readTrailingPassword(payload: []const u8, off: usize, present: bool, buf: *[256]u8) platform.CoreError!?[]const u8 {
    if (!present) return null;
    if (off + 4 > payload.len) return error.ERR_INVALID_ARG;
    const pw_len = std.mem.readInt(u32, payload[off..][0..4], .little);
    if (pw_len > buf.len or off + 4 + pw_len > payload.len) return error.ERR_INVALID_ARG;
    if (pw_len == 0) return null;
    @memcpy(buf[0..pw_len], payload[off + 4 .. off + 4 + pw_len]);
    return buf[0..pw_len];
}

test "oracle_archive_zip_and_tar_roundtrip" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    var base_buf: [std.posix.PATH_MAX]u8 = undefined;
    const base_path = base_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &base_buf)];

    var f1_buf: [std.posix.PATH_MAX]u8 = undefined;
    const f1_path = try std.fmt.bufPrint(&f1_buf, "{s}/file1.txt", .{base_path});
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "file1.txt", .data = "hello leanfiles2 archive world" });

    var zip_buf: [std.posix.PATH_MAX]u8 = undefined;
    const zip_path = try std.fmt.bufPrint(&zip_buf, "{s}/test.zip", .{base_path});

    const items = [_][]const u8{f1_path};
    const zip_bytes = try zip_mod.createZip(&items, zip_path, 6, null, null);
    try std.testing.expect(zip_bytes > 0);

    // List ZIP
    const zip_file = try platform.openRead(zip_path);
    defer platform.sys.close(zip_file);
    var list_buf: [1024]u8 = undefined;
    const listed_len = try zip_mod.listZip(zip_file, &list_buf);
    try std.testing.expect(listed_len > 24);
    const count = std.mem.readInt(u32, list_buf[8..12], .little);
    try std.testing.expectEqual(@as(u32, 1), count);

    // Extract ZIP
    var ext_dir_buf: [std.posix.PATH_MAX]u8 = undefined;
    const ext_dir_path = try std.fmt.bufPrint(&ext_dir_buf, "{s}/ext_zip", .{base_path});
    try tmp.dir.createDir(std.testing.io, "ext_zip", .default_dir);
    const extracted = try zip_mod.extractZip(zip_file, ext_dir_path, null, null);
    try std.testing.expectEqual(@as(u64, 1), extracted);

    var read_buf: [64]u8 = undefined;
    const read_content = try tmp.dir.readFile(std.testing.io, "ext_zip/file1.txt", &read_buf);
    try std.testing.expectEqualStrings("hello leanfiles2 archive world", read_content);

    // Test TAR.GZ roundtrip
    var tgz_buf: [std.posix.PATH_MAX]u8 = undefined;
    const tgz_path = try std.fmt.bufPrint(&tgz_buf, "{s}/test.tar.gz", .{base_path});
    const tgz_bytes = try tar_mod.createTar(&items, tgz_path, true, 6, null, null);
    try std.testing.expect(tgz_bytes > 0);

    const tgz_file = try platform.openRead(tgz_path);
    defer platform.sys.close(tgz_file);
    var tgz_ext_buf: [std.posix.PATH_MAX]u8 = undefined;
    const tgz_ext_path = try std.fmt.bufPrint(&tgz_ext_buf, "{s}/ext_tgz", .{base_path});
    try tmp.dir.createDir(std.testing.io, "ext_tgz", .default_dir);
    const tgz_ext = try tar_mod.extractTar(tgz_file, tgz_ext_path, true, false, null, null);
    try std.testing.expectEqual(@as(u64, 1), tgz_ext);

    var tgz_read_buf: [64]u8 = undefined;
    const tgz_content = try tmp.dir.readFile(std.testing.io, "ext_tgz/file1.txt", &tgz_read_buf);
    try std.testing.expectEqualStrings("hello leanfiles2 archive world", tgz_content);
}

test "oracle_archive_single_entry_extract" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    var base_buf: [std.posix.PATH_MAX]u8 = undefined;
    const base_path = base_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &base_buf)];

    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "alpha.txt", .data = "alpha payload" });
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "beta.txt", .data = "beta single entry content" });

    var f1_buf: [std.posix.PATH_MAX]u8 = undefined;
    var f2_buf: [std.posix.PATH_MAX]u8 = undefined;
    const f1_path = try std.fmt.bufPrint(&f1_buf, "{s}/alpha.txt", .{base_path});
    const f2_path = try std.fmt.bufPrint(&f2_buf, "{s}/beta.txt", .{base_path});

    var zip_buf: [std.posix.PATH_MAX]u8 = undefined;
    const zip_path = try std.fmt.bufPrint(&zip_buf, "{s}/multi.zip", .{base_path});
    const items = [_][]const u8{ f1_path, f2_path };
    _ = try zip_mod.createZip(&items, zip_path, 6, null, null);

    var out_buf: [std.posix.PATH_MAX]u8 = undefined;
    const out_path = try std.fmt.bufPrint(&out_buf, "{s}/preview/beta.txt", .{base_path});
    const zfd = try platform.openRead(zip_path);
    defer platform.sys.close(zfd);
    const written = try zip_mod.extractZipEntry(zfd, "beta.txt", out_path, null);
    try std.testing.expectEqual(@as(u64, 25), written);

    var read_buf: [64]u8 = undefined;
    const got = try tmp.dir.readFile(std.testing.io, "preview/beta.txt", &read_buf);
    try std.testing.expectEqualStrings("beta single entry content", got);
    try std.testing.expectError(error.FileNotFound, tmp.dir.openFile(std.testing.io, "preview/alpha.txt", .{}));
    try std.testing.expectError(error.ERR_NOENT, zip_mod.extractZipEntry(zfd, "missing.txt", out_path, null));
    try std.testing.expectError(error.ERR_ZIP_SLIP, zip_mod.extractZipEntry(zfd, "../evil.txt", out_path, null));

    var tgz_buf: [std.posix.PATH_MAX]u8 = undefined;
    const tgz_path = try std.fmt.bufPrint(&tgz_buf, "{s}/multi.tar.gz", .{base_path});
    _ = try tar_mod.createTar(&items, tgz_path, true, 6, null, null);
    var tgz_out_buf: [std.posix.PATH_MAX]u8 = undefined;
    const tgz_out = try std.fmt.bufPrint(&tgz_out_buf, "{s}/preview/tgz_alpha.txt", .{base_path});
    const tfd = try platform.openRead(tgz_path);
    defer platform.sys.close(tfd);
    const t_written = try tar_mod.extractTarEntry(tfd, "alpha.txt", tgz_out, true, false, null);
    try std.testing.expectEqual(@as(u64, 13), t_written);
    const t_got = try tmp.dir.readFile(std.testing.io, "preview/tgz_alpha.txt", &read_buf);
    try std.testing.expectEqualStrings("alpha payload", t_got);
}
