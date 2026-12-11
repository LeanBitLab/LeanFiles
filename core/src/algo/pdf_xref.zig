const std = @import("std");
const platform = @import("../platform/probe.zig");
const pp = @import("pdf_parser.zig");

pub const ParsedXref = struct {
    map: pp.XrefMap,
    skip_objs: std.AutoHashMap(u32, void),

    pub fn deinit(self: *ParsedXref) void {
        self.map.deinit();
        self.skip_objs.deinit();
    }
};

pub fn findObjHeaderEnd(data: []const u8, offset: usize) ?struct { num: u32, gen: u16, body_start: usize } {
    var pos = pp.skipWsAndComments(data, offset);
    const n = pp.parseIntAt(data, pos) orelse return null;
    const g = pp.parseIntAt(data, n.next) orelse return null;
    pos = pp.skipWsAndComments(data, g.next);
    if (pos + 3 > data.len or !std.mem.eql(u8, data[pos .. pos + 3], "obj")) return null;
    if (n.val < 0 or g.val < 0 or g.val > 65535) return null;
    return .{ .num = @intCast(n.val), .gen = @intCast(g.val), .body_start = pp.skipWsAndComments(data, pos + 3) };
}

pub fn findStreamBounds(data: []const u8, dict_start: usize, dict_end: usize) ?struct { stm_start: usize, stm_end: usize } {
    var pos = pp.skipWsAndComments(data, dict_end);
    if (pos + 6 > data.len or !std.mem.eql(u8, data[pos .. pos + 6], "stream")) return null;
    pos += 6;
    if (pos < data.len and data[pos] == '\r') pos += 1;
    if (pos < data.len and data[pos] == '\n') pos += 1;
    const dict_slice = data[dict_start..dict_end];
    if (pp.findDictValue(dict_slice, "/Length")) |len_pos| {
        if (pp.parseIntAt(dict_slice, len_pos)) |li| {
            // Only trust direct integer /Length (not an indirect ref `N 0 R`).
            const after = pp.skipWsAndComments(dict_slice, li.next);
            const is_ref = if (pp.parseIntAt(dict_slice, after)) |g| blk: {
                const r = pp.skipWsAndComments(dict_slice, g.next);
                break :blk r < dict_slice.len and dict_slice[r] == 'R';
            } else false;
            if (!is_ref and li.val >= 0) {
                const ulen = std.math.cast(usize, li.val) orelse return null;
                if (ulen <= data.len -| pos) return .{ .stm_start = pos, .stm_end = pos + ulen };
            }
        }
    }
    const end_idx = std.mem.indexOfPos(u8, data, pos, "endstream") orelse return null;
    var stm_end = end_idx;
    if (stm_end > pos and data[stm_end - 1] == '\n') stm_end -= 1;
    if (stm_end > pos and data[stm_end - 1] == '\r') stm_end -= 1;
    return .{ .stm_start = pos, .stm_end = stm_end };
}

fn findStartXref(data: []const u8) ?usize {
    const tail_start = if (data.len > 2048) data.len - 2048 else 0;
    const idx = std.mem.lastIndexOf(u8, data[tail_start..], "startxref") orelse return null;
    const off_res = pp.parseIntAt(data, tail_start + idx + "startxref".len) orelse return null;
    if (off_res.val < 0 or off_res.val >= @as(i64, @intCast(data.len))) return null;
    return @intCast(off_res.val);
}

fn captureTrailerMeta(alloc: std.mem.Allocator, data: []const u8, dict_slice: []const u8, map: *pp.XrefMap) ?usize {
    if (map.root_ref == null) if (pp.findDictValue(dict_slice, "/Root")) |p| { map.root_ref = pp.parseRefAt(dict_slice, p); };
    if (map.info_ref == null) if (pp.findDictValue(dict_slice, "/Info")) |p| { map.info_ref = pp.parseRefAt(dict_slice, p); };
    if (map.encrypt_ref == null) if (pp.findDictValue(dict_slice, "/Encrypt")) |p| { map.encrypt_ref = pp.parseRefAt(dict_slice, p); };
    if (map.id0.len == 0) {
        if (pp.findDictValue(dict_slice, "/ID")) |p| {
            var q = pp.skipWsAndComments(dict_slice, p);
            if (q < dict_slice.len and dict_slice[q] == '[') {
                q += 1;
                if (pp.parsePdfString(alloc, dict_slice, q)) |id_res| {
                    map.id0 = id_res.bytes;
                } else |_| {}
            }
        }
    }
    _ = data;
    if (pp.findDictValue(dict_slice, "/Prev")) |p| {
        if (pp.parseIntAt(dict_slice, p)) |pv| {
            return std.math.cast(usize, pv.val);
        }
    }
    return null;
}

pub noinline fn parseXrefChain(alloc: std.mem.Allocator, data: []const u8) platform.CoreError!ParsedXref {
    var out = ParsedXref{
        .map = .{ .entries = std.AutoHashMap(u32, pp.ObjLoc).init(alloc), .alloc = alloc },
        .skip_objs = std.AutoHashMap(u32, void).init(alloc),
    };
    errdefer out.deinit();

    var cur_opt = findStartXref(data);
    var hops: usize = 0;
    while (cur_opt) |off| : (hops += 1) {
        if (hops > 64 or off >= data.len) break;
        const pos = pp.skipWsAndComments(data, off);
        if (pos + 4 <= data.len and std.mem.eql(u8, data[pos .. pos + 4], "xref")) {
            cur_opt = try parseClassicXref(alloc, data, pos + 4, &out.map);
        } else {
            cur_opt = try parseXrefStream(alloc, data, pos, &out);
        }
    }
    if (out.map.entries.count() == 0) return error.ERR_INVALID_ARG;
    return out;
}

noinline fn parseClassicXref(alloc: std.mem.Allocator, data: []const u8, pos_in: usize, map: *pp.XrefMap) platform.CoreError!?usize {
    var pos = pp.skipWsAndComments(data, pos_in);
    while (pos < data.len) {
        pos = pp.skipWsAndComments(data, pos);
        if (pos + 7 <= data.len and std.mem.eql(u8, data[pos .. pos + 7], "trailer")) {
            const d_start = pp.skipWsAndComments(data, pos + 7);
            const d_end = pp.skipBalancedDict(data, d_start);
            return captureTrailerMeta(alloc, data, data[d_start..d_end], map);
        }
        const first = pp.parseIntAt(data, pos) orelse return error.ERR_INVALID_ARG;
        const count = pp.parseIntAt(data, first.next) orelse return error.ERR_INVALID_ARG;
        if (first.val < 0 or count.val < 0) return error.ERR_INVALID_ARG;
        pos = pp.skipWsAndComments(data, count.next);
        var idx: i64 = 0;
        while (idx < count.val) : (idx += 1) {
            const off_i = pp.parseIntAt(data, pos) orelse return error.ERR_INVALID_ARG;
            const gen_i = pp.parseIntAt(data, off_i.next) orelse return error.ERR_INVALID_ARG;
            pos = pp.skipWsAndComments(data, gen_i.next);
            if (pos >= data.len) return error.ERR_INVALID_ARG;
            const kind = data[pos];
            pos += 1;
            const obj_num = std.math.cast(u32, first.val +| idx) orelse return error.ERR_INVALID_ARG;
            if (kind == 'n' and off_i.val > 0 and obj_num > 0) {
                if (!map.entries.contains(obj_num)) {
                    map.entries.put(obj_num, .{ .offset = std.math.cast(usize, off_i.val) orelse return error.ERR_INVALID_ARG }) catch return error.ERR_NOSPC;
                }
            }
        }
    }
    return error.ERR_INVALID_ARG;
}

fn readBeUint(slice: []const u8) u64 {
    var v: u64 = 0;
    for (slice) |b| v = (v << 8) | b;
    return v;
}

fn parseIntArray(alloc: std.mem.Allocator, dict: []const u8, pos_in: usize) ![]i64 {
    var pos = pp.skipWsAndComments(dict, pos_in);
    if (pos >= dict.len or dict[pos] != '[') return error.ERR_INVALID_ARG;
    pos += 1;
    var list: std.ArrayList(i64) = .empty;
    errdefer list.deinit(alloc);
    while (pos < dict.len) {
        pos = pp.skipWsAndComments(dict, pos);
        if (pos >= dict.len or dict[pos] == ']') break;
        const n = pp.parseIntAt(dict, pos) orelse return error.ERR_INVALID_ARG;
        list.append(alloc, n.val) catch return error.ERR_NOSPC;
        pos = n.next;
    }
    return list.toOwnedSlice(alloc) catch return error.ERR_NOSPC;
}

noinline fn parseXrefStream(alloc: std.mem.Allocator, data: []const u8, pos_in: usize, out: *ParsedXref) platform.CoreError!?usize {
    const hdr = findObjHeaderEnd(data, pos_in) orelse return error.ERR_INVALID_ARG;
    out.skip_objs.put(hdr.num, {}) catch return error.ERR_NOSPC;
    const dict_end = pp.skipBalancedDict(data, hdr.body_start);
    const dict = data[hdr.body_start..dict_end];
    const stm = findStreamBounds(data, hdr.body_start, dict_end) orelse return error.ERR_INVALID_ARG;

    const prev_off = captureTrailerMeta(alloc, data, dict, &out.map);
    const w_pos = pp.findDictValue(dict, "/W") orelse return error.ERR_INVALID_ARG;
    const w_arr = parseIntArray(alloc, dict, w_pos) catch return error.ERR_INVALID_ARG;
    defer alloc.free(w_arr);
    if (w_arr.len != 3 or w_arr[0] < 0 or w_arr[1] < 0 or w_arr[2] < 0 or w_arr[0] > 32 or w_arr[1] > 32 or w_arr[2] > 32) return error.ERR_INVALID_ARG;
    const w0: usize = @intCast(w_arr[0]);
    const w1: usize = @intCast(w_arr[1]);
    const w2: usize = @intCast(w_arr[2]);
    const row_len = w0 + w1 + w2;
    if (row_len == 0 or row_len > 32) return error.ERR_INVALID_ARG;

    const size_pos = pp.findDictValue(dict, "/Size") orelse return error.ERR_INVALID_ARG;
    const size_val = (pp.parseIntAt(dict, size_pos) orelse return error.ERR_INVALID_ARG).val;
    var index_pairs: []i64 = undefined;
    if (pp.findDictValue(dict, "/Index")) |ip| {
        index_pairs = parseIntArray(alloc, dict, ip) catch return error.ERR_INVALID_ARG;
    } else {
        index_pairs = alloc.dupe(i64, &[_]i64{ 0, size_val }) catch return error.ERR_NOSPC;
    }
    defer alloc.free(index_pairs);

    var raw_stm: []u8 = undefined;
    if (pp.findDictValue(dict, "/Filter") != null) {
        const dec = try pp.flateDecodeBounded(alloc, data[stm.stm_start..stm.stm_end], 16 * 1024 * 1024);
        var predictor: i64 = 1;
        var cols: usize = row_len;
        if (pp.findDictValue(dict, "/DecodeParms")) |dp| {
            const dp_end = pp.skipBalancedDict(dict, dp);
            const dp_dict = dict[dp..dp_end];
            if (pp.findDictValue(dp_dict, "/Predictor")) |p| predictor = if (pp.parseIntAt(dp_dict, p)) |v| v.val else 1;
            if (pp.findDictValue(dp_dict, "/Columns")) |c| cols = std.math.cast(u16, @max(1, if (pp.parseIntAt(dp_dict, c)) |v| v.val else @as(i64, @intCast(row_len)))) orelse return error.ERR_INVALID_ARG;
        }
        raw_stm = try pp.applyPngPredictor(alloc, dec, predictor, cols);
        alloc.free(dec);
    } else {
        raw_stm = alloc.dupe(u8, data[stm.stm_start..stm.stm_end]) catch return error.ERR_NOSPC;
    }
    defer alloc.free(raw_stm);

    var off: usize = 0;
    var p_idx: usize = 0;
    while (p_idx + 1 < index_pairs.len) : (p_idx += 2) {
        const start_num = index_pairs[p_idx];
        const count = index_pairs[p_idx + 1];
        var j: i64 = 0;
        while (j < count) : (j += 1) {
            if (off + row_len > raw_stm.len) break;
            const row = raw_stm[off .. off + row_len];
            off += row_len;
            const f0: u64 = if (w0 == 0) 1 else readBeUint(row[0..w0]);
            const f1: u64 = readBeUint(row[w0 .. w0 + w1]);
            const f2: u64 = readBeUint(row[w0 + w1 .. row_len]);
            const obj_num = std.math.cast(u32, start_num +| j) orelse return error.ERR_INVALID_ARG;
            if (obj_num == 0 or out.map.entries.contains(obj_num)) continue;
            if (f0 == 1 and f1 > 0) {
                out.map.entries.put(obj_num, .{ .offset = std.math.cast(usize, f1) orelse return error.ERR_INVALID_ARG }) catch return error.ERR_NOSPC;
            } else if (f0 == 2) {
                out.map.entries.put(obj_num, .{ .compressed = .{ .stm_num = std.math.cast(u32, f1) orelse return error.ERR_INVALID_ARG, .index = std.math.cast(u32, f2) orelse return error.ERR_INVALID_ARG } }) catch return error.ERR_NOSPC;
            }
        }
    }
    return prev_off;
}
