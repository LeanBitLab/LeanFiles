const std = @import("std");
const crypto = std.crypto;
const platform = @import("../platform/probe.zig");
const v4 = @import("pdf_crypto_v4.zig");
const pa = @import("pdf_aes.zig");
const ps2 = @import("pdf_sha2.zig");

pub const rc4Crypt = v4.rc4Crypt;
pub const CipherAlg = enum { none, rc4, aes128, aes256 };

pub const EncryptParams = struct {
    v: u32 = 0,
    r: u32 = 0,
    key_bytes: usize = 5,
    p: i32 = 0,
    encrypt_metadata: bool = true,
    str_alg: CipherAlg = .none,
    stm_alg: CipherAlg = .none,
    o: [48]u8 = @splat(0),
    o_len: usize = 0,
    u: [48]u8 = @splat(0),
    u_len: usize = 0,
    oe: [32]u8 = @splat(0),
    oe_len: usize = 0,
    ue: [32]u8 = @splat(0),
    ue_len: usize = 0,
    id0: []const u8 = &.{},
};

pub const DecryptCtx = struct {
    file_key: [32]u8 = @splat(0),
    file_key_len: usize = 0,
    v: u32 = 0,
    r: u32 = 0,
    str_alg: CipherAlg = .none,
    stm_alg: CipherAlg = .none,
    encrypt_metadata: bool = true,

    pub fn wipe(self: *DecryptCtx) void {
        crypto.secureZero(u8, &self.file_key);
    }
};

pub noinline fn aesCbcDecryptAlloc(alloc: std.mem.Allocator, key: []const u8, src: []const u8) platform.CoreError![]u8 {
    if (src.len <= 16) return alloc.dupe(u8, &.{}) catch return error.ERR_NOSPC;
    const ct = src[16..];
    const aligned_len = ct.len - (ct.len % 16);
    if (aligned_len == 0) return alloc.dupe(u8, &.{}) catch return error.ERR_NOSPC;
    const out = alloc.alloc(u8, aligned_len) catch return error.ERR_NOSPC;
    errdefer alloc.free(out);
    pa.cbcDecryptRaw(key, src[0..16].*, ct[0..aligned_len], out);
    const pad = out[aligned_len - 1];
    if (pad >= 1 and pad <= 16 and pad <= aligned_len) {
        var valid = true;
        for (out[aligned_len - pad .. aligned_len]) |b| {
            if (b != pad) {
                valid = false;
                break;
            }
        }
        if (valid) {
            return alloc.realloc(out, aligned_len - pad) catch out[0 .. aligned_len - pad];
        }
    }
    return out;
}

noinline fn hashR6(pw_in: []const u8, salt: []const u8, udata: []const u8) [32]u8 {
    const pw = pw_in[0..@min(pw_in.len, 127)];
    var k: [64]u8 = undefined;
    ps2.sha256Parts(&.{ pw, salt, udata }, k[0..32]);
    var k_len: usize = 32;

    var k1_buf: [64 * (127 + 64 + 48)]u8 = undefined;
    var enc_buf: [64 * (127 + 64 + 48)]u8 = undefined;
    defer crypto.secureZero(u8, &k1_buf);
    defer crypto.secureZero(u8, &enc_buf);

    var round: usize = 0;
    while (round < 256) : (round += 1) {
        const unit_len = pw.len + k_len + udata.len;
        const total_len = unit_len * 64;
        var off: usize = 0;
        for (0..64) |_| {
            if (pw.len > 0) @memcpy(k1_buf[off .. off + pw.len], pw);
            off += pw.len;
            @memcpy(k1_buf[off .. off + k_len], k[0..k_len]);
            off += k_len;
            if (udata.len > 0) @memcpy(k1_buf[off .. off + udata.len], udata);
            off += udata.len;
        }
        pa.cbcEncryptRaw(k[0..16], k[16..32].*, k1_buf[0..total_len], enc_buf[0..total_len]);
        const last_byte = enc_buf[total_len - 1];
        const first16 = std.mem.readInt(u128, enc_buf[0..16], .big);
        const rem = first16 % 3;
        if (rem == 0) {
            ps2.sha256Parts(&.{enc_buf[0..total_len]}, k[0..32]);
            k_len = 32;
        } else if (rem == 1) {
            ps2.sha512Or384(true, enc_buf[0..total_len], k[0..48]);
            k_len = 48;
        } else {
            ps2.sha512Or384(false, enc_buf[0..total_len], k[0..64]);
            k_len = 64;
        }
        if (round >= 63 and last_byte <= round - 31) break;
    }
    return k[0..32].*;
}

noinline fn hashR5(pw_in: []const u8, salt: []const u8, udata: []const u8) [32]u8 {
    const pw = pw_in[0..@min(pw_in.len, 127)];
    var out: [32]u8 = undefined;
    ps2.sha256Parts(&.{ pw, salt, udata }, &out);
    return out;
}

noinline fn tryUnlockV5(params: EncryptParams, pw: []const u8) ?[32]u8 {
    if (params.u_len < 48 or params.ue_len < 32) return null;
    const is_r6 = params.r >= 6;
    const u_val = if (is_r6) hashR6(pw, params.u[32..40], &.{}) else hashR5(pw, params.u[32..40], &.{});
    if (std.mem.eql(u8, &u_val, params.u[0..32])) {
        var k_key = if (is_r6) hashR6(pw, params.u[40..48], &.{}) else hashR5(pw, params.u[40..48], &.{});
        defer crypto.secureZero(u8, &k_key);
        var file_key: [32]u8 = undefined;
        pa.cbcDecryptRaw(&k_key, @as([16]u8, @splat(0)), &params.ue, &file_key);
        return file_key;
    }
    if (params.o_len >= 48 and params.oe_len >= 32) {
        const o_val = if (is_r6) hashR6(pw, params.o[32..40], params.u[0..48]) else hashR5(pw, params.o[32..40], params.u[0..48]);
        if (std.mem.eql(u8, &o_val, params.o[0..32])) {
            var k_key = if (is_r6) hashR6(pw, params.o[40..48], params.u[0..48]) else hashR5(pw, params.o[40..48], params.u[0..48]);
            defer crypto.secureZero(u8, &k_key);
            var file_key: [32]u8 = undefined;
            pa.cbcDecryptRaw(&k_key, @as([16]u8, @splat(0)), &params.oe, &file_key);
            return file_key;
        }
    }
    return null;
}

/// Validates `password` (user or owner) against `/Encrypt` params and derives the file key.
pub noinline fn deriveDecryptCtx(params: EncryptParams, password: []const u8) platform.CoreError!DecryptCtx {
    var ctx = DecryptCtx{
        .v = params.v,
        .r = params.r,
        .str_alg = params.str_alg,
        .stm_alg = params.stm_alg,
        .encrypt_metadata = params.encrypt_metadata,
    };
    if (params.v >= 5) {
        ctx.file_key = tryUnlockV5(params, password) orelse return error.ERR_ACCES;
        ctx.file_key_len = 32;
        return ctx;
    }
    if (params.v < 1 or params.v > 4 or params.r < 2 or params.r > 4) return error.ERR_UNSUPPORTED;

    const kl = @min(@max(params.key_bytes, 5), 16);
    var ukey = v4.computeKey(params, password);
    defer crypto.secureZero(u8, &ukey);
    if (v4.verifyUser(params, ukey)) {
        @memcpy(ctx.file_key[0..kl], ukey[0..kl]);
        ctx.file_key_len = kl;
        return ctx;
    }
    if (v4.recoverUserFromOwner(params, password)) |recovered| {
        var rec = recovered;
        defer crypto.secureZero(u8, &rec);
        var okey = v4.computeKey(params, &rec);
        defer crypto.secureZero(u8, &okey);
        if (v4.verifyUser(params, okey)) {
            @memcpy(ctx.file_key[0..kl], okey[0..kl]);
            ctx.file_key_len = kl;
            return ctx;
        }
    }
    return error.ERR_ACCES;
}

pub noinline fn decryptObjectBytes(
    alloc: std.mem.Allocator,
    ctx: DecryptCtx,
    obj_num: u32,
    gen: u16,
    alg: CipherAlg,
    src: []const u8,
) platform.CoreError![]u8 {
    switch (alg) {
        .none => return alloc.dupe(u8, src) catch return error.ERR_NOSPC,
        .rc4 => {
            var key_len: usize = 0;
            var ok = v4.objectKey(ctx, obj_num, gen, false, &key_len);
            defer crypto.secureZero(u8, &ok);
            const out = alloc.alloc(u8, src.len) catch return error.ERR_NOSPC;
            v4.rc4Crypt(ok[0..key_len], src, out);
            return out;
        },
        .aes128 => {
            var key_len: usize = 0;
            var ok = v4.objectKey(ctx, obj_num, gen, true, &key_len);
            defer crypto.secureZero(u8, &ok);
            return aesCbcDecryptAlloc(alloc, ok[0..16], src);
        },
        .aes256 => return aesCbcDecryptAlloc(alloc, ctx.file_key[0..32], src),
    }
}
