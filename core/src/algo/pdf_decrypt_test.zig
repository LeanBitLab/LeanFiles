const std = @import("std");
const crypto = std.crypto;
const Md5 = crypto.hash.Md5;
const Sha256 = crypto.hash.sha2.Sha256;
const pa = @import("pdf_aes.zig");
const pc = @import("pdf_crypto.zig");
const pd = @import("pdf_decrypt.zig");
const pi = @import("pdf_inspect.zig");

const pdf_pad = [32]u8{
    0x28, 0xBF, 0x4E, 0x5E, 0x4E, 0x75, 0x8A, 0x41,
    0x64, 0x00, 0x4E, 0x56, 0xFF, 0xFA, 0x01, 0x08,
    0x2E, 0x2E, 0x00, 0xB6, 0xD0, 0x68, 0x3E, 0x80,
    0x2F, 0x0C, 0xA9, 0xFE, 0x64, 0x53, 0x69, 0x7A,
};

fn pad32(pw: []const u8) [32]u8 {
    var out: [32]u8 = undefined;
    const n = @min(pw.len, 32);
    if (n > 0) @memcpy(out[0..n], pw[0..n]);
    if (n < 32) @memcpy(out[n..32], pdf_pad[0 .. 32 - n]);
    return out;
}

fn appendHex(alloc: std.mem.Allocator, out: *std.ArrayList(u8), bytes: []const u8) !void {
    const hex = "0123456789ABCDEF";
    try out.append(alloc, '<');
    for (bytes) |b| {
        try out.append(alloc, hex[b >> 4]);
        try out.append(alloc, hex[b & 0x0F]);
    }
    try out.append(alloc, '>');
}

fn encryptAesWithIv(alloc: std.mem.Allocator, key: []const u8, iv: [16]u8, plain: []const u8) ![]u8 {
    const pad_len: usize = 16 - (plain.len % 16);
    const total = plain.len + pad_len;
    const buf = try alloc.alloc(u8, 16 + total);
    @memcpy(buf[0..16], &iv);

    const padded = try alloc.alloc(u8, total);
    defer alloc.free(padded);
    @memcpy(padded[0..plain.len], plain);
    @memset(padded[plain.len..total], @intCast(pad_len));

    pa.cbcEncryptRaw(key, iv, padded, buf[16 .. 16 + total]);
    return buf;
}

fn buildR2Pdf(alloc: std.mem.Allocator, user_pw: []const u8, owner_pw: []const u8) ![]u8 {
    const id0 = "0123456789ABCDEF";
    const p_val: i32 = -4;
    var o_pad = pad32(owner_pw);
    var o_key: [16]u8 = undefined;
    Md5.hash(&o_pad, &o_key, .{});
    var u_pad = pad32(user_pw);
    var o_bytes: [32]u8 = undefined;
    pc.rc4Crypt(o_key[0..5], &u_pad, &o_bytes);

    var h = Md5.init(.{});
    h.update(&u_pad);
    h.update(&o_bytes);
    var pb: [4]u8 = undefined;
    std.mem.writeInt(i32, &pb, p_val, .little);
    h.update(&pb);
    h.update(id0);
    var fkey: [16]u8 = undefined;
    h.final(&fkey);

    var u_bytes: [32]u8 = undefined;
    pc.rc4Crypt(fkey[0..5], &pdf_pad, &u_bytes);

    var obj3_key_h = Md5.init(.{});
    obj3_key_h.update(fkey[0..5]);
    obj3_key_h.update(&[_]u8{ 3, 0, 0, 0, 0 });
    var obj3_key: [16]u8 = undefined;
    obj3_key_h.final(&obj3_key);
    const plain_str = "Bank Statement 2026";
    var enc_str: [plain_str.len]u8 = undefined;
    pc.rc4Crypt(obj3_key[0..10], plain_str, &enc_str);

    var obj4_key_h = Md5.init(.{});
    obj4_key_h.update(fkey[0..5]);
    obj4_key_h.update(&[_]u8{ 4, 0, 0, 0, 0 });
    var obj4_key: [16]u8 = undefined;
    obj4_key_h.final(&obj4_key);
    const plain_stm = "BT (Hello) Tj ET";
    var enc_stm: [plain_stm.len]u8 = undefined;
    pc.rc4Crypt(obj4_key[0..10], plain_stm, &enc_stm);

    var pdf: std.ArrayList(u8) = .empty;
    errdefer pdf.deinit(alloc);
    try pdf.appendSlice(alloc, "%PDF-1.4\n");
    const off1 = pdf.items.len;
    try pdf.appendSlice(alloc, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
    const off2 = pdf.items.len;
    try pdf.appendSlice(alloc, "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");
    const off3 = pdf.items.len;
    try pdf.appendSlice(alloc, "3 0 obj\n<< /Type /Page /Parent 2 0 R /Title ");
    try appendHex(alloc, &pdf, &enc_str);
    try pdf.appendSlice(alloc, " /Contents 4 0 R >>\nendobj\n");
    const off4 = pdf.items.len;
    var hdr4: [64]u8 = undefined;
    try pdf.appendSlice(alloc, try std.fmt.bufPrint(&hdr4, "4 0 obj\n<< /Length {d} >>\nstream\n", .{enc_stm.len}));
    try pdf.appendSlice(alloc, &enc_stm);
    try pdf.appendSlice(alloc, "\nendstream\nendobj\n");
    const off5 = pdf.items.len;
    try pdf.appendSlice(alloc, "5 0 obj\n<< /Filter /Standard /V 1 /R 2 /Length 40 /P -4 /O ");
    try appendHex(alloc, &pdf, &o_bytes);
    try pdf.appendSlice(alloc, " /U ");
    try appendHex(alloc, &pdf, &u_bytes);
    try pdf.appendSlice(alloc, " >>\nendobj\n");
    const xref_off = pdf.items.len;
    var tail: [512]u8 = undefined;
    try pdf.appendSlice(alloc, try std.fmt.bufPrint(&tail,
        "xref\n0 6\n0000000000 65535 f \n{d:0>10} 00000 n \n{d:0>10} 00000 n \n{d:0>10} 00000 n \n{d:0>10} 00000 n \n{d:0>10} 00000 n \ntrailer\n<< /Size 6 /Root 1 0 R /Encrypt 5 0 R /ID [",
        .{ off1, off2, off3, off4, off5 },
    ));
    try appendHex(alloc, &pdf, id0);
    try pdf.append(alloc, ' ');
    try appendHex(alloc, &pdf, id0);
    try pdf.appendSlice(alloc, try std.fmt.bufPrint(&tail, "] >>\nstartxref\n{d}\n%%EOF\n", .{xref_off}));
    return pdf.toOwnedSlice(alloc);
}

fn buildR5Aes256XrefStreamPdf(alloc: std.mem.Allocator, user_pw: []const u8) ![]u8 {
    const file_key: [32]u8 = @splat(0x42);
    const salt_v = [_]u8{ 1, 2, 3, 4, 5, 6, 7, 8 };
    const salt_k = [_]u8{ 9, 10, 11, 12, 13, 14, 15, 16 };
    var u_field: [48]u8 = undefined;
    var uh = Sha256.init(.{});
    uh.update(user_pw);
    uh.update(&salt_v);
    uh.final(u_field[0..32]);
    @memcpy(u_field[32..40], &salt_v);
    @memcpy(u_field[40..48], &salt_k);

    var k_key: [32]u8 = undefined;
    var kh = Sha256.init(.{});
    kh.update(user_pw);
    kh.update(&salt_k);
    kh.final(&k_key);
    var ue_field: [32]u8 = undefined;
    pa.cbcEncryptRaw(&k_key, @as([16]u8, @splat(0)), &file_key, &ue_field);

    const iv: [16]u8 = @splat(0x11);
    const stm_plain = "Account Summary\nBalance: 1234";
    const enc_stm = try encryptAesWithIv(alloc, &file_key, iv, stm_plain);
    defer alloc.free(enc_stm);

    var pdf: std.ArrayList(u8) = .empty;
    errdefer pdf.deinit(alloc);
    try pdf.appendSlice(alloc, "%PDF-1.7\n");
    const off1 = pdf.items.len;
    try pdf.appendSlice(alloc, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
    const off2 = pdf.items.len;
    try pdf.appendSlice(alloc, "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");
    const off3 = pdf.items.len;
    try pdf.appendSlice(alloc, "3 0 obj\n<< /Type /Page /Parent 2 0 R /Contents 4 0 R >>\nendobj\n");
    const off4 = pdf.items.len;
    var hbuf: [256]u8 = undefined;
    try pdf.appendSlice(alloc, try std.fmt.bufPrint(&hbuf, "4 0 obj\n<< /Length {d} >>\nstream\n", .{enc_stm.len}));
    try pdf.appendSlice(alloc, enc_stm);
    try pdf.appendSlice(alloc, "\nendstream\nendobj\n");
    const off5 = pdf.items.len;
    try pdf.appendSlice(alloc, "5 0 obj\n<< /Filter /Standard /V 5 /R 5 /Length 256 /StmF /StdCF /StrF /StdCF /CF << /StdCF << /CFM /AESV3 /Length 32 >> >> /U ");
    try appendHex(alloc, &pdf, &u_field);
    try pdf.appendSlice(alloc, " /UE ");
    try appendHex(alloc, &pdf, &ue_field);
    try pdf.appendSlice(alloc, " /O ");
    try appendHex(alloc, &pdf, &u_field);
    try pdf.appendSlice(alloc, " /OE ");
    try appendHex(alloc, &pdf, &ue_field);
    try pdf.appendSlice(alloc, " /P -4 >>\nendobj\n");

    const off6 = pdf.items.len;
    var xraw: [7 * 5]u8 = @splat(0);
    const offs = [_]usize{ 0, off1, off2, off3, off4, off5, off6 };
    for (offs, 0..) |o, idx| {
        const row = xraw[idx * 5 .. (idx + 1) * 5];
        row[0] = if (idx == 0) 0 else 1;
        std.mem.writeInt(u32, row[1..5], @intCast(o), .big);
    }
    try pdf.appendSlice(alloc, try std.fmt.bufPrint(&hbuf, "6 0 obj\n<< /Type /XRef /Size 7 /W [1 4 0] /Root 1 0 R /Encrypt 5 0 R /Length {d} >>\nstream\n", .{xraw.len}));
    try pdf.appendSlice(alloc, &xraw);
    try pdf.appendSlice(alloc, "\nendstream\nendobj\n");
    try pdf.appendSlice(alloc, try std.fmt.bufPrint(&hbuf, "startxref\n{d}\n%%EOF\n", .{off6}));
    return pdf.toOwnedSlice(alloc);
}

test "inv:PDF-002 decryptPdfBytes unlocks R2 RC4 user and owner passwords and rejects wrong password" {
    const alloc = std.testing.allocator;
    const enc = try buildR2Pdf(alloc, "BANK1234", "OWNER999");
    defer alloc.free(enc);

    try std.testing.expectError(error.ERR_ACCES, pd.decryptPdfBytes(alloc, enc, "WRONG"));

    const dec_user = try pd.decryptPdfBytes(alloc, enc, "BANK1234");
    defer alloc.free(dec_user);
    try std.testing.expect(std.mem.indexOf(u8, dec_user, "BT (Hello) Tj ET") != null);
    try std.testing.expect(std.mem.indexOf(u8, dec_user, "<42616E6B2053746174656D656E742032303236>") != null);
    const info = pi.inspect(dec_user);
    try std.testing.expect(info.valid_header);
    try std.testing.expect(!info.encrypted);
    try std.testing.expectEqual(@as(u32, 1), info.page_hint);

    const dec_owner = try pd.decryptPdfBytes(alloc, enc, "OWNER999");
    defer alloc.free(dec_owner);
    try std.testing.expect(std.mem.indexOf(u8, dec_owner, "BT (Hello) Tj ET") != null);
}

test "inv:PDF-002 decryptPdfBytes unlocks R5 AES-256 XRef-stream PDF and decryptPdfFile wipes password" {
    const alloc = std.testing.allocator;
    const enc = try buildR5Aes256XrefStreamPdf(alloc, "SECRET_STMT");
    defer alloc.free(enc);

    try std.testing.expectError(error.ERR_ACCES, pd.decryptPdfBytes(alloc, enc, "BAD"));
    const dec = try pd.decryptPdfBytes(alloc, enc, "SECRET_STMT");
    defer alloc.free(dec);
    try std.testing.expect(std.mem.indexOf(u8, dec, "Account Summary\nBalance: 1234") != null);
    try std.testing.expect(std.mem.indexOf(u8, dec, "/Length 29") != null);
    try std.testing.expect(!pi.inspect(dec).encrypted);

    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &base_buf)];
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "locked.pdf", .data = enc });
    var p1: [std.fs.max_path_bytes]u8 = undefined;
    var p2: [std.fs.max_path_bytes]u8 = undefined;
    const src_path = try std.fmt.bufPrint(&p1, "{s}/locked.pdf", .{base});
    const dst_path = try std.fmt.bufPrint(&p2, "{s}/unlocked.pdf", .{base});
    var pw_buf = "SECRET_STMT".*;
    const written = try pd.decryptPdfFile(src_path, &pw_buf, dst_path);
    try std.testing.expect(written > 50);
    try std.testing.expect(std.mem.allEqual(u8, &pw_buf, 0));
}
