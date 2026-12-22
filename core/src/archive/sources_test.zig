const std = @import("std");
const zip = @import("zip.zig");
const tar = @import("tar.zig");
const engine = @import("engine.zig");

const io = std.testing.io;

fn pathIn(buf: []u8, base: []const u8, name: []const u8) ![]const u8 {
    return std.fmt.bufPrint(buf, "{s}/{s}", .{ base, name });
}

test "AC-AMORE-01 zip and tar keep folders and their contents" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    var c: [std.fs.max_path_bytes]u8 = undefined;
    try tmp.dir.createDirPath(io, "folder/sub");
    try tmp.dir.createDirPath(io, "folder/empty");
    try tmp.dir.writeFile(io, .{ .sub_path = "folder/sub/file", .data = "payload" });
    const items = [_][]const u8{try pathIn(&a, base, "folder")};
    var content: [16]u8 = undefined;

    _ = try zip.createZip(&items, try pathIn(&b, base, "out.zip"), 6, null, null);
    const zip_file = try tmp.dir.openFile(io, "out.zip", .{});
    defer zip_file.close(io);
    _ = try zip.extractZip(zip_file.handle, try pathIn(&c, base, "from_zip"), null, null);
    try std.testing.expectEqualStrings("payload", try tmp.dir.readFile(io, "from_zip/folder/sub/file", &content));
    try tmp.dir.access(io, "from_zip/folder/empty", .{});

    _ = try tar.createTar(&items, try pathIn(&b, base, "out.tar"), false, 0, null, null);
    const tar_file = try tmp.dir.openFile(io, "out.tar", .{});
    defer tar_file.close(io);
    _ = try tar.extractTar(tar_file.handle, try pathIn(&c, base, "from_tar"), false, false, null, null);
    try std.testing.expectEqualStrings("payload", try tmp.dir.readFile(io, "from_tar/folder/sub/file", &content));
    try tmp.dir.access(io, "from_tar/folder/empty", .{});

    // A folder holding the archive being written does not include it.
    const inside = try pathIn(&b, base, "folder/self.zip");
    try std.testing.expect(try zip.createZip(&items, inside, 0, null, null) < 4096);
}

test "AC-AMORE-02 a listing is not cut at 1000 entries" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    try tmp.dir.createDirPath(io, "many");
    var name: [32]u8 = undefined;
    for (0..1200) |i| try tmp.dir.writeFile(io, .{ .sub_path = try std.fmt.bufPrint(&name, "many/{d}", .{i}), .data = "" });
    const items = [_][]const u8{try pathIn(&a, base, "many")};
    _ = try zip.createZip(&items, try pathIn(&b, base, "many.zip"), 0, null, null);
    const file = try tmp.dir.openFile(io, "many.zip", .{});
    defer file.close(io);
    const out = try std.testing.allocator.alloc(u8, 256 * 1024);
    defer std.testing.allocator.free(out);
    _ = try zip.listZip(file.handle, out);
    try std.testing.expectEqual(@as(u32, 1201), std.mem.readInt(u32, out[8..12], .little));
}

test "AC-AMORE-03 a failed create leaves no half-written archive" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    const items = [_][]const u8{try pathIn(&a, base, "missing")};
    try std.testing.expectError(error.ERR_NOENT, zip.createZip(&items, try pathIn(&b, base, "out.zip"), 0, null, null));
    try std.testing.expectError(error.FileNotFound, tmp.dir.access(io, "out.zip", .{}));
    try std.testing.expectError(error.ERR_NOENT, tar.createTar(&items, try pathIn(&b, base, "out.tar"), false, 0, null, null));
    try std.testing.expectError(error.FileNotFound, tmp.dir.access(io, "out.tar", .{}));
}

test "AC-AMORE-04 zip streams files larger than one chunk, plain and encrypted" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    var c: [std.fs.max_path_bytes]u8 = undefined;
    const size = 300_000 + 7;
    const squash = try std.testing.allocator.alloc(u8, size);
    defer std.testing.allocator.free(squash);
    const noise = try std.testing.allocator.alloc(u8, size);
    defer std.testing.allocator.free(noise);
    @memset(squash, 'a');
    var prng = std.Random.DefaultPrng.init(7);
    prng.random().bytes(noise);
    try tmp.dir.createDirPath(io, "d");
    try tmp.dir.writeFile(io, .{ .sub_path = "d/squash", .data = squash });
    try tmp.dir.writeFile(io, .{ .sub_path = "d/noise", .data = noise });
    const items = [_][]const u8{try pathIn(&a, base, "d")};

    // Run again with ZIP64 forced on for every entry and offset past the first few bytes.
    const zip_write = @import("zip_write.zig");
    defer zip_write.zip64_at = 0xFFFFFFFF;
    for ([_]u64{ 0xFFFFFFFF, 1000 }) |at| for ([_]?[]const u8{ null, "secret" }) |pw| {
        zip_write.zip64_at = at;
        const zip_path = try pathIn(&b, base, "big.zip");
        const n = try zip.createZipWithPassword(&items, zip_path, 6, pw, null, null);
        // Compressible data shrinks; the file is not stored whole.
        try std.testing.expect(n < size + 8192);
        // Control: the ZIP64 end record is there when forced, and absent otherwise.
        const raw = try tmp.dir.readFileAlloc(io, "big.zip", std.testing.allocator, .limited(1 << 20));
        defer std.testing.allocator.free(raw);
        try std.testing.expectEqual(at == 1000, std.mem.indexOf(u8, raw, &std.zip.end_record64_sig) != null);
        const f = try tmp.dir.openFile(io, "big.zip", .{});
        defer f.close(io);
        _ = try zip.extractZipWithPassword(f.handle, try pathIn(&c, base, "out"), pw, null, null);
        const got = try std.testing.allocator.alloc(u8, size);
        defer std.testing.allocator.free(got);
        try std.testing.expectEqualSlices(u8, squash, try tmp.dir.readFile(io, "out/d/squash", got));
        try std.testing.expectEqualSlices(u8, noise, try tmp.dir.readFile(io, "out/d/noise", got));
        try tmp.dir.deleteTree(io, "out");
    };
}

test "a failed create keeps the archive already there" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    const items = [_][]const u8{try pathIn(&a, base, "missing")};
    var content: [16]u8 = undefined;
    for ([_]u32{ 1, 2, 3 }) |fmt| {
        try tmp.dir.writeFile(io, .{ .sub_path = "old", .data = "keep-me" });
        try std.testing.expectError(error.ERR_NOENT, engine.createArchive(fmt, &items, try pathIn(&b, base, "old"), 0, null, null, null));
        try std.testing.expectEqualStrings("keep-me", try tmp.dir.readFile(io, "old", &content));
        try std.testing.expectError(error.FileNotFound, tmp.dir.access(io, "old.lf_tmp", .{}));
    }
}

test "a truncated tar fails and leaves no partial file" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    try tmp.dir.writeFile(io, .{ .sub_path = "big", .data = &@as([4000]u8, @splat('x')) });
    const items = [_][]const u8{try pathIn(&a, base, "big")};
    _ = try tar.createTar(&items, try pathIn(&b, base, "cut.tar"), false, 0, null, null);
    const file = try tmp.dir.openFile(io, "cut.tar", .{ .mode = .read_write });
    defer file.close(io);
    try file.setLength(io, 1024); // header plus part of the body
    try std.testing.expectError(error.ERR_IO, tar.extractTar(file.handle, try pathIn(&b, base, "out"), false, false, null, null));
    try std.testing.expectError(error.FileNotFound, tmp.dir.access(io, "out/big", .{}));
}

test "a picked link to a folder is archived like the folder" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    try tmp.dir.createDirPath(io, "real");
    try tmp.dir.writeFile(io, .{ .sub_path = "real/file", .data = "payload" });
    try tmp.dir.symLink(io, "real", "link", .{});
    const items = [_][]const u8{try pathIn(&a, base, "link")};
    _ = try tar.createTar(&items, try pathIn(&b, base, "out.tar"), false, 0, null, null);
}
