//! Size and date text of one row, shared by the file system and picked-folder listings.
const std = @import("std");
const civil = @import("../algo/civil.zig");

/// Same layout in bionic and glibc.
const Tm = extern struct {
    sec: c_int,
    min: c_int,
    hour: c_int,
    mday: c_int,
    mon: c_int,
    year: c_int,
    wday: c_int,
    yday: c_int,
    isdst: c_int,
    gmtoff: c_long,
    zone: ?[*:0]const u8,
};

extern "c" fn localtime_r(time: *const c_long, out: *Tm) ?*Tm;

/// Day in the phone's time zone, with the summer time rule of that day.
fn localDay(mtime_ms: i64) civil.Civil {
    const secs = @divFloor(mtime_ms, 1000);
    // time_t is 32-bit on 32-bit Android: a time it cannot hold keeps its UTC day.
    if (std.math.cast(c_long, secs)) |t| {
        var tm: Tm = undefined;
        if (localtime_r(&t, &tm) != null) {
            const year = std.math.add(i32, tm.year, 1900) catch std.math.maxInt(i32);
            return .{ .year = year, .month = @intCast(tm.mon + 1), .day = @intCast(tm.mday) };
        }
    }
    return civil.civilFromDays(@divFloor(secs, 86400));
}

pub fn format(buf: []u8, size: i64, mtime_ms: i64, is_dir: bool, is_symlink: bool) []const u8 {
    if (is_dir) return if (is_symlink) "LINK -> DIR" else "DIR";
    const bytes: u64 = if (size > 0) @intCast(size) else 0;
    var date: [10]u8 = undefined;
    civil.writeYmd(&date, localDay(mtime_ms));
    if (bytes < 1024) return std.fmt.bufPrint(buf, "{d} B · {s}", .{ bytes, &date }) catch "";
    const units = [_][]const u8{ "KB", "MB", "GB", "TB" };
    var val: u64 = @divFloor(bytes *| 10, 1024);
    var ui: usize = 0;
    while (val >= 10240 and ui + 1 < units.len) : (ui += 1) val = @divFloor(val, 1024);
    return std.fmt.bufPrint(buf, "{d}.{d} {s} · {s}", .{ val / 10, val % 10, units[ui], &date }) catch "";
}

extern "c" fn setenv(name: [*:0]const u8, value: [*:0]const u8, overwrite: c_int) c_int;
extern "c" fn unsetenv(name: [*:0]const u8) c_int;
extern "c" fn tzset() void;

fn expectIn(zone: [*:0]const u8, mtime_ms: i64, size: i64, want: []const u8) !void {
    _ = setenv("TZ", zone, 1);
    tzset();
    defer {
        _ = unsetenv("TZ");
        tzset();
    }
    var buf: [64]u8 = undefined;
    try std.testing.expectEqualStrings(want, format(&buf, size, mtime_ms, false, false));
}

test "row date is the local day, without a sign" {
    // 2026-12-28 20:17:00 UTC is already the 29th in India and still the 28th in New York.
    const t: i64 = 1798489020000;
    try expectIn("UTC0", t, 54, "54 B · 2026-12-28");
    try expectIn("IST-5:30", t, 54, "54 B · 2026-12-29");
    try expectIn("EST5", t, 1536, "1.5 KB · 2026-12-28");
}

test "row date follows summer time" {
    // 22:30 UTC: past midnight in Berlin in July, still the same day in January.
    const berlin = "CET-1CEST,M3.5.0,M10.5.0/3";
    try expectIn(berlin, 1783031400000, 0, "0 B · 2026-07-03");
    try expectIn(berlin, 1767393000000, 0, "0 B · 2026-01-02");
}

test "row date edge values" {
    try expectIn("UTC0", 0, 1023, "1023 B · 1970-01-01");
    try expectIn("UTC0", -1, 1024, "1.0 KB · 1969-12-31");
    try expectIn("EST5", 0, 1048576, "1.0 MB · 1969-12-31");
    var buf: [64]u8 = undefined;
    for ([_]i64{ std.math.maxInt(i64), std.math.minInt(i64) }) |t| {
        try std.testing.expect(std.mem.endsWith(u8, format(&buf, std.math.maxInt(i64), t, false, false), "????-??-??"));
    }
    try std.testing.expectEqualStrings("DIR", format(&buf, 0, 0, true, false));
    try std.testing.expectEqualStrings("LINK -> DIR", format(&buf, 0, 0, true, true));
}
