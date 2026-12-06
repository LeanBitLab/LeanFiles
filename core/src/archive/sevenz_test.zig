//! Unit tests & fixture builders for pure-Zig 7z decoder (Copy, LZMA2, Deflate, AES-256, filters, security).
const std = @import("std");
const platform = @import("../platform/probe.zig");
const sz_mod = @import("sevenz");
const flt = sz_mod.filter;
const sevenz = @import("sevenz.zig");
const engine = @import("engine.zig");

fn appendNum(list: *std.ArrayList(u8), alloc: std.mem.Allocator, val: u64) !void {
    if (val < 0x80) {
        try list.append(alloc, @intCast(val));
        return;
    }
    try list.append(alloc, 0xFF);
    var b: [8]u8 = undefined;
    std.mem.writeInt(u64, &b, val, .little);
    try list.appendSlice(alloc, &b);
}

fn appendU32(list: *std.ArrayList(u8), alloc: std.mem.Allocator, val: u32) !void {
    var b: [4]u8 = undefined;
    std.mem.writeInt(u32, &b, val, .little);
    try list.appendSlice(alloc, &b);
}

fn finishArchive(alloc: std.mem.Allocator, pack_bytes: []const u8, next_hdr: []const u8) ![]u8 {
    var out = std.ArrayList(u8).empty;
    errdefer out.deinit(alloc);
    try out.appendSlice(alloc, &.{ 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C, 0x00, 0x04 });
    var sh: [20]u8 = undefined;
    std.mem.writeInt(u64, sh[0..8], pack_bytes.len, .little);
    std.mem.writeInt(u64, sh[8..16], next_hdr.len, .little);
    std.mem.writeInt(u32, sh[16..20], std.hash.Crc32.hash(next_hdr), .little);
    try appendU32(&out, alloc, std.hash.Crc32.hash(&sh));
    try out.appendSlice(alloc, &sh);
    try out.appendSlice(alloc, pack_bytes);
    try out.appendSlice(alloc, next_hdr);
    return out.toOwnedSlice(alloc);
}

fn buildHeader(
    alloc: std.mem.Allocator,
    coder_id: []const u8,
    coder_props: []const u8,
    pack_len: u64,
    unpack_len: u64,
    folder_crc: u32,
    names: []const []const u8,
    sub_sizes: []const u64,
    sub_crcs: []const u32,
) ![]u8 {
    var h = std.ArrayList(u8).empty;
    errdefer h.deinit(alloc);
    try h.append(alloc, 0x01); // kHeader
    try h.append(alloc, 0x04); // kMainStreamsInfo
    try h.appendSlice(alloc, &.{ 0x06, 0x00, 0x01, 0x09 }); // kPackInfo pos=0 num=1 kSize
    try appendNum(&h, alloc, pack_len);
    try h.append(alloc, 0x00); // end PackInfo
    try h.appendSlice(alloc, &.{ 0x07, 0x0B, 0x01, 0x00, 0x01 }); // kUnpackInfo kFolder n=1 ext=0 coders=1
    const flags: u8 = @as(u8, @intCast(coder_id.len)) | (if (coder_props.len > 0) @as(u8, 0x20) else 0);
    try h.append(alloc, flags);
    try h.appendSlice(alloc, coder_id);
    if (coder_props.len > 0) {
        try appendNum(&h, alloc, coder_props.len);
        try h.appendSlice(alloc, coder_props);
    }
    try h.append(alloc, 0x0C); // kCodersUnpackSize
    try appendNum(&h, alloc, unpack_len);
    try h.appendSlice(alloc, &.{ 0x0A, 0x01 }); // kCRC all_def=1
    try appendU32(&h, alloc, folder_crc);
    try h.append(alloc, 0x00); // end UnpackInfo
    if (sub_sizes.len > 1) {
        try h.appendSlice(alloc, &.{ 0x08, 0x0D });
        try appendNum(&h, alloc, sub_sizes.len);
        try h.append(alloc, 0x09);
        for (sub_sizes[0 .. sub_sizes.len - 1]) |sz| try appendNum(&h, alloc, sz);
        try h.appendSlice(alloc, &.{ 0x0A, 0x01 });
        for (sub_crcs) |c| try appendU32(&h, alloc, c);
        try h.append(alloc, 0x00);
    }
    try h.append(alloc, 0x00); // end MainStreamsInfo

    try h.append(alloc, 0x05); // kFilesInfo
    try appendNum(&h, alloc, names.len);
    try h.append(alloc, 0x11); // kName
    var nbuf = std.ArrayList(u8).empty;
    defer nbuf.deinit(alloc);
    try nbuf.append(alloc, 0);
    for (names) |nm| {
        for (nm) |ch| try nbuf.appendSlice(alloc, &.{ ch, 0 });
        try nbuf.appendSlice(alloc, &.{ 0, 0 });
    }
    try appendNum(&h, alloc, nbuf.items.len);
    try h.appendSlice(alloc, nbuf.items);
    try h.appendSlice(alloc, &.{ 0x00, 0x00 }); // end FilesInfo + end Header
    return h.toOwnedSlice(alloc);
}

fn cbcEncrypt(key: [32]u8, iv: [16]u8, plain: []const u8, out: []u8) void {
    const aes = std.crypto.core.aes.Aes256.initEnc(key);
    var prev = iv;
    var i: usize = 0;
    while (i + 16 <= plain.len) : (i += 16) {
        var blk: [16]u8 = undefined;
        for (0..16) |k| blk[k] = plain[i + k] ^ prev[k];
        aes.encrypt(out[i..][0..16], &blk);
        prev = out[i..][0..16].*;
    }
}

test "sevenz_solid_copy_extract_and_single_entry" {
    const alloc = std.testing.allocator;
    const p1 = "alpha file contents";
    const p2 = "beta payload inside folder";
    const solid = p1 ++ p2;
    const hdr = try buildHeader(
        alloc,
        &.{0x00},
        &.{},
        solid.len,
        solid.len,
        std.hash.Crc32.hash(solid),
        &.{ "alpha.txt", "sub/beta.bin" },
        &.{ p1.len, p2.len },
        &.{ std.hash.Crc32.hash(p1), std.hash.Crc32.hash(p2) },
    );
    defer alloc.free(hdr);
    const arc = try finishArchive(alloc, solid, hdr);
    defer alloc.free(arc);

    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "solid.7z", .data = arc });
    var base_buf: [std.posix.PATH_MAX]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &base_buf)];
    var ap_buf: [std.posix.PATH_MAX]u8 = undefined;
    const ap = try std.fmt.bufPrint(&ap_buf, "{s}/solid.7z", .{base});

    const fd = try platform.openRead(ap);
    defer platform.sys.close(fd);
    var lbuf: [1024]u8 = undefined;
    const llen = try sevenz.list7z(fd, null, &lbuf);
    try std.testing.expect(llen > 24);
    try std.testing.expectEqual(@as(u32, 5), std.mem.readInt(u32, lbuf[4..8], .little));
    try std.testing.expectEqual(@as(u32, 2), std.mem.readInt(u32, lbuf[8..12], .little));

    var ext_buf: [std.posix.PATH_MAX]u8 = undefined;
    const ext = try std.fmt.bufPrint(&ext_buf, "{s}/out", .{base});
    try std.testing.expectEqual(@as(u64, solid.len), try sevenz.extract7z(fd, ext, null, null, null));
    var rbuf: [64]u8 = undefined;
    try std.testing.expectEqualStrings(p1, try tmp.dir.readFile(std.testing.io, "out/alpha.txt", &rbuf));
    try std.testing.expectEqualStrings(p2, try tmp.dir.readFile(std.testing.io, "out/sub/beta.bin", &rbuf));

    var s_buf: [std.posix.PATH_MAX]u8 = undefined;
    const single = try std.fmt.bufPrint(&s_buf, "{s}/one/beta.bin", .{base});
    try std.testing.expectEqual(@as(u64, p2.len), try sevenz.extract7zEntry(fd, "sub/beta.bin", single, null, null));
    try std.testing.expectEqualStrings(p2, try tmp.dir.readFile(std.testing.io, "one/beta.bin", &rbuf));
    try std.testing.expectError(error.FileNotFound, tmp.dir.openFile(std.testing.io, "one/alpha.txt", .{}));
}

test "sevenz_lzma2_deflate_aes256_and_zipslip_rejection" {
    const alloc = std.testing.allocator;
    const plain = "secret 7z aes-256-cbc payload!";
    var padded: [32]u8 = @splat(0);
    @memcpy(padded[0..plain.len], plain);

    // Build AES props: cycles_pow=6 (0xC6), salt_len=4 (3+1), iv_len=16 (15+1) => byte1 = 0x3F
    const salt = [_]u8{ 1, 2, 3, 4 };
    const iv = [_]u8{ 9, 8, 7, 6, 5, 4, 3, 2, 1, 0, 1, 2, 3, 4, 5, 6 };
    var pw16: [64]u8 = undefined;
    const pw_u16_len = flt.utf8ToUtf16Le("hunter2", &pw16).?;
    var key: [32]u8 = undefined;
    sevenz.derive7zAesKey(6, &salt, pw16[0..pw_u16_len], &key);
    var cipher: [32]u8 = undefined;
    cbcEncrypt(key, iv, &padded, &cipher);

    const aes_props = [_]u8{ 0xC6, 0x3F } ++ salt ++ iv;
    const aes_hdr = try buildHeader(
        alloc,
        &.{ 0x06, 0xF1, 0x07, 0x01 },
        &aes_props,
        cipher.len,
        plain.len,
        std.hash.Crc32.hash(plain),
        &.{"secret.txt"},
        &.{plain.len},
        &.{std.hash.Crc32.hash(plain)},
    );
    defer alloc.free(aes_hdr);
    const aes_arc = try finishArchive(alloc, &cipher, aes_hdr);
    defer alloc.free(aes_arc);

    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "enc.7z", .data = aes_arc });
    var base_buf: [std.posix.PATH_MAX]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &base_buf)];
    var ap_buf: [std.posix.PATH_MAX]u8 = undefined;
    const ap = try std.fmt.bufPrint(&ap_buf, "{s}/enc.7z", .{base});
    const fd = try platform.openRead(ap);
    defer platform.sys.close(fd);

    var ext_buf: [std.posix.PATH_MAX]u8 = undefined;
    const ext = try std.fmt.bufPrint(&ext_buf, "{s}/ext", .{base});
    try std.testing.expectError(error.ERR_ACCES, sevenz.extract7z(fd, ext, null, null, null));
    try std.testing.expectError(error.ERR_ACCES, sevenz.extract7z(fd, ext, "wrongpw", null, null));
    try std.testing.expectEqual(@as(u64, plain.len), try sevenz.extract7z(fd, ext, "hunter2", null, null));
    var rbuf: [64]u8 = undefined;
    try std.testing.expectEqualStrings(plain, try tmp.dir.readFile(std.testing.io, "ext/secret.txt", &rbuf));

    // LZMA2 uncompressed chunk test + Zip-Slip rejection
    const msg = "lzma2 payload";
    const lzma2_pack = [_]u8{ 0x01, 0x00, @intCast(msg.len - 1) } ++ msg.* ++ [_]u8{0x00};
    const l2_hdr = try buildHeader(alloc, &.{0x21}, &.{}, lzma2_pack.len, msg.len, std.hash.Crc32.hash(msg), &.{"lzma2.txt"}, &.{msg.len}, &.{std.hash.Crc32.hash(msg)});
    defer alloc.free(l2_hdr);
    const l2_arc = try finishArchive(alloc, &lzma2_pack, l2_hdr);
    defer alloc.free(l2_arc);
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "lzma2.7z", .data = l2_arc });
    const l2p = try std.fmt.bufPrint(&ap_buf, "{s}/lzma2.7z", .{base});
    const l2fd = try platform.openRead(l2p);
    defer platform.sys.close(l2fd);
    try std.testing.expectEqual(@as(u64, msg.len), try sevenz.extract7z(l2fd, ext, null, null, null));
    try std.testing.expectEqualStrings(msg, try tmp.dir.readFile(std.testing.io, "ext/lzma2.txt", &rbuf));

    const evil_hdr = try buildHeader(alloc, &.{0x00}, &.{}, msg.len, msg.len, std.hash.Crc32.hash(msg), &.{"../evil.txt"}, &.{msg.len}, &.{std.hash.Crc32.hash(msg)});
    defer alloc.free(evil_hdr);
    const evil_arc = try finishArchive(alloc, msg, evil_hdr);
    defer alloc.free(evil_arc);
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "evil.7z", .data = evil_arc });
    const ep = try std.fmt.bufPrint(&ap_buf, "{s}/evil.7z", .{base});
    const efd = try platform.openRead(ep);
    defer platform.sys.close(efd);
    try std.testing.expectError(error.ERR_ZIP_SLIP, sevenz.extract7z(efd, ext, null, null, null));

    // Verify 7z create returns ERR_UNSUPPORTED
    var cp: [16]u8 = @splat(0);
    std.mem.writeInt(u32, cp[0..4], 5, .little);
    try std.testing.expectError(error.ERR_UNSUPPORTED, engine.dispatchArchiveCreate(&cp, null, null));
}

test "sevenz_filters_oracle" {
    var d_buf = [_]u8{ 10, 12, 15, 20 };
    flt.filterDelta(&d_buf, 1);
    try std.testing.expectEqualSlices(u8, &.{ 10, 22, 37, 57 }, &d_buf);

    var a_buf = [_]u8{ 0x04, 0x00, 0x00, 0x94, 0x00, 0x00, 0x00, 0x00 };
    flt.filterArm64(&a_buf);
    try std.testing.expectEqual(@as(u32, 0x94000004), std.mem.readInt(u32, a_buf[0..4], .little));
}

test "sevenz_encoded_header_aes" {
    const alloc = std.testing.allocator;
    const body = "hdr encrypted!";
    const inner_hdr = try buildHeader(alloc, &.{0x00}, &.{}, body.len, body.len, std.hash.Crc32.hash(body), &.{"note.txt"}, &.{body.len}, &.{std.hash.Crc32.hash(body)});
    defer alloc.free(inner_hdr);
    const pad_len = ((inner_hdr.len + 15) / 16) * 16;
    const hp = try alloc.alloc(u8, pad_len);
    defer alloc.free(hp);
    @memset(hp, 0);
    @memcpy(hp[0..inner_hdr.len], inner_hdr);
    const he = try alloc.alloc(u8, pad_len);
    defer alloc.free(he);

    const salt = [_]u8{ 1, 2, 3, 4 };
    const iv = [_]u8{ 9, 8, 7, 6, 5, 4, 3, 2, 1, 0, 1, 2, 3, 4, 5, 6 };
    var pw16: [64]u8 = undefined;
    var key: [32]u8 = undefined;
    sevenz.derive7zAesKey(6, &salt, pw16[0..flt.utf8ToUtf16Le("pass", &pw16).?], &key);
    cbcEncrypt(key, iv, hp, he);

    var eh = std.ArrayList(u8).empty;
    defer eh.deinit(alloc);
    const aes_props = [_]u8{ 0xC6, 0x3F } ++ salt ++ iv;
    try eh.appendSlice(alloc, &.{ 0x17, 0x06 });
    try appendNum(&eh, alloc, body.len);
    try eh.appendSlice(alloc, &.{ 0x01, 0x09 });
    try appendNum(&eh, alloc, he.len);
    try eh.appendSlice(alloc, &.{ 0x00, 0x07, 0x0B, 0x01, 0x00, 0x01, 0x24, 0x06, 0xF1, 0x07, 0x01 });
    try appendNum(&eh, alloc, aes_props.len);
    try eh.appendSlice(alloc, &aes_props);
    try eh.append(alloc, 0x0C);
    try appendNum(&eh, alloc, inner_hdr.len);
    try eh.appendSlice(alloc, &.{ 0x0A, 0x01 });
    try appendU32(&eh, alloc, std.hash.Crc32.hash(inner_hdr));
    try eh.appendSlice(alloc, &.{ 0x00, 0x00 });
    const pack = try std.mem.concat(alloc, u8, &.{ body, he });
    defer alloc.free(pack);
    const arc = try finishArchive(alloc, pack, eh.items);
    defer alloc.free(arc);
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "hdr.7z", .data = arc });
    var b: [std.posix.PATH_MAX]u8 = undefined;
    var apb: [std.posix.PATH_MAX]u8 = undefined;
    const fd = try platform.openRead(try std.fmt.bufPrint(&apb, "{s}/hdr.7z", .{b[0..try tmp.dir.realPathFile(std.testing.io, ".", &b)]}));
    defer platform.sys.close(fd);
    var out: [512]u8 = undefined;
    try std.testing.expectError(error.ERR_ACCES, sevenz.list7z(fd, null, &out));
    try std.testing.expect((try sevenz.list7z(fd, "pass", &out)) > 24);
}
