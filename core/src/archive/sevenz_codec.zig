//! Pure-Zig 7z folder stream decoder (Copy, LZMA, LZMA2, Deflate, BCJ/Delta filters, 7z AES-256).
const std = @import("std");
const mod = @import("sevenz_mod.zig");
const CoreError = mod.CoreError;
const flt = @import("sevenz_filter.zig");

const MAX_7Z_UNPACK: usize = 64 * 1024 * 1024;

pub const Coder = struct {
    id: [16]u8 = @splat(0),
    id_len: u8 = 0,
    num_in: u32 = 1,
    num_out: u32 = 1,
    props: []const u8 = &.{},
};

pub const BindPair = struct { in_idx: u32, out_idx: u32 };

pub const Folder = struct {
    coders: []Coder = &.{},
    bind_pairs: []BindPair = &.{},
    pack_streams: []u32 = &.{},
    unpack_sizes: []u64 = &.{},
    has_crc: bool = false,
    crc: u32 = 0,

    pub fn finalOutIndex(self: Folder) u32 {
        var out_idx: u32 = 0;
        while (out_idx < self.unpack_sizes.len) : (out_idx += 1) {
            var bound = false;
            for (self.bind_pairs) |bp| if (bp.out_idx == out_idx) {
                bound = true;
                break;
            };
            if (!bound) return out_idx;
        }
        return 0;
    }

    pub fn finalUnpackSize(self: Folder) u64 {
        if (self.unpack_sizes.len == 0) return 0;
        return self.unpack_sizes[self.finalOutIndex()];
    }
};

pub fn decodeFolder(
    alloc: std.mem.Allocator,
    pack_slices: []const []const u8,
    folder: Folder,
    password: ?[]const u8,
    ops: *const mod.HostOps,
) CoreError![]u8 {
    if (folder.coders.len == 0 or folder.unpack_sizes.len == 0) return error.ERR_INVALID_ARG;
    const out_idx = folder.finalOutIndex();
    const out = try decodeOutStream(alloc, pack_slices, folder, out_idx, password, ops, 0);
    if (folder.has_crc) {
        var c = std.hash.Crc32.init();
        c.update(out);
        if (c.final() != folder.crc) {
            alloc.free(out);
            return if (folderUsesAes(folder)) error.ERR_ACCES else error.ERR_INVALID_ARG;
        }
    }
    return out;
}

pub fn folderUsesAes(folder: Folder) bool {
    for (folder.coders) |c| {
        if (c.id_len == 4 and std.mem.eql(u8, c.id[0..4], &[_]u8{ 0x06, 0xF1, 0x07, 0x01 })) return true;
    }
    return false;
}

fn decodeOutStream(
    alloc: std.mem.Allocator,
    pack_slices: []const []const u8,
    folder: Folder,
    target_out: u32,
    password: ?[]const u8,
    ops: *const mod.HostOps,
    depth: u32,
) CoreError![]u8 {
    if (depth > 16 or target_out >= folder.unpack_sizes.len) return error.ERR_INVALID_ARG;
    var out_acc: u32 = 0;
    var in_acc: u32 = 0;
    var coder_opt: ?Coder = null;
    for (folder.coders) |c| {
        if (target_out >= out_acc and target_out < out_acc + c.num_out) {
            coder_opt = c;
            break;
        }
        out_acc += c.num_out;
        in_acc += c.num_in;
    }
    const coder = coder_opt orelse return error.ERR_INVALID_ARG;
    if (coder.num_in != 1 or coder.num_out != 1) return error.ERR_UNSUPPORTED;

    const in_idx = in_acc;
    var bound_out: ?u32 = null;
    for (folder.bind_pairs) |bp| if (bp.in_idx == in_idx) {
        bound_out = bp.out_idx;
        break;
    };

    var owned_in: ?[]u8 = null;
    defer if (owned_in) |b| alloc.free(b);
    const src: []const u8 = if (bound_out) |bo| blk: {
        owned_in = try decodeOutStream(alloc, pack_slices, folder, bo, password, ops, depth + 1);
        break :blk owned_in.?;
    } else blk: {
        var pack_pos: usize = 0;
        for (folder.pack_streams, 0..) |ps, idx| {
            if (ps == in_idx) { pack_pos = idx; break; }
        }
        if (pack_pos >= pack_slices.len) return error.ERR_INVALID_ARG;
        break :blk pack_slices[pack_pos];
    };

    const raw_sz = folder.unpack_sizes[target_out];
    if (raw_sz > MAX_7Z_UNPACK) return error.ERR_NOSPC;
    const expected: usize = @intCast(raw_sz);
    return applyCoder(alloc, coder, src, expected, password, ops);
}

fn applyCoder(
    alloc: std.mem.Allocator,
    coder: Coder,
    src: []const u8,
    expected: usize,
    password: ?[]const u8,
    ops: *const mod.HostOps,
) CoreError![]u8 {
    const id = coder.id[0..coder.id_len];
    if (id.len == 1 and id[0] == 0x00) {
        return alloc.dupe(u8, src[0..@min(src.len, expected)]) catch return error.ERR_NOSPC;
    }
    if (id.len == 1 and id[0] == 0x21) return decodeLzma2(alloc, src, expected);
    if (id.len == 3 and std.mem.eql(u8, id, &[_]u8{ 0x03, 0x01, 0x01 })) return decodeLzma1(alloc, coder.props, src, expected);
    if (id.len == 3 and std.mem.eql(u8, id, &[_]u8{ 0x04, 0x01, 0x08 })) return ops.decode_deflate(alloc, src, expected);
    if (id.len == 4 and std.mem.eql(u8, id, &[_]u8{ 0x06, 0xF1, 0x07, 0x01 })) return flt.decodeAes256(alloc, coder.props, src, expected, password, ops);
    if (id.len == 4 and std.mem.eql(u8, id, &[_]u8{ 0x03, 0x03, 0x01, 0x03 })) {
        const out = alloc.dupe(u8, src) catch return error.ERR_NOSPC;
        flt.filterBcjX86(out);
        return out;
    }
    if (id.len == 1 and id[0] == 0x03) {
        const delta: usize = if (coder.props.len >= 1) @as(usize, coder.props[0]) + 1 else 1;
        const out = alloc.dupe(u8, src) catch return error.ERR_NOSPC;
        flt.filterDelta(out, delta);
        return out;
    }
    if (id.len == 4 and std.mem.eql(u8, id, &[_]u8{ 0x03, 0x03, 0x07, 0x01 })) {
        const out = alloc.dupe(u8, src) catch return error.ERR_NOSPC;
        flt.filterArm64(out);
        return out;
    }
    return error.ERR_UNSUPPORTED;
}

fn decodeLzma1(alloc: std.mem.Allocator, props: []const u8, src: []const u8, expected: usize) CoreError![]u8 {
    if (props.len < 5) return error.ERR_INVALID_ARG;
    const d = props[0];
    if (d >= 9 * 5 * 5) return error.ERR_INVALID_ARG;
    const lc: u4 = @intCast(d % 9);
    const lp: u3 = @intCast((d / 9) % 5);
    const pb: u3 = @intCast(d / 45);
    if (@as(u8, lc) + @as(u8, lp) > 4) return error.ERR_INVALID_ARG;

    var dec = std.compress.lzma.Decode.init(alloc, .{ .lc = lc, .lp = lp, .pb = pb }) catch return error.ERR_NOSPC;
    defer dec.deinit(alloc);
    var accum = std.compress.lzma2.AccumBuffer.init(expected);
    defer accum.deinit(alloc);
    var reader = std.Io.Reader.fixed(src);
    var dummy_w: std.Io.Writer.Allocating = .init(alloc);
    defer dummy_w.deinit();
    var n_read: u64 = 0;
    var rd = std.compress.lzma.RangeDecoder.initCounting(&reader, &n_read) catch return error.ERR_INVALID_ARG;
    while (accum.len < expected) {
        const st = dec.process(&reader, &dummy_w, &accum, &rd, &n_read) catch return error.ERR_INVALID_ARG;
        if (st == .finished) break;
    }
    return accum.buf.toOwnedSlice(alloc) catch return error.ERR_NOSPC;
}

/// Sums the sizes the LZMA2 chunk headers declare, so a bomb is refused before anything is decoded.
pub fn lzma2DeclaredSize(src: []const u8) u64 {
    var total: u64 = 0;
    var i: usize = 0;
    while (i + 3 <= src.len and src[i] != 0) {
        const control = src[i];
        const low = (@as(u32, src[i + 1]) << 8) | src[i + 2];
        if (control < 0x80) {
            total += low + 1;
            i += 3 + low + 1;
        } else {
            if (i + 5 > src.len) break;
            total += ((@as(u32, control & 0x1F) << 16) | low) + 1;
            const packed_len = ((@as(usize, src[i + 3]) << 8) | src[i + 4]) + 1;
            i += 5 + @as(usize, @intFromBool(control >= 0xC0)) + packed_len;
        }
    }
    return total;
}

fn decodeLzma2(alloc: std.mem.Allocator, src: []const u8, expected: usize) CoreError![]u8 {
    if (lzma2DeclaredSize(src) > expected) return error.ERR_INVALID_ARG;
    var dec = std.compress.lzma2.Decode.init(alloc) catch return error.ERR_NOSPC;
    defer dec.deinit(alloc);
    var reader = std.Io.Reader.fixed(src);
    var out: std.Io.Writer.Allocating = .init(alloc);
    errdefer out.deinit();
    _ = dec.decompress(&reader, &out) catch return error.ERR_INVALID_ARG;
    if (out.written().len > expected) {
        const res = alloc.dupe(u8, out.written()[0..expected]) catch return error.ERR_NOSPC;
        out.deinit();
        return res;
    }
    return out.toOwnedSlice() catch return error.ERR_NOSPC;
}
