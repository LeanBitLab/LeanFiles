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
    try std.testing.expectError(error.ERR_EXISTS, ops.transferFile(mode, src, dst, null, null));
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
    try std.testing.expectError(error.ERR_INVALID_ARG, ops.transferFile(0, try pathIn(&a, base, "folder"), try pathIn(&b, base, "copy"), null, null));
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
    _ = try ops.transferFile(0, src, dst, null, null);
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
    try std.testing.expectError(error.ERR_EXISTS, ops.transferFile(0, src, dst, null, null));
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

const Pair = struct {
    tmp: std.testing.TmpDir,
    src_buf: [std.fs.max_path_bytes]u8 = undefined,
    dst_buf: [std.fs.max_path_bytes]u8 = undefined,
    part_buf: [std.fs.max_path_bytes]u8 = undefined,
    src: []const u8 = "",
    dst: []const u8 = "",
    part: []const u8 = "",

    fn init(self: *Pair, data: []const u8) !void {
        self.* = .{ .tmp = std.testing.tmpDir(.{}) };
        var base_buf: [std.fs.max_path_bytes]u8 = undefined;
        const base = base_buf[0..try self.tmp.dir.realPathFile(io, ".", &base_buf)];
        try self.tmp.dir.writeFile(io, .{ .sub_path = "src", .data = data });
        self.src = try pathIn(&self.src_buf, base, "src");
        self.dst = try pathIn(&self.dst_buf, base, "dst");
        self.part = try partName(&self.part_buf, self.src, self.dst);
    }

    fn stat(self: *Pair, name: []const u8) !platform.PosixStat {
        return platform.fstatAtRaw(self.tmp.dir.handle, name, false);
    }

    fn gone(self: *Pair, name: []const u8) !void {
        try std.testing.expectError(error.FileNotFound, self.tmp.dir.access(io, name, .{}));
    }
};

test "a move on one filesystem renames the file and clears an old part" {
    var p: Pair = undefined;
    try p.init("payload");
    defer p.tmp.cleanup();
    try p.tmp.dir.writeFile(io, .{ .sub_path = p.part, .data = "pay" });
    const before = try p.stat("src");
    var slab: [32]u8 = undefined;
    try std.testing.expectEqual(@as(u64, 7), try ops.transferFile(ops.TransferFlags.MOVE | ops.TransferFlags.KEEP_PARTIAL, p.src, p.dst, null, &slab));
    // The same inode proves nothing was copied.
    try std.testing.expectEqual(before.ino, (try p.stat("dst")).ino);
    try std.testing.expectEqual(@as(u64, 7), std.mem.readInt(u64, slab[0..8], .little));
    try p.gone("src");
    try p.gone(p.part);
}

test "a move replaces an existing file only without NO_CLOBBER" {
    var p: Pair = undefined;
    try p.init("new");
    defer p.tmp.cleanup();
    try p.tmp.dir.writeFile(io, .{ .sub_path = "dst", .data = "old" });
    try std.testing.expectError(error.ERR_EXISTS, ops.transferFile(ops.TransferFlags.MOVE | ops.TransferFlags.NO_CLOBBER, p.src, p.dst, null, null));
    try expectContent(p.tmp.dir, "dst", "old");
    try expectContent(p.tmp.dir, "src", "new");
    _ = try ops.transferFile(ops.TransferFlags.MOVE, p.src, p.dst, null, null);
    try expectContent(p.tmp.dir, "dst", "new");
}

test "a copy keeps the modified date of its source" {
    var p: Pair = undefined;
    try p.init("payload");
    defer p.tmp.cleanup();
    const old = [2]std.os.linux.timespec{ .{ .sec = 1_000_000_000, .nsec = 0 }, .{ .sec = 1_000_000_000, .nsec = 5_000_000 } };
    try std.testing.expectEqual(@as(usize, 0), std.os.linux.utimensat(p.tmp.dir.handle, "src", &old, 0));
    _ = try ops.transferFile(0, p.src, p.dst, null, null);
    try std.testing.expectEqual(@as(i64, 1_000_000_000_005), (try p.stat("dst")).mtime_ms);
}

test "DISCARD_PARTIAL deletes only the part of this pair" {
    var p: Pair = undefined;
    try p.init("payload");
    defer p.tmp.cleanup();
    try p.tmp.dir.writeFile(io, .{ .sub_path = p.part, .data = "pay" });
    try p.tmp.dir.writeFile(io, .{ .sub_path = "dst", .data = "keep" });
    try p.tmp.dir.writeFile(io, .{ .sub_path = ".lfpart.0.dst", .data = "other" });
    // The second call finds nothing to delete, which is fine.
    for (0..2) |_| try std.testing.expectEqual(@as(u64, 0), try ops.transferFile(ops.TransferFlags.DISCARD_PARTIAL, p.src, p.dst, null, null));
    try p.gone(p.part);
    try expectContent(p.tmp.dir, "src", "payload");
    try expectContent(p.tmp.dir, "dst", "keep");
    try expectContent(p.tmp.dir, ".lfpart.0.dst", "other");
}
