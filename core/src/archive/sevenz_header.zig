//! Pure-Zig 7z signature, StartHeader/EncodedHeader decoder, and FilesInfo parser.
const std = @import("std");
const mod = @import("sevenz_mod.zig");
const CoreError = mod.CoreError;
const codec = @import("sevenz_codec.zig");
const streams = @import("sevenz_streams.zig");

pub const signature = [6]u8{ 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C };

pub const SevenzFile = struct {
    name: []u8 = &.{},
    size: u64 = 0,
    is_dir: bool = false,
    mtime_sec: i64 = 0,
    folder_idx: ?usize = null,
    offset_in_folder: u64 = 0,
    has_crc: bool = false,
    crc: u32 = 0,
    encrypted: bool = false,
};

pub const Parsed7zArchive = struct {
    files: []SevenzFile = &.{},
    folders: []codec.Folder = &.{},
    pack_pos: u64 = 0,
    pack_sizes: []u64 = &.{},
};

noinline fn parseFilesInfo(
    alloc: std.mem.Allocator,
    r: *streams.Reader,
    info: *const streams.StreamsInfo,
) CoreError![]SevenzFile {
    const nf = std.math.cast(usize, try r.readNum()) orelse return error.ERR_INVALID_ARG;
    if (nf > 262144) return error.ERR_UNSUPPORTED;
    const files = alloc.alloc(SevenzFile, nf) catch return error.ERR_NOSPC;
    @memset(files, .{});
    const empty_stream = alloc.alloc(bool, nf) catch return error.ERR_NOSPC;
    @memset(empty_stream, false);
    var empty_file: []bool = &.{};
    var empty_cnt: usize = 0;

    while (true) {
        const pid = try r.readByte();
        if (pid == 0x00) break;
        const psz = std.math.cast(usize, try r.readNum()) orelse return error.ERR_INVALID_ARG;
        var sub = streams.Reader{ .buf = try r.readSlice(psz) };
        switch (pid) {
            0x0E => {
                const m = try streams.readBitmask(alloc, &sub, nf);
                @memcpy(empty_stream, m);
                empty_cnt = 0;
                for (empty_stream) |b| if (b) {
                    empty_cnt += 1;
                };
            },
            0x0F => empty_file = try streams.readBitmask(alloc, &sub, empty_cnt),
            0x11 => {
                if ((try sub.readByte()) != 0) return error.ERR_UNSUPPORTED;
                for (files) |*f| {
                    const start = sub.pos;
                    while (sub.pos + 1 < sub.buf.len and !(sub.buf[sub.pos] == 0 and sub.buf[sub.pos + 1] == 0)) : (sub.pos += 2) {}
                    f.name = try utf16LeToUtf8Alloc(alloc, sub.buf[start..sub.pos]);
                    if (sub.pos + 1 < sub.buf.len) sub.pos += 2;
                }
            },
            0x14 => {
                const def = try streams.readDefinedFlags(alloc, &sub, nf);
                if ((try sub.readByte()) != 0) return error.ERR_UNSUPPORTED;
                for (files, 0..) |*f, i| if (def[i]) {
                    const s: i64 = @bitCast(try sub.readU64Le());
                    f.mtime_sec = @divFloor(s - 11644473600_0000000, 10_000_000);
                };
            },
            0x15 => {
                const def = try streams.readDefinedFlags(alloc, &sub, nf);
                if ((try sub.readByte()) != 0) return error.ERR_UNSUPPORTED;
                for (files, 0..) |*f, i| if (def[i] and (try sub.readU32Le() & 0x10) != 0) {
                    f.is_dir = true;
                };
            },
            else => {},
        }
    }

    var si: usize = 0;
    var ei: usize = 0;
    for (files, 0..) |*f, i| {
        if (empty_stream[i]) {
            f.is_dir = if (ei < empty_file.len) !empty_file[ei] else true;
            ei += 1;
        } else if (si < info.substreams.len) {
            const ss = info.substreams[si];
            f.folder_idx = ss.folder_idx;
            f.offset_in_folder = ss.offset_in_folder;
            f.size = ss.size;
            f.has_crc = ss.has_crc;
            f.crc = ss.crc;
            if (ss.folder_idx < info.folders.len) f.encrypted = codec.folderUsesAes(info.folders[ss.folder_idx]);
            si += 1;
        }
    }
    return files;
}

noinline fn utf16LeToUtf8Alloc(alloc: std.mem.Allocator, raw: []const u8) CoreError![]u8 {
    const out = alloc.alloc(u8, (raw.len / 2) * 3) catch return error.ERR_NOSPC;
    var o: usize = 0;
    var i: usize = 0;
    while (i + 1 < raw.len) : (i += 2) {
        var cp: u21 = std.mem.readInt(u16, raw[i..][0..2], .little);
        if (cp >= 0xD800 and cp <= 0xDBFF and i + 3 < raw.len) {
            const lo = std.mem.readInt(u16, raw[i + 2 ..][0..2], .little);
            if (lo >= 0xDC00 and lo <= 0xDFFF) {
                cp = 0x10000 + ((@as(u21, cp - 0xD800) << 10) | @as(u21, lo - 0xDC00));
                i += 2;
            }
        }
        if (cp < 0x80) {
            out[o] = @intCast(cp);
            o += 1;
        } else if (cp < 0x800) {
            out[o] = @intCast(0xC0 | (cp >> 6));
            out[o + 1] = @intCast(0x80 | (cp & 0x3F));
            o += 2;
        } else if (cp < 0x10000) {
            out[o] = @intCast(0xE0 | (cp >> 12));
            out[o + 1] = @intCast(0x80 | ((cp >> 6) & 0x3F));
            out[o + 2] = @intCast(0x80 | (cp & 0x3F));
            o += 3;
        } else {
            out[o] = @intCast(0xF0 | (cp >> 18));
            out[o + 1] = @intCast(0x80 | ((cp >> 12) & 0x3F));
            out[o + 2] = @intCast(0x80 | ((cp >> 6) & 0x3F));
            out[o + 3] = @intCast(0x80 | (cp & 0x3F));
            o += 4;
        }
    }
    return out[0..o];
}

pub fn parseArchiveHeaderFd(
    alloc: std.mem.Allocator,
    fd: i32,
    password: ?[]const u8,
    ops: *const mod.HostOps,
) CoreError!Parsed7zArchive {
    const file_size = try ops.file_size(fd);
    if (file_size < 32) return error.ERR_INVALID_ARG;

    var sig: [32]u8 = undefined;
    try streams.preadExact(fd, &sig, 0, ops.pread);
    if (!std.mem.eql(u8, sig[0..6], &signature)) return error.ERR_INVALID_ARG;
    if (std.hash.Crc32.hash(sig[12..32]) != std.mem.readInt(u32, sig[8..12], .little)) return error.ERR_INVALID_ARG;

    const nh_off = std.mem.readInt(u64, sig[12..20], .little);
    const nh_sz = std.mem.readInt(u64, sig[20..28], .little);
    const nh_crc = std.mem.readInt(u32, sig[28..32], .little);
    if (nh_sz == 0 or nh_sz > 64 * 1024 * 1024 or nh_off > file_size - 32 or nh_sz > file_size - 32 - nh_off) {
        return error.ERR_INVALID_ARG;
    }

    var cur_buf = alloc.alloc(u8, @intCast(nh_sz)) catch return error.ERR_NOSPC;
    try streams.preadExact(fd, cur_buf, 32 + nh_off, ops.pread);
    if (std.hash.Crc32.hash(cur_buf) != nh_crc) return error.ERR_INVALID_ARG;

    var hops: u8 = 0;
    while (hops < 2) : (hops += 1) {
        var r = streams.Reader{ .buf = cur_buf };
        const kind = try r.readByte();
        if (kind == 0x17) {
            const enc = try streams.parseStreamsInfo(alloc, &r);
            if (enc.folders.len != 1 or enc.pack_sizes.len == 0) return error.ERR_INVALID_ARG;
            const psz = enc.pack_sizes[0];
            if (psz > 64 * 1024 * 1024 or enc.pack_pos > file_size - 32 or psz > file_size - 32 - enc.pack_pos) {
                return error.ERR_INVALID_ARG;
            }
            const pbuf = alloc.alloc(u8, @intCast(psz)) catch return error.ERR_NOSPC;
            try streams.preadExact(fd, pbuf, 32 + enc.pack_pos, ops.pread);
            var packs: [1][]const u8 = .{pbuf};
            cur_buf = try codec.decodeFolder(alloc, &packs, enc.folders[0], password, ops);
            continue;
        }
        if (kind != 0x01) return error.ERR_INVALID_ARG;
        var si: streams.StreamsInfo = .{};
        var files: []SevenzFile = &.{};
        while (true) {
            const sect = try r.readByte();
            if (sect == 0x00) break;
            if (sect == 0x04) {
                si = try streams.parseStreamsInfo(alloc, &r);
            } else if (sect == 0x05) {
                files = try parseFilesInfo(alloc, &r, &si);
            } else if (sect == 0x02) {
                while ((try r.readByte()) != 0x00) {
                    _ = try r.readSlice(std.math.cast(usize, try r.readNum()) orelse return error.ERR_INVALID_ARG);
                }
            } else return error.ERR_UNSUPPORTED;
        }
        return .{ .files = files, .folders = si.folders, .pack_pos = si.pack_pos, .pack_sizes = si.pack_sizes };
    }
    return error.ERR_INVALID_ARG;
}
