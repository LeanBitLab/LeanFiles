const std = @import("std");
const platform = @import("../platform/probe.zig");
const pc = @import("pdf_crypto.zig");
const pp = @import("pdf_parser.zig");
const px = @import("pdf_xref.zig");

pub fn isObjStm(data: []const u8, body_start: usize) bool {
    const pos = pp.skipWsAndComments(data, body_start);
    if (pos + 1 >= data.len or data[pos] != '<' or data[pos + 1] != '<') return false;
    const dict_end = pp.skipBalancedDict(data, pos);
    const tp = pp.findDictValue(data[pos..dict_end], "/Type") orelse return false;
    const name = pp.parseNameAt(data[pos..dict_end], tp) orelse return false;
    return std.mem.eql(u8, name, "/ObjStm");
}

pub noinline fn extractFromObjStm(
    alloc: std.mem.Allocator,
    data: []const u8,
    parsed: *const px.ParsedXref,
    cache: *std.AutoHashMap(u32, []u8),
    stm_num: u32,
    target_idx: u32,
    ctx: pc.DecryptCtx,
) platform.CoreError![]const u8 {
    const plain = if (cache.get(stm_num)) |cached| cached else blk: {
        const loc = parsed.map.entries.get(stm_num) orelse return error.ERR_INVALID_ARG;
        const off = switch (loc) {
            .offset => |o| o,
            .compressed => return error.ERR_INVALID_ARG,
        };
        const hdr = px.findObjHeaderEnd(data, off) orelse return error.ERR_INVALID_ARG;
        const dict_start = pp.skipWsAndComments(data, hdr.body_start);
        const dict_end = pp.skipBalancedDict(data, dict_start);
        const stm = px.findStreamBounds(data, dict_start, dict_end) orelse return error.ERR_INVALID_ARG;
        const dec_stm = try pc.decryptObjectBytes(alloc, ctx, hdr.num, hdr.gen, ctx.stm_alg, data[stm.stm_start..stm.stm_end]);
        defer alloc.free(dec_stm);
        const raw_plain = if (pp.findDictValue(data[dict_start..dict_end], "/Filter") != null)
            try pp.flateDecodeBounded(alloc, dec_stm, 32 * 1024 * 1024)
        else
            alloc.dupe(u8, dec_stm) catch return error.ERR_NOSPC;
        errdefer alloc.free(raw_plain);
        cache.put(stm_num, raw_plain) catch return error.ERR_NOSPC;
        break :blk raw_plain;
    };

    const loc = parsed.map.entries.get(stm_num).?;
    const hdr = px.findObjHeaderEnd(data, loc.offset).?;
    const dict_start = pp.skipWsAndComments(data, hdr.body_start);
    const dict_end = pp.skipBalancedDict(data, dict_start);
    const dict = data[dict_start..dict_end];
    const n_raw = (pp.parseIntAt(dict, pp.findDictValue(dict, "/N") orelse return error.ERR_INVALID_ARG) orelse return error.ERR_INVALID_ARG).val;
    const first_raw = (pp.parseIntAt(dict, pp.findDictValue(dict, "/First") orelse return error.ERR_INVALID_ARG) orelse return error.ERR_INVALID_ARG).val;
    const n_val = std.math.cast(u32, n_raw) orelse return error.ERR_INVALID_ARG;
    const first_val = std.math.cast(u32, first_raw) orelse return error.ERR_INVALID_ARG;
    if (target_idx >= n_val or first_val > plain.len) return error.ERR_INVALID_ARG;

    var pos: usize = 0;
    var start_rel: usize = 0;
    var end_rel: usize = plain.len - first_val;
    for (0..n_val) |i| {
        const num_i = pp.parseIntAt(plain, pos) orelse return error.ERR_INVALID_ARG;
        const off_i = pp.parseIntAt(plain, num_i.next) orelse return error.ERR_INVALID_ARG;
        pos = off_i.next;
        if (i == target_idx) start_rel = std.math.cast(u32, off_i.val) orelse return error.ERR_INVALID_ARG;
        if (i == target_idx + 1) end_rel = std.math.cast(u32, off_i.val) orelse return error.ERR_INVALID_ARG;
    }
    if (start_rel > plain.len - first_val or end_rel > plain.len - first_val or end_rel < start_rel) return error.ERR_INVALID_ARG;
    return plain[first_val + start_rel .. first_val + end_rel];
}
