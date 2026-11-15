// Analytic critically-damped spring. Closed form -> identical on API 23..37,
// no per-frame integration drift, gesture velocity feeds v0 directly.
//   x(t) = (x0 + (v0 + w*x0)*t) * e^(-w*t),  w = 2*pi/response
// With v0 = 0 and u = w*t:  x/x0 = (1+u)e^-u,  v/(w*x0) = -u*e^-u.
// Since u*e^-u < (1+u)e^-u, position settling implies velocity settling when
// velocity is normalized by w. That is why isSettled scales v by omega.
const std = @import("std");

pub const settle_u_1pct: f64 = 6.6383520680; // (1+u)e^-u = 0.01
pub const settle_u_01pct: f64 = 9.2334134765; // (1+u)e^-u = 0.001

pub const State = struct { x: f64, v: f64 };

pub const Spring = struct {
    response: f64,

    pub fn omega(self: Spring) f64 {
        return 2 * std.math.pi / self.response;
    }
    pub fn at(self: Spring, t: f64, x0: f64, v0: f64) State {
        const w = self.omega();
        const b = v0 + w * x0;
        const e = @exp(-w * @max(t, 0));
        return .{ .x = (x0 + b * t) * e, .v = (b - w * x0 - w * b * t) * e };
    }
    /// Time at which |x| <= eps*|x0| for v0 = 0. eps is RELATIVE to x0.
    /// Deterministic 64-step bisection; returns the settled side (hi) with a
    /// 1e-12 relative guard so reconstructed x cannot land 1 ULP above eps.
    pub fn settleTime(self: Spring, eps: f64) f64 {
        if (!(eps > 0) or !(eps < 1)) return 0;
        var lo: f64 = 0;
        var hi: f64 = 64;
        for (0..64) |_| {
            const mid = (lo + hi) * 0.5;
            if ((1 + mid) * @exp(-mid) > eps) lo = mid else hi = mid;
        }
        return hi * (1 + 1e-12) / self.omega();
    }
};

/// x_tol is in ABSOLUTE position units. Velocity tolerance is omega*x_tol,
/// because |v|/omega has position units. Comparing raw v to x_tol is a
/// dimensional error, not a tolerance question.
pub fn isSettled(s: State, omega: f64, x_tol: f64) bool {
    return @abs(s.x) <= x_tol and @abs(s.v) <= omega * x_tol;
}

test "spring anchor vectors response 0.28" {
    const T = std.testing;
    const sp = Spring{ .response = 0.28 };
    const Case = struct { t: f64, x: f64, v: f64 };
    const cases = [_]Case{
        .{ .t = 0.00, .x = 1.000000000000, .v = 0.000000000000 },
        .{ .t = 0.05, .x = 0.690983335138, .v = -8.198537909137 },
        .{ .t = 0.10, .x = 0.343973990357, .v = -5.339359163237 },
        .{ .t = 0.28, .x = 0.013600931466, .v = -0.263298871481 },
        .{ .t = 0.50, .x = 0.000163793846, .v = -0.003374745183 },
    };
    for (cases) |c| {
        const s = sp.at(c.t, 1, 0);
        try T.expectApproxEqAbs(c.x, s.x, 1e-9);
        try T.expectApproxEqAbs(c.v, s.v, 1e-9);
    }
}

test "spring initial conditions and settle constants" {
    const T = std.testing;
    const sp = Spring{ .response = 0.28 };
    const s0 = sp.at(0, 3.5, -12);
    try T.expectApproxEqAbs(@as(f64, 3.5), s0.x, 1e-12);
    try T.expectApproxEqAbs(@as(f64, -12), s0.v, 1e-12);
    try T.expectApproxEqAbs(settle_u_1pct, sp.settleTime(0.01) * sp.omega(), 1e-6);
    try T.expectApproxEqAbs(settle_u_01pct, sp.settleTime(0.001) * sp.omega(), 1e-6);
    try T.expectApproxEqAbs(@as(f64, 0.2958274328), sp.settleTime(0.01), 1e-9);
    try T.expectApproxEqAbs(@as(f64, 0.4754369455), (Spring{ .response = 0.45 }).settleTime(0.01), 1e-9);
    try T.expect(isSettled(sp.at(sp.settleTime(0.001), 1, 0), sp.omega(), 0.01));
}

test "spring settle guarantee holds across responses and eps" {
    const responses = [_]f64{ 0.05, 0.10, 0.18, 0.28, 0.45, 0.90, 2.0, 5.0 };
    const epses = [_]f64{ 0.2, 0.1, 0.05, 0.01, 0.001, 1e-4, 1e-6, 1e-9 };
    for (responses) |r| {
        const sp = Spring{ .response = r };
        for (epses) |eps| {
            const s = sp.at(sp.settleTime(eps), 1, 0);
            try std.testing.expect(isSettled(s, sp.omega(), eps));
        }
    }
}

test "spring settle scales to pixel units" {
    const sp = Spring{ .response = 0.28 };
    const s = sp.at(sp.settleTime(0.001), 100, 0);
    try std.testing.expect(isSettled(s, sp.omega(), 0.1));
}
