const std = @import("std");
const trash = @import("trash.zig");
const platform = @import("../platform/probe.zig");

test "inv:FS-005 durable trash and restore of regular file" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base_path = try tmp.dir.realpath(".", &base_buf);

    var file_buf: [std.fs.max_path_bytes]u8 = undefined;
    const file_path = try std.fmt.bufPrint(&file_buf, "{s}/doc.txt", .{base_path});
    try tmp.dir.writeFile(.{ .sub_path = "doc.txt", .data = "leanfiles2 durable trash payload" });

    var tdir_buf: [std.fs.max_path_bytes]u8 = undefined;
    const trash_dir = try std.fmt.bufPrint(&tdir_buf, "{s}/.leanfiles_trash", .{base_path});

    const res = try trash.trashEntry(0, file_path, trash_dir, null, 0);
    try std.testing.expect(res.id > 0);
    try std.testing.expectEqual(@as(i64, 32), res.size);

    try std.testing.expectError(error.FileNotFound, tmp.dir.openFile("doc.txt", .{}));

    var hex_buf: [32]u8 = undefined;
    const id_str = try std.fmt.bufPrint(&hex_buf, "{x:0>16}", .{res.id});
    var sc_buf: [64]u8 = undefined;
    const sc_name = try std.fmt.bufPrint(&sc_buf, ".leanfiles_trash/{s}.lftrash", .{id_str});
    var pl_buf: [64]u8 = undefined;
    const pl_name = try std.fmt.bufPrint(&pl_buf, ".leanfiles_trash/{s}.payload", .{id_str});

    var sc_file = try tmp.dir.openFile(sc_name, .{});
    sc_file.close();
    var pl_file = try tmp.dir.openFile(pl_name, .{});
    pl_file.close();

    var nomedia = try tmp.dir.openFile(".leanfiles_trash/.nomedia", .{});
    nomedia.close();

    try trash.restoreEntry(trash_dir, res.id, null);

    var restored = try tmp.dir.openFile("doc.txt", .{});
    defer restored.close();
    var verify_buf: [64]u8 = undefined;
    const n = try restored.readAll(&verify_buf);
    try std.testing.expectEqualSlices(u8, "leanfiles2 durable trash payload", verify_buf[0..n]);
}

test "inv:FS-005 durable trash and restore of directory" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base_path = try tmp.dir.realpath(".", &base_buf);

    try tmp.dir.makeDir("my_folder");
    try tmp.dir.writeFile(.{ .sub_path = "my_folder/inner.txt", .data = "inside folder" });

    var dir_buf: [std.fs.max_path_bytes]u8 = undefined;
    const dir_path = try std.fmt.bufPrint(&dir_buf, "{s}/my_folder", .{base_path});
    var tdir_buf: [std.fs.max_path_bytes]u8 = undefined;
    const trash_dir = try std.fmt.bufPrint(&tdir_buf, "{s}/.leanfiles_trash", .{base_path});

    const res = try trash.trashEntry(0, dir_path, trash_dir, null, 0);
    try std.testing.expectEqual(@as(i64, -1), res.size);
    try std.testing.expect((res.flags & trash.TrashFlags.IS_DIR) != 0);

    try std.testing.expectError(error.FileNotFound, tmp.dir.openDir("my_folder", .{}));

    try trash.restoreEntry(trash_dir, res.id, null);
    var rest_dir = try tmp.dir.openDir("my_folder", .{});
    defer rest_dir.close();
    var inner = try rest_dir.openFile("inner.txt", .{});
    defer inner.close();
    var v_buf: [32]u8 = undefined;
    const n = try inner.readAll(&v_buf);
    try std.testing.expectEqualSlices(u8, "inside folder", v_buf[0..n]);
}

test "inv:FS-005 5-boundary chaos test asserting unreachable orphan payloads and recoverability" {
    var b: u32 = 1;
    while (b <= 5) : (b += 1) {
        var tmp = std.testing.tmpDir(.{});
        defer tmp.cleanup();

        var base_buf: [std.fs.max_path_bytes]u8 = undefined;
        const base_path = try tmp.dir.realpath(".", &base_buf);

        var file_buf: [std.fs.max_path_bytes]u8 = undefined;
        const file_path = try std.fmt.bufPrint(&file_buf, "{s}/test_chaos.txt", .{base_path});
        try tmp.dir.writeFile(.{ .sub_path = "test_chaos.txt", .data = "chaos content" });

        var tdir_buf: [std.fs.max_path_bytes]u8 = undefined;
        const trash_dir = try std.fmt.bufPrint(&tdir_buf, "{s}/.leanfiles_trash", .{base_path});

        const trash_err = trash.trashEntry(0, file_path, trash_dir, null, b);
        try std.testing.expectError(error.ERR_IO, trash_err);

        const rec = try trash.reconcileTrash(trash_dir);
        try std.testing.expectEqual(@as(u32, 0), rec.orphan_payloads);

        if (b == 1) {
            var f = try tmp.dir.openFile("test_chaos.txt", .{});
            f.close();
            try std.testing.expectEqual(@as(u32, 0), rec.recovered);
            try std.testing.expectEqual(@as(u32, 0), rec.stale_sidecars_pruned);
        } else if (b == 2) {
            var f = try tmp.dir.openFile("test_chaos.txt", .{});
            f.close();
            try std.testing.expectEqual(@as(u32, 0), rec.recovered);
            try std.testing.expectEqual(@as(u32, 1), rec.stale_sidecars_pruned);
        } else {
            try std.testing.expectError(error.FileNotFound, tmp.dir.openFile("test_chaos.txt", .{}));
            try std.testing.expectEqual(@as(u32, 1), rec.recovered);
        }
    }
}
