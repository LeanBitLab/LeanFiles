const std = @import("std");

const k64 = [80]u64{
    0x428a2f98d728ae22, 0x7137449123ef65cd, 0xb5c0fbcfec4d3b2f, 0xe9b5dba58189dbbc,
    0x3956c25bf348b538, 0x59f111f1b605d019, 0x923f82a4af194f9b, 0xab1c5ed5da6d8118,
    0xd807aa98a3030242, 0x12835b0145706fbe, 0x243185be4ee4b28c, 0x550c7dc3d5ffb4e2,
    0x72be5d74f27b896f, 0x80deb1fe3b1696b1, 0x9bdc06a725c71235, 0xc19bf174cf692694,
    0xe49b69c19ef14ad2, 0xefbe4786384f25e3, 0x0fc19dc68b8cd5b5, 0x240ca1cc77ac9c65,
    0x2de92c6f592b0275, 0x4a7484aa6ea6e483, 0x5cb0a9dcbd41fbd4, 0x76f988da831153b5,
    0x983e5152ee66dfab, 0xa831c66d2db43210, 0xb00327c898fb213f, 0xbf597fc7beef0ee4,
    0xc6e00bf33da88fc2, 0xd5a79147930aa725, 0x06ca6351e003826f, 0x142929670a0e6e70,
    0x27b70a8546d22ffc, 0x2e1b21385c26c926, 0x4d2c6dfc5ac42aed, 0x53380d139d95b3df,
    0x650a73548baf63de, 0x766a0abb3c77b2a8, 0x81c2c92e47edaee6, 0x92722c851482353b,
    0xa2bfe8a14cf10364, 0xa81a664bbc423001, 0xc24b8b70d0f89791, 0xc76c51a30654be30,
    0xd192e819d6ef5218, 0xd69906245565a910, 0xf40e35855771202a, 0x106aa07032bbd1b8,
    0x19a4c116b8d2d0c8, 0x1e376c085141ab53, 0x2748774cdf8eeb99, 0x34b0bcb5e19b48a8,
    0x391c0cb3c5c95a63, 0x4ed8aa4ae3418acb, 0x5b9cca4f7763e373, 0x682e6ff3d6b2b8a3,
    0x748f82ee5defb2fc, 0x78a5636f43172f60, 0x84c87814a1f0ab72, 0x8cc702081a6439ec,
    0x90befffa23631e28, 0xa4506cebde82bde9, 0xbef9a3f7b2c67915, 0xc67178f2e372532b,
    0xca273eceea26619c, 0xd186b8c721c0c207, 0xeada7dd6cde0eb1e, 0xf57d4f7fee6ed178,
    0x06f067aa72176fba, 0x0a637dc5a2c898a6, 0x113f9804bef90dae, 0x1b710b35131c471b,
    0x28db77f523047d84, 0x32caab7b40c72493, 0x3c9ebe0a15c9bebc, 0x431d67c49c100d4c,
    0x4cc5d4becb3e42b6, 0x597f299cfc657e2a, 0x5fcb6fab3ad6faec, 0x6c44198c4a475817,
};

const iv512 = [8]u64{
    0x6a09e667f3bcc908, 0xbb67ae8584caa73b, 0x3c6ef372fe94f82b, 0xa54ff53a5f1d36f1,
    0x510e527fade682d1, 0x9b05688c2b3e6c1f, 0x1f83d9abfb41bd6b, 0x5be0cd19137e2179,
};
const iv384 = [8]u64{
    0xcbbb9d5dc1059ed8, 0x629a292a367cd507, 0x9159015a3070dd17, 0x152fecd8f70e5939,
    0x67332667ffc00b31, 0x8eb44a8768581511, 0xdb0c2e0d64f98fa7, 0x47b5481dbefa4fa4,
};
const k32 = [64]u32{
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
};

noinline fn compress256(s: *[8]u32, blk: *const [64]u8) void {
    var w: [64]u32 = undefined;
    for (0..16) |i| w[i] = std.mem.readInt(u32, blk[i * 4 ..][0..4], .big);
    for (16..64) |i| {
        const s0 = std.math.rotr(u32, w[i - 15], 7) ^ std.math.rotr(u32, w[i - 15], 18) ^ (w[i - 15] >> 3);
        const s1 = std.math.rotr(u32, w[i - 2], 17) ^ std.math.rotr(u32, w[i - 2], 19) ^ (w[i - 2] >> 10);
        w[i] = w[i - 16] +% s0 +% w[i - 7] +% s1;
    }
    var v = s.*;
    for (0..64) |i| {
        const s1 = std.math.rotr(u32, v[4], 6) ^ std.math.rotr(u32, v[4], 11) ^ std.math.rotr(u32, v[4], 25);
        const ch = (v[4] & v[5]) ^ ((~v[4]) & v[6]);
        const t1 = v[7] +% s1 +% ch +% k32[i] +% w[i];
        const s0 = std.math.rotr(u32, v[0], 2) ^ std.math.rotr(u32, v[0], 13) ^ std.math.rotr(u32, v[0], 22);
        const maj = (v[0] & v[1]) ^ (v[0] & v[2]) ^ (v[1] & v[2]);
        const prev = v;
        v = .{ t1 +% s0 +% maj, prev[0], prev[1], prev[2], prev[3] +% t1, prev[4], prev[5], prev[6] };
    }
    for (0..8) |i| s[i] +%= v[i];
}

pub const Sha256Ctx = struct {
    st: [8]u32 = .{ 0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19 },
    buf: [64]u8 = undefined,
    used: usize = 0,
    total: u64 = 0,

    pub noinline fn update(self: *Sha256Ctx, p: []const u8) void {
        self.total += p.len;
        var rest = p;
        while (rest.len > 0) {
            const take = @min(rest.len, 64 - self.used);
            @memcpy(self.buf[self.used .. self.used + take], rest[0..take]);
            self.used += take;
            rest = rest[take..];
            if (self.used == 64) { compress256(&self.st, &self.buf); self.used = 0; }
        }
    }

    pub noinline fn final(self: *Sha256Ctx, out: *[32]u8) void {
        self.buf[self.used] = 0x80;
        self.used += 1;
        if (self.used > 56) {
            @memset(self.buf[self.used..64], 0);
            compress256(&self.st, &self.buf);
            self.used = 0;
        }
        @memset(self.buf[self.used..56], 0);
        std.mem.writeInt(u64, self.buf[56..64], self.total * 8, .big);
        compress256(&self.st, &self.buf);
        for (0..8) |i| std.mem.writeInt(u32, out[i * 4 ..][0..4], self.st[i], .big);
    }
};

pub noinline fn sha256Parts(parts: []const []const u8, out: *[32]u8) void {
    var ctx = Sha256Ctx{};
    for (parts) |p| ctx.update(p);
    ctx.final(out);
}

noinline fn compressBlock(s: *[8]u64, blk: *const [128]u8) void {
    var w: [80]u64 = undefined;
    for (0..16) |i| w[i] = std.mem.readInt(u64, blk[i * 8 ..][0..8], .big);
    for (16..80) |i| {
        const s0 = std.math.rotr(u64, w[i - 15], 1) ^ std.math.rotr(u64, w[i - 15], 8) ^ (w[i - 15] >> 7);
        const s1 = std.math.rotr(u64, w[i - 2], 19) ^ std.math.rotr(u64, w[i - 2], 61) ^ (w[i - 2] >> 6);
        w[i] = w[i - 16] +% s0 +% w[i - 7] +% s1;
    }
    var a = s[0];
    var b = s[1];
    var c = s[2];
    var d = s[3];
    var e = s[4];
    var f = s[5];
    var g = s[6];
    var h = s[7];
    for (0..80) |i| {
        const s1 = std.math.rotr(u64, e, 14) ^ std.math.rotr(u64, e, 18) ^ std.math.rotr(u64, e, 41);
        const ch = (e & f) ^ ((~e) & g);
        const t1 = h +% s1 +% ch +% k64[i] +% w[i];
        const s0 = std.math.rotr(u64, a, 28) ^ std.math.rotr(u64, a, 34) ^ std.math.rotr(u64, a, 39);
        const maj = (a & b) ^ (a & c) ^ (b & c);
        const t2 = s0 +% maj;
        h = g;
        g = f;
        f = e;
        e = d +% t1;
        d = c;
        c = b;
        b = a;
        a = t1 +% t2;
    }
    s[0] +%= a;
    s[1] +%= b;
    s[2] +%= c;
    s[3] +%= d;
    s[4] +%= e;
    s[5] +%= f;
    s[6] +%= g;
    s[7] +%= h;
}

pub noinline fn sha512Or384(is_384: bool, data: []const u8, out: []u8) void {
    var st = if (is_384) iv384 else iv512;
    var off: usize = 0;
    while (off + 128 <= data.len) : (off += 128) {
        compressBlock(&st, data[off..][0..128]);
    }
    var tail: [256]u8 = @splat(0);
    const rem = data.len - off;
    if (rem > 0) @memcpy(tail[0..rem], data[off..]);
    tail[rem] = 0x80;
    const blocks: usize = if (rem + 1 + 16 <= 128) 1 else 2;
    const bit_len: u128 = @as(u128, data.len) * 8;
    std.mem.writeInt(u128, tail[blocks * 128 - 16 ..][0..16], bit_len, .big);
    compressBlock(&st, tail[0..128]);
    if (blocks == 2) compressBlock(&st, tail[128..256]);
    const words: usize = if (is_384) 6 else 8;
    for (0..words) |i| std.mem.writeInt(u64, out[i * 8 ..][0..8], st[i], .big);
}

test "compact sha384 and sha512 match std.crypto" {
    const msg = "leanfiles2-pdf-r6-hash-vector-check";
    var exp384: [48]u8 = undefined;
    var got384: [48]u8 = undefined;
    std.crypto.hash.sha2.Sha384.hash(msg, &exp384, .{});
    sha512Or384(true, msg, &got384);
    try std.testing.expectEqualSlices(u8, &exp384, &got384);

    var exp512: [64]u8 = undefined;
    var got512: [64]u8 = undefined;
    std.crypto.hash.sha2.Sha512.hash(msg, &exp512, .{});
    sha512Or384(false, msg, &got512);
    try std.testing.expectEqualSlices(u8, &exp512, &got512);

    var exp256: [32]u8 = undefined;
    var got256: [32]u8 = undefined;
    std.crypto.hash.sha2.Sha256.hash(msg, &exp256, .{});
    sha256Parts(&.{ msg[0..11], msg[11..] }, &got256);
    try std.testing.expectEqualSlices(u8, &exp256, &got256);
}
