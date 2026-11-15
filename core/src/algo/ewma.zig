// Frame-rate-independent EWMA: alpha = 1 - exp(-dt/tau).
// Two half-steps equal one full step, so 60 Hz and 120 Hz agree.
const std = @import("std");

pub const Ewma = struct {
    tau: f64,
    value: f64 = 0,
    variance: f64 = 0,
    primed: bool = false,

    pub fn alpha(dt: f64, tau: f64) f64 {
        if (!(dt > 0) or !(tau > 0)) return 0;
        return 1 - @exp(-dt / tau);
    }
    /// Returns the smoothed value. First sample primes, it does not lag.
    pub fn update(self: *Ewma, x: f64, dt: f64) f64 {
        if (!self.primed) {
            self.value = x;
            self.variance = 0;
            self.primed = true;
            return self.value;
        }
        const a = alpha(dt, self.tau);
        const d = x - self.value;
        self.value += a * d;
        self.variance = (1 - a) * (self.variance + a * d * d);
        return self.value;
    }
    pub fn sigma(self: *const Ewma) f64 {
        return @sqrt(@max(self.variance, 0));
    }
};

test "ewma alpha vectors" {
    const T = std.testing;
    try T.expectApproxEqAbs(@as(f64, 0.046503045166523), Ewma.alpha(1.0 / 60.0, 0.35), 1e-12);
    try T.expectApproxEqAbs(@as(f64, 0.023528313347757), Ewma.alpha(1.0 / 120.0, 0.35), 1e-12);
    try T.expectApproxEqAbs(@as(f64, 0.248522706924714), Ewma.alpha(0.1, 0.35), 1e-12);
    try T.expectApproxEqAbs(@as(f64, 0.942567380732383), Ewma.alpha(1.0, 0.35), 1e-12);
    try T.expectEqual(@as(f64, 0), Ewma.alpha(0, 0.35));
}

test "ewma split-step invariance" {
    var a = Ewma{ .tau = 0.35 };
    _ = a.update(0, 0.001);
    _ = a.update(100, 0.05);
    _ = a.update(100, 0.05);
    var b = Ewma{ .tau = 0.35 };
    _ = b.update(0, 0.001);
    _ = b.update(100, 0.10);
    try std.testing.expectApproxEqAbs(b.value, a.value, 1e-9);
    try std.testing.expectApproxEqAbs(@as(f64, 24.852270692471), a.value, 1e-9);
}

test "ewma primes on first sample" {
    var e = Ewma{ .tau = 0.35 };
    try std.testing.expectEqual(@as(f64, 42), e.update(42, 0.016));
    try std.testing.expectEqual(@as(f64, 0), e.sigma());
}
