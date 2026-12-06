//! Pure-Zig 7z varint byte reader and bounded pread helper.
const std = @import("std");
const mod = @import("sevenz_mod.zig");
const CoreError = mod.CoreError;

pub const Reader = struct {
    buf: []const u8,
    pos: usize = 0,

    pub fn rem(self: *const Reader) usize {
        return self.buf.len - self.pos;
    }

    pub fn readByte(self: *Reader) CoreError!u8 {
        if (self.pos >= self.buf.len) return error.ERR_INVALID_ARG;
        const b = self.buf[self.pos];
        self.pos += 1;
        return b;
    }

    pub fn readSlice(self: *Reader, n: usize) CoreError![]const u8 {
        if (n > self.rem()) return error.ERR_INVALID_ARG;
        const s = self.buf[self.pos .. self.pos + n];
        self.pos += n;
        return s;
    }

    pub fn readU32Le(self: *Reader) CoreError!u32 {
        const s = try self.readSlice(4);
        return std.mem.readInt(u32, s[0..4], .little);
    }

    pub fn readU64Le(self: *Reader) CoreError!u64 {
        const s = try self.readSlice(8);
        return std.mem.readInt(u64, s[0..8], .little);
    }

    pub fn readNum(self: *Reader) CoreError!u64 {
        const first = try self.readByte();
        const extra: u4 = @intCast(@clz(~first));
        if (extra == 8) return self.readU64Le();
        const s = try self.readSlice(extra);
        var val: u64 = 0;
        for (s, 0..) |b, i| val |= @as(u64, b) << @intCast(i * 8);
        const mask: u8 = @intCast((@as(u16, 0x80) >> @intCast(extra)) - 1);
        return val | (@as(u64, first & mask) << @intCast(@as(u6, extra) * 8));
    }
};

pub fn preadExact(
    fd: i32,
    buf: []u8,
    offset: u64,
    pread_fn: *const fn (i32, []u8, u64) CoreError!usize,
) CoreError!void {
    var done: usize = 0;
    while (done < buf.len) {
        const n = try pread_fn(fd, buf[done..], offset + done);
        if (n == 0) return error.ERR_INVALID_ARG;
        done += n;
    }
}
