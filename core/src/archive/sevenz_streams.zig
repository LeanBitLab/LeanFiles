//! Pure-Zig 7z PackInfo/UnpackInfo/SubStreamsInfo parser (arena-backed for zero unwind bloat).
const std = @import("std");
const CoreError = @import("sevenz_mod.zig").CoreError;
const codec = @import("sevenz_codec.zig");
const rmod = @import("sevenz_reader.zig");
pub const Reader = rmod.Reader;
pub const preadExact = rmod.preadExact;

pub const SubStream = struct {
    folder_idx: usize,
    offset_in_folder: u64,
    size: u64,
    has_crc: bool = false,
    crc: u32 = 0,
};

pub const StreamsInfo = struct {
    pack_pos: u64 = 0,
    pack_sizes: []u64 = &.{},
    folders: []codec.Folder = &.{},
    substreams: []SubStream = &.{},
};

pub noinline fn readBitmask(alloc: std.mem.Allocator, r: *Reader, count: usize) CoreError![]bool {
    const bits = alloc.alloc(bool, count) catch return error.ERR_NOSPC;
    const raw = try r.readSlice((count + 7) / 8);
    for (0..count) |i| bits[i] = (raw[i >> 3] & (@as(u8, 0x80) >> @intCast(i & 7))) != 0;
    return bits;
}

pub noinline fn readDefinedFlags(alloc: std.mem.Allocator, r: *Reader, count: usize) CoreError![]bool {
    if ((try r.readByte()) != 0) {
        const b = alloc.alloc(bool, count) catch return error.ERR_NOSPC;
        @memset(b, true);
        return b;
    }
    return readBitmask(alloc, r, count);
}

const DigestList = struct { defined: []bool, crcs: []u32 };

noinline fn readDigests(alloc: std.mem.Allocator, r: *Reader, count: usize) CoreError!DigestList {
    const defined = try readDefinedFlags(alloc, r, count);
    const crcs = alloc.alloc(u32, count) catch return error.ERR_NOSPC;
    @memset(crcs, 0);
    for (0..count) |i| if (defined[i]) {
        crcs[i] = try r.readU32Le();
    };
    return .{ .defined = defined, .crcs = crcs };
}

fn readCount(r: *Reader, limit: usize) CoreError!usize {
    const v = try r.readNum();
    return if (v > limit) error.ERR_UNSUPPORTED else @intCast(v);
}

fn parseFolder(alloc: std.mem.Allocator, r: *Reader) CoreError!codec.Folder {
    const num_coders = try readCount(r, 16);
    if (num_coders == 0) return error.ERR_UNSUPPORTED;
    const coders = alloc.alloc(codec.Coder, num_coders) catch return error.ERR_NOSPC;
    @memset(coders, .{});
    var total_in: u32 = 0;
    var total_out: u32 = 0;
    for (coders) |*c| {
        const flags = try r.readByte();
        const id_len = flags & 0x0F;
        if (id_len == 0 or (flags & 0x80) != 0) return error.ERR_UNSUPPORTED;
        c.id_len = @intCast(id_len);
        @memcpy(c.id[0..id_len], try r.readSlice(id_len));
        if ((flags & 0x10) != 0) {
            c.num_in = @intCast(try readCount(r, 64));
            c.num_out = @intCast(try readCount(r, 64));
        }
        if ((flags & 0x20) != 0) {
            const plen = try readCount(r, 1024);
            if (plen > 0) c.props = alloc.dupe(u8, try r.readSlice(plen)) catch return error.ERR_NOSPC;
        }
        total_in += c.num_in;
        total_out += c.num_out;
    }
    if (total_out == 0) return error.ERR_INVALID_ARG;
    const num_bind = total_out - 1;
    const binds = alloc.alloc(codec.BindPair, num_bind) catch return error.ERR_NOSPC;
    for (binds) |*bp| bp.* = .{ .in_idx = @intCast(try readCount(r, 256)), .out_idx = @intCast(try readCount(r, 256)) };
    if (total_in < num_bind) return error.ERR_INVALID_ARG;
    const num_pack = total_in - num_bind;
    const pstreams = alloc.alloc(u32, num_pack) catch return error.ERR_NOSPC;
    if (num_pack == 1) {
        var unbound: u32 = 0;
        while (unbound < total_in) : (unbound += 1) {
            var bound = false;
            for (binds) |bp| if (bp.in_idx == unbound) {
                bound = true;
                break;
            };
            if (!bound) break;
        }
        pstreams[0] = unbound;
    } else {
        for (pstreams) |*ps| ps.* = @intCast(try readCount(r, 256));
    }
    return .{ .coders = coders, .bind_pairs = binds, .pack_streams = pstreams };
}

pub noinline fn parseStreamsInfo(alloc: std.mem.Allocator, r: *Reader) CoreError!StreamsInfo {
    var info: StreamsInfo = .{};
    while (true) {
        switch (try r.readByte()) {
            0x00 => break,
            0x06 => {
                info.pack_pos = try r.readNum();
                const np = try readCount(r, 65536);
                if (np > MAX_STREAMS) return error.ERR_INVALID_ARG;
                info.pack_sizes = alloc.alloc(u64, np) catch return error.ERR_NOSPC;
                @memset(info.pack_sizes, 0);
                while (true) {
                    const sub = try r.readByte();
                    if (sub == 0x00) break;
                    if (sub == 0x09) {
                        for (info.pack_sizes) |*sz| sz.* = try r.readNum();
                    } else if (sub == 0x0A) {
                        _ = try readDigests(alloc, r, np);
                    } else return error.ERR_UNSUPPORTED;
                }
            },
            0x07 => {
                if ((try r.readByte()) != 0x0B) return error.ERR_INVALID_ARG;
                const nf = try readCount(r, 65536);
                if ((try r.readByte()) != 0) return error.ERR_UNSUPPORTED;
                info.folders = alloc.alloc(codec.Folder, nf) catch return error.ERR_NOSPC;
                @memset(info.folders, .{});
                for (info.folders) |*fld| fld.* = try parseFolder(alloc, r);
                while (true) {
                    const sub = try r.readByte();
                    if (sub == 0x00) break;
                    if (sub == 0x0C) {
                        for (info.folders) |*fld| {
                            var out_cnt: usize = 0;
                            for (fld.coders) |c| out_cnt += c.num_out;
                            fld.unpack_sizes = alloc.alloc(u64, out_cnt) catch return error.ERR_NOSPC;
                            for (fld.unpack_sizes) |*us| us.* = try r.readNum();
                        }
                    } else if (sub == 0x0A) {
                        const d = try readDigests(alloc, r, nf);
                        for (info.folders, 0..) |*fld, i| {
                            fld.has_crc = d.defined[i];
                            fld.crc = d.crcs[i];
                        }
                    } else return error.ERR_UNSUPPORTED;
                }
            },
            0x08 => try parseSubStreams(alloc, r, &info),
            else => return error.ERR_UNSUPPORTED,
        }
    }
    if (info.substreams.len == 0 and info.folders.len > 0) {
        info.substreams = alloc.alloc(SubStream, info.folders.len) catch return error.ERR_NOSPC;
        for (info.folders, 0..) |fld, fi| {
            info.substreams[fi] = .{ .folder_idx = fi, .offset_in_folder = 0, .size = fld.finalUnpackSize(), .has_crc = fld.has_crc, .crc = fld.crc };
        }
    }
    return info;
}

/// Far above any real archive; stops a few header bytes requesting gigabytes.
const MAX_STREAMS = 1 << 20;

noinline fn parseSubStreams(alloc: std.mem.Allocator, r: *Reader, info: *StreamsInfo) CoreError!void {
    const num_streams = alloc.alloc(usize, info.folders.len) catch return error.ERR_NOSPC;
    @memset(num_streams, 1);
    var total_sub: usize = info.folders.len;
    var sizes_tmp: ?[]u64 = null;
    var crc_tmp: ?DigestList = null;

    while (true) {
        const sub = try r.readByte();
        if (sub == 0x00) break;
        if (sub == 0x0D) {
            // Sizes and checksums are sized from this count, so it cannot come after them.
            if (sizes_tmp != null or crc_tmp != null) return error.ERR_INVALID_ARG;
            total_sub = 0;
            for (num_streams) |*ns| {
                const n = try r.readNum();
                if (n > MAX_STREAMS - total_sub) return error.ERR_INVALID_ARG;
                ns.* = @intCast(n);
                total_sub += ns.*;
            }
        } else if (sub == 0x09) {
            sizes_tmp = alloc.alloc(u64, total_sub) catch return error.ERR_NOSPC;
            var si: usize = 0;
            for (info.folders, 0..) |fld, fi| {
                const cnt = num_streams[fi];
                if (cnt == 0) continue;
                const fsz = fld.finalUnpackSize();
                var sum: u64 = 0;
                for (0..cnt - 1) |_| {
                    const v = try r.readNum();
                    if (v > fsz - sum) return error.ERR_INVALID_ARG;
                    sizes_tmp.?[si] = v;
                    sum += v;
                    si += 1;
                }
                sizes_tmp.?[si] = fsz - sum;
                si += 1;
            }
        } else if (sub == 0x0A) {
            var nd: usize = 0;
            for (info.folders, 0..) |fld, fi| if (num_streams[fi] != 1 or !fld.has_crc) {
                nd += num_streams[fi];
            };
            crc_tmp = try readDigests(alloc, r, nd);
        } else return error.ERR_UNSUPPORTED;
    }

    info.substreams = alloc.alloc(SubStream, total_sub) catch return error.ERR_NOSPC;
    var si: usize = 0;
    var ci: usize = 0;
    for (info.folders, 0..) |fld, fi| {
        var off: u64 = 0;
        const cnt = num_streams[fi];
        for (0..cnt) |j| {
            const sz = if (sizes_tmp) |st| st[si] else if (j == 0) fld.finalUnpackSize() else 0;
            const use_fld = (cnt == 1 and fld.has_crc);
            const has_crc = if (use_fld) true else if (crc_tmp) |ct| ct.defined[ci] else false;
            const crc = if (use_fld) fld.crc else if (crc_tmp) |ct| ct.crcs[ci] else 0;
            if (!use_fld and crc_tmp != null) ci += 1;
            info.substreams[si] = .{ .folder_idx = fi, .offset_in_folder = off, .size = sz, .has_crc = has_crc, .crc = crc };
            off += sz;
            si += 1;
        }
    }
}
