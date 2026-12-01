const std = @import("std");
const ops = @import("ops.zig");

const io = std.testing.io;

fn pathIn(buf: []u8, base: []const u8, name: []const u8) ![]const u8 {
    return std.fmt.bufPrint(buf, "{s}/{s}", .{ base, name });
}

fn expectContent(dir: std.Io.Dir, name: []const u8, want: []const u8) !void {
    var buf: [64]u8 = undefined;
    try std.testing.expectEqualSlices(u8, want, try dir.readFile(io, name, &buf));
}

/// Copy or move onto the source itself, by the same path or another name for the same file.
fn sameFile(mode: u32, second_name: []const u8) !void {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    try tmp.dir.writeFile(io, .{ .sub_path = "file", .data = "precious" });
    if (!std.mem.eql(u8, second_name, "file")) try tmp.dir.hardLink("file", tmp.dir, second_name, io, .{});

    const src = try pathIn(&a, base, "file");
    const dst = try pathIn(&b, base, second_name);
    try std.testing.expectError(error.ERR_EXISTS, ops.transferFile(mode, src, dst, null, 11, null, null));
    try expectContent(tmp.dir, "file", "precious");
    try expectContent(tmp.dir, second_name, "precious");
    // Rejected before anything is written.
    var part: [64]u8 = undefined;
    try std.testing.expectError(error.FileNotFound, tmp.dir.access(io, try std.fmt.bufPrint(&part, ".lfpart.b.{s}", .{second_name}), .{}));
}

test "BUG-FOLDER-COPY-001 move onto itself keeps the file" {
    try sameFile(ops.TransferFlags.MOVE | ops.TransferFlags.KEEP_PARTIAL, "file");
}

test "BUG-FOLDER-COPY-001 copy onto itself is rejected" {
    try sameFile(0, "file");
}

test "BUG-FOLDER-COPY-001 another name for the same file is rejected" {
    try sameFile(ops.TransferFlags.MOVE, "alias");
}

test "BUG-FOLDER-COPY-001 native transfer rejects a directory" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    try tmp.dir.createDirPath(io, "folder/sub");
    try std.testing.expectError(error.ERR_INVALID_ARG, ops.transferFile(0, try pathIn(&a, base, "folder"), try pathIn(&b, base, "copy"), null, 12, null, null));
    try std.testing.expectError(error.FileNotFound, tmp.dir.access(io, "copy", .{}));
}
