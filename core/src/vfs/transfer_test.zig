const std = @import("std");
const ops = @import("ops.zig");
const partName = @import("transfer.zig").partName;
const platform = @import("../platform/probe.zig");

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
    try std.testing.expectError(error.FileNotFound, tmp.dir.access(io, try partName(&part, src, dst), .{}));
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

test "AC-AFIX-01 a part file that is not a prefix of the source is not resumed" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    var p: [std.fs.max_path_bytes]u8 = undefined;
    try tmp.dir.writeFile(io, .{ .sub_path = "src", .data = "new content" });
    const src = try pathIn(&a, base, "src");
    const dst = try pathIn(&b, base, "dst");
    const part = try partName(&p, src, dst);
    try tmp.dir.writeFile(io, .{ .sub_path = part, .data = "OLD " });
    _ = try ops.transferFile(0, src, dst, null, 13, null, null);
    try expectContent(tmp.dir, "dst", "new content");
}

test "AC-AFIX-01 copying a file onto a directory fails before writing" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    var p: [std.fs.max_path_bytes]u8 = undefined;
    try tmp.dir.writeFile(io, .{ .sub_path = "src", .data = "x" });
    try tmp.dir.createDirPath(io, "dir");
    const src = try pathIn(&a, base, "src");
    const dst = try pathIn(&b, base, "dir");
    try std.testing.expectError(error.ERR_EXISTS, ops.transferFile(0, src, dst, null, 14, null, null));
    try std.testing.expectError(error.FileNotFound, tmp.dir.access(io, try partName(&p, src, dst), .{}));
}

test "AC-AFIX-02 extraction never writes through a symlink in the destination" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    try tmp.dir.createDirPath(io, "dest");
    try tmp.dir.createDirPath(io, "outside");
    try tmp.dir.writeFile(io, .{ .sub_path = "outside/victim", .data = "keep" });
    try tmp.dir.symLink(io, "../outside", "dest/dirlink", .{});
    try tmp.dir.symLink(io, "../outside/victim", "dest/filelink", .{});
    const root = try pathIn(&a, base, "dest");
    var p: [std.fs.max_path_bytes]u8 = undefined;
    inline for (.{ "dirlink/victim", "filelink" }) |rel| {
        const full = try pathIn(&p, root, rel);
        if (platform.createBeneath(root.len, full)) |fd| {
            platform.sys.close(fd);
            return error.TestUnexpectedResult;
        } else |_| {}
    }
    try expectContent(tmp.dir, "outside/victim", "keep");
    // Positive control: a plain nested file is created.
    platform.sys.close(try platform.createBeneath(root.len, try pathIn(&p, root, "sub/ok")));
    try tmp.dir.access(io, "dest/sub/ok", .{});
}
