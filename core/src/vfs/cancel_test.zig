const std = @import("std");
const ops = @import("ops.zig");
const partName = @import("transfer.zig").partName;
const zip = @import("../archive/zip.zig");
const tar = @import("../archive/tar.zig");

const io = std.testing.io;

fn pathIn(buf: []u8, base: []const u8, name: []const u8) ![]const u8 {
    return std.fmt.bufPrint(buf, "{s}/{s}", .{ base, name });
}

fn exists(dir: std.Io.Dir, name: []const u8) bool {
    dir.access(io, name, .{}) catch return false;
    return true;
}

test "BUG-CANCEL-001 cancelled move keeps its source and leaves only the part file if asked" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    try tmp.dir.writeFile(io, .{ .sub_path = "src", .data = "payload" });
    const src = try pathIn(&a, base, "src");
    const dst = try pathIn(&b, base, "dst");
    var cancelled = std.atomic.Value(bool).init(true);
    const move: u32 = 1;
    var part_buf: [std.fs.max_path_bytes]u8 = undefined;
    const part = try partName(&part_buf, src, dst);

    try std.testing.expectError(error.ERR_CANCELLED, ops.transferFile(move, src, dst, null, 8, &cancelled, null));
    try std.testing.expect(exists(tmp.dir, "src"));
    try std.testing.expect(!exists(tmp.dir, "dst"));
    try std.testing.expect(!exists(tmp.dir, part));

    const keep = move | ops.TransferFlags.KEEP_PARTIAL;
    try std.testing.expectError(error.ERR_CANCELLED, ops.transferFile(keep, src, dst, null, 9, &cancelled, null));
    try std.testing.expect(exists(tmp.dir, "src"));
    try std.testing.expect(!exists(tmp.dir, "dst"));
    try std.testing.expect(exists(tmp.dir, part));
}

test "BUG-CANCEL-001 cancelled zip and tar create and extract report ERR_CANCELLED" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    var c: [std.fs.max_path_bytes]u8 = undefined;
    try tmp.dir.writeFile(io, .{ .sub_path = "item", .data = "payload" });
    const items = [_][]const u8{try pathIn(&a, base, "item")};
    var cancelled = std.atomic.Value(bool).init(true);

    const partial_zip = try pathIn(&b, base, "partial.zip");
    try std.testing.expectError(error.ERR_CANCELLED, zip.createZip(&items, partial_zip, 0, &cancelled, null));
    try std.testing.expect(exists(tmp.dir, "partial.zip"));
    const partial_tar = try pathIn(&b, base, "partial.tar");
    try std.testing.expectError(error.ERR_CANCELLED, tar.createTar(&items, partial_tar, false, 0, &cancelled, null));
    try std.testing.expect(exists(tmp.dir, "partial.tar"));

    const full_zip = try pathIn(&b, base, "full.zip");
    _ = try zip.createZip(&items, full_zip, 0, null, null);
    const zip_file = try tmp.dir.openFile(io, "full.zip", .{});
    defer zip_file.close(io);
    const out = try pathIn(&c, base, "out");
    try std.testing.expectError(error.ERR_CANCELLED, zip.extractZip(zip_file.handle, out, &cancelled, null));
    try std.testing.expect(!exists(tmp.dir, "out/item"));
}
