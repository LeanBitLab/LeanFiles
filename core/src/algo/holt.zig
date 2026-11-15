// Holt double-exponential smoothing for transfer ETA. Kills the strobing
// 00:03 -> 00:47 -> 00:05 progress string. Trend is units per second.
const std = @import("std");
const Ewma = @import("ewma.zig").Ewma;

pub const Holt = struct {
    tau_level: f64 = 0.35,
    tau_trend: f64 = 1.0,
    level: f64 = 0,
    trend: f64 = 0,
    n: u32 = 0,

    pub fn update(self: *Holt, x: f64, dt: f64) void {
        if (self.n == 0) {
            self.level = x;
            self.trend = 0;
            self.n = 1;
            return;
        }
        if (!(dt > 0)) return;
        if (self.n == 1) {
            self.trend = (x - self.level) / dt;
            self.level = x;
            self.n = 2;
            return;
        }
        const a = Ewma.alpha(dt, self.tau_level);
        const b = Ewma.alpha(dt, self.tau_trend);
        const prev = self.level;
        self.level = a * x + (1 - a) * (prev + self.trend * dt);
        self.trend = b * ((self.level - prev) / dt) + (1 - b) * self.trend;
        self.n += 1;
    }

    /// Seconds to completion. +inf means "no measurable rate yet" -> UI shows --:--.
    pub fn eta(self: *const Holt, remaining: f64) f64 {
        if (!(self.trend > 1e-9)) return std.math.inf(f64);
        return @max(remaining, 0) / self.trend;
    }
};

test "holt locks onto a constant rate" {
    var h = Holt{};
    var i: usize = 0;
    while (i < 10) : (i += 1) h.update(@floatFromInt(i * 10), 0.1);
    try std.testing.expectApproxEqAbs(@as(f64, 90), h.level, 1e-9);
    try std.testing.expectApproxEqAbs(@as(f64, 100), h.trend, 1e-9);
    try std.testing.expectApproxEqAbs(@as(f64, 10), h.eta(1000), 1e-9);
}

test "holt eta is infinite before any rate exists" {
    var h = Holt{};
    h.update(5, 0.1);
    try std.testing.expect(std.math.isInf(h.eta(100)));
    h.update(5, 0.1); // flat: trend 0
    try std.testing.expect(std.math.isInf(h.eta(100)));
}

test "holt survives a stall without going negative" {
    var h = Holt{};
    for (0..8) |i| h.update(@floatFromInt(i * 100), 0.1);
    for (0..8) |_| h.update(700, 0.1);
    try std.testing.expect(h.level >= 0);
    try std.testing.expect(h.eta(1000) >= 0);
}
