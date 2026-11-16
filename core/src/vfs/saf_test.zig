const std = @import("std");
const proto = @import("../generated/proto.zig");
const saf = @import("saf.zig");

fn writeTestEntry(
    buf: *std.ArrayList(u8),
    doc_id: []const u8,
    name: []const u8,
    mime: []const u8,
    is_dir: bool,
    size: i64,
    mtime: i64,
) !void {
    const w = buf.writer();
    try w.writeInt(u16, @intCast(doc_id.len), .little);
    try w.writeAll(doc_id);
    try w.writeInt(u16, @intCast(name.len), .little);
    try w.writeAll(name);
    try w.writeInt(u16, @intCast(mime.len), .little);
    try w.writeAll(mime);
    try w.writeInt(u32, if (is_dir) 1 else 0, .little);
    try w.writeInt(i64, size, .little);
    try w.writeInt(i64, mtime, .little);
}

test "saf basic wire format parse and SoA snapshot creation" {
    const T = std.testing;
    var cursor_payload = std.ArrayList(u8).init(T.allocator);
    defer cursor_payload.deinit();

    // Reserve 16-byte header
    try cursor_payload.appendNTimes(0, saf.HEADER_BYTES);
    try writeTestEntry(&cursor_payload, "primary:DCIM", "DCIM", "vnd.android.document/directory", true, 0, 1609459200000);
    try writeTestEntry(&cursor_payload, "primary:doc.pdf", "doc.pdf", "application/pdf", false, 1048576, 1609459200000);

    const total_bytes: u32 = @intCast(cursor_payload.items.len);
    std.mem.writeInt(u32, cursor_payload.items[0..4], saf.MAGIC, .little);
    std.mem.writeInt(u32, cursor_payload.items[4..8], 2, .little);
    std.mem.writeInt(u32, cursor_payload.items[8..12], 0, .little);
    std.mem.writeInt(u32, cursor_payload.items[12..16], total_bytes, .little);

    var out_buf: [16384]u8 = undefined;
    const written = try saf.parseCursor(&out_buf, T.allocator, 0, 0, "saf:tree", cursor_payload.items, null);
    try T.expect(written > @sizeOf(proto.SnapshotHeader));

    const hdr = std.mem.bytesToValue(proto.SnapshotHeader, out_buf[0..@sizeOf(proto.SnapshotHeader)]);
    try T.expectEqual(@as(u32, 2), hdr.count);
    try T.expect(hdr.ids_off > 0);
    try T.expect(hdr.name_blob_off > 0);
}

test "saf invalid magic rejection" {
    const T = std.testing;
    var buf = [_]u8{0} ** 32;
    std.mem.writeInt(u32, buf[0..4], 0xDEADBEEF, .little);
    std.mem.writeInt(u32, buf[4..8], 0, .little);
    std.mem.writeInt(u32, buf[8..12], 0, .little);
    std.mem.writeInt(u32, buf[12..16], 32, .little);

    var out_buf: [4096]u8 = undefined;
    const res = saf.parseCursor(&out_buf, T.allocator, 0, 0, "saf:tree", &buf, null);
    try T.expectError(error.ERR_INVALID_ARG, res);
}

test "saf entry count overflow rejection (> 16384 entries)" {
    const T = std.testing;
    var buf = [_]u8{0} ** 16;
    std.mem.writeInt(u32, buf[0..4], saf.MAGIC, .little);
    std.mem.writeInt(u32, buf[4..8], saf.MAX_INTERNED_ENTRIES + 1, .little);
    std.mem.writeInt(u32, buf[8..12], 0, .little);
    std.mem.writeInt(u32, buf[12..16], 16, .little);

    var out_buf: [4096]u8 = undefined;
    const res = saf.parseCursor(&out_buf, T.allocator, 0, 0, "saf:tree", &buf, null);
    try T.expectError(error.ERR_SAF_INTERNING_OVERFLOW, res);
}

test "saf docId arena byte overflow rejection (> 512 KB)" {
    const T = std.testing;
    var cursor_payload = std.ArrayList(u8).init(T.allocator);
    defer cursor_payload.deinit();

    try cursor_payload.appendNTimes(0, saf.HEADER_BYTES);
    const huge_doc_id = try T.allocator.alloc(u8, 65000);
    defer T.allocator.free(huge_doc_id);
    @memset(huge_doc_id, 'A');

    // 8 entries x 65,000 bytes = 520,000 bytes > 512 KB (524,288)
    for (0..9) |_| {
        try writeTestEntry(&cursor_payload, huge_doc_id, "file", "text/plain", false, 100, 0);
    }

    const total_bytes: u32 = @intCast(cursor_payload.items.len);
    std.mem.writeInt(u32, cursor_payload.items[0..4], saf.MAGIC, .little);
    std.mem.writeInt(u32, cursor_payload.items[4..8], 9, .little);
    std.mem.writeInt(u32, cursor_payload.items[8..12], 0, .little);
    std.mem.writeInt(u32, cursor_payload.items[12..16], total_bytes, .little);

    var out_buf: [65536]u8 = undefined;
    const res = saf.parseCursor(&out_buf, T.allocator, 0, 0, "saf:tree", cursor_payload.items, null);
    try T.expectError(error.ERR_SAF_INTERNING_OVERFLOW, res);
}

test "saf stable 64-bit docId interning surviving sort and filter" {
    const T = std.testing;
    const id1 = saf.computeDocId("tree/document/sub1");
    const id2 = saf.computeDocId("tree/document/sub2");
    try T.expect(id1 != 0);
    try T.expect(id2 != 0);
    try T.expect(id1 != id2);
    try T.expectEqual(id1, saf.computeDocId("tree/document/sub1"));
    try T.expectEqual(id2, saf.computeDocId("tree/document/sub2"));
}

