//! Encrypted ZIP entry read/decrypt (ZipCrypto & WinZip AES) and WinZip AE-2 encrypt helpers.
const std = @import("std");
const platform = @import("../platform/probe.zig");
const progress = @import("../bridge/progress.zig");
const zc = @import("zip_crypto.zig");

pub const CdEntry = struct {
    header_zip_offset: u64,
    file_offset: u64,
    filename_len: u16,
    extra_len: u16,
    crc32: u32,
    compressed_size: u64,
    uncompressed_size: u64,
    compression_method: std.zip.CompressionMethod,
    encrypted: bool,
};

pub const ZipCdIter = struct {
    input: *std.Io.File.Reader,
    cd_record_count: u64,
    cd_zip_offset: u64,
    cd_record_index: u64 = 0,
    cd_record_offset: u64 = 0,

    pub fn init(input: *std.Io.File.Reader) !ZipCdIter {
        const end = try std.zip.EndRecord.findFile(input);
        if (!end.need_zip64()) {
            return .{ .input = input, .cd_record_count = end.record_count_total, .cd_zip_offset = end.central_directory_offset };
        }
        const stream_len = try input.getSize();
        const loc_off = @as(u64, end.comment_len) + @sizeOf(std.zip.EndRecord) + @sizeOf(std.zip.EndLocator64);
        if (loc_off > stream_len) return error.ZipTruncated;
        try input.seekTo(stream_len - loc_off);
        const loc = try input.interface.takeStruct(std.zip.EndLocator64, .little);
        if (!std.mem.eql(u8, &loc.signature, &std.zip.end_locator64_sig)) return error.ZipBadLocatorSig;
        try input.seekTo(loc.record_file_offset);
        const r64 = try input.interface.takeStruct(std.zip.EndRecord64, .little);
        if (!std.mem.eql(u8, &r64.signature, &std.zip.end_record64_sig)) return error.ZipBadEndRecord64Sig;
        return .{ .input = input, .cd_record_count = r64.record_count_total, .cd_zip_offset = r64.central_directory_offset };
    }

    pub fn next(self: *ZipCdIter) !?CdEntry {
        if (self.cd_record_index >= self.cd_record_count) return null;
        const off = self.cd_zip_offset + self.cd_record_offset;
        try self.input.seekTo(off);
        const h = try self.input.interface.takeStruct(std.zip.CentralDirectoryFileHeader, .little);
        if (!std.mem.eql(u8, &h.signature, &std.zip.central_file_header_sig)) return error.ZipBadCdOffset;
        self.cd_record_index += 1;
        self.cd_record_offset += @sizeOf(std.zip.CentralDirectoryFileHeader) + h.filename_len + h.extra_len + h.comment_len;
        var uncomp: u64 = h.uncompressed_size;
        var comp: u64 = h.compressed_size;
        var local_off: u64 = h.local_file_header_offset;
        const big = std.math.maxInt(u32);
        if ((uncomp == big or comp == big or local_off == big) and h.extra_len >= 4) {
            // ZIP64: the real values are in extra field 1, in this order, for each field that is 0xFFFFFFFF.
            try self.input.seekTo(off + @sizeOf(std.zip.CentralDirectoryFileHeader) + h.filename_len);
            const r = &self.input.interface;
            var left: usize = h.extra_len;
            while (left >= 4) {
                const id = try r.takeInt(u16, .little);
                var size: usize = try r.takeInt(u16, .little);
                left -= 4;
                if (size > left) return error.ZipBadCdOffset;
                left -= size;
                if (id != 1) {
                    try r.discardAll(size);
                    continue;
                }
                if (uncomp == big and size >= 8) {
                    uncomp = try r.takeInt(u64, .little);
                    size -= 8;
                }
                if (comp == big and size >= 8) {
                    comp = try r.takeInt(u64, .little);
                    size -= 8;
                }
                if (local_off == big and size >= 8) local_off = try r.takeInt(u64, .little);
                break;
            }
        }
        return .{
            .header_zip_offset = off,
            .file_offset = local_off,
            .filename_len = h.filename_len,
            .extra_len = h.extra_len,
            .crc32 = h.crc32,
            .compressed_size = comp,
            .uncompressed_size = uncomp,
            .compression_method = h.compression_method,
            .encrypted = h.flags.encrypted,
        };
    }
};

pub fn writeEncryptedEntryToFd(
    file: anytype,
    entry: anytype,
    loc: std.zip.LocalFileHeader,
    local_hdr_off: u64,
    data_offset: u64,
    out_fd: platform.sys.fd_t,
    password: ?[]const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    report: ?*progress.Reporter,
) platform.CoreError!u64 {
    const pw = password orelse return error.ERR_ACCES;
    if (pw.len == 0) return error.ERR_ACCES;
    if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;

    const method_raw = @intFromEnum(entry.compression_method);
    if (method_raw == 99) {
        return decryptWinZipAesToFd(file, entry, loc, local_hdr_off, data_offset, out_fd, pw, cancel_flag, report);
    }
    return decryptZipCryptoToFd(file, entry, loc, data_offset, out_fd, pw, cancel_flag, report);
}

fn findAesExtra(file: anytype, entry: anytype, loc: std.zip.LocalFileHeader, local_hdr_off: u64) platform.CoreError!zc.AesExtraInfo {
    var extra_buf: [512]u8 = undefined;
    if (loc.extra_len > 0 and loc.extra_len <= extra_buf.len) {
        file.seekTo(local_hdr_off + @sizeOf(std.zip.LocalFileHeader) + loc.filename_len) catch return error.ERR_IO;
        file.interface.readSliceAll(extra_buf[0..loc.extra_len]) catch return error.ERR_IO;
        if (zc.parseAesExtraField(extra_buf[0..loc.extra_len])) |info| return info;
    }
    file.seekTo(entry.header_zip_offset) catch return error.ERR_IO;
    const cdh = file.interface.takeStruct(std.zip.CentralDirectoryFileHeader, .little) catch return error.ERR_IO;
    if (cdh.extra_len > 0 and cdh.extra_len <= extra_buf.len) {
        file.seekTo(entry.header_zip_offset + @sizeOf(std.zip.CentralDirectoryFileHeader) + cdh.filename_len) catch return error.ERR_IO;
        file.interface.readSliceAll(extra_buf[0..cdh.extra_len]) catch return error.ERR_IO;
        if (zc.parseAesExtraField(extra_buf[0..cdh.extra_len])) |info| return info;
    }
    return error.ERR_UNSUPPORTED;
}

fn decryptWinZipAesToFd(
    file: anytype,
    entry: anytype,
    loc: std.zip.LocalFileHeader,
    local_hdr_off: u64,
    data_offset: u64,
    out_fd: platform.sys.fd_t,
    pw: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    report: ?*progress.Reporter,
) platform.CoreError!u64 {
    const info = try findAesExtra(file, entry, loc, local_hdr_off);
    const salt_len = info.saltLen();
    const key_len = info.keyLen();
    if (entry.compressed_size < salt_len + 12) return error.ERR_INVALID_ARG;
    const ct_len: u64 = entry.compressed_size - salt_len - 12;

    file.seekTo(data_offset) catch return error.ERR_IO;
    var salt_and_ver: [18]u8 = undefined;
    file.interface.readSliceAll(salt_and_ver[0 .. salt_len + 2]) catch return error.ERR_IO;

    var dk: [66]u8 = undefined;
    defer std.crypto.secureZero(u8, &dk);
    zc.pbkdf2HmacSha1(pw, salt_and_ver[0..salt_len], 1000, dk[0 .. 2 * key_len + 2]);
    if (!std.crypto.timing_safe.eql([2]u8, dk[2 * key_len ..][0..2].*, salt_and_ver[salt_len..][0..2].*)) {
        return error.ERR_ACCES;
    }

    // Authenticate the whole body before writing any of it.
    var chunk: [4096]u8 = undefined;
    var mac = zc.HmacSha1.init(dk[key_len .. 2 * key_len]);
    var left = ct_len;
    while (left > 0) {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        const n: usize = @intCast(@min(left, chunk.len));
        file.interface.readSliceAll(chunk[0..n]) catch return error.ERR_IO;
        mac.update(chunk[0..n]);
        left -= n;
    }
    var auth_tag: [10]u8 = undefined;
    file.interface.readSliceAll(&auth_tag) catch return error.ERR_IO;
    var mac_out: [20]u8 = undefined;
    mac.final(&mac_out);
    if (!std.crypto.timing_safe.eql([10]u8, mac_out[0..10].*, auth_tag)) return error.ERR_ACCES;

    file.seekTo(data_offset + salt_len + 2) catch return error.ERR_IO;
    var key: [32]u8 = @splat(0);
    defer std.crypto.secureZero(u8, &key);
    @memcpy(key[0..key_len], dk[0..key_len]);
    var in_buf: [4096]u8 = undefined;
    var dec = DecryptReader.init(&file.interface, ct_len, .{ .aes = .{ .key = key, .len = key_len } }, &in_buf);
    var crc = std.hash.Crc32.init();
    const written = try drainToFd(&dec.interface, info.actual_method, entry.uncompressed_size, out_fd, cancel_flag, report, &crc);
    if (info.vendor_version == 1 and crc.final() != entry.crc32) return error.ERR_ACCES;
    return written;
}

fn decryptZipCryptoToFd(
    file: anytype,
    entry: anytype,
    loc: std.zip.LocalFileHeader,
    data_offset: u64,
    out_fd: platform.sys.fd_t,
    pw: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    report: ?*progress.Reporter,
) platform.CoreError!u64 {
    if (entry.compressed_size < 12) return error.ERR_INVALID_ARG;
    const ct_len: u64 = entry.compressed_size - 12;

    file.seekTo(data_offset) catch return error.ERR_IO;
    var hdr: [12]u8 = undefined;
    file.interface.readSliceAll(&hdr) catch return error.ERR_IO;
    var state = zc.ZipCrypto.init(pw);
    state.decryptSlice(&hdr);

    const has_dd = (@as(u16, @bitCast(loc.flags)) & 8) != 0;
    const expected_check: u8 = if (has_dd) @truncate(loc.last_modification_time >> 8) else @truncate(entry.crc32 >> 24);
    if (hdr[11] != expected_check) return error.ERR_ACCES;

    var in_buf: [4096]u8 = undefined;
    var dec = DecryptReader.init(&file.interface, ct_len, .{ .zipcrypto = state }, &in_buf);
    var crc = std.hash.Crc32.init();
    const written = try drainToFd(&dec.interface, @intFromEnum(entry.compression_method), entry.uncompressed_size, out_fd, cancel_flag, report, &crc);
    if (crc.final() != entry.crc32) return error.ERR_ACCES;
    return written;
}

/// Decrypts an entry body as it is read, so memory does not depend on the entry size.
const DecryptReader = struct {
    interface: std.Io.Reader,
    src: *std.Io.Reader,
    remaining: u64,
    done: u64 = 0,
    cipher: Cipher,
    scratch: [4096]u8 = undefined,

    const Cipher = union(enum) {
        aes: struct { key: [32]u8, len: usize },
        zipcrypto: zc.ZipCrypto,
    };

    fn init(src: *std.Io.Reader, len: u64, cipher: Cipher, buffer: []u8) DecryptReader {
        return .{
            .interface = .{ .vtable = &.{ .stream = stream }, .buffer = buffer, .seek = 0, .end = 0 },
            .src = src,
            .remaining = len,
            .cipher = cipher,
        };
    }

    fn stream(r: *std.Io.Reader, w: *std.Io.Writer, limit: std.Io.Limit) std.Io.Reader.StreamError!usize {
        const self: *DecryptReader = @alignCast(@fieldParentPtr("interface", r));
        if (self.remaining == 0) return error.EndOfStream;
        const n: usize = @intCast(@min(@min(self.scratch.len, self.remaining), @intFromEnum(limit)));
        if (n == 0) return 0;
        const part = self.scratch[0..n];
        self.src.readSliceAll(part) catch return error.ReadFailed;
        switch (self.cipher) {
            .aes => |a| zc.aesCtrXorAt(a.key[0..a.len], self.done, part, part),
            .zipcrypto => |*s| s.decryptSlice(part),
        }
        try w.writeAll(part);
        self.done += n;
        self.remaining -= n;
        return n;
    }
};

/// Copies a decrypted body to `out_fd`, inflating it when the method is deflate.
fn drainToFd(
    reader: *std.Io.Reader,
    method: u16,
    expected: u64,
    out_fd: platform.sys.fd_t,
    cancel_flag: ?*const std.atomic.Value(bool),
    report: ?*progress.Reporter,
    crc: *std.hash.Crc32,
) platform.CoreError!u64 {
    var window: [std.compress.flate.max_window_len]u8 = undefined;
    var inflate: std.compress.flate.Decompress = undefined;
    if (method == 8) inflate = std.compress.flate.Decompress.init(reader, .raw, &window) else if (method != 0) return error.ERR_UNSUPPORTED;
    const src: *std.Io.Reader = if (method == 8) &inflate.reader else reader;
    var chunk: [65536]u8 = undefined;
    var written: u64 = 0;
    while (true) {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        const n = src.readSliceShort(&chunk) catch return error.ERR_ACCES;
        if (n == 0) break;
        if (n > expected - written) return error.ERR_IO;
        platform.sys.writeAll(out_fd, chunk[0..n]) catch |e| return platform.mapOpenError(e);
        crc.update(chunk[0..n]);
        written += n;
        if (report) |r| r.add(n);
    }
    if (written != expected) return error.ERR_IO;
    return written;
}

pub fn buildAe2Extra(actual_method: u16) [11]u8 {
    var ex: [11]u8 = undefined;
    std.mem.writeInt(u16, ex[0..2], 0x9901, .little);
    std.mem.writeInt(u16, ex[2..4], 7, .little);
    std.mem.writeInt(u16, ex[4..6], 2, .little); // AE-2
    ex[6] = 'A';
    ex[7] = 'E';
    ex[8] = 3; // 256-bit
    std.mem.writeInt(u16, ex[9..11], actual_method, .little);
    return ex;
}

/// Encrypts a stored entry body in place, in chunks. The file holds 18 free bytes at `start`
/// followed by `data_len` bytes of body; this fills the 18 (salt and check value), encrypts
/// the body and appends the 10-byte tag. `fd` is write-only, so `read_fd` reads the same file.

pub fn encryptFdRegion(fd: platform.sys.fd_t, read_fd: platform.sys.fd_t, start: u64, data_len: u64, password: []const u8, buf: []u8) platform.CoreError!void {
    var head: [18]u8 = undefined;
    try zc.randomBytes(head[0..16]);
    var dk: [66]u8 = undefined;
    defer std.crypto.secureZero(u8, &dk);
    zc.pbkdf2HmacSha1(password, head[0..16], 1000, &dk);
    @memcpy(head[16..18], dk[64..66]);
    var mac = zc.HmacSha1.init(dk[32..64]);

    var done: u64 = 0;
    while (done < data_len) {
        const want: usize = @intCast(@min(buf.len, data_len - done));
        const at = start + 18 + done;
        const got = platform.sys.pread(read_fd, buf[0..want], at) catch return error.ERR_IO;
        if (got != want) return error.ERR_IO;
        zc.aesCtrXorAt(dk[0..32], done, buf[0..want], buf[0..want]);
        mac.update(buf[0..want]);
        platform.sys.seekTo(fd, at) catch |e| return platform.mapOpenError(e);
        platform.sys.writeAll(fd, buf[0..want]) catch |e| return platform.mapOpenError(e);
        done += want;
    }
    var tag: [20]u8 = undefined;
    mac.final(&tag);
    platform.sys.seekTo(fd, start) catch |e| return platform.mapOpenError(e);
    platform.sys.writeAll(fd, &head) catch |e| return platform.mapOpenError(e);
    platform.sys.seekTo(fd, start + 18 + data_len) catch |e| return platform.mapOpenError(e);
    platform.sys.writeAll(fd, tag[0..10]) catch |e| return platform.mapOpenError(e);
}

/// Encrypts `plain_compressed` using WinZip AE-2 (AES-256-CTR + HMAC-SHA1).
pub fn encryptWinZipAe2(alloc: std.mem.Allocator, password: []const u8, plain_compressed: []const u8) platform.CoreError![]u8 {
    const out = alloc.alloc(u8, 16 + 2 + plain_compressed.len + 10) catch return error.ERR_NOSPC;
    errdefer alloc.free(out);
    try zc.randomBytes(out[0..16]);

    var dk: [66]u8 = undefined;
    defer std.crypto.secureZero(u8, &dk);
    zc.pbkdf2HmacSha1(password, out[0..16], 1000, &dk);
    @memcpy(out[16..18], dk[64..66]);

    const ct = out[18 .. 18 + plain_compressed.len];
    zc.aesCtrXor(dk[0..32], plain_compressed, ct);

    var mac = zc.HmacSha1.init(dk[32..64]);
    mac.update(ct);
    var tag: [20]u8 = undefined;
    mac.final(&tag);
    @memcpy(out[18 + plain_compressed.len ..][0..10], tag[0..10]);
    return out;
}
