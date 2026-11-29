// Myers/Hyyro bit-parallel edit distance. Pattern <= 64 bytes.
// distance()      = global Levenshtein
// bestSubstring() = min edits to match pattern against ANY substring of text
// Both verified against a full DP oracle. Byte-exact (inv:FS-003), no allocation.
const std = @import("std");

pub const Error = error{PatternTooLong};
pub const max_pattern = 64;

fn run(pattern: []const u8, text: []const u8, search: bool) Error!usize {
    const m = pattern.len;
    if (m == 0) return if (search) 0 else text.len;
    if (m > max_pattern) return Error.PatternTooLong;

    var peq = @as([256]u64, @splat(0)); // 2 KiB stack, never heap
    for (pattern, 0..) |c, i| peq[c] |= @as(u64, 1) << @intCast(i);

    const top = @as(u64, 1) << @intCast(m - 1);
    const shift_in: u64 = if (search) 0 else 1;
    var vp: u64 = ~@as(u64, 0);
    var vn: u64 = 0;
    var score: usize = m;
    var best: usize = m;

    for (text) |c| {
        const eq = peq[c];
        const xv = eq | vn;
        const xh = (((eq & vp) +% vp) ^ vp) | eq;
        var ph = vn | ~(xh | vp);
        var mh = vp & xh;
        if ((ph & top) != 0) {
            score += 1;
        } else if ((mh & top) != 0) {
            score -|= 1; // saturating: never panics on adversarial input
        }
        if (score < best) best = score;
        ph = (ph << 1) | shift_in;
        mh = mh << 1;
        vp = mh | ~(xv | ph);
        vn = ph & xv;
    }
    return if (search) best else score;
}

pub fn distance(pattern: []const u8, text: []const u8) Error!usize {
    return run(pattern, text, false);
}
pub fn bestSubstring(pattern: []const u8, text: []const u8) Error!usize {
    return run(pattern, text, true);
}

// ---- naive oracle (test only) ----
fn dp(a: []const u8, b: []const u8, search: bool) usize {
    var prev: [129]usize = undefined;
    var cur: [129]usize = undefined;
    for (0..b.len + 1) |j| prev[j] = if (search) 0 else j;
    for (a, 1..) |ac, i| {
        cur[0] = i;
        for (b, 1..) |bc, j| {
            const sub = prev[j - 1] + @as(usize, if (ac == bc) 0 else 1);
            cur[j] = @min(@min(prev[j] + 1, cur[j - 1] + 1), sub);
        }
        @memcpy(prev[0 .. b.len + 1], cur[0 .. b.len + 1]);
    }
    if (!search) return prev[b.len];
    var best: usize = std.math.maxInt(usize);
    for (prev[0 .. b.len + 1]) |v| best = @min(best, v);
    return best;
}

test "myers anchor vectors" {
    const T = std.testing;
    try T.expectEqual(@as(usize, 3), try distance("kitten", "sitting"));
    try T.expectEqual(@as(usize, 2), try bestSubstring("kitten", "sitting"));
    try T.expectEqual(@as(usize, 1), try distance("budget.xlsx", "buget.xlsx"));
    try T.expectEqual(@as(usize, 20), try distance("report", "quarterly_report_final.pdf"));
    try T.expectEqual(@as(usize, 0), try bestSubstring("report", "quarterly_report_final.pdf"));
    try T.expectEqual(@as(usize, 5), try distance("IMG_2048", "IMG_2O48.jpg"));
    try T.expectEqual(@as(usize, 1), try bestSubstring("IMG_2048", "IMG_2O48.jpg"));
    try T.expectEqual(@as(usize, 3), try distance("abc", ""));
    try T.expectEqual(@as(usize, 3), try distance("", "abc"));
    try T.expectEqual(@as(usize, 0), try bestSubstring("", "abc"));
    const a64 = &@as([64]u8, @splat('a'));
    try T.expectEqual(@as(usize, 0), try distance(a64, a64));
    try T.expectEqual(@as(usize, 64), try distance(a64, &@as([64]u8, @splat('b'))));
    try T.expectError(Error.PatternTooLong, distance(&@as([65]u8, @splat('a')), "x"));
}

test "myers differential vs DP oracle" {
    var prng = std.Random.DefaultPrng.init(20261116);
    const r = prng.random();
    var pa: [64]u8 = undefined;
    var tb: [60]u8 = undefined;
    for (0..600) |_| {
        const m = r.intRangeAtMost(usize, 1, 64);
        const n = r.intRangeAtMost(usize, 0, 60);
        const wide = r.boolean();
        for (pa[0..m]) |*c| c.* = if (wide) r.int(u8) else 'a' + r.intRangeAtMost(u8, 0, 2);
        for (tb[0..n]) |*c| c.* = if (wide) r.int(u8) else 'a' + r.intRangeAtMost(u8, 0, 2);
        try std.testing.expectEqual(dp(pa[0..m], tb[0..n], false), try distance(pa[0..m], tb[0..n]));
        try std.testing.expectEqual(dp(pa[0..m], tb[0..n], true), try bestSubstring(pa[0..m], tb[0..n]));
    }
}
