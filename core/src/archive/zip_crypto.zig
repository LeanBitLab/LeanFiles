//! ZipCrypto (PKZIP traditional) and WinZip AES (AE-1/AE-2) primitives for ZIP archives.
const std = @import("std");
const crypto = std.crypto;
const platform = @import("../platform/probe.zig");
const pa = @import("../algo/pdf_aes.zig");

pub const AesExtraInfo = struct {
    vendor_version: u16,
    strength: u8, // 1=128, 2=192, 3=256
    actual_method: u16,

    pub fn keyLen(self: AesExtraInfo) usize {
        return switch (self.strength) {
            1 => 16,
            2 => 24,
            3 => 32,
            else => 0,
        };
    }

    pub fn saltLen(self: AesExtraInfo) usize {
        return self.keyLen() / 2;
    }
};

pub fn parseAesExtraField(extra: []const u8) ?AesExtraInfo {
    var i: usize = 0;
    while (i + 4 <= extra.len) {
        const tag = std.mem.readInt(u16, extra[i..][0..2], .little);
        const sz = std.mem.readInt(u16, extra[i + 2 ..][0..2], .little);
        i += 4;
        if (i + sz > extra.len) break;
        if (tag == 0x9901 and sz >= 7) {
            const ver = std.mem.readInt(u16, extra[i..][0..2], .little);
            if (extra[i + 2] == 'A' and extra[i + 3] == 'E') {
                const strength = extra[i + 4];
                const actual = std.mem.readInt(u16, extra[i + 5 ..][0..2], .little);
                if (strength >= 1 and strength <= 3 and (ver == 1 or ver == 2)) {
                    return .{ .vendor_version = ver, .strength = strength, .actual_method = actual };
                }
            }
        }
        i += sz;
    }
    return null;
}

const Sha1Ctx = struct {
    st: [5]u32 = .{ 0x67452301, 0xEFCDAB89, 0x98BADCFE, 0x10325476, 0xC3D2E1F0 },
    buf: [64]u8 = undefined,
    used: usize = 0,
    total: u64 = 0,

    noinline fn compress(s: *[5]u32, blk: *const [64]u8) void {
        var w: [80]u32 = undefined;
        for (0..16) |i| w[i] = std.mem.readInt(u32, blk[i * 4 ..][0..4], .big);
        for (16..80) |i| w[i] = std.math.rotl(u32, w[i - 3] ^ w[i - 8] ^ w[i - 14] ^ w[i - 16], 1);
        var v = s.*;
        for (0..80) |i| {
            const f: u32, const k: u32 = switch (i / 20) {
                0 => .{ (v[1] & v[2]) | ((~v[1]) & v[3]), 0x5A827999 },
                1 => .{ v[1] ^ v[2] ^ v[3], 0x6ED9EBA1 },
                2 => .{ (v[1] & v[2]) | (v[1] & v[3]) | (v[2] & v[3]), 0x8F1BBCDC },
                else => .{ v[1] ^ v[2] ^ v[3], 0xCA62C1D6 },
            };
            const temp = std.math.rotl(u32, v[0], 5) +% f +% v[4] +% k +% w[i];
            const prev = v;
            v = .{ temp, prev[0], std.math.rotl(u32, prev[1], 30), prev[2], prev[3] };
        }
        for (0..5) |i| s[i] +%= v[i];
    }

    noinline fn update(self: *Sha1Ctx, data: []const u8) void {
        self.total += data.len;
        var rest = data;
        while (rest.len > 0) {
            const take = @min(rest.len, 64 - self.used);
            @memcpy(self.buf[self.used .. self.used + take], rest[0..take]);
            self.used += take;
            rest = rest[take..];
            if (self.used == 64) {
                compress(&self.st, &self.buf);
                self.used = 0;
            }
        }
    }

    noinline fn final(self: *Sha1Ctx, out: *[20]u8) void {
        self.buf[self.used] = 0x80;
        self.used += 1;
        if (self.used > 56) {
            @memset(self.buf[self.used..64], 0);
            compress(&self.st, &self.buf);
            self.used = 0;
        }
        @memset(self.buf[self.used..56], 0);
        std.mem.writeInt(u64, self.buf[56..64], self.total * 8, .big);
        compress(&self.st, &self.buf);
        for (0..5) |i| std.mem.writeInt(u32, out[i * 4 ..][0..4], self.st[i], .big);
    }
};

pub const HmacSha1 = struct {
    inner: Sha1Ctx,
    opad: [64]u8,

    pub noinline fn init(key: []const u8) HmacSha1 {
        var kblock: [64]u8 = @splat(0);
        if (key.len > 64) {
            var h = Sha1Ctx{};
            h.update(key);
            var digest: [20]u8 = undefined;
            h.final(&digest);
            @memcpy(kblock[0..20], &digest);
            crypto.secureZero(u8, &digest);
        } else {
            @memcpy(kblock[0..key.len], key);
        }
        var ipad: [64]u8 = undefined;
        var opad: [64]u8 = undefined;
        for (0..64) |i| {
            ipad[i] = kblock[i] ^ 0x36;
            opad[i] = kblock[i] ^ 0x5C;
        }
        crypto.secureZero(u8, &kblock);
        var inner = Sha1Ctx{};
        inner.update(&ipad);
        crypto.secureZero(u8, &ipad);
        return .{ .inner = inner, .opad = opad };
    }

    pub fn update(self: *HmacSha1, data: []const u8) void {
        self.inner.update(data);
    }

    pub noinline fn final(self: *HmacSha1, out: *[20]u8) void {
        var inner_hash: [20]u8 = undefined;
        self.inner.final(&inner_hash);
        var outer = Sha1Ctx{};
        outer.update(&self.opad);
        outer.update(&inner_hash);
        outer.final(out);
        crypto.secureZero(u8, &self.opad);
        crypto.secureZero(u8, &inner_hash);
    }
};

pub noinline fn pbkdf2HmacSha1(pw: []const u8, salt: []const u8, iterations: u32, out: []u8) void {
    var block_idx: u32 = 1;
    var off: usize = 0;
    while (off < out.len) : (block_idx += 1) {
        var be_idx: [4]u8 = undefined;
        std.mem.writeInt(u32, &be_idx, block_idx, .big);
        var h = HmacSha1.init(pw);
        h.update(salt);
        h.update(&be_idx);
        var u: [20]u8 = undefined;
        h.final(&u);
        var acc = u;
        var it: u32 = 1;
        while (it < iterations) : (it += 1) {
            var h2 = HmacSha1.init(pw);
            h2.update(&u);
            h2.final(&u);
            for (0..20) |k| acc[k] ^= u[k];
        }
        const take = @min(20, out.len - off);
        @memcpy(out[off .. off + take], acc[0..take]);
        off += take;
    }
}

/// WinZip AES-CTR XOR using 16-byte little-endian counter starting at 1.
pub noinline fn aesCtrXor(key: []const u8, src: []const u8, dst: []u8) void {
    aesCtrXorAt(key, 0, src, dst);
}

/// Same as `aesCtrXor` for a chunk that starts `byte_off` bytes into the stream, so a long
/// stream can be processed in pieces of any size. `src` and `dst` may be the same slice.
pub noinline fn aesCtrXorAt(key: []const u8, byte_off: u64, src: []const u8, dst: []u8) void {
    var rk: [240]u8 = undefined;
    defer crypto.secureZero(u8, &rk);
    const nr = pa.expandKey(key, &rk);
    var counter: [16]u8 = @splat(0);
    var off: usize = 0;
    while (off < src.len) {
        const at = byte_off + off;
        std.mem.writeInt(u64, counter[0..8], at / 16 + 1, .little);
        var ks: [16]u8 = undefined;
        pa.encryptBlock(&rk, nr, &counter, &ks);
        const skip: usize = @intCast(at % 16);
        const take = @min(16 - skip, src.len - off);
        for (0..take) |i| dst[off + i] = src[off + i] ^ ks[skip + i];
        off += take;
    }
}

pub const ZipCrypto = struct {
    k0: u32 = 0x12345678,
    k1: u32 = 0x23456789,
    k2: u32 = 0x34567890,

    fn crcStep(crc: u32, b: u8) u32 {
        var c = crc ^ b;
        for (0..8) |_| c = if ((c & 1) != 0) (c >> 1) ^ 0xEDB88320 else c >> 1;
        return c;
    }

    pub fn update(self: *ZipCrypto, b: u8) void {
        self.k0 = crcStep(self.k0, b);
        self.k1 = (self.k1 +% (self.k0 & 0xFF)) *% 134775813 +% 1;
        self.k2 = crcStep(self.k2, @truncate(self.k1 >> 24));
    }

    pub fn keystreamByte(self: *const ZipCrypto) u8 {
        const temp: u16 = @truncate((self.k2 & 0xFFFF) | 2);
        return @truncate((@as(u32, temp) *% (@as(u32, temp) ^ 1)) >> 8);
    }

    pub noinline fn init(password: []const u8) ZipCrypto {
        var z = ZipCrypto{};
        for (password) |b| z.update(b);
        return z;
    }

    pub noinline fn decryptSlice(self: *ZipCrypto, data: []u8) void {
        for (data) |*b| {
            const p = b.* ^ self.keystreamByte();
            self.update(p);
            b.* = p;
        }
    }
};

pub fn randomBytes(dst: []u8) platform.CoreError!void {
    const fd = platform.openRead("/dev/urandom") catch return error.ERR_IO;
    defer platform.sys.close(fd);
    var off: usize = 0;
    while (off < dst.len) {
        const n = platform.sys.read(fd, dst[off..]) catch return error.ERR_IO;
        if (n == 0) return error.ERR_IO;
        off += n;
    }
}

test "RFC 6070 PBKDF2-HMAC-SHA1 and AES-CTR/ZipCrypto roundtrip" {
    var dk: [20]u8 = undefined;
    pbkdf2HmacSha1("password", "salt", 1, &dk);
    const exp1 = [_]u8{
        0x0c, 0x60, 0xc8, 0x0f, 0x96, 0x1f, 0x0e, 0x71, 0xf3, 0xa9,
        0xb5, 0x24, 0xaf, 0x60, 0x12, 0x06, 0x2f, 0xe0, 0x37, 0xa6,
    };
    try std.testing.expectEqualSlices(u8, &exp1, &dk);

    const msg = "leanfiles2-zip-encryption-check";
    var ct: [msg.len]u8 = undefined;
    var pt: [msg.len]u8 = undefined;
    const aes_key: [32]u8 = @splat(0x5A);
    aesCtrXor(&aes_key, msg, &ct);
    aesCtrXor(&aes_key, &ct, &pt);
    try std.testing.expectEqualSlices(u8, msg, &pt);
}
