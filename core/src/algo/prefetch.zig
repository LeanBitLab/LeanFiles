// Velocity-predictive prefetch window. v and sigma are scroll velocity in
// px/s (NOT rows/s); L is P95 decode latency in s; h is row height in px.
// N = clamp(ceil((v*L + z*sigma*L)/h), 0, cap). z=1.64 is the 95% one-sided
// normal quantile. Output is an integer row count, so assertions are exact.
const std = @import("std");

pub const z95: f64 = 1.64;

pub fn window(v_px_s: f64, sigma_px_s: f64, latency_s: f64, row_h_px: f64, cap: u32) u32 {
    if (!(row_h_px > 0) or !(latency_s >= 0)) return 0;
    const rows = (v_px_s * latency_s + z95 * sigma_px_s * latency_s) / row_h_px;
    if (!(rows > 0)) return 0;
    const capped = @min(@ceil(rows), @as(f64, @floatFromInt(cap)));
    return @intFromFloat(capped);
}

test "prefetch anchor vectors" {
    const T = std.testing;
    try T.expectEqual(@as(u32, 0), window(0, 0, 0.02, 56, 24));
    try T.expectEqual(@as(u32, 2), window(2000, 300, 0.03, 56, 24));
    try T.expectEqual(@as(u32, 7), window(8000, 1000, 0.04, 56, 24));
    try T.expectEqual(@as(u32, 24), window(30000, 5000, 0.05, 56, 24));
    try T.expectEqual(@as(u32, 1), window(500, 100, 0.02, 44, 24));
}

test "prefetch monotonic and clamped" {
    var prev: u32 = 0;
    var v: f64 = 0;
    while (v <= 40000) : (v += 500) {
        const n = window(v, v * 0.1, 0.04, 56, 24);
        try std.testing.expect(n >= prev);
        try std.testing.expect(n <= 24);
        prev = n;
    }
    try std.testing.expectEqual(@as(u32, 0), window(-100, 0, 0.02, 56, 24));
    try std.testing.expectEqual(@as(u32, 0), window(1000, 0, 0.02, 0, 24));
}
