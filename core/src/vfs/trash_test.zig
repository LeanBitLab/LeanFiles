const std = @import("std");
const trash = @import("trash.zig");
const platform = @import("../platform/probe.zig");

test "inv:FS-005 durable trash and restore of regular file" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base_path = base_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &base_buf)];

    var file_buf: [std.fs.max_path_bytes]u8 = undefined;
    const file_path = try std.fmt.bufPrint(&file_buf, "{s}/doc.txt", .{base_path});
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "doc.txt", .data = "leanfiles2 durable trash payload" });

    var tdir_buf: [std.fs.max_path_bytes]u8 = undefined;
    const trash_dir = try std.fmt.bufPrint(&tdir_buf, "{s}/.leanfiles_trash", .{base_path});

    const res = try trash.trashEntry(0, file_path, trash_dir, null, 0);
    try std.testing.expect(res.id > 0);
    try std.testing.expectEqual(@as(i64, 32), res.size);

    try std.testing.expectError(error.FileNotFound, tmp.dir.openFile(std.testing.io, "doc.txt", .{}));

    var hex_buf: [32]u8 = undefined;
    const id_str = try std.fmt.bufPrint(&hex_buf, "{x:0>16}", .{res.id});
    var sc_buf: [64]u8 = undefined;
    const sc_name = try std.fmt.bufPrint(&sc_buf, ".leanfiles_trash/{s}.lftrash", .{id_str});
    var pl_buf: [64]u8 = undefined;
    const pl_name = try std.fmt.bufPrint(&pl_buf, ".leanfiles_trash/{s}.payload", .{id_str});

    var sc_file = try tmp.dir.openFile(std.testing.io, sc_name, .{});
    sc_file.close(std.testing.io);
    var pl_file = try tmp.dir.openFile(std.testing.io, pl_name, .{});
    pl_file.close(std.testing.io);

    var nomedia = try tmp.dir.openFile(std.testing.io, ".leanfiles_trash/.nomedia", .{});
    nomedia.close(std.testing.io);

    try trash.restoreEntry(trash_dir, res.id, null);

    var restored = try tmp.dir.openFile(std.testing.io, "doc.txt", .{});
    defer restored.close(std.testing.io);
    var verify_buf: [64]u8 = undefined;
    const n = try platform.sys.readAll(restored.handle, &verify_buf);
    try std.testing.expectEqualSlices(u8, "leanfiles2 durable trash payload", verify_buf[0..n]);
}

test "inv:FS-005 durable trash and restore of directory" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base_path = base_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &base_buf)];

    try tmp.dir.createDir(std.testing.io, "my_folder", .default_dir);
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "my_folder/inner.txt", .data = "inside folder" });

    var dir_buf: [std.fs.max_path_bytes]u8 = undefined;
    const dir_path = try std.fmt.bufPrint(&dir_buf, "{s}/my_folder", .{base_path});
    var tdir_buf: [std.fs.max_path_bytes]u8 = undefined;
    const trash_dir = try std.fmt.bufPrint(&tdir_buf, "{s}/.leanfiles_trash", .{base_path});

    const res = try trash.trashEntry(0, dir_path, trash_dir, null, 0);
    try std.testing.expectEqual(@as(i64, -1), res.size);
    try std.testing.expect((res.flags & trash.TrashFlags.IS_DIR) != 0);

    try std.testing.expectError(error.FileNotFound, tmp.dir.openDir(std.testing.io, "my_folder", .{}));

    try trash.restoreEntry(trash_dir, res.id, null);
    var rest_dir = try tmp.dir.openDir(std.testing.io, "my_folder", .{});
    defer rest_dir.close(std.testing.io);
    var inner = try rest_dir.openFile(std.testing.io, "inner.txt", .{});
    defer inner.close(std.testing.io);
    var v_buf: [32]u8 = undefined;
    const n = try platform.sys.readAll(inner.handle, &v_buf);
    try std.testing.expectEqualSlices(u8, "inside folder", v_buf[0..n]);
}

test "inv:FS-005 5-boundary chaos test asserting unreachable orphan payloads and recoverability" {
    var b: u32 = 1;
    while (b <= 5) : (b += 1) {
        var tmp = std.testing.tmpDir(.{});
        defer tmp.cleanup();

        var base_buf: [std.fs.max_path_bytes]u8 = undefined;
        const base_path = base_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &base_buf)];

        var file_buf: [std.fs.max_path_bytes]u8 = undefined;
        const file_path = try std.fmt.bufPrint(&file_buf, "{s}/test_chaos.txt", .{base_path});
        try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "test_chaos.txt", .data = "chaos content" });

        var tdir_buf: [std.fs.max_path_bytes]u8 = undefined;
        const trash_dir = try std.fmt.bufPrint(&tdir_buf, "{s}/.leanfiles_trash", .{base_path});

        const trash_err = trash.trashEntry(0, file_path, trash_dir, null, b);
        try std.testing.expectError(error.ERR_IO, trash_err);

        const rec = try trash.reconcileTrash(trash_dir);
        try std.testing.expectEqual(@as(u32, 0), rec.orphan_payloads);

        if (b == 1) {
            var f = try tmp.dir.openFile(std.testing.io, "test_chaos.txt", .{});
            f.close(std.testing.io);
            try std.testing.expectEqual(@as(u32, 0), rec.recovered);
            try std.testing.expectEqual(@as(u32, 0), rec.stale_sidecars_pruned);
        } else if (b == 2) {
            var f = try tmp.dir.openFile(std.testing.io, "test_chaos.txt", .{});
            f.close(std.testing.io);
            try std.testing.expectEqual(@as(u32, 0), rec.recovered);
            try std.testing.expectEqual(@as(u32, 1), rec.stale_sidecars_pruned);
        } else {
            try std.testing.expectError(error.FileNotFound, tmp.dir.openFile(std.testing.io, "test_chaos.txt", .{}));
            try std.testing.expectEqual(@as(u32, 1), rec.recovered);
        }
    }
}

test "inv:FS-005 cross-language sidecar fixture verification" {
    const id: u64 = 0x42;
    const orig_path = "/storage/emulated/0/Documents/budget.xlsx";
    const hdr = trash.SidecarHeader{
        .magic = trash.MAGIC,
        .version = trash.VERSION,
        .flags = 0,
        .id = id,
        .deleted_at = 1731600000000,
        .orig_mtime = 1731500000000,
        .size = 2048,
        .st_dev = 12345,
        .mode = 0o100644,
        .path_len = @intCast(orig_path.len),
    };

    if (std.Io.Dir.cwd().openDir(std.testing.io, "app/src/test/resources/fixtures", .{})) |dir| {
        var d = dir;
        defer d.close(std.testing.io);
        var sc_file = try d.createFile(std.testing.io, "0000000000000042.lftrash", .{});
        defer sc_file.close(std.testing.io);
        const checksum = try trash.serializeSidecar(sc_file.handle, &hdr, orig_path);
        try std.testing.expect(checksum != 0);

        var pl_file = try d.createFile(std.testing.io, "0000000000000042.payload", .{});
        defer pl_file.close(std.testing.io);
        try pl_file.writeStreamingAll(std.testing.io, "test payload bytes for cross-language verification\n");
    } else |_| {}
}

test "restore never replaces a file that appears after the existence check" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "a", .data = "payload" });
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "b", .data = "keep me" });
    const fd = tmp.dir.handle;

    // Positive control: a plain rename silently replaces b.
    try platform.renameAtRaw(fd, "a", fd, "b");
    var buf: [16]u8 = undefined;
    try std.testing.expectEqualStrings("payload", try tmp.dir.readFile(std.testing.io, "b", &buf));

    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "a", .data = "second" });
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "b", .data = "keep me" });
    try std.testing.expectError(error.ERR_EXISTS, platform.renameAtNoReplaceRaw(fd, "a", fd, "b"));
    try std.testing.expectEqualStrings("keep me", try tmp.dir.readFile(std.testing.io, "b", &buf));
    try std.testing.expectEqualStrings("second", try tmp.dir.readFile(std.testing.io, "a", &buf));

    try tmp.dir.deleteFile(std.testing.io, "b");
    try platform.renameAtNoReplaceRaw(fd, "a", fd, "b");
    try std.testing.expectEqualStrings("second", try tmp.dir.readFile(std.testing.io, "b", &buf));
}
