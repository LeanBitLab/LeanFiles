// Integer-only civil date math (Hinnant). Replaces java.time/SimpleDateFormat.
// inv:FS-003 adjacent: no allocation, no std.fmt, no locale.
const std = @import("std");

pub const Civil = struct { year: i32, month: u8, day: u8 };

pub fn civilFromDays(z_in: i64) Civil {
    const z = z_in + 719468;
    const era = @divTrunc(if (z >= 0) z else z - 146096, @as(i64, 146097));
    const doe = z - era * 146097;
    const yoe = @divTrunc(doe - @divTrunc(doe, @as(i64, 1460)) +
        @divTrunc(doe, @as(i64, 36524)) - @divTrunc(doe, @as(i64, 146096)), @as(i64, 365));
    const doy = doe - (365 * yoe + @divTrunc(yoe, @as(i64, 4)) - @divTrunc(yoe, @as(i64, 100)));
    const mp = @divTrunc(5 * doy + 2, @as(i64, 153));
    const d = doy - @divTrunc(153 * mp + 2, @as(i64, 5)) + 1;
    const m = mp + (if (mp < 10) @as(i64, 3) else @as(i64, -9));
    const y = yoe + era * 400 + (if (m <= 2) @as(i64, 1) else @as(i64, 0));
    return .{ .year = @intCast(y), .month = @intCast(m), .day = @intCast(d) };
}

pub fn daysFromCivil(c: Civil) i64 {
    const y: i64 = @as(i64, c.year) - (if (c.month <= 2) @as(i64, 1) else @as(i64, 0));
    const era = @divTrunc(if (y >= 0) y else y - 399, @as(i64, 400));
    const yoe = y - era * 400;
    const m: i64 = @intCast(c.month);
    const doy = @divTrunc(153 * (m + (if (m > 2) @as(i64, -3) else @as(i64, 9))) + 2,
        @as(i64, 5)) + @as(i64, c.day) - 1;
    const doe = yoe * 365 + @divTrunc(yoe, @as(i64, 4)) - @divTrunc(yoe, @as(i64, 100)) + doy;
    return era * 146097 + doe - 719468;
}

/// 0 = Sunday .. 6 = Saturday. Floored mod, correct for negative days.
pub fn weekdayFromDays(z: i64) u8 {
    return @intCast(@mod(z + 4, @as(i64, 7)));
}

/// Writes exactly 10 bytes "YYYY-MM-DD". Out-of-range years write "????-??-??"
/// rather than silently truncating. No allocation, no std.fmt.
pub fn writeYmd(buf: []u8, c: Civil) void {
    if (buf.len < 10) return;
    if (c.year < 0 or c.year > 9999) {
        @memcpy(buf[0..10], "????-??-??");
        return;
    }
    const y: u32 = @intCast(c.year);
    buf[0] = '0' + @as(u8, @intCast(y / 1000 % 10));
    buf[1] = '0' + @as(u8, @intCast(y / 100 % 10));
    buf[2] = '0' + @as(u8, @intCast(y / 10 % 10));
    buf[3] = '0' + @as(u8, @intCast(y % 10));
    buf[4] = '-';
    buf[5] = '0' + @as(u8, @intCast(c.month / 10));
    buf[6] = '0' + @as(u8, @intCast(c.month % 10));
    buf[7] = '-';
    buf[8] = '0' + @as(u8, @intCast(c.day / 10));
    buf[9] = '0' + @as(u8, @intCast(c.day % 10));
}

test "civil anchor vectors" {
    const T = std.testing;
    const Case = struct { z: i64, y: i32, m: u8, d: u8, w: u8 };
    const cases = [_]Case{
        .{ .z = -719162, .y = 1, .m = 1, .d = 1, .w = 1 },
        .{ .z = -1, .y = 1969, .m = 12, .d = 31, .w = 3 },
        .{ .z = 0, .y = 1970, .m = 1, .d = 1, .w = 4 },
        .{ .z = 1, .y = 1970, .m = 1, .d = 2, .w = 5 },
        .{ .z = 59, .y = 1970, .m = 3, .d = 1, .w = 0 },
        .{ .z = 60, .y = 1970, .m = 3, .d = 2, .w = 1 },
        .{ .z = 18262, .y = 2020, .m = 1, .d = 1, .w = 3 },
        .{ .z = 19723, .y = 2024, .m = 1, .d = 1, .w = 1 },
        .{ .z = 2932896, .y = 9999, .m = 12, .d = 31, .w = 5 },
    };
    for (cases) |c| {
        const got = civilFromDays(c.z);
        try T.expectEqual(c.y, got.year);
        try T.expectEqual(c.m, got.month);
        try T.expectEqual(c.d, got.day);
        try T.expectEqual(c.w, weekdayFromDays(c.z));
        try T.expectEqual(c.z, daysFromCivil(got));
    }
}

test "civil roundtrip 400k days" {
    var z: i64 = -719162;
    while (z <= 2932896) : (z += 7) {
        try std.testing.expectEqual(z, daysFromCivil(civilFromDays(z)));
    }
}

test "civil writeYmd" {
    var buf: [10]u8 = undefined;
    writeYmd(&buf, civilFromDays(19723));
    try std.testing.expectEqualStrings("2024-01-01", &buf);
    writeYmd(&buf, .{ .year = 12345, .month = 1, .day = 1 });
    try std.testing.expectEqualStrings("????-??-??", &buf);
}
