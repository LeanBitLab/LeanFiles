const std = @import("std");
const platform = @import("../platform/probe.zig");
const zip_mod = @import("zip.zig");
const zc = @import("zip_crypto.zig");
const engine = @import("engine.zig");

test "inv:ARC-001 WinZip AE-2 AES-256 ZIP create, list, extract, preview, and ERR_ACCES" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    var base_buf: [std.posix.PATH_MAX]u8 = undefined;
    const base_path = base_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &base_buf)];

    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "a.txt", .data = "secret alpha content for zip encryption" });
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "b.txt", .data = "secret beta content repeated repeated repeated" });

    var p1: [std.posix.PATH_MAX]u8 = undefined;
    var p2: [std.posix.PATH_MAX]u8 = undefined;
    var pz: [std.posix.PATH_MAX]u8 = undefined;
    const f1 = try std.fmt.bufPrint(&p1, "{s}/a.txt", .{base_path});
    const f2 = try std.fmt.bufPrint(&p2, "{s}/b.txt", .{base_path});
    const zp = try std.fmt.bufPrint(&pz, "{s}/locked.zip", .{base_path});

    const items = [_][]const u8{ f1, f2 };
    const total = try zip_mod.createZipWithPassword(&items, zp, 6, "ZIP_PASS_2026", null, null);
    try std.testing.expect(total > 0);

    const zfd = try platform.openRead(zp);
    defer platform.sys.close(zfd);
    var lbuf: [1024]u8 = undefined;
    const llen = try zip_mod.listZip(zfd, &lbuf);
    try std.testing.expect(llen > 24);
    try std.testing.expectEqual(@as(u32, 2), std.mem.readInt(u32, lbuf[8..12], .little));
    // First entry flags must have bit 2 (encrypted = 4) set.
    const nlen = std.mem.readInt(u16, lbuf[24..26], .little);
    const eflags = std.mem.readInt(u32, lbuf[26 + nlen + 24 ..][0..4], .little);
    try std.testing.expect((eflags & 4) != 0);

    var ed: [std.posix.PATH_MAX]u8 = undefined;
    const ext_dir = try std.fmt.bufPrint(&ed, "{s}/ext", .{base_path});
    try tmp.dir.createDir(std.testing.io, "ext", .default_dir);

    try std.testing.expectError(error.ERR_ACCES, zip_mod.extractZipWithPassword(zfd, ext_dir, null, null, null));
    try std.testing.expectError(error.ERR_ACCES, zip_mod.extractZipWithPassword(zfd, ext_dir, "WRONG", null, null));

    const count = try zip_mod.extractZipWithPassword(zfd, ext_dir, "ZIP_PASS_2026", null, null);
    try std.testing.expectEqual(@as(u64, 2), count);

    var rbuf: [128]u8 = undefined;
    try std.testing.expectEqualStrings("secret alpha content for zip encryption", try tmp.dir.readFile(std.testing.io, "ext/a.txt", &rbuf));
    try std.testing.expectEqualStrings("secret beta content repeated repeated repeated", try tmp.dir.readFile(std.testing.io, "ext/b.txt", &rbuf));

    var pv: [std.posix.PATH_MAX]u8 = undefined;
    const pv_path = try std.fmt.bufPrint(&pv, "{s}/pv/b.txt", .{base_path});
    try std.testing.expectError(error.ERR_ACCES, zip_mod.extractZipEntryWithPassword(zfd, "b.txt", pv_path, "WRONG", null));
    const pw_bytes = try zip_mod.extractZipEntryWithPassword(zfd, "b.txt", pv_path, "ZIP_PASS_2026", null);
    try std.testing.expectEqual(@as(u64, 46), pw_bytes);
    try std.testing.expectEqualStrings("secret beta content repeated repeated repeated", try tmp.dir.readFile(std.testing.io, "pv/b.txt", &rbuf));
}

fn buildZipCryptoArchive(alloc: std.mem.Allocator, name: []const u8, plain: []const u8, pw: []const u8) ![]u8 {
    var crc_h = std.hash.Crc32.init();
    crc_h.update(plain);
    const crc = crc_h.final();

    var state = zc.ZipCrypto.init(pw);
    const hdr = [12]u8{ 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, @truncate(crc >> 24) };
    var enc_hdr: [12]u8 = undefined;
    for (hdr, 0..) |b, i| {
        enc_hdr[i] = b ^ state.keystreamByte();
        state.update(b);
    }
    const enc_data = try alloc.alloc(u8, plain.len);
    defer alloc.free(enc_data);
    for (plain, 0..) |b, i| {
        enc_data[i] = b ^ state.keystreamByte();
        state.update(b);
    }

    const comp_sz: u32 = @intCast(12 + plain.len);
    var out: std.ArrayList(u8) = .empty;
    errdefer out.deinit(alloc);
    var lfh: [30]u8 = @splat(0);
    @memcpy(lfh[0..4], &std.zip.local_file_header_sig);
    std.mem.writeInt(u16, lfh[4..6], 20, .little);
    std.mem.writeInt(u16, lfh[6..8], 1, .little);
    std.mem.writeInt(u32, lfh[14..18], crc, .little);
    std.mem.writeInt(u32, lfh[18..22], comp_sz, .little);
    std.mem.writeInt(u32, lfh[22..26], @intCast(plain.len), .little);
    std.mem.writeInt(u16, lfh[26..28], @intCast(name.len), .little);
    try out.appendSlice(alloc, &lfh);
    try out.appendSlice(alloc, name);
    try out.appendSlice(alloc, &enc_hdr);
    try out.appendSlice(alloc, enc_data);

    const cd_off: u32 = @intCast(out.items.len);
    var cdh: [46]u8 = @splat(0);
    @memcpy(cdh[0..4], &std.zip.central_file_header_sig);
    std.mem.writeInt(u16, cdh[4..6], 20, .little);
    std.mem.writeInt(u16, cdh[6..8], 20, .little);
    std.mem.writeInt(u16, cdh[8..10], 1, .little);
    std.mem.writeInt(u32, cdh[16..20], crc, .little);
    std.mem.writeInt(u32, cdh[20..24], comp_sz, .little);
    std.mem.writeInt(u32, cdh[24..28], @intCast(plain.len), .little);
    std.mem.writeInt(u16, cdh[28..30], @intCast(name.len), .little);
    try out.appendSlice(alloc, &cdh);
    try out.appendSlice(alloc, name);

    const cd_len: u32 = @intCast(out.items.len - cd_off);
    var eocd: [22]u8 = @splat(0);
    @memcpy(eocd[0..4], &std.zip.end_record_sig);
    std.mem.writeInt(u16, eocd[8..10], 1, .little);
    std.mem.writeInt(u16, eocd[10..12], 1, .little);
    std.mem.writeInt(u32, eocd[12..16], cd_len, .little);
    std.mem.writeInt(u32, eocd[16..20], cd_off, .little);
    try out.appendSlice(alloc, &eocd);
    return out.toOwnedSlice(alloc);
}

test "inv:ARC-001 ZipCrypto extraction succeeds and rejects wrong password" {
    const alloc = std.testing.allocator;
    const zbytes = try buildZipCryptoArchive(alloc, "legacy.txt", "legacy pkzip payload", "OLD_PW");
    defer alloc.free(zbytes);

    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "legacy.zip", .data = zbytes });
    try tmp.dir.createDir(std.testing.io, "out", .default_dir);

    var base_buf: [std.posix.PATH_MAX]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &base_buf)];
    var zp_b: [std.posix.PATH_MAX]u8 = undefined;
    var out_b: [std.posix.PATH_MAX]u8 = undefined;
    const zp = try std.fmt.bufPrint(&zp_b, "{s}/legacy.zip", .{base});
    const out_dir = try std.fmt.bufPrint(&out_b, "{s}/out", .{base});

    const fd = try platform.openRead(zp);
    defer platform.sys.close(fd);
    try std.testing.expectError(error.ERR_ACCES, zip_mod.extractZipWithPassword(fd, out_dir, "BAD_PW", null, null));
    try std.testing.expectEqual(@as(u64, 1), try zip_mod.extractZipWithPassword(fd, out_dir, "OLD_PW", null, null));

    var rbuf: [64]u8 = undefined;
    try std.testing.expectEqualStrings("legacy pkzip payload", try tmp.dir.readFile(std.testing.io, "out/legacy.txt", &rbuf));
}
