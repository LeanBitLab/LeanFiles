const std = @import("std");
const platform = @import("../platform/probe.zig");
const pc = @import("pdf_crypto.zig");
const pp = @import("pdf_parser.zig");
const px = @import("pdf_xref.zig");
const ped = @import("pdf_encrypt_dict.zig");
const pos = @import("pdf_objstm.zig");
const ptr = @import("pdf_trailer.zig");

const MAX_PDF_BYTES: usize = 64 * 1024 * 1024;

/// Parses `ops.decrypt_pdf` arena payload (`src_len, src, dst_len, dst, pw_len, pw`) and decrypts to `dst`.
pub fn dispatchDecryptPdf(payload: []const u8) platform.CoreError!u64 {
    if (payload.len < 12) return error.ERR_INVALID_ARG;
    const s_len = std.mem.readInt(u32, payload[0..4], .little);
    if (payload.len < 4 + s_len + 4) return error.ERR_INVALID_ARG;
    const src_path = payload[4 .. 4 + s_len];
    const d_off = 4 + s_len;
    const d_len = std.mem.readInt(u32, payload[d_off..][0..4], .little);
    if (payload.len < d_off + 4 + d_len + 4) return error.ERR_INVALID_ARG;
    const dst_path = payload[d_off + 4 .. d_off + 4 + d_len];
    const p_off = d_off + 4 + d_len;
    const pw_len = std.mem.readInt(u32, payload[p_off..][0..4], .little);
    if (pw_len > 256 or payload.len < p_off + 4 + pw_len) return error.ERR_INVALID_ARG;

    var pw_buf: [256]u8 = undefined;
    defer std.crypto.secureZero(u8, &pw_buf);
    @memcpy(pw_buf[0..pw_len], payload[p_off + 4 .. p_off + 4 + pw_len]);
    return decryptPdfFile(src_path, pw_buf[0..pw_len], dst_path);
}

/// Decrypts a POSIX PDF at `src_path` using `password` and writes an unlocked copy to `dst_path`.
/// Invariant inv:PDF-002: bounded read, password zeroed on exit, rejects wrong password with ERR_ACCES.
pub fn decryptPdfFile(src_path: []const u8, password: []u8, dst_path: []const u8) platform.CoreError!u64 {
    defer std.crypto.secureZero(u8, password);
    var src_p = try platform.resolveParentOat(src_path);
    defer src_p.parent.close(platform.io);
    const st = platform.fstatAtRaw(src_p.parent.handle, src_p.basename, true) catch |e| return platform.mapOpenError(e);
    if (st.is_dir or st.size <= 0) return error.ERR_INVALID_ARG;
    if (@as(u64, @intCast(st.size)) > MAX_PDF_BYTES) return error.ERR_NOSPC;

    const fd = try platform.openAtNoFollow(src_p.parent.handle, src_p.basename, .{ .ACCMODE = .RDONLY }, 0);
    defer platform.sys.close(fd);
    const alloc = std.heap.page_allocator;
    const raw = alloc.alloc(u8, @intCast(st.size)) catch return error.ERR_NOSPC;
    defer alloc.free(raw);

    var off: usize = 0;
    while (off < raw.len) {
        const n = platform.sys.read(fd, raw[off..]) catch return error.ERR_IO;
        if (n == 0) break;
        off += n;
    }
    const unlocked = try decryptPdfBytes(alloc, raw[0..off], password);
    defer alloc.free(unlocked);

    var dst_p = try platform.resolveParentOat(dst_path);
    defer dst_p.parent.close(platform.io);
    const out_fd = try platform.createTruncate(dst_path);
    defer platform.sys.close(out_fd);
    platform.sys.writeAll(out_fd, unlocked) catch return error.ERR_IO;
    return @intCast(unlocked.len);
}

pub noinline fn decryptPdfBytes(alloc: std.mem.Allocator, data: []const u8, password: []const u8) platform.CoreError![]u8 {
    var parsed = try px.parseXrefChain(alloc, data);
    defer parsed.deinit();

    const params = try ped.parseEncryptParams(alloc, data, &parsed);
    var ctx = try pc.deriveDecryptCtx(params, password);
    defer ctx.wipe();

    var out: std.ArrayList(u8) = .empty;
    errdefer out.deinit(alloc);
    out.appendSlice(alloc, "%PDF-1.7\n%\xE2\xE3\xCF\xD3\n") catch return error.ERR_NOSPC;

    var emitted: std.ArrayList(ptr.EmittedObj) = .empty;
    defer emitted.deinit(alloc);

    var keys: std.ArrayList(u32) = .empty;
    defer keys.deinit(alloc);
    var it = parsed.map.entries.iterator();
    while (it.next()) |e| keys.append(alloc, e.key_ptr.*) catch return error.ERR_NOSPC;
    sortU32(keys.items);

    var objstm_cache = std.AutoHashMap(u32, []u8).init(alloc);
    defer {
        var vit = objstm_cache.valueIterator();
        while (vit.next()) |v| alloc.free(v.*);
        objstm_cache.deinit();
    }

    for (keys.items) |obj_num| {
        if (parsed.map.encrypt_ref) |er| if (er.num == obj_num) continue;
        if (parsed.skip_objs.contains(obj_num)) continue;
        const loc = parsed.map.entries.get(obj_num).?;
        switch (loc) {
            .offset => |obj_off| {
                const hdr = px.findObjHeaderEnd(data, obj_off) orelse continue;
                if (pos.isObjStm(data, hdr.body_start)) continue;
                const write_off = out.items.len;
                try emitTopLevelObject(alloc, data, hdr.num, hdr.gen, hdr.body_start, ctx, &out);
                emitted.append(alloc, .{ .num = obj_num, .off = write_off }) catch return error.ERR_NOSPC;
            },
            .compressed => |comp| {
                const body = try pos.extractFromObjStm(alloc, data, &parsed, &objstm_cache, comp.stm_num, comp.index, ctx);
                const write_off = out.items.len;
                try ptr.appendUint(alloc, &out, obj_num);
                out.appendSlice(alloc, " 0 obj\n") catch return error.ERR_NOSPC;
                out.appendSlice(alloc, body) catch return error.ERR_NOSPC;
                out.appendSlice(alloc, "\nendobj\n") catch return error.ERR_NOSPC;
                emitted.append(alloc, .{ .num = obj_num, .off = write_off }) catch return error.ERR_NOSPC;
            },
        }
    }

    try ptr.writeTrailer(alloc, &out, emitted.items, &parsed.map);
    return out.toOwnedSlice(alloc) catch return error.ERR_NOSPC;
}

noinline fn sortU32(items: []u32) void {
    var gap = items.len / 2;
    while (gap > 0) : (gap /= 2) {
        for (gap..items.len) |i| {
            const v = items[i];
            var j = i;
            while (j >= gap and items[j - gap] > v) : (j -= gap) items[j] = items[j - gap];
            items[j] = v;
        }
    }
}

noinline fn emitTopLevelObject(
    alloc: std.mem.Allocator,
    data: []const u8,
    num: u32,
    gen: u16,
    body_start: usize,
    ctx: pc.DecryptCtx,
    out: *std.ArrayList(u8),
) platform.CoreError!void {
    try ptr.appendUint(alloc, out, num);
    out.append(alloc, ' ') catch return error.ERR_NOSPC;
    try ptr.appendUint(alloc, out, gen);
    out.appendSlice(alloc, " obj\n") catch return error.ERR_NOSPC;

    const first = pp.skipWsAndComments(data, body_start);
    if (first + 1 < data.len and data[first] == '<' and data[first + 1] == '<') {
        const dict_end = pp.skipBalancedDict(data, first);
        if (px.findStreamBounds(data, first, dict_end)) |stm| {
            const skip_meta = !ctx.encrypt_metadata and isMetadataDict(data[first..dict_end]);
            const dec_stm = if (skip_meta)
                alloc.dupe(u8, data[stm.stm_start..stm.stm_end]) catch return error.ERR_NOSPC
            else
                try pc.decryptObjectBytes(alloc, ctx, num, gen, ctx.stm_alg, data[stm.stm_start..stm.stm_end]);
            defer alloc.free(dec_stm);

            try emitRewrittenTokens(alloc, data[first..dict_end], num, gen, ctx, skip_meta, dec_stm.len, out);
            out.appendSlice(alloc, "\nstream\n") catch return error.ERR_NOSPC;
            out.appendSlice(alloc, dec_stm) catch return error.ERR_NOSPC;
            out.appendSlice(alloc, "\nendstream\nendobj\n") catch return error.ERR_NOSPC;
            return;
        }
    }

    const end_obj = findEndObj(data, first) orelse return error.ERR_INVALID_ARG;
    try emitRewrittenTokens(alloc, data[first..end_obj], num, gen, ctx, false, null, out);
    out.appendSlice(alloc, "\nendobj\n") catch return error.ERR_NOSPC;
}

fn isMetadataDict(dict: []const u8) bool {
    const tp = pp.findDictValue(dict, "/Type") orelse return false;
    const name = pp.parseNameAt(dict, tp) orelse return false;
    return std.mem.eql(u8, name, "/Metadata");
}

fn findEndObj(data: []const u8, start: usize) ?usize {
    var p = start;
    while (p < data.len) {
        p = pp.skipWsAndComments(data, p);
        if (p + 6 <= data.len and std.mem.eql(u8, data[p .. p + 6], "endobj")) return p;
        const next = pp.skipValue(data, p);
        p = if (next <= p) p + 1 else next;
    }
    return null;
}

noinline fn emitRewrittenTokens(
    alloc: std.mem.Allocator,
    slice: []const u8,
    num: u32,
    gen: u16,
    ctx: pc.DecryptCtx,
    skip_strings: bool,
    new_stream_len: ?usize,
    out: *std.ArrayList(u8),
) platform.CoreError!void {
    var p: usize = 0;
    while (p < slice.len) {
        if (slice[p] == '%') {
            const start = p;
            while (p < slice.len and slice[p] != '\n' and slice[p] != '\r') : (p += 1) {}
            out.appendSlice(alloc, slice[start..p]) catch return error.ERR_NOSPC;
        } else if ((slice[p] == '(' or (slice[p] == '<' and (p + 1 >= slice.len or slice[p + 1] != '<'))) and !skip_strings and ctx.str_alg != .none) {
            const parsed = pp.parsePdfString(alloc, slice, p) catch {
                out.append(alloc, slice[p]) catch return error.ERR_NOSPC;
                p += 1;
                continue;
            };
            defer alloc.free(parsed.bytes);
            const dec = try pc.decryptObjectBytes(alloc, ctx, num, gen, ctx.str_alg, parsed.bytes);
            defer alloc.free(dec);
            try ptr.writeHexString(alloc, dec, out);
            p = parsed.next;
        } else if (new_stream_len != null and p + 7 <= slice.len and std.mem.eql(u8, slice[p .. p + 7], "/Length") and
            (p + 7 == slice.len or pp.isWs(slice[p + 7]) or pp.isDelim(slice[p + 7])))
        {
            out.appendSlice(alloc, "/Length ") catch return error.ERR_NOSPC;
            try ptr.appendUint(alloc, out, new_stream_len.?);
            var vp = pp.skipWsAndComments(slice, p + 7);
            if (pp.parseRefAt(slice, vp)) |_| {
                const n = pp.parseIntAt(slice, vp).?;
                const g = pp.parseIntAt(slice, n.next).?;
                vp = pp.skipWsAndComments(slice, g.next) + 1;
            } else {
                vp = pp.skipValue(slice, vp);
            }
            p = vp;
        } else if (slice[p] == '<' and p + 1 < slice.len and slice[p + 1] == '<') {
            out.appendSlice(alloc, "<<") catch return error.ERR_NOSPC;
            p += 2;
        } else {
            out.append(alloc, slice[p]) catch return error.ERR_NOSPC;
            p += 1;
        }
    }
}
