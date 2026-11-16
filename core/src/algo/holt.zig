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

test "oracle_holt_synthetic_stream" {
    // inv:ALGO-008: Oracle validation against synthetic variable-throughput stream
    var h = Holt{ .tau_level = 0.35, .tau_trend = 1.0 };
    const dt = 0.1;
    var total_transferred: f64 = 0;
    const total_bytes: f64 = 100_000_000; // 100 MB

    // Phase 1: 10 MB/s steady rate for 2 seconds (20 ticks of 1 MB each)
    for (0..20) |i| {
        total_transferred += 1_000_000;
        h.update(total_transferred, dt);
        if (i > 0) {
            try std.testing.expect(h.trend > 0);
            const rem = total_bytes - total_transferred;
            const eta_s = h.eta(rem);
            try std.testing.expect(eta_s > 0 and !std.math.isInf(eta_s));
        }
    }
    // Trend should converge close to 10 MB/s (within 5%)
    try std.testing.expectApproxEqRel(@as(f64, 10_000_000), h.trend, 0.05);

    // Phase 2: Complete stall for 3 seconds (30 ticks with 0 bytes transferred)
    for (0..30) |_| {
        h.update(total_transferred, dt);
        try std.testing.expect(h.trend >= 0); // Trend must never drop below 0
        const rem = total_bytes - total_transferred;
        const eta_s = h.eta(rem);
        try std.testing.expect(eta_s >= 0); // ETA must never be negative
    }

    // Phase 3: Resume at 5 MB/s for 2 seconds (20 ticks of 500 KB each)
    for (0..20) |_| {
        total_transferred += 500_000;
        h.update(total_transferred, dt);
        try std.testing.expect(h.trend > 0);
        const rem = total_bytes - total_transferred;
        try std.testing.expect(h.eta(rem) > 0);
    }
    // Trend should adapt toward 5 MB/s
    try std.testing.expect(h.trend > 3_500_000 and h.trend < 6_500_000);
}
