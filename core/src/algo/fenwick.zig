// Fenwick tree over an Euler tour. One structure serves subtree sizes,
// category counts and selection totals: size(v) = prefix(tout) - prefix(tin-1).
// Caller owns the buffer. Zero allocation. 1-indexed; buf.len == n + 1.
const std = @import("std");

pub const Fenwick = struct {
    tree: []i64,

    pub fn init(buf: []i64) Fenwick {
        @memset(buf, 0);
        return .{ .tree = buf };
    }
    pub fn count(self: *const Fenwick) usize {
        return self.tree.len - 1;
    }
    pub fn add(self: *Fenwick, i: usize, delta: i64) void {
        if (i == 0) return;
        var k = i;
        while (k < self.tree.len) : (k += k & (@as(usize, 0) -% k)) self.tree[k] +%= delta;
    }
    pub fn prefix(self: *const Fenwick, i: usize) i64 {
        var k = @min(i, self.tree.len - 1);
        var s: i64 = 0;
        while (k > 0) : (k -= k & (@as(usize, 0) -% k)) s +%= self.tree[k];
        return s;
    }
    pub fn range(self: *const Fenwick, l: usize, r: usize) i64 {
        if (l == 0 or r < l) return 0;
        return self.prefix(r) -% self.prefix(l - 1);
    }
    pub fn subtree(self: *const Fenwick, tin: usize, tout: usize) i64 {
        return self.range(tin, tout);
    }
};

test "fenwick differential vs naive" {
    var buf: [201]i64 = undefined;
    var f = Fenwick.init(&buf);
    var naive = @as([201]i64, @splat(0));
    var prng = std.Random.DefaultPrng.init(11);
    const r = prng.random();
    for (0..4000) |_| {
        const i = r.intRangeAtMost(usize, 1, 200);
        const d = r.intRangeAtMost(i64, -1_000_000, 1_000_000);
        f.add(i, d);
        naive[i] += d;
        const l = r.intRangeAtMost(usize, 1, 200);
        const rr = r.intRangeAtMost(usize, l, 200);
        var want: i64 = 0;
        for (naive[l .. rr + 1]) |v| want += v;
        try std.testing.expectEqual(want, f.range(l, rr));
    }
}

test "fenwick euler-tour subtree fixture" {
    // root[1..6] { a[2..4] { a1[3], a2[4] }, b[5..6] { b1[6] } }
    var buf: [7]i64 = undefined;
    var f = Fenwick.init(&buf);
    f.add(3, 100); // a1
    f.add(4, 250); // a2
    f.add(6, 75); // b1
    try std.testing.expectEqual(@as(i64, 350), f.subtree(2, 4));
    try std.testing.expectEqual(@as(i64, 75), f.subtree(5, 6));
    try std.testing.expectEqual(@as(i64, 425), f.subtree(1, 6));
    f.add(4, -50); // a2 shrinks
    try std.testing.expectEqual(@as(i64, 300), f.subtree(2, 4));
    try std.testing.expectEqual(@as(i64, 375), f.subtree(1, 6));
}
