const std = @import("std");
const crypto = std.crypto;
const Md5 = crypto.hash.Md5;
const pc = @import("pdf_crypto.zig");

const pdf_pad = [32]u8{
    0x28, 0xBF, 0x4E, 0x5E, 0x4E, 0x75, 0x8A, 0x41,
    0x64, 0x00, 0x4E, 0x56, 0xFF, 0xFA, 0x01, 0x08,
    0x2E, 0x2E, 0x00, 0xB6, 0xD0, 0x68, 0x3E, 0x80,
    0x2F, 0x0C, 0xA9, 0xFE, 0x64, 0x53, 0x69, 0x7A,
};

pub fn rc4Crypt(key: []const u8, src: []const u8, dst: []u8) void {
    var s: [256]u8 = undefined;
    for (0..256) |i| s[i] = @intCast(i);
    var j: u8 = 0;
    for (0..256) |i| {
        j = j +% s[i] +% key[i % key.len];
        const tmp = s[i];
        s[i] = s[j];
        s[j] = tmp;
    }
    var i: u8 = 0;
    j = 0;
    for (src, 0..) |b, idx| {
        i +%= 1;
        j +%= s[i];
        const tmp = s[i];
        s[i] = s[j];
        s[j] = tmp;
        dst[idx] = b ^ s[@as(u8, s[i] +% s[j])];
    }
}

fn padPassword32(pw: []const u8) [32]u8 {
    var out: [32]u8 = undefined;
    const copy_len = @min(pw.len, 32);
    if (copy_len > 0) @memcpy(out[0..copy_len], pw[0..copy_len]);
    if (copy_len < 32) @memcpy(out[copy_len..32], pdf_pad[0 .. 32 - copy_len]);
    return out;
}

pub fn computeKey(params: pc.EncryptParams, user_pw: []const u8) [16]u8 {
    var padded = padPassword32(user_pw);
    defer crypto.secureZero(u8, &padded);
    var h = Md5.init(.{});
    h.update(&padded);
    h.update(params.o[0..@min(params.o_len, 32)]);
    var p_bytes: [4]u8 = undefined;
    std.mem.writeInt(i32, &p_bytes, params.p, .little);
    h.update(&p_bytes);
    h.update(params.id0);
    if (params.r >= 4 and !params.encrypt_metadata) {
        h.update(&[_]u8{ 0xFF, 0xFF, 0xFF, 0xFF });
    }
    var digest: [16]u8 = undefined;
    h.final(&digest);
    const kl = @min(@max(params.key_bytes, 5), 16);
    if (params.r >= 3) {
        for (0..50) |_| {
            var r_h = Md5.init(.{});
            r_h.update(digest[0..kl]);
            r_h.final(&digest);
        }
    }
    return digest;
}

pub fn verifyUser(params: pc.EncryptParams, key: [16]u8) bool {
    const kl = @min(@max(params.key_bytes, 5), 16);
    if (params.r == 2) {
        if (params.u_len < 32) return false;
        var test_u: [32]u8 = undefined;
        rc4Crypt(key[0..kl], &pdf_pad, &test_u);
        return std.mem.eql(u8, &test_u, params.u[0..32]);
    }
    if (params.u_len < 16) return false;
    var h = Md5.init(.{});
    h.update(&pdf_pad);
    h.update(params.id0);
    var digest: [16]u8 = undefined;
    h.final(&digest);
    var tmp_key: [16]u8 = undefined;
    var i: u8 = 0;
    while (i < 20) : (i += 1) {
        for (0..kl) |k| tmp_key[k] = key[k] ^ i;
        var next: [16]u8 = undefined;
        rc4Crypt(tmp_key[0..kl], &digest, &next);
        digest = next;
    }
    return std.mem.eql(u8, &digest, params.u[0..16]);
}

pub fn recoverUserFromOwner(params: pc.EncryptParams, owner_pw: []const u8) ?[32]u8 {
    if (params.o_len < 32) return null;
    var padded = padPassword32(owner_pw);
    defer crypto.secureZero(u8, &padded);
    var digest: [16]u8 = undefined;
    Md5.hash(&padded, &digest, .{});
    const kl = @min(@max(params.key_bytes, 5), 16);
    if (params.r >= 3) {
        for (0..50) |_| {
            var h = Md5.init(.{});
            h.update(digest[0..kl]);
            h.final(&digest);
        }
    }
    var buf: [32]u8 = params.o[0..32].*;
    if (params.r == 2) {
        var out: [32]u8 = undefined;
        rc4Crypt(digest[0..kl], &buf, &out);
        return out;
    }
    var i: i32 = 19;
    while (i >= 0) : (i -= 1) {
        var tmp_key: [16]u8 = undefined;
        const ib: u8 = @intCast(i);
        for (0..kl) |k| tmp_key[k] = digest[k] ^ ib;
        var next: [32]u8 = undefined;
        rc4Crypt(tmp_key[0..kl], &buf, &next);
        buf = next;
    }
    return buf;
}

pub fn objectKey(ctx: pc.DecryptCtx, obj_num: u32, gen: u16, is_aes: bool, out_len: *usize) [16]u8 {
    var h = Md5.init(.{});
    h.update(ctx.file_key[0..ctx.file_key_len]);
    const o_bytes = [_]u8{
        @truncate(obj_num),
        @truncate(obj_num >> 8),
        @truncate(obj_num >> 16),
        @truncate(gen),
        @truncate(gen >> 8),
    };
    h.update(&o_bytes);
    if (is_aes) h.update("sAlT");
    var digest: [16]u8 = undefined;
    h.final(&digest);
    out_len.* = @min(ctx.file_key_len + 5, 16);
    return digest;
}
