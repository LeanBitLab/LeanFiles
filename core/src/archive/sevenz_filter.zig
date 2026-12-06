//! Pure-Zig 7z filters (BCJ x86, ARM64, Delta) and AES-256-CBC key derivation + decryption.
const std = @import("std");
const mod = @import("sevenz_mod.zig");
const CoreError = mod.CoreError;

pub fn decodeAes256(
    alloc: std.mem.Allocator,
    props: []const u8,
    src: []const u8,
    expected: usize,
    password: ?[]const u8,
    ops: *const mod.HostOps,
) CoreError![]u8 {
    const pw = password orelse return error.ERR_ACCES;
    if (pw.len == 0 or props.len < 1) return error.ERR_ACCES;
    const b0 = props[0];
    const cycles_pow: u6 = @intCast(b0 & 0x3F);
    if (cycles_pow > 24 and cycles_pow != 0x3F) return error.ERR_UNSUPPORTED;
    var salt_len: usize = 0;
    var iv_len: usize = 0;
    var p_off: usize = 1;
    if ((b0 & 0xC0) != 0) {
        if (props.len < 2) return error.ERR_INVALID_ARG;
        salt_len = @as(usize, (b0 >> 7) & 1) + @as(usize, props[1] >> 4);
        iv_len = @as(usize, (b0 >> 6) & 1) + @as(usize, props[1] & 0x0F);
        p_off = 2;
    }
    if (p_off + salt_len + iv_len > props.len or iv_len > 16) return error.ERR_INVALID_ARG;
    const salt = props[p_off .. p_off + salt_len];
    var iv: [16]u8 = @splat(0);
    @memcpy(iv[0..iv_len], props[p_off + salt_len ..][0..iv_len]);

    var pw_u16: [512]u8 = undefined;
    const pw_len = utf8ToUtf16Le(pw, &pw_u16) orelse return error.ERR_INVALID_ARG;
    defer std.crypto.secureZero(u8, &pw_u16);

    var key: [32]u8 = undefined;
    defer std.crypto.secureZero(u8, &key);
    ops.sha256_iter(cycles_pow, salt, pw_u16[0..pw_len], &key);

    const aligned = src.len - (src.len % 16);
    const out = alloc.alloc(u8, aligned) catch return error.ERR_NOSPC;
    ops.aes_cbc_decrypt(&key, iv, src[0..aligned], out);
    if (expected < aligned) {
        const trimmed = alloc.dupe(u8, out[0..expected]) catch {
            alloc.free(out);
            return error.ERR_NOSPC;
        };
        alloc.free(out);
        return trimmed;
    }
    return out;
}

pub fn utf8ToUtf16Le(utf8: []const u8, out: []u8) ?usize {
    var i: usize = 0;
    var off: usize = 0;
    while (i < utf8.len) {
        const b = utf8[i];
        var cp: u21 = b;
        var adv: usize = 1;
        if (b >= 0xF0 and i + 3 < utf8.len) {
            cp = ((@as(u21, b & 7) << 18) | (@as(u21, utf8[i + 1] & 0x3F) << 12) | (@as(u21, utf8[i + 2] & 0x3F) << 6) | (utf8[i + 3] & 0x3F));
            adv = 4;
        } else if (b >= 0xE0 and i + 2 < utf8.len) {
            cp = ((@as(u21, b & 0x0F) << 12) | (@as(u21, utf8[i + 1] & 0x3F) << 6) | (utf8[i + 2] & 0x3F));
            adv = 3;
        } else if (b >= 0xC0 and i + 1 < utf8.len) {
            cp = ((@as(u21, b & 0x1F) << 6) | (utf8[i + 1] & 0x3F));
            adv = 2;
        } else if (b >= 0x80) return null;
        i += adv;
        if (cp < 0x10000) {
            if (off + 2 > out.len) return null;
            std.mem.writeInt(u16, out[off..][0..2], @intCast(cp), .little);
            off += 2;
        } else {
            if (off + 4 > out.len) return null;
            const v = cp - 0x10000;
            std.mem.writeInt(u16, out[off..][0..2], @intCast(0xD800 + (v >> 10)), .little);
            std.mem.writeInt(u16, out[off + 2 ..][0..2], @intCast(0xDC00 + (v & 0x3FF)), .little);
            off += 4;
        }
    }
    return off;
}

pub noinline fn filterDelta(buf: []u8, delta: usize) void {
    if (delta == 0 or buf.len <= delta) return;
    for (delta..buf.len) |i| buf[i] +%= buf[i - delta];
}

pub noinline fn filterBcjX86(buf: []u8) void {
    var i: usize = 0;
    var prev_mask: u32 = 0;
    var prev_pos: usize = 0;
    while (i + 5 <= buf.len) {
        if (buf[i] != 0xE8 and buf[i] != 0xE9) {
            i += 1;
            continue;
        }
        const dist = i - prev_pos;
        prev_pos = i;
        prev_mask = if (dist > 3) 0 else (prev_mask << @intCast(dist)) & 7;
        if ((prev_mask & 1) == 0 and (buf[i + 4] == 0x00 or buf[i + 4] == 0xFF)) {
            const src = std.mem.readInt(u32, buf[i + 1 ..][0..4], .little);
            const dest = src -% @as(u32, @truncate(i + 5));
            std.mem.writeInt(u32, buf[i + 1 ..][0..4], dest, .little);
            i += 5;
            prev_mask |= 1;
        } else {
            i += 1;
            prev_mask |= 1;
        }
    }
}

pub noinline fn filterArm64(buf: []u8) void {
    var i: usize = 0;
    while (i + 4 <= buf.len) : (i += 4) {
        var insn = std.mem.readInt(u32, buf[i..][0..4], .little);
        if ((insn & 0xFC000000) == 0x94000000) {
            const imm = (insn & 0x03FFFFFF) -% @as(u32, @truncate(i >> 2));
            insn = 0x94000000 | (imm & 0x03FFFFFF);
            std.mem.writeInt(u32, buf[i..][0..4], insn, .little);
        }
    }
}
