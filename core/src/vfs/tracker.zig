const std = @import("std");
const platform = @import("../platform/probe.zig");

pub const DirTrackerEntry = struct {
    path_hash: u64 = 0,
    content_hash: u64 = 0,
    generation: u64 = 0,
    perm_rev: u32 = 0,
    last_sort_mode: u32 = 0,
    last_filter_flags: u32 = 0,
};

var tracker_mutex: std.Io.Mutex = .init;
var tracker_entries: [64]DirTrackerEntry = @as([64]DirTrackerEntry, @splat(.{}));
var monotonic_gen: u64 = 1;

pub fn computeContentHash(ids: []const u8, sizes: []const u8, mtimes: []const u8, flags: []const u8, names: []const u8) u64 {
    var hasher = std.hash.Wyhash.init(0);
    hasher.update(ids);
    hasher.update(sizes);
    hasher.update(mtimes);
    hasher.update(flags);
    hasher.update(names);
    const h = hasher.final();
    return if (h == 0) 1 else h;
}

pub fn evaluateGeneration(path_bytes: []const u8, content_hash: u64, sort_mode: u32, filter_flags: u32) struct { generation: u64, perm_rev: u32 } {
    tracker_mutex.lockUncancelable(platform.io);
    defer tracker_mutex.unlock(platform.io);

    const p_hash = std.hash.Wyhash.hash(0, path_bytes);
    const slot = @as(usize, @intCast(p_hash & 63));
    var entry = &tracker_entries[slot];

    if (entry.path_hash == p_hash and entry.generation != 0) {
        if (entry.content_hash == content_hash) {
            if (entry.last_sort_mode != sort_mode or entry.last_filter_flags != filter_flags) {
                entry.perm_rev +%= 1;
                entry.last_sort_mode = sort_mode;
                entry.last_filter_flags = filter_flags;
            }
            return .{ .generation = entry.generation, .perm_rev = entry.perm_rev };
        } else {
            entry.content_hash = content_hash;
            entry.generation = monotonic_gen;
            monotonic_gen +%= 1;
            entry.perm_rev +%= 1;
            entry.last_sort_mode = sort_mode;
            entry.last_filter_flags = filter_flags;
            return .{ .generation = entry.generation, .perm_rev = entry.perm_rev };
        }
    }

    entry.path_hash = p_hash;
    entry.content_hash = content_hash;
    entry.generation = monotonic_gen;
    monotonic_gen +%= 1;
    entry.perm_rev = 1;
    entry.last_sort_mode = sort_mode;
    entry.last_filter_flags = filter_flags;
    return .{ .generation = entry.generation, .perm_rev = entry.perm_rev };
}

pub fn bumpPermRev(generation: u64) u32 {
    tracker_mutex.lockUncancelable(platform.io);
    defer tracker_mutex.unlock(platform.io);

    for (&tracker_entries) |*entry| {
        if (entry.generation == generation) {
            entry.perm_rev +%= 1;
            return entry.perm_rev;
        }
    }
    return 2;
}

pub fn resetForTest() void {
    tracker_mutex.lockUncancelable(platform.io);
    defer tracker_mutex.unlock(platform.io);
    @memset(&tracker_entries, DirTrackerEntry{});
    monotonic_gen = 1;
}

test "tracker: identical content reuses generation, modified content bumps generation" {
    resetForTest();
    const p = "/storage/test";
    const g1 = evaluateGeneration(p, 100, 0, 0);
    try std.testing.expect(g1.generation > 0);
    try std.testing.expectEqual(@as(u32, 1), g1.perm_rev);

    const g2 = evaluateGeneration(p, 100, 0, 0);
    try std.testing.expectEqual(g1.generation, g2.generation);
    try std.testing.expectEqual(@as(u32, 1), g2.perm_rev);

    const g3 = evaluateGeneration(p, 200, 0, 0);
    try std.testing.expect(g3.generation > g1.generation);
    try std.testing.expect(g3.perm_rev > g1.perm_rev);

    const next_rev = bumpPermRev(g3.generation);
    try std.testing.expectEqual(g3.perm_rev + 1, next_rev);
}
