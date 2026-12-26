const std = @import("std");
const proto = @import("../generated/proto.zig");
const platform = @import("../platform/probe.zig");
const trigram = @import("../algo/trigram.zig");

const SearchEntry = struct {
    id: u64,
    size: i64,
    mtime_ms: i64,
    flags: u32,
    name_start: u32,
    name_len: u32,
    meta_start: u32,
    meta_len: u32,
};

fn formatSize(buf: []u8, size: i64, is_dir: bool) []const u8 {
    if (is_dir) return "DIR";
    const s: u64 = if (size > 0) @intCast(size) else 0;
    if (s < 1024) return std.fmt.bufPrint(buf, "{d} B", .{s}) catch "0 B";
    if (s < 1024 * 1024) return std.fmt.bufPrint(buf, "{d} KB", .{s / 1024}) catch "0 KB";
    return std.fmt.bufPrint(buf, "{d}.{d} MB", .{ s / (1024 * 1024), (s % (1024 * 1024)) / 100_000 }) catch "0 MB";
}

pub fn searchDir(
    out_buf: []u8,
    backing_alloc: std.mem.Allocator,
    path_bytes: []const u8,
    query: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    generation: u64,
) platform.CoreError!u32 {
    if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
    var root_dir = try platform.openDirRaw(path_bytes);
    defer root_dir.close(platform.io);

    var sf_buf: [4096]u8 = undefined;
    var sf = std.heap.BufferFirstAllocator.init(&sf_buf, backing_alloc);
    var arena = std.heap.ArenaAllocator.init(sf.allocator());
    defer arena.deinit();
    const alloc = arena.allocator();

    var entries = std.ArrayListUnmanaged(SearchEntry).empty;
    var name_blob = std.ArrayListUnmanaged(u8).empty;
    var meta_blob = std.ArrayListUnmanaged(u8).empty;

    const q_bloom = trigram.computeBloom(query);
    var scanned: usize = 0;

    const Context = struct {
        alloc: std.mem.Allocator,
        entries: *std.ArrayListUnmanaged(SearchEntry),
        name_blob: *std.ArrayListUnmanaged(u8),
        meta_blob: *std.ArrayListUnmanaged(u8),
        query: []const u8,
        q_bloom: u64,
        cancel_flag: ?*const std.atomic.Value(bool),
        scanned: *usize,

        fn crawl(self: @This(), dir: std.Io.Dir, prefix: []const u8, depth: usize) platform.CoreError!void {
            if (depth > 12) return;
            var iter = dir.iterate();
            while (iter.next(platform.io) catch return error.ERR_IO) |ent| {
                if ((self.scanned.* & 63) == 0) {
                    if (self.cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
                }
                self.scanned.* += 1;
                if (std.mem.eql(u8, ent.name, ".") or std.mem.eql(u8, ent.name, "..")) continue;

                const c_bloom = trigram.computeBloom(ent.name);
                const matched = trigram.matchesQuery(ent.name, self.query, c_bloom, self.q_bloom);

                var is_dir = ent.kind == .directory;
                const st = platform.fstatAtRaw(dir.handle, ent.name, false) catch null;
                if (st) |s| is_dir = s.is_dir;

                if (matched) {
                    const disp_name = if (prefix.len == 0)
                        ent.name
                    else
                        std.fmt.allocPrint(self.alloc, "{s}/{s}", .{ prefix, ent.name }) catch return error.ERR_NOSPC;

                    var meta_buf: [64]u8 = undefined;
                    const meta_str = formatSize(&meta_buf, if (st) |s| s.size else 0, is_dir);

                    const name_start: u32 = @intCast(self.name_blob.items.len);
                    self.name_blob.appendSlice(self.alloc, disp_name) catch return error.ERR_NOSPC;
                    const meta_start: u32 = @intCast(self.meta_blob.items.len);
                    self.meta_blob.appendSlice(self.alloc, meta_str) catch return error.ERR_NOSPC;

                    var flags: u32 = 0;
                    if (is_dir) flags |= proto.EntryFlags.IS_DIR;
                    if (ent.name.len > 0 and ent.name[0] == '.') flags |= proto.EntryFlags.IS_HIDDEN;

                    var hasher = std.hash.Wyhash.init(0);
                    hasher.update(disp_name);
                    const id = hasher.final();

                    self.entries.append(self.alloc, .{
                        .id = if (id == 0) 1 else id,
                        .size = if (st) |s| s.size else 0,
                        .mtime_ms = if (st) |s| s.mtime_ms else 0,
                        .flags = flags,
                        .name_start = name_start,
                        .name_len = @intCast(disp_name.len),
                        .meta_start = meta_start,
                        .meta_len = @intCast(meta_str.len),
                    }) catch return error.ERR_NOSPC;
                }

                if (is_dir and depth < 8) {
                    const sub_fd = platform.openAtNoFollow(dir.handle, ent.name, .{ .ACCMODE = .RDONLY, .DIRECTORY = true }, 0) catch continue;
                    var sub_dir = std.Io.Dir{ .handle = sub_fd };
                    defer sub_dir.close(platform.io);
                    const next_prefix = if (prefix.len == 0)
                        ent.name
                    else
                        std.fmt.allocPrint(self.alloc, "{s}/{s}", .{ prefix, ent.name }) catch return error.ERR_NOSPC;
                    // A subfolder that fails to list is left out; it must not end the whole search.
                    self.crawl(sub_dir, next_prefix, depth + 1) catch |e| if (e != error.ERR_IO) return e;
                }
            }
        }
    };

    const ctx = Context{
        .alloc = alloc,
        .entries = &entries,
        .name_blob = &name_blob,
        .meta_blob = &meta_blob,
        .query = query,
        .q_bloom = q_bloom,
        .cancel_flag = cancel_flag,
        .scanned = &scanned,
    };
    try ctx.crawl(root_dir, "", 0);

    const n: usize = entries.items.len;
    const hdr_size: usize = @sizeOf(proto.SnapshotHeader);
    const ids_off: usize = hdr_size;
    const sizes_off: usize = ids_off + n * 8;
    const mtimes_off: usize = sizes_off + n * 8;
    const perm_off: usize = mtimes_off + n * 8;
    const entry_flags_off: usize = perm_off + n * 4;
    const name_off_off: usize = entry_flags_off + n * 4;
    const meta_off_off: usize = name_off_off + (n + 1) * 4;
    const name_blob_off: usize = meta_off_off + (n + 1) * 4;
    const meta_blob_off: usize = name_blob_off + name_blob.items.len;
    const total_len: usize = meta_blob_off + meta_blob.items.len;
    if (total_len > out_buf.len or total_len > std.math.maxInt(u32)) return error.ERR_NOSPC;

    const hdr = proto.SnapshotHeader{
        .generation = generation,
        .count = @intCast(n),
        .flags = 0,
        .ids_off = @intCast(ids_off),
        .perm_off = @intCast(perm_off),
        .sizes_off = @intCast(sizes_off),
        .mtimes_off = @intCast(mtimes_off),
        .entry_flags_off = @intCast(entry_flags_off),
        .name_off_off = @intCast(name_off_off),
        .name_blob_off = @intCast(name_blob_off),
        .meta_off_off = @intCast(meta_off_off),
        .meta_blob_off = @intCast(meta_blob_off),
        .perm_rev = 1,
    };
    @memcpy(out_buf[0..hdr_size], std.mem.asBytes(&hdr));

    for (entries.items, 0..) |e, i| {
        std.mem.writeInt(u64, out_buf[ids_off + i * 8 ..][0..8], e.id, .little);
        std.mem.writeInt(i64, out_buf[sizes_off + i * 8 ..][0..8], e.size, .little);
        std.mem.writeInt(i64, out_buf[mtimes_off + i * 8 ..][0..8], e.mtime_ms, .little);
        std.mem.writeInt(u32, out_buf[perm_off + i * 4 ..][0..4], @intCast(i), .little);
        std.mem.writeInt(u32, out_buf[entry_flags_off + i * 4 ..][0..4], e.flags, .little);
        std.mem.writeInt(u32, out_buf[name_off_off + i * 4 ..][0..4], e.name_start, .little);
        std.mem.writeInt(u32, out_buf[meta_off_off + i * 4 ..][0..4], e.meta_start, .little);
    }
    std.mem.writeInt(u32, out_buf[name_off_off + n * 4 ..][0..4], @intCast(name_blob.items.len), .little);
    std.mem.writeInt(u32, out_buf[meta_off_off + n * 4 ..][0..4], @intCast(meta_blob.items.len), .little);
    if (name_blob.items.len > 0) @memcpy(out_buf[name_blob_off .. name_blob_off + name_blob.items.len], name_blob.items);
    if (meta_blob.items.len > 0) @memcpy(out_buf[meta_blob_off .. meta_blob_off + meta_blob.items.len], meta_blob.items);
    return @intCast(total_len);
}

test "searchDir finds matching files in nested tree" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    try tmp.dir.createDirPath(std.testing.io, "sub/nested");
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "sub/nested/target_search_file.txt", .data = "found me" });
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "sub/unrelated.bin", .data = "ignored" });

    var path_buf: [std.fs.max_path_bytes]u8 = undefined;
    const abs = path_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &path_buf)];

    const out = try std.testing.allocator.alloc(u8, 65536);
    defer std.testing.allocator.free(out);

    const len = try searchDir(out, std.testing.allocator, abs, "target", null, 1);
    try std.testing.expect(len >= @sizeOf(proto.SnapshotHeader));

    const hdr = std.mem.bytesToValue(proto.SnapshotHeader, out[0..@sizeOf(proto.SnapshotHeader)]);
    try std.testing.expectEqual(@as(u32, 1), hdr.count);
}
