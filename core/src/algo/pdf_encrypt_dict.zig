const std = @import("std");
const platform = @import("../platform/probe.zig");
const pc = @import("pdf_crypto.zig");
const pp = @import("pdf_parser.zig");
const px = @import("pdf_xref.zig");

pub noinline fn parseEncryptParams(alloc: std.mem.Allocator, data: []const u8, parsed: *const px.ParsedXref) platform.CoreError!pc.EncryptParams {
    const enc_ref = parsed.map.encrypt_ref orelse return error.ERR_INVALID_ARG;
    const loc = parsed.map.entries.get(enc_ref.num) orelse return error.ERR_INVALID_ARG;
    const off = switch (loc) {
        .offset => |o| o,
        .compressed => return error.ERR_UNSUPPORTED,
    };
    const hdr = px.findObjHeaderEnd(data, off) orelse return error.ERR_INVALID_ARG;
    const dict_end = pp.skipBalancedDict(data, hdr.body_start);
    const dict = data[hdr.body_start..dict_end];

    if (pp.findDictValue(dict, "/Filter")) |fp| {
        const fname = pp.parseNameAt(dict, fp) orelse return error.ERR_UNSUPPORTED;
        if (!std.mem.eql(u8, fname, "/Standard")) return error.ERR_UNSUPPORTED;
    }

    var params = pc.EncryptParams{ .id0 = parsed.map.id0 };
    if (pp.findDictValue(dict, "/V")) |p| params.v = @intCast(@max(0, (pp.parseIntAt(dict, p) orelse return error.ERR_INVALID_ARG).val));
    if (pp.findDictValue(dict, "/R")) |p| params.r = @intCast(@max(0, (pp.parseIntAt(dict, p) orelse return error.ERR_INVALID_ARG).val));
    if (pp.findDictValue(dict, "/P")) |p| params.p = @intCast((pp.parseIntAt(dict, p) orelse return error.ERR_INVALID_ARG).val);

    if (pp.findDictValue(dict, "/EncryptMetadata")) |p| {
        const q = pp.skipWsAndComments(dict, p);
        if (q + 5 <= dict.len and std.mem.eql(u8, dict[q .. q + 5], "false")) params.encrypt_metadata = false;
    }

    const default_bits: i64 = if (params.v >= 5) 256 else if (params.v >= 2) 128 else 40;
    const bits: i64 = if (pp.findDictValue(dict, "/Length")) |p| (if (pp.parseIntAt(dict, p)) |v| v.val else default_bits) else default_bits;
    params.key_bytes = @intCast(@divTrunc(@max(40, @min(bits, 256)), 8));

    try readDictBytes(alloc, dict, "/O", &params.o, &params.o_len);
    try readDictBytes(alloc, dict, "/U", &params.u, &params.u_len);
    try readDictBytes(alloc, dict, "/OE", &params.oe, &params.oe_len);
    try readDictBytes(alloc, dict, "/UE", &params.ue, &params.ue_len);

    if (params.v <= 3) {
        params.str_alg = .rc4;
        params.stm_alg = .rc4;
    } else {
        params.str_alg = resolveFilterAlg(dict, "/StrF", params.v);
        params.stm_alg = resolveFilterAlg(dict, "/StmF", params.v);
    }
    return params;
}

fn readDictBytes(alloc: std.mem.Allocator, dict: []const u8, key: []const u8, dst: []u8, out_len: *usize) platform.CoreError!void {
    const p = pp.findDictValue(dict, key) orelse return;
    const res = pp.parsePdfString(alloc, dict, p) catch return error.ERR_INVALID_ARG;
    defer alloc.free(res.bytes);
    const n = @min(res.bytes.len, dst.len);
    @memcpy(dst[0..n], res.bytes[0..n]);
    out_len.* = n;
}

fn resolveFilterAlg(dict: []const u8, field: []const u8, v: u32) pc.CipherAlg {
    const f_pos = pp.findDictValue(dict, field) orelse return if (v >= 5) .aes256 else .aes128;
    const f_name = pp.parseNameAt(dict, f_pos) orelse return .none;
    if (std.mem.eql(u8, f_name, "/Identity")) return .none;
    const cf_pos = pp.findDictValue(dict, "/CF") orelse return if (v >= 5) .aes256 else .aes128;
    const cf_end = pp.skipBalancedDict(dict, cf_pos);
    const cf_dict = dict[cf_pos..cf_end];
    const entry_pos = pp.findDictValue(cf_dict, f_name) orelse return if (v >= 5) .aes256 else .aes128;
    const entry_end = pp.skipBalancedDict(cf_dict, entry_pos);
    const entry_dict = cf_dict[entry_pos..entry_end];
    const cfm_pos = pp.findDictValue(entry_dict, "/CFM") orelse return .none;
    const cfm = pp.parseNameAt(entry_dict, cfm_pos) orelse return .none;
    if (std.mem.eql(u8, cfm, "/V2")) return .rc4;
    if (std.mem.eql(u8, cfm, "/AESV2")) return .aes128;
    if (std.mem.eql(u8, cfm, "/AESV3")) return .aes256;
    return .none;
}
