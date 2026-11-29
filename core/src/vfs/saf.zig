const std = @import("std");
const proto = @import("../generated/proto.zig");
const platform = @import("../platform/probe.zig");
const radix = @import("../algo/radix_sort.zig");
const tracker = @import("tracker.zig");

pub const MAGIC: u32 = 0x53414643; // "SAFC"
pub const HEADER_BYTES: usize = 16;
pub const MAX_INTERNED_ENTRIES: usize = 16384;
pub const MAX_INTERNED_BYTES: usize = 512 * 1024; // 512 KB

pub const FilterFlags = struct {
    pub const HIDE_HIDDEN: u32 = 1 << 0;
};

pub const CursorHeader = struct {
    magic: u32,
    entry_count: u32,
    reserved: u32,
    total_bytes: u32,
};

pub const SafEntry = struct {
    id: u64,
    size: i64,
    mtime_ms: i64,
    flags: u32,
    name_start: u32,
    name_len: u32,
    meta_start: u32,
    meta_len: u32,
};

pub fn computeDocId(doc_id: []const u8) u64 {
    var hasher = std.hash.Wyhash.init(0x5341465F55524931);
    hasher.update(doc_id);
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

fn formatMeta(buf: []u8, size: i64, mtime_ms: i64, is_dir: bool) []const u8 {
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

fn sortItemsInArena(
    alloc: std.mem.Allocator,
    items: []const radix.SortItem,
    perm: []u32,
    sort_mode: u32,
    cancel_flag: ?*const std.atomic.Value(bool),
) !void {
    if (sort_mode == 0 or items.len <= 1) return;
    const scratch = alloc.alloc(u32, items.len) catch return error.ERR_NOSPC;
    const keys = alloc.alloc(u64, items.len) catch return error.ERR_NOSPC;
    radix.sortPerm(items, perm, scratch, keys, sort_mode, cancel_flag) catch |e| {
        return if (e == error.ERR_CANCELLED) error.ERR_CANCELLED else error.ERR_INVALID_ARG;
    };
}

pub fn parseCursor(
    out_buf: []u8,
    backing_alloc: std.mem.Allocator,
    sort_mode: u32,
    filter_flags: u32,
    uri_path: []const u8,
    cursor_bytes: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
) !u32 {
    if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
    if (cursor_bytes.len < HEADER_BYTES) return error.ERR_INVALID_ARG;

    const magic = std.mem.readInt(u32, cursor_bytes[0..4], .little);
    if (magic != MAGIC) return error.ERR_INVALID_ARG;

    const entry_count = std.mem.readInt(u32, cursor_bytes[4..8], .little);
    const reserved = std.mem.readInt(u32, cursor_bytes[8..12], .little);
    const total_bytes = std.mem.readInt(u32, cursor_bytes[12..16], .little);

    if (total_bytes != cursor_bytes.len) return error.ERR_INVALID_ARG;
    if (reserved != 0) return error.ERR_IO;

    // Invariant AC-SAF-A2: Maximum 16,384 entries
    if (entry_count > MAX_INTERNED_ENTRIES) return error.ERR_SAF_INTERNING_OVERFLOW;

    var arena = std.heap.ArenaAllocator.init(backing_alloc);
    defer arena.deinit();
    const alloc = arena.allocator();

    var entries = std.ArrayListUnmanaged(SafEntry).empty;
    var name_blob = std.ArrayListUnmanaged(u8).empty;
    var meta_blob = std.ArrayListUnmanaged(u8).empty;

    var offset: usize = HEADER_BYTES;
    var total_docid_bytes: usize = 0;

    for (0..entry_count) |entry_idx| {
        if ((entry_idx & 255) == 0) {
            if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        }

        if (offset + 2 > cursor_bytes.len) return error.ERR_INVALID_ARG;
        const doc_id_len = std.mem.readInt(u16, cursor_bytes[offset..][0..2], .little);
        offset += 2;
        if (offset + doc_id_len > cursor_bytes.len) return error.ERR_INVALID_ARG;
        const doc_id = cursor_bytes[offset .. offset + doc_id_len];
        offset += doc_id_len;

        total_docid_bytes += doc_id_len;
        // Invariant AC-SAF-A2: Maximum 512 KB total docId string bytes
        if (total_docid_bytes > MAX_INTERNED_BYTES) return error.ERR_SAF_INTERNING_OVERFLOW;

        if (offset + 2 > cursor_bytes.len) return error.ERR_INVALID_ARG;
        const name_len = std.mem.readInt(u16, cursor_bytes[offset..][0..2], .little);
        offset += 2;
        if (offset + name_len > cursor_bytes.len) return error.ERR_INVALID_ARG;
        const display_name = cursor_bytes[offset .. offset + name_len];
        offset += name_len;

        if (offset + 2 > cursor_bytes.len) return error.ERR_INVALID_ARG;
        const mime_len = std.mem.readInt(u16, cursor_bytes[offset..][0..2], .little);
        offset += 2;
        if (offset + mime_len > cursor_bytes.len) return error.ERR_INVALID_ARG;
        offset += mime_len;

        if (offset + 20 > cursor_bytes.len) return error.ERR_INVALID_ARG;
        const raw_flags = std.mem.readInt(u32, cursor_bytes[offset..][0..4], .little);
        const size = std.mem.readInt(i64, cursor_bytes[offset + 4 ..][0..8], .little);
        const mtime = std.mem.readInt(i64, cursor_bytes[offset + 12 ..][0..8], .little);
        offset += 20;

        const is_hidden = display_name.len > 0 and display_name[0] == '.';
        if ((filter_flags & FilterFlags.HIDE_HIDDEN) != 0 and is_hidden) continue;

        const is_dir = (raw_flags & 1) != 0;
        var entry_flags: u32 = proto.EntryFlags.IS_READABLE | proto.EntryFlags.IS_WRITABLE;
        if (is_dir) entry_flags |= proto.EntryFlags.IS_DIR;
        if (is_hidden) entry_flags |= proto.EntryFlags.IS_HIDDEN;

        const name_start: u32 = @intCast(name_blob.items.len);
        name_blob.appendSlice(alloc, display_name) catch return error.ERR_NOSPC;

        var meta_tmp: [64]u8 = undefined;
        const meta_str = formatMeta(&meta_tmp, size, mtime, is_dir);
        const meta_start: u32 = @intCast(meta_blob.items.len);
        meta_blob.appendSlice(alloc, meta_str) catch return error.ERR_NOSPC;

        entries.append(alloc, .{
            .id = computeDocId(doc_id),
            .size = if (is_dir) 0 else size,
            .mtime_ms = mtime,
            .flags = entry_flags,
            .name_start = name_start,
            .name_len = @intCast(display_name.len),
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
            s_items[i] = .{
                .size = e.size,
                .mtime_ms = e.mtime_ms,
                .flags = e.flags,
                .name = name_blob.items[e.name_start .. e.name_start + e.name_len],
            };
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
    const gen_info = tracker.evaluateGeneration(uri_path, c_hash, sort_mode, filter_flags);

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
