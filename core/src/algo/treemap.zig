// Squarified treemap (Bruls/Huizing/van Wijk). Emits rects, no view objects.
// Areas proportional to values; tiles [x,y,w,h] exactly; greedy worst-aspect.
// No allocation, no cap. Caller aggregates to top-N per level before calling.
const std = @import("std");

pub const Rect = struct { x: f64, y: f64, w: f64, h: f64 };

fn worst(vals: []const f64, scale: f64, s: f64, w: f64) f64 {
    var rmax = vals[0] * scale;
    var rmin = rmax;
    for (vals) |v| {
        const a = v * scale;
        rmax = @max(rmax, a);
        rmin = @min(rmin, a);
    }
    return @max((w * w * rmax) / (s * s), (s * s) / (w * w * rmin));
}

/// values must be > 0; out.len >= values.len. Returns count written (0 on bad input).
pub fn squarify(values: []const f64, x: f64, y: f64, w: f64, h: f64, out: []Rect) usize {
    if (values.len == 0 or out.len < values.len or !(w > 0) or !(h > 0)) return 0;
    var total: f64 = 0;
    for (values) |v| {
        if (!(v > 0)) return 0;
        total += v;
    }
    const scale = (w * h) / total;
    const n = values.len;
    var fx = x;
    var fy = y;
    var fw = w;
    var fh = h;
    var i: usize = 0;
    var written: usize = 0;
    while (i < n) {
        const short = @min(fw, fh);
        var s = values[i] * scale;
        var j = i + 1;
        while (j < n) : (j += 1) {
            const cur = worst(values[i..j], scale, s, short);
            const nxt = worst(values[i .. j + 1], scale, s + values[j] * scale, short);
            if (nxt <= cur) s += values[j] * scale else break;
        }
        const t = s / short;
        if (fw <= fh) {
            var cx = fx;
            for (values[i..j]) |v| {
                const rw = (v * scale) / t;
                out[written] = .{ .x = cx, .y = fy, .w = rw, .h = t };
                written += 1;
                cx += rw;
            }
            fy += t;
            fh -= t;
        } else {
            var cy = fy;
            for (values[i..j]) |v| {
                const rh = (v * scale) / t;
                out[written] = .{ .x = fx, .y = cy, .w = t, .h = rh };
                written += 1;
                cy += rh;
            }
            fx += t;
            fw -= t;
        }
        i = j;
    }
    return written;
}

test "treemap fixed vector 6x4" {
    const T = std.testing;
    const vals = [_]f64{ 6, 6, 4, 3, 2, 2, 1 };
    var out: [7]Rect = undefined;
    try T.expectEqual(@as(usize, 7), squarify(&vals, 0, 0, 6, 4, &out));
    const exp = [_]Rect{
        .{ .x = 0, .y = 0, .w = 3, .h = 2 },
        .{ .x = 0, .y = 2, .w = 3, .h = 2 },
        .{ .x = 3, .y = 0, .w = 12.0 / 7.0, .h = 7.0 / 3.0 },
        .{ .x = 33.0 / 7.0, .y = 0, .w = 9.0 / 7.0, .h = 7.0 / 3.0 },
        .{ .x = 3, .y = 7.0 / 3.0, .w = 6.0 / 5.0, .h = 5.0 / 3.0 },
        .{ .x = 21.0 / 5.0, .y = 7.0 / 3.0, .w = 6.0 / 5.0, .h = 5.0 / 3.0 },
        .{ .x = 27.0 / 5.0, .y = 7.0 / 3.0, .w = 3.0 / 5.0, .h = 5.0 / 3.0 },
    };
    for (exp, out) |e, g| {
        try T.expectApproxEqAbs(e.x, g.x, 1e-6);
        try T.expectApproxEqAbs(e.y, g.y, 1e-6);
        try T.expectApproxEqAbs(e.w, g.w, 1e-6);
        try T.expectApproxEqAbs(e.h, g.h, 1e-6);
    }
}

test "treemap area conservation and bounds" {
    var prng = std.Random.DefaultPrng.init(3);
    const r = prng.random();
    var vals: [40]f64 = undefined;
    var out: [40]Rect = undefined;
    for (0..2000) |_| {
        const n = r.intRangeAtMost(usize, 1, 40);
        var total: f64 = 0;
        for (vals[0..n]) |*v| {
            v.* = r.float(f64) * 100 + 0.1;
            total += v.*;
        }
        const W: f64 = 100;
        const H: f64 = 80;
        const cnt = squarify(vals[0..n], 0, 0, W, H, out[0..n]);
        try std.testing.expectEqual(n, cnt);
        var area: f64 = 0;
        for (out[0..n], vals[0..n]) |rc, v| {
            area += rc.w * rc.h;
            try std.testing.expectApproxEqAbs(v / total * W * H, rc.w * rc.h, 1e-6);
            try std.testing.expect(rc.x >= -1e-9 and rc.y >= -1e-9);
            try std.testing.expect(rc.x + rc.w <= W + 1e-9 and rc.y + rc.h <= H + 1e-9);
        }
        try std.testing.expectApproxEqAbs(@as(f64, W * H), area, 1e-6);
    }
}
