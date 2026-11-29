const std = @import("std");
const proto = @import("../generated/proto.zig");

pub const FLAG_DESC: u32 = 0x10;
pub const FLAG_DIRS_FIRST: u32 = 0x20;
pub const Field = enum(u4) { unsorted = 0, name = 1, size = 2, mtime = 3, ext = 4 };
pub const SortItem = struct { size: i64, mtime_ms: i64, flags: u32, name: []const u8 };

pub fn modeField(mode: u32) Field {
    const raw: u4 = @intCast(mode & 0x0F);
    return if (raw <= 4) @enumFromInt(raw) else .name;
}

fn asciiLower(c: u8) u8 {
    return if (c >= 'A' and c <= 'Z') c + 32 else c;
}

fn cmpAsciiNoCase(a: []const u8, b: []const u8) std.math.Order {
    const n = @min(a.len, b.len);
    for (0..n) |i| {
        const oa = asciiLower(a[i]);
        const ob = asciiLower(b[i]);
        if (oa != ob) return std.math.order(oa, ob);
    }
    return std.math.order(a.len, b.len);
}

fn extSlice(name: []const u8) []const u8 {
    const dot = std.mem.lastIndexOfScalar(u8, name, '.') orelse return "";
    return if (dot == 0 or dot + 1 >= name.len) "" else name[dot + 1 ..];
}

fn pack7Bytes(s: []const u8) u63 {
    var acc: u64 = 0;
    const lim = @min(s.len, 7);
    for (0..7) |i| acc = (acc << 8) | @as(u64, if (i < lim) asciiLower(s[i]) else 0);
    return @intCast(acc << 7);
}

pub fn compareItems(items: []const SortItem, a: u32, b: u32, mode: u32) std.math.Order {
    const dirs_first = (mode & FLAG_DIRS_FIRST) != 0;
    const desc = (mode & FLAG_DESC) != 0;
    const field = modeField(mode);
    if (dirs_first) {
        const ad = (items[a].flags & proto.EntryFlags.IS_DIR) != 0;
        const bd = (items[b].flags & proto.EntryFlags.IS_DIR) != 0;
        if (ad != bd) return if (ad) .lt else .gt;
    }
    if (field == .unsorted) return std.math.order(a, b);
    var ord = switch (field) {
        .name => cmpAsciiNoCase(items[a].name, items[b].name),
        .size => std.math.order(items[a].size, items[b].size),
        .mtime => std.math.order(items[a].mtime_ms, items[b].mtime_ms),
        .ext => cmpAsciiNoCase(extSlice(items[a].name), extSlice(items[b].name)),
        .unsorted => .eq,
    };
    if (desc) ord = switch (ord) { .lt => .gt, .gt => .lt, .eq => .eq };
    if (ord == .eq) ord = cmpAsciiNoCase(items[a].name, items[b].name);
    if (ord == .eq) ord = std.mem.order(u8, items[a].name, items[b].name);
    return if (ord == .eq) std.math.order(a, b) else ord;
}

fn buildKey(item: SortItem, mode: u32) u64 {
    const dirs_first = (mode & FLAG_DIRS_FIRST) != 0;
    const desc = (mode & FLAG_DESC) != 0;
    const top: u64 = if (dirs_first and (item.flags & proto.EntryFlags.IS_DIR) == 0) (@as(u64, 1) << 63) else 0;
    var payload: u63 = switch (modeField(mode)) {
        .unsorted => 0,
        .name => pack7Bytes(item.name),
        .ext => pack7Bytes(extSlice(item.name)),
        .size => @intCast((@as(u64, @bitCast(item.size)) ^ (@as(u64, 1) << 63)) >> 1),
        .mtime => @intCast((@as(u64, @bitCast(item.mtime_ms)) ^ (@as(u64, 1) << 63)) >> 1),
    };
    if (desc) payload ^= std.math.maxInt(u63);
    return top | @as(u64, payload);
}

const SortCtx = struct { items: []const SortItem, mode: u32 };
fn sortLess(ctx: SortCtx, a: u32, b: u32) bool { return compareItems(ctx.items, a, b, ctx.mode) == .lt; }

pub fn sortPerm(items: []const SortItem, perm: []u32, scratch: []u32, keys: []u64, mode: u32, cancel_flag: ?*const std.atomic.Value(bool)) !void {
    const n = perm.len;
    if (scratch.len < n or keys.len < n) return error.ERR_INVALID_ARG;
    for (0..n) |i| perm[i] = @intCast(i);
    if (n <= 1 or (modeField(mode) == .unsorted and (mode & FLAG_DIRS_FIRST) == 0)) return;
    for (0..n) |i| keys[i] = buildKey(items[i], mode);
    var src = perm[0..n];
    var dst = scratch[0..n];
    for (0..8) |pass| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        const shift: u6 = @intCast(pass * 8);
        var counts = @as([256]u32, @splat(0));
        for (src) |idx| counts[@as(u8, @truncate(keys[idx] >> shift))] += 1;
        var max_c: u32 = 0;
        for (counts) |c| if (c > max_c) { max_c = c; };
        if (max_c == n) continue; // skip single-bucket pass
        var sum: u32 = 0;
        for (&counts) |*c| { const cur = c.*; c.* = sum; sum += cur; }
        for (src) |idx| {
            const b: u8 = @truncate(keys[idx] >> shift);
            dst[counts[b]] = idx;
            counts[b] += 1;
        }
        const tmp = src;
        src = dst;
        dst = tmp;
    }
    if (src.ptr != perm.ptr) @memcpy(perm[0..n], src);
    var s: usize = 0;
    while (s < n) {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        const k = keys[perm[s]];
        var e = s + 1;
        while (e < n and keys[perm[e]] == k) : (e += 1) {}
        if (e - s > 1) std.sort.pdq(u32, perm[s..e], SortCtx{ .items = items, .mode = mode }, sortLess);
        s = e;
    }
}

test "oracle_sort_comparator 10k seeded random directories" {
    var prng = std.Random.DefaultPrng.init(0x5eed_f00d);
    const rng = prng.random();
    const modes = [_]u32{ 1, 2, 3, 4, 1 | FLAG_DESC, 2 | FLAG_DIRS_FIRST, 3 | FLAG_DESC | FLAG_DIRS_FIRST, 4 | FLAG_DIRS_FIRST };
    var items: [64]SortItem = undefined;
    var names: [64][16]u8 = undefined;
    var perm_fast: [64]u32 = undefined;
    var perm_oracle: [64]u32 = undefined;
    var scratch: [64]u32 = undefined;
    var keys: [64]u64 = undefined;
    for (0..10_000) |trial| {
        const n = rng.intRangeAtMost(usize, 0, 24);
        for (0..n) |i| {
            const nlen = rng.intRangeAtMost(usize, 1, 14);
            for (0..nlen) |c| names[i][c] = if (c == 7 and nlen > 9) '.' else rng.intRangeAtMost(u8, 'A', 'z');
            items[i] = .{ .size = rng.intRangeAtMost(i64, 0, 1 << 40), .mtime_ms = rng.int(i64), .flags = if (rng.boolean()) proto.EntryFlags.IS_DIR else 0, .name = names[i][0..nlen] };
            perm_oracle[i] = @intCast(i);
        }
        const mode = modes[trial % modes.len];
        try sortPerm(items[0..n], perm_fast[0..n], scratch[0..n], keys[0..n], mode, null);
        std.sort.pdq(u32, perm_oracle[0..n], SortCtx{ .items = items[0..n], .mode = mode }, sortLess);
        try std.testing.expectEqualSlices(u32, perm_oracle[0..n], perm_fast[0..n]);
    }
}
