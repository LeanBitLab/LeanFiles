const std = @import("std");
const proto = @import("../generated/proto.zig");
const radix = @import("../algo/radix_sort.zig");
const posix = @import("posix.zig");
const tracker = @import("tracker.zig");

test "inv:FS-001 exact generation and permRev stability (D1)" {
    tracker.resetForTest();
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    var path_buf: [std.fs.max_path_bytes]u8 = undefined;
    const abs_path = path_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &path_buf)];
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "f1.txt", .data = "123" });

    const out = try std.testing.allocator.alloc(u8, 65536);
    defer std.testing.allocator.free(out);

    // (a) re-list identical content -> same generation, same perm
    const len1 = try posix.listDir(out, std.testing.allocator, 1, 0, 0, abs_path, null);
    const hdr1 = std.mem.bytesToValue(proto.SnapshotHeader, out[0..@sizeOf(proto.SnapshotHeader)]);

    const len2 = try posix.listDir(out, std.testing.allocator, 1, 0, 0, abs_path, null);
    const hdr2 = std.mem.bytesToValue(proto.SnapshotHeader, out[0..@sizeOf(proto.SnapshotHeader)]);
    try std.testing.expectEqual(hdr1.generation, hdr2.generation);
    try std.testing.expectEqual(hdr1.perm_rev, hdr2.perm_rev);
    try std.testing.expectEqual(len1, len2);

    // (b) create a file within the same mtime second -> generation MUST change
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "f2.txt", .data = "456" });
    const len3 = try posix.listDir(out, std.testing.allocator, 1, 0, 0, abs_path, null);
    const hdr3 = std.mem.bytesToValue(proto.SnapshotHeader, out[0..@sizeOf(proto.SnapshotHeader)]);
    try std.testing.expect(hdr3.generation != hdr1.generation);
    try std.testing.expectEqual(@as(u32, 2), hdr3.count);

    // (c) sort_dir -> generation unchanged, permRev changed, perm reordered
    var sort_out: [64]u8 = undefined;
    const slen = try posix.sortSnapshot(out[0..len3], &sort_out, std.testing.allocator, 1 | radix.FLAG_DESC, 0, null);
    try std.testing.expect(slen >= 16);
    const s_gen = std.mem.readInt(u64, sort_out[0..8], .little);
    const s_count = std.mem.readInt(u32, sort_out[8..12], .little);
    const s_perm_rev = std.mem.readInt(u32, sort_out[12..16], .little);
    try std.testing.expectEqual(hdr3.generation, s_gen);
    try std.testing.expect(s_perm_rev > hdr3.perm_rev);
    try std.testing.expectEqual(@as(u32, 2), s_count);
}

test "inv:FS-003 posix list_dir preserves arbitrary non-UTF-8 filename bytes losslessly" {
    tracker.resetForTest();
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    const raw_bad_name = "\xff\xfe\x80_bad_name.bin";
    const sub_name = ".hidden_dir";
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = raw_bad_name, .data = "abcde" });
    try tmp.dir.createDir(std.testing.io, sub_name, .default_dir);

    var path_buf: [std.fs.max_path_bytes]u8 = undefined;
    const abs_path = path_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &path_buf)];
    const out = try std.testing.allocator.alloc(u8, 65536);
    defer std.testing.allocator.free(out);

    const len = try posix.listDir(out, std.testing.allocator, 42, 0, 0, abs_path, null);
    const hdr = std.mem.bytesToValue(proto.SnapshotHeader, out[0..@sizeOf(proto.SnapshotHeader)]);
    try std.testing.expectEqual(@as(u32, 2), hdr.count);
    try std.testing.expect(len <= out.len);

    var saw_bad = false;
    var saw_hidden_dir = false;
    for (0..hdr.count) |i| {
        const off0 = std.mem.readInt(u32, out[hdr.name_off_off + i * 4 ..][0..4], .little);
        const off1 = std.mem.readInt(u32, out[hdr.name_off_off + (i + 1) * 4 ..][0..4], .little);
        const name = out[hdr.name_blob_off + off0 .. hdr.name_blob_off + off1];
        const eflags = std.mem.readInt(u32, out[hdr.entry_flags_off + i * 4 ..][0..4], .little);
        if (std.mem.eql(u8, name, raw_bad_name)) {
            saw_bad = true;
            try std.testing.expectEqual(@as(i64, 5), std.mem.readInt(i64, out[hdr.sizes_off + i * 8 ..][0..8], .little));
            try std.testing.expect((eflags & proto.EntryFlags.IS_DIR) == 0);
        } else if (std.mem.eql(u8, name, sub_name)) {
            saw_hidden_dir = true;
            try std.testing.expect((eflags & proto.EntryFlags.IS_DIR) != 0);
            try std.testing.expect((eflags & proto.EntryFlags.IS_HIDDEN) != 0);
        }
    }
    try std.testing.expect(saw_bad and saw_hidden_dir);

    const out2 = try std.testing.allocator.alloc(u8, 65536);
    defer std.testing.allocator.free(out2);
    _ = try posix.listDir(out2, std.testing.allocator, 42, 0, posix.FilterFlags.HIDE_HIDDEN, abs_path, null);
    try std.testing.expectEqual(@as(u32, 1), std.mem.bytesToValue(proto.SnapshotHeader, out2[0..@sizeOf(proto.SnapshotHeader)]).count);
    var sort_out: [64]u8 = undefined;
    const slen = try posix.sortSnapshot(out[0..len], &sort_out, std.testing.allocator, 1 | radix.FLAG_DIRS_FIRST, posix.FilterFlags.HIDE_HIDDEN, null);
    try std.testing.expectEqual(hdr.generation, std.mem.readInt(u64, sort_out[0..8], .little));
    try std.testing.expectEqual(@as(u32, 1), std.mem.readInt(u32, sort_out[8..12], .little));
    try std.testing.expectEqual(@as(usize, 20), slen);
}

test "inv:BR-003 posix list_dir honors cancel_flag and maps errors" {
    var cancelled = std.atomic.Value(bool).init(true);
    var small: [128]u8 = undefined;
    try std.testing.expectError(error.ERR_CANCELLED, posix.listDir(&small, std.testing.allocator, 1, 0, 0, "/tmp", &cancelled));
    try std.testing.expectError(error.ERR_NOENT, posix.listDir(&small, std.testing.allocator, 1, 0, 0, "/no_such_dir_lf2", null));
}
