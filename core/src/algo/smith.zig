// Smith's rule: order jobs by weight/cost descending to minimize sum w_i*C_i
// (weighted completion time). One comparator shared by thumbnails, hashes,
// transfers. Cross-multiplied comparator, no float, no division. Insertion
// sort (n is small per scheduling batch). Oracle: brute force over n<=8.
const std = @import("std");

/// a belongs after b iff w_a/c_a < w_b/c_b  <=>  w_a*c_b < w_b*c_a.
fn ratioLess(w: []const u32, c: []const u32, a: usize, b: usize) bool {
    return @as(u64, w[a]) * c[b] < @as(u64, w[b]) * c[a];
}

/// Writes a permutation of [0..n) into out (len >= n), highest w/c first.
pub fn order(weights: []const u32, costs: []const u32, out: []usize) void {
    const n = weights.len;
    if (out.len < n or costs.len < n) return;
    for (out[0..n], 0..) |*o, k| o.* = k;
    var i: usize = 1;
    while (i < n) : (i += 1) {
        const key = out[i];
        var j = i;
        while (j > 0 and ratioLess(weights, costs, out[j - 1], key)) : (j -= 1) {
            out[j] = out[j - 1];
        }
        out[j] = key;
    }
}

pub fn weightedCompletion(ord: []const usize, w: []const u32, c: []const u32) u64 {
    var t: u64 = 0;
    var total: u64 = 0;
    for (ord) |k| {
        t += c[k];
        total += @as(u64, w[k]) * t;
    }
    return total;
}

fn bruteMin(w: []const u32, c: []const u32, used: []bool, t: u64, acc: u64, best: *u64) void {
    var any = false;
    for (0..w.len) |k| {
        if (used[k]) continue;
        any = true;
        used[k] = true;
        const nt = t + c[k];
        bruteMin(w, c, used, nt, acc + @as(u64, w[k]) * nt, best);
        used[k] = false;
    }
    if (!any) best.* = @min(best.*, acc);
}

test "smith fixed vector" {
    const w = [_]u32{ 3, 1, 2 };
    const c = [_]u32{ 2, 3, 1 };
    var out: [3]usize = undefined;
    order(&w, &c, &out);
    try std.testing.expectEqualSlices(usize, &[_]usize{ 2, 0, 1 }, &out);
    try std.testing.expectEqual(@as(u64, 17), weightedCompletion(&out, &w, &c));
}

test "smith matches brute-force optimum" {
    var prng = std.Random.DefaultPrng.init(1);
    const r = prng.random();
    var w: [8]u32 = undefined;
    var c: [8]u32 = undefined;
    var out: [8]usize = undefined;
    var used: [8]bool = undefined;
    for (0..200) |_| {
        const n = r.intRangeAtMost(usize, 1, 8);
        for (w[0..n]) |*x| x.* = r.intRangeAtMost(u32, 1, 20);
        for (c[0..n]) |*x| x.* = r.intRangeAtMost(u32, 1, 20);
        order(w[0..n], c[0..n], out[0..n]);
        const got = weightedCompletion(out[0..n], w[0..n], c[0..n]);
        @memset(used[0..n], false);
        var best: u64 = std.math.maxInt(u64);
        bruteMin(w[0..n], c[0..n], used[0..n], 0, 0, &best);
        try std.testing.expectEqual(best, got);
    }
}
