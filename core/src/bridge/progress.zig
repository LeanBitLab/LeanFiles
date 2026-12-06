const std = @import("std");
const platform = @import("../platform/probe.zig");
const holt_mod = @import("../algo/holt.zig");

/// Slot layout read by Kotlin: bytes u64, total u64, rate u64, eta u32, status u32, files u32.
pub const SIZE = 40;
pub const UNKNOWN_ETA: u32 = 0xFFFFFFFF;
const RUNNING: u32 = 2;
const COMPLETED: u32 = 3;
const INTERVAL_NS = 50 * std.time.ns_per_ms;

/// Clears what an earlier request left in the slot. A total of 0 means unknown.
pub fn reset(slot: []u8) void {
    if (slot.len < SIZE) return;
    @memset(slot[0..SIZE], 0);
    std.mem.writeInt(u32, slot[24..28], UNKNOWN_ETA, .little);
}

/// Progress of one archive operation, written at most every 50 ms and once at the end.
pub const Reporter = struct {
    slab: ?[]u8,
    total: u64,
    bytes: u64 = 0,
    files: u32 = 0,
    holt: holt_mod.Holt = .{ .tau_level = 0.35, .tau_trend = 1.0 },
    last_ns: i128 = 0,

    pub noinline fn start(slab: ?[]u8, total: u64) Reporter {
        var self = Reporter{ .slab = slab, .total = total };
        if (slab) |s| reset(s);
        self.last_ns = platform.sys.nanoTimestamp();
        self.write(RUNNING);
        return self;
    }

    pub noinline fn add(self: *Reporter, n: u64) void {
        self.bytes +|= n;
        self.tick();
    }

    pub noinline fn fileDone(self: *Reporter) void {
        self.files +|= 1;
        self.tick();
    }

    pub noinline fn finish(self: *Reporter) void {
        self.write(COMPLETED);
    }

    noinline fn tick(self: *Reporter) void {
        const now = platform.sys.nanoTimestamp();
        if (now - self.last_ns < INTERVAL_NS) return;
        const dt = @as(f64, @floatFromInt(now - self.last_ns)) / std.time.ns_per_s;
        self.holt.update(@floatFromInt(self.bytes), dt);
        self.last_ns = now;
        self.write(RUNNING);
    }

    noinline fn write(self: *Reporter, status: u32) void {
        const s = self.slab orelse return;
        if (s.len < 36) return;
        const shown = if (self.total > 0) @min(self.bytes, self.total) else self.bytes;
        const rate: u64 = if (self.holt.trend > 0) @intFromFloat(self.holt.trend) else 0;
        var eta: u32 = UNKNOWN_ETA;
        if (self.total > 0) {
            if (status == COMPLETED) {
                eta = 0;
            } else {
                const seconds = self.holt.eta(@floatFromInt(self.total - shown));
                // Rounded up: the UI reads 0 as finished.
                if (std.math.isFinite(seconds) and seconds >= 0 and seconds <= 604800) eta = @intFromFloat(@ceil(seconds));
            }
        }
        std.mem.writeInt(u64, s[0..8], shown, .little);
        std.mem.writeInt(u64, s[8..16], self.total, .little);
        std.mem.writeInt(u64, s[16..24], rate, .little);
        std.mem.writeInt(u32, s[24..28], eta, .little);
        std.mem.writeInt(u32, s[28..32], status, .little);
        std.mem.writeInt(u32, s[32..36], self.files, .little);
    }
};

test "inv:BR-003 reporter never shows more than a known total" {
    var slab: [SIZE]u8 = @splat(0xAA);
    var report = Reporter.start(&slab, 10);
    report.add(25);
    report.finish();
    try std.testing.expectEqual(@as(u64, 10), std.mem.readInt(u64, slab[0..8], .little));
    try std.testing.expectEqual(@as(u32, 0), std.mem.readInt(u32, slab[24..28], .little));
}

test "inv:BR-003 less than a second left is not reported as finished" {
    var slab: [SIZE]u8 = @splat(0);
    var report = Reporter.start(&slab, 1000);
    report.holt.trend = 1000;
    report.bytes = 500;
    report.write(RUNNING);
    try std.testing.expectEqual(@as(u32, 1), std.mem.readInt(u32, slab[24..28], .little));
}
