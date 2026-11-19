// Power-of-two inSampleSize for bitmap decode. Largest s=2^k such that the
// decoded image stays >= target in BOTH dimensions. Integer cross-mult, no
// float, no overflow (u128 products). Replaces manual decode-sizing loops.
// Cross-reference: core/src/algo/sample.zig <-> app/.../ImageLoaderHelper.kt (inSampleSize)
const std = @import("std");

pub fn inSampleSize(src_w: u32, src_h: u32, dst_w: u32, dst_h: u32) u32 {
    if (dst_w == 0 or dst_h == 0) return 1;
    var s: u64 = 1;
    while (@as(u128, s * 2) * dst_w <= src_w and @as(u128, s * 2) * dst_h <= src_h) : (s *= 2) {}
    return @intCast(s);
}

fn oracle(sw: u32, sh: u32, dw: u32, dh: u32) u32 {
    if (dw == 0 or dh == 0) return 1;
    var best: u32 = 1;
    var s: u64 = 1;
    while (s <= @max(sw, sh)) : (s *= 2) {
        if (@as(u128, s) * dw <= sw and @as(u128, s) * dh <= sh) best = @intCast(s);
    }
    return best;
}

test "sample anchor vectors" {
    const T = std.testing;
    try T.expectEqual(@as(u32, 4), inSampleSize(1000, 500, 100, 100));
    try T.expectEqual(@as(u32, 2), inSampleSize(1000, 500, 100, 200));
    try T.expectEqual(@as(u32, 8), inSampleSize(4000, 3000, 200, 200));
    try T.expectEqual(@as(u32, 1), inSampleSize(100, 100, 200, 200));
    try T.expectEqual(@as(u32, 4), inSampleSize(1920, 1080, 256, 256));
    try T.expectEqual(@as(u32, 1), inSampleSize(1000, 500, 0, 100));
}

test "sample differential vs exhaustive oracle" {
    var prng = std.Random.DefaultPrng.init(1);
    const r = prng.random();
    for (0..20000) |_| {
        const sw = r.intRangeAtMost(u32, 1, 8000);
        const sh = r.intRangeAtMost(u32, 1, 8000);
        const dw = r.intRangeAtMost(u32, 0, 2000);
        const dh = r.intRangeAtMost(u32, 0, 2000);
        try std.testing.expectEqual(oracle(sw, sh, dw, dh), inSampleSize(sw, sh, dw, dh));
    }
}
