const std = @import("std");
const proto = @import("../generated/proto.zig");
const platform = @import("../platform/probe.zig");
const radix = @import("../algo/radix_sort.zig");
const tracker = @import("tracker.zig");

pub const FilterFlags = struct {
    pub const HIDE_HIDDEN: u32 = 1 << 0;
};

const EntryMeta = struct {
    id: u64,
    size: i64,
    mtime_ms: i64,
    flags: u32,
    name_start: u32,
    name_len: u32,
    meta_start: u32,
    meta_len: u32,
};

fn computeEntryId(parent_id: u64, name: []const u8) u64 {
    var hasher = std.hash.Wyhash.init(parent_id);
    hasher.update(name);
    const h = hasher.final();
    return if (h == 0) 1 else h;
}

fn civilFromDays(z_in: i64) struct { year: i32, month: u8, day: u8 } {
    const z = z_in + 719468;
    const era: i64 = @divFloor(if (z >= 0) z else z - 146096, 146097);
    const doe: u64 = @intCast(z - era * 146097);
    const yoe: u64 = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
    var y: i64 = @as(i64, @intCast(yoe)) + era * 400;
    const doy: u64 = doe - (365 * yoe + yoe / 4 - yoe / 100);
    const mp: u64 = (5 * doy + 2) / 153;
    const d: u8 = @intCast(doy - (153 * mp + 2) / 5 + 1);
    const m: u8 = @intCast(if (mp < 10) mp + 3 else mp - 9);
    if (m <= 2) y += 1;
    return .{ .year = @intCast(y), .month = m, .day = d };
}

fn formatMeta(buf: []u8, size: i64, mtime_ms: i64, is_dir: bool, is_symlink: bool) []const u8 {
    if (is_dir and is_symlink) return std.fmt.bufPrint(buf, "LINK -> DIR", .{}) catch "DIR";
    if (is_dir) return std.fmt.bufPrint(buf, "DIR", .{}) catch "DIR";
    const s_u64: u64 = if (size > 0) @intCast(size) else 0;
    const days = @divFloor(@divFloor(mtime_ms, 1000), 86400);
    const dt = civilFromDays(days);
    if (s_u64 < 1024) {
        return std.fmt.bufPrint(buf, "{d} B · {d:0>4}-{d:0>2}-{d:0>2}", .{ s_u64, dt.year, dt.month, dt.day }) catch "";
    }
    const units = [_][]const u8{ "KB", "MB", "GB", "TB" };
    var val: u64 = @divFloor(s_u64 * 10, 1024);
    var ui: usize = 0;
    while (val >= 10240 and ui + 1 < units.len) : (ui += 1) val = @divFloor(val, 1024);
    return std.fmt.bufPrint(buf, "{d}.{d} {s} · {d:0>4}-{d:0>2}-{d:0>2}", .{ val / 10, val % 10, units[ui], dt.year, dt.month, dt.day }) catch "";
}

fn computeFlags(name: []const u8, st: platform.PosixStat, follow_dir: bool, kind: std.Io.File.Kind, uid: u32) u32 {
    var flags: u32 = 0;
    if (st.is_dir or follow_dir or kind == .directory) flags |= proto.EntryFlags.IS_DIR;
    if (st.is_symlink or kind == .sym_link) flags |= proto.EntryFlags.IS_SYMLINK;
    if (name.len > 0 and name[0] == '.') flags |= proto.EntryFlags.IS_HIDDEN;
    if (uid == 0 or (if (st.uid == uid) (st.mode & 0o400) else (st.mode & 0o044)) != 0) flags |= proto.EntryFlags.IS_READABLE;
    if (uid == 0 or (if (st.uid == uid) (st.mode & 0o200) else (st.mode & 0o022)) != 0) flags |= proto.EntryFlags.IS_WRITABLE;
    if ((st.mode & if (uid == 0) @as(u32, 0o111) else if (st.uid == uid) @as(u32, 0o100) else @as(u32, 0o011)) != 0) flags |= proto.EntryFlags.IS_EXECUTABLE;
    return flags;
}

fn sortItemsInArena(
    alloc: std.mem.Allocator,
    items: []const radix.SortItem,
    perm: []u32,
    sort_mode: u32,
    cancel_flag: ?*const std.atomic.Value(bool),
) platform.CoreError!void {
    if (sort_mode == 0 or items.len <= 1) return;
    const scratch = alloc.alloc(u32, items.len) catch return error.ERR_NOSPC;
    const keys = alloc.alloc(u64, items.len) catch return error.ERR_NOSPC;
    radix.sortPerm(items, perm, scratch, keys, sort_mode, cancel_flag) catch |e| {
        return if (e == error.ERR_CANCELLED) error.ERR_CANCELLED else error.ERR_INVALID_ARG;
    };
}

pub fn sortSnapshot(
    snap_bytes: []const u8,
    out_buf: []u8,
    backing_alloc: std.mem.Allocator,
    sort_mode: u32,
    filter_flags: u32,
    cancel_flag: ?*const std.atomic.Value(bool),
) platform.CoreError!u32 {
    if (snap_bytes.len < @sizeOf(proto.SnapshotHeader)) return error.ERR_INVALID_ARG;
    const hdr = std.mem.bytesToValue(proto.SnapshotHeader, snap_bytes[0..@sizeOf(proto.SnapshotHeader)]);
    const n: usize = hdr.count;
    var sf_buf: [4096]u8 = undefined;
    var sf = std.heap.BufferFirstAllocator.init(&sf_buf, backing_alloc);
    var arena = std.heap.ArenaAllocator.init(sf.allocator());
    defer arena.deinit();
    const alloc = arena.allocator();
    const items = alloc.alloc(radix.SortItem, n) catch return error.ERR_NOSPC;
    const perm = alloc.alloc(u32, n) catch return error.ERR_NOSPC;
    for (0..n) |i| {
        const s0 = std.mem.readInt(u32, snap_bytes[hdr.name_off_off + i * 4 ..][0..4], .little);
        const s1 = std.mem.readInt(u32, snap_bytes[hdr.name_off_off + (i + 1) * 4 ..][0..4], .little);
        items[i] = .{
            .size = std.mem.readInt(i64, snap_bytes[hdr.sizes_off + i * 8 ..][0..8], .little),
            .mtime_ms = std.mem.readInt(i64, snap_bytes[hdr.mtimes_off + i * 8 ..][0..8], .little),
            .flags = std.mem.readInt(u32, snap_bytes[hdr.entry_flags_off + i * 4 ..][0..4], .little),
            .name = snap_bytes[hdr.name_blob_off + s0 .. hdr.name_blob_off + s1],
        };
        perm[i] = @intCast(i);
    }
    try sortItemsInArena(alloc, items, perm, sort_mode, cancel_flag);
    var vis: usize = n;
    if ((filter_flags & FilterFlags.HIDE_HIDDEN) != 0) {
        vis = 0;
        for (perm) |idx| if ((items[idx].flags & proto.EntryFlags.IS_HIDDEN) == 0) { perm[vis] = idx; vis += 1; };
    }
    const out_len = 16 + vis * 4;
    if (out_len > out_buf.len or out_len > std.math.maxInt(u32)) return error.ERR_NOSPC;
    const new_perm_rev = tracker.bumpPermRev(hdr.generation);
    std.mem.writeInt(u64, out_buf[0..8], hdr.generation, .little);
    std.mem.writeInt(u32, out_buf[8..12], @intCast(vis), .little);
    std.mem.writeInt(u32, out_buf[12..16], new_perm_rev, .little);
    for (perm[0..vis], 0..) |p, row| std.mem.writeInt(u32, out_buf[16 + row * 4 ..][0..4], p, .little);
    return @intCast(out_len);
}

pub fn listDir(out_buf: []u8, backing_alloc: std.mem.Allocator, parent_id: u64, sort_mode: u32, filter_flags: u32, path_bytes: []const u8, cancel_flag: ?*const std.atomic.Value(bool)) platform.CoreError!u32 {
    if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
    var dir = try platform.openDirRaw(path_bytes);
    defer dir.close(platform.io);
    var sf_buf: [4096]u8 = undefined;
    var sf = std.heap.BufferFirstAllocator.init(&sf_buf, backing_alloc);
    var arena = std.heap.ArenaAllocator.init(sf.allocator());
    defer arena.deinit();
    const alloc = arena.allocator();

    var entries = std.ArrayListUnmanaged(EntryMeta).empty;
    var name_blob = std.ArrayListUnmanaged(u8).empty;
    var meta_blob = std.ArrayListUnmanaged(u8).empty;

    const uid = platform.currentUid();
    var iter = dir.iterate();
    var scanned: usize = 0;
    while (iter.next(platform.io) catch return error.ERR_IO) |entry| {
        if ((scanned & 255) == 0) {
            if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        }
        scanned += 1;

        if ((filter_flags & FilterFlags.HIDE_HIDDEN) != 0 and entry.name.len > 0 and entry.name[0] == '.') {
            continue;
        }

        const st = platform.fstatAtRaw(dir.handle, entry.name, false) catch platform.PosixStat{
            .dev = 0,
            .ino = 0,
            .size = 0,
            .mtime_ms = 0,
            .mode = 0,
            .uid = uid,
            .is_dir = entry.kind == .directory,
            .is_symlink = entry.kind == .sym_link,
        };
        var target_is_dir = st.is_dir;
        if (st.is_symlink) {
            if (platform.fstatAtRaw(dir.handle, entry.name, true)) |target_st| {
                target_is_dir = target_st.is_dir;
            } else |_| {}
        }

        const name_start: u32 = @intCast(name_blob.items.len);
        name_blob.appendSlice(alloc, entry.name) catch return error.ERR_NOSPC;
        var meta_tmp: [64]u8 = undefined;
        const meta_str = formatMeta(&meta_tmp, st.size, st.mtime_ms, target_is_dir or entry.kind == .directory, st.is_symlink);
        const meta_start: u32 = @intCast(meta_blob.items.len);
        meta_blob.appendSlice(alloc, meta_str) catch return error.ERR_NOSPC;

        entries.append(alloc, .{
            .id = computeEntryId(parent_id, entry.name),
            .size = if (target_is_dir) 0 else st.size,
            .mtime_ms = st.mtime_ms,
            .flags = computeFlags(entry.name, st, target_is_dir, entry.kind, uid),
            .name_start = name_start,
            .name_len = @intCast(entry.name.len),
            .meta_start = meta_start,
            .meta_len = @intCast(meta_str.len),
        }) catch return error.ERR_NOSPC;
    }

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

    const perm = alloc.alloc(u32, n) catch return error.ERR_NOSPC;
    for (perm, 0..) |*p, i| p.* = @intCast(i);
    if (sort_mode != 0 and n > 1) {
        const s_items = alloc.alloc(radix.SortItem, n) catch return error.ERR_NOSPC;
        for (entries.items, 0..) |e, i| {
            s_items[i] = .{ .size = e.size, .mtime_ms = e.mtime_ms, .flags = e.flags, .name = name_blob.items[e.name_start .. e.name_start + e.name_len] };
        }
        try sortItemsInArena(alloc, s_items, perm, sort_mode, cancel_flag);
    }

    for (entries.items, 0..) |e, i| {
        std.mem.writeInt(u64, out_buf[ids_off + i * 8 ..][0..8], e.id, .little);
        std.mem.writeInt(i64, out_buf[sizes_off + i * 8 ..][0..8], e.size, .little);
        std.mem.writeInt(i64, out_buf[mtimes_off + i * 8 ..][0..8], e.mtime_ms, .little);
        std.mem.writeInt(u32, out_buf[perm_off + i * 4 ..][0..4], perm[i], .little);
        std.mem.writeInt(u32, out_buf[entry_flags_off + i * 4 ..][0..4], e.flags, .little);
        std.mem.writeInt(u32, out_buf[name_off_off + i * 4 ..][0..4], e.name_start, .little);
        std.mem.writeInt(u32, out_buf[meta_off_off + i * 4 ..][0..4], e.meta_start, .little);
    }
    std.mem.writeInt(u32, out_buf[name_off_off + n * 4 ..][0..4], @intCast(name_blob.items.len), .little);
    std.mem.writeInt(u32, out_buf[meta_off_off + n * 4 ..][0..4], @intCast(meta_blob.items.len), .little);
    if (name_blob.items.len > 0) @memcpy(out_buf[name_blob_off .. name_blob_off + name_blob.items.len], name_blob.items);
    if (meta_blob.items.len > 0) @memcpy(out_buf[meta_blob_off .. meta_blob_off + meta_blob.items.len], meta_blob.items);

    const c_hash = tracker.computeContentHash(
        out_buf[ids_off .. ids_off + n * 8],
        out_buf[sizes_off .. sizes_off + n * 8],
        out_buf[mtimes_off .. mtimes_off + n * 8],
        out_buf[entry_flags_off .. entry_flags_off + n * 4],
        name_blob.items,
    );
    const gen_info = tracker.evaluateGeneration(path_bytes, c_hash, sort_mode, filter_flags);

    const hdr = proto.SnapshotHeader{
        .generation = gen_info.generation,
        .count = @intCast(n),
        .flags = filter_flags,
        .ids_off = @intCast(ids_off),
        .perm_off = @intCast(perm_off),
        .sizes_off = @intCast(sizes_off),
        .mtimes_off = @intCast(mtimes_off),
        .entry_flags_off = @intCast(entry_flags_off),
        .name_off_off = @intCast(name_off_off),
        .name_blob_off = @intCast(name_blob_off),
        .meta_off_off = @intCast(meta_off_off),
        .meta_blob_off = @intCast(meta_blob_off),
        .perm_rev = gen_info.perm_rev,
    };
    @memcpy(out_buf[0..hdr_size], std.mem.asBytes(&hdr));

    return @intCast(total_len);
}
