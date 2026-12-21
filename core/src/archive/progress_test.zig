const std = @import("std");
const zip = @import("zip.zig");
const tar = @import("tar.zig");
const ring = @import("../bridge/ring.zig");
const proto = @import("../generated/proto.zig");

const io = std.testing.io;
const unknown_eta: u32 = 0xFFFFFFFF;

const Fields = struct { bytes: u64, total: u64, rate: u64, eta: u32, status: u32, files: u32 };

fn read(s: []const u8) Fields {
    return .{
        .bytes = std.mem.readInt(u64, s[0..8], .little),
        .total = std.mem.readInt(u64, s[8..16], .little),
        .rate = std.mem.readInt(u64, s[16..24], .little),
        .eta = std.mem.readInt(u32, s[24..28], .little),
        .status = std.mem.readInt(u32, s[28..32], .little),
        .files = std.mem.readInt(u32, s[32..36], .little),
    };
}

fn pathIn(buf: []u8, base: []const u8, name: []const u8) ![]const u8 {
    return std.fmt.bufPrint(buf, "{s}/{s}", .{ base, name });
}

test "BUG-PROGRESS-001 a new request starts with reset progress fields" {
    const alloc = std.testing.allocator;
    const req = try alloc.alloc(u8, proto.REQ_ARENA_BYTES);
    defer alloc.free(req);
    const resp = try alloc.alloc(u8, proto.RESP_REGION_BYTES);
    defer alloc.free(resp);
    var state = try ring.BridgeState.init(req, resp, -1);
    @memset(resp[ring.HEADER_RESERVE_BYTES..][0 .. 2 * ring.SMALL_SLOT_BYTES], 0xAA);

    // An unsupported opcode writes nothing into its slot.
    @memset(req[0..16], 0);
    std.mem.writeInt(u32, req[0..4], 999, .little);
    const id = state.submit(16);
    try std.testing.expect(id > 0);
    const slot: usize = @intCast(id & 63);
    const f = read(resp[ring.HEADER_RESERVE_BYTES + slot * ring.SMALL_SLOT_BYTES ..]);
    try std.testing.expectEqual(Fields{ .bytes = 0, .total = 0, .rate = 0, .eta = unknown_eta, .status = 0, .files = 0 }, f);
}

/// All five fields after a finished run over one 7 byte file.
fn expectDone(slab: []const u8, total: u64) !void {
    const f = read(slab);
    try std.testing.expectEqual(@as(u64, 7), f.bytes);
    try std.testing.expectEqual(total, f.total);
    try std.testing.expect(f.rate < 1 << 40);
    try std.testing.expectEqual(if (total > 0) @as(u32, 0) else unknown_eta, f.eta);
    try std.testing.expectEqual(@as(u32, 3), f.status);
    try std.testing.expectEqual(@as(u32, 1), f.files);
}

fn roundTrip(comptime kind: enum { zip, tar }) !void {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    var c: [std.fs.max_path_bytes]u8 = undefined;
    try tmp.dir.writeFile(io, .{ .sub_path = "item", .data = "payload" });
    const items = [_][]const u8{try pathIn(&a, base, "item")};
    const archive = try pathIn(&b, base, "archive");
    const out = try pathIn(&c, base, "out");

    var slab: [64]u8 = @splat(0xAA);
    _ = switch (kind) {
        .zip => try zip.createZip(&items, archive, 6, null, &slab),
        .tar => try tar.createTar(&items, archive, false, 0, null, &slab),
    };
    try expectDone(&slab, 7);

    const file = try tmp.dir.openFile(io, "archive", .{});
    defer file.close(io);
    slab = @splat(0xAA);
    _ = switch (kind) {
        .zip => try zip.extractZip(file.handle, out, null, &slab),
        .tar => try tar.extractTar(file.handle, out, false, false, null, &slab),
    };
    // A tar stream has no directory to total up front.
    try expectDone(&slab, if (kind == .zip) 7 else 0);
}

test "BUG-PROGRESS-001 zip create and extract write all progress fields" {
    try roundTrip(.zip);
}

test "BUG-PROGRESS-001 tar create and extract write all progress fields" {
    try roundTrip(.tar);
}

test "AUDIT-14 damaged stored zip data is not reported as extracted" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];
    var a: [std.fs.max_path_bytes]u8 = undefined;
    var b: [std.fs.max_path_bytes]u8 = undefined;
    var c: [std.fs.max_path_bytes]u8 = undefined;
    try tmp.dir.writeFile(io, .{ .sub_path = "item", .data = "payload" });
    const items = [_][]const u8{try pathIn(&a, base, "item")};
    var slab: [64]u8 = @splat(0);
    _ = try zip.createZip(&items, try pathIn(&b, base, "archive"), 0, null, &slab);

    var bytes_buf: [512]u8 = undefined;
    const bytes = try tmp.dir.readFile(io, "archive", &bytes_buf);
    bytes_buf[std.mem.find(u8, bytes, "payload").?] = 'P';
    try tmp.dir.writeFile(io, .{ .sub_path = "archive", .data = bytes });

    const file = try tmp.dir.openFile(io, "archive", .{});
    defer file.close(io);
    try std.testing.expectError(error.ERR_IO, zip.extractZip(file.handle, try pathIn(&c, base, "out"), null, &slab));
}
