const std = @import("std");
const platform = @import("../platform/probe.zig");
const pc = @import("pdf_crypto.zig");

pub const ObjLoc = union(enum) {
    offset: usize,
    compressed: struct { stm_num: u32, index: u32 },
};

pub const ObjRef = struct { num: u32, gen: u16 };

pub const XrefMap = struct {
    entries: std.AutoHashMap(u32, ObjLoc),
    root_ref: ?ObjRef = null,
    info_ref: ?ObjRef = null,
    encrypt_ref: ?ObjRef = null,
    id0: []u8 = &.{},
    alloc: std.mem.Allocator,

    pub fn deinit(self: *XrefMap) void {
        self.entries.deinit();
        if (self.id0.len > 0) self.alloc.free(self.id0);
    }
};

pub fn isWs(b: u8) bool {
    return b == 0 or b == '\t' or b == '\n' or b == 0x0C or b == '\r' or b == ' ';
}

pub fn isDelim(b: u8) bool {
    return switch (b) {
        '(', ')', '<', '>', '[', ']', '{', '}', '/', '%' => true,
        else => false,
    };
}

pub fn skipWsAndComments(data: []const u8, pos_in: usize) usize {
    var pos = pos_in;
    while (pos < data.len) {
        if (isWs(data[pos])) {
            pos += 1;
        } else if (data[pos] == '%') {
            while (pos < data.len and data[pos] != '\n' and data[pos] != '\r') : (pos += 1) {}
        } else {
            break;
        }
    }
    return pos;
}

/// Parses a PDF literal `(...)` or hex `<...>` string starting at `pos`, returning decoded bytes and end index.
pub noinline fn parsePdfString(alloc: std.mem.Allocator, data: []const u8, pos_in: usize) !struct { bytes: []u8, next: usize } {
    var pos = skipWsAndComments(data, pos_in);
    if (pos >= data.len) return error.ERR_INVALID_ARG;
    var out: std.ArrayList(u8) = .empty;
    errdefer out.deinit(alloc);

    if (data[pos] == '(') {
        pos += 1;
        var depth: usize = 1;
        while (pos < data.len and depth > 0) {
            const c = data[pos];
            pos += 1;
            if (c == '(') {
                depth += 1;
                out.append(alloc, '(') catch return error.ERR_NOSPC;
            } else if (c == ')') {
                depth -= 1;
                if (depth > 0) out.append(alloc, ')') catch return error.ERR_NOSPC;
            } else if (c == '\\' and pos < data.len) {
                const esc = data[pos];
                pos += 1;
                switch (esc) {
                    'n' => out.append(alloc, '\n') catch return error.ERR_NOSPC,
                    'r' => out.append(alloc, '\r') catch return error.ERR_NOSPC,
                    't' => out.append(alloc, '\t') catch return error.ERR_NOSPC,
                    'b' => out.append(alloc, 0x08) catch return error.ERR_NOSPC,
                    'f' => out.append(alloc, 0x0C) catch return error.ERR_NOSPC,
                    '\r' => if (pos < data.len and data[pos] == '\n') { pos += 1; },
                    '\n' => {},
                    '0'...'7' => {
                        var oct: u8 = esc - '0';
                        var k: usize = 0;
                        while (k < 2 and pos < data.len and data[pos] >= '0' and data[pos] <= '7') : (k += 1) {
                            oct = oct *% 8 +% (data[pos] - '0');
                            pos += 1;
                        }
                        out.append(alloc, oct) catch return error.ERR_NOSPC;
                    },
                    else => out.append(alloc, esc) catch return error.ERR_NOSPC,
                }
            } else {
                out.append(alloc, c) catch return error.ERR_NOSPC;
            }
        }
        return .{ .bytes = out.toOwnedSlice(alloc) catch return error.ERR_NOSPC, .next = pos };
    } else if (data[pos] == '<' and (pos + 1 >= data.len or data[pos + 1] != '<')) {
        pos += 1;
        var hi: ?u8 = null;
        while (pos < data.len and data[pos] != '>') {
            const c = data[pos];
            pos += 1;
            if (isWs(c)) continue;
            const nib = hexVal(c) orelse return error.ERR_INVALID_ARG;
            if (hi) |h| {
                out.append(alloc, (h << 4) | nib) catch return error.ERR_NOSPC;
                hi = null;
            } else {
                hi = nib;
            }
        }
        if (hi) |h| out.append(alloc, h << 4) catch return error.ERR_NOSPC;
        if (pos < data.len and data[pos] == '>') pos += 1;
        return .{ .bytes = out.toOwnedSlice(alloc) catch return error.ERR_NOSPC, .next = pos };
    }
    return error.ERR_INVALID_ARG;
}

fn hexVal(c: u8) ?u8 {
    return switch (c) {
        '0'...'9' => c - '0',
        'a'...'f' => c - 'a' + 10,
        'A'...'F' => c - 'A' + 10,
        else => null,
    };
}

/// Skips one balanced PDF value starting at `pos` (dict, array, string, hex, name, or atom).
pub noinline fn skipValue(data: []const u8, pos_in: usize) usize {
    return skipNested(data, pos_in, 0);
}

const MAX_NESTING = 64;

fn skipNested(data: []const u8, pos_in: usize, depth: usize) usize {
    if (depth > MAX_NESTING) return data.len;
    var pos = skipWsAndComments(data, pos_in);
    if (pos >= data.len) return pos;
    if (data[pos] == '(') {
        pos += 1;
        var d: usize = 1;
        while (pos < data.len and d > 0) : (pos += 1) {
            if (data[pos] == '\\') { if (pos + 1 < data.len) pos += 1; continue; }
            if (data[pos] == '(') d += 1 else if (data[pos] == ')') d -= 1;
        }
        return pos;
    }
    if (data[pos] == '<' and pos + 1 < data.len and data[pos + 1] == '<') {
        return skipDict(data, pos, depth);
    }
    if (data[pos] == '<') {
        while (pos < data.len and data[pos] != '>') : (pos += 1) {}
        return @min(pos + 1, data.len);
    }
    if (data[pos] == '[') {
        pos += 1;
        while (pos < data.len) {
            pos = skipWsAndComments(data, pos);
            if (pos >= data.len) break;
            if (data[pos] == ']') return pos + 1;
            const next = skipNested(data, pos, depth + 1);
            pos = if (next == pos) pos + 1 else next;
        }
        return pos;
    }
    if (data[pos] == '/') pos += 1;
    while (pos < data.len and !isWs(data[pos]) and !isDelim(data[pos])) : (pos += 1) {}
    return pos;
}

pub fn skipBalancedDict(data: []const u8, pos_in: usize) usize {
    return skipDict(data, pos_in, 0);
}

fn skipDict(data: []const u8, pos_in: usize, depth: usize) usize {
    var pos = pos_in;
    if (pos + 1 >= data.len or data[pos] != '<' or data[pos + 1] != '<') return pos;
    pos += 2;
    while (pos < data.len) {
        pos = skipWsAndComments(data, pos);
        if (pos + 1 < data.len and data[pos] == '>' and data[pos + 1] == '>') return pos + 2;
        if (pos >= data.len) break;
        const next = skipNested(data, pos, depth + 1);
        if (next == pos) return pos + 1;
        pos = next;
    }
    return pos;
}

/// Finds the start index of the value for `key` (e.g. `"/Encrypt"`) inside a `<< ... >>` dict slice.
pub noinline fn findDictValue(dict_slice: []const u8, key: []const u8) ?usize {
    var pos = skipWsAndComments(dict_slice, 0);
    if (pos + 1 >= dict_slice.len or dict_slice[pos] != '<' or dict_slice[pos + 1] != '<') return null;
    pos += 2;
    while (pos < dict_slice.len) {
        pos = skipWsAndComments(dict_slice, pos);
        if (pos + 1 < dict_slice.len and dict_slice[pos] == '>' and dict_slice[pos + 1] == '>') return null;
        if (pos >= dict_slice.len or dict_slice[pos] != '/') return null;
        const k_start = pos;
        pos += 1;
        while (pos < dict_slice.len and !isWs(dict_slice[pos]) and !isDelim(dict_slice[pos])) : (pos += 1) {}
        const k_tok = dict_slice[k_start..pos];
        const v_start = skipWsAndComments(dict_slice, pos);
        if (std.mem.eql(u8, k_tok, key)) return v_start;
        pos = skipValue(dict_slice, v_start);
        while (pos < dict_slice.len) {
            pos = skipWsAndComments(dict_slice, pos);
            if (pos >= dict_slice.len or dict_slice[pos] == '/') break;
            if (pos + 1 < dict_slice.len and dict_slice[pos] == '>' and dict_slice[pos + 1] == '>') break;
            const next = skipValue(dict_slice, pos);
            if (next <= pos) break;
            pos = next;
        }
    }
    return null;
}

pub fn parseIntAt(data: []const u8, pos_in: usize) ?struct { val: i64, next: usize } {
    const start = skipWsAndComments(data, pos_in);
    var end = start;
    if (end < data.len and (data[end] == '-' or data[end] == '+')) end += 1;
    while (end < data.len and std.ascii.isDigit(data[end])) : (end += 1) {}
    if (end == start) return null;
    const val = std.fmt.parseInt(i64, data[start..end], 10) catch return null;
    return .{ .val = val, .next = end };
}

pub fn parseRefAt(data: []const u8, pos_in: usize) ?ObjRef {
    const n = parseIntAt(data, pos_in) orelse return null;
    const g = parseIntAt(data, n.next) orelse return null;
    const r_pos = skipWsAndComments(data, g.next);
    if (r_pos >= data.len or data[r_pos] != 'R') return null;
    if (n.val < 0 or g.val < 0 or g.val > 65535) return null;
    return .{ .num = @intCast(n.val), .gen = @intCast(g.val) };
}

pub fn parseNameAt(data: []const u8, pos_in: usize) ?[]const u8 {
    var pos = skipWsAndComments(data, pos_in);
    if (pos >= data.len or data[pos] != '/') return null;
    const start = pos;
    pos += 1;
    while (pos < data.len and !isWs(data[pos]) and !isDelim(data[pos])) : (pos += 1) {}
    return data[start..pos];
}

pub noinline fn flateDecodeBounded(alloc: std.mem.Allocator, raw: []const u8, max_bytes: usize) platform.CoreError![]u8 {
    var reader = std.Io.Reader.fixed(raw);
    var window: [std.compress.flate.max_window_len]u8 = undefined;
    var dec = std.compress.flate.Decompress.init(&reader, .zlib, &window);
    var out: std.ArrayList(u8) = .empty;
    errdefer out.deinit(alloc);
    var buf: [8192]u8 = undefined;
    while (true) {
        const n = dec.reader.readSliceShort(&buf) catch return error.ERR_INVALID_ARG;
        if (n == 0) break;
        if (out.items.len + n > max_bytes) return error.ERR_NOSPC;
        out.appendSlice(alloc, buf[0..n]) catch return error.ERR_NOSPC;
    }
    return out.toOwnedSlice(alloc) catch return error.ERR_NOSPC;
}

pub noinline fn applyPngPredictor(alloc: std.mem.Allocator, data: []const u8, predictor: i64, cols: usize) platform.CoreError![]u8 {
    if (predictor <= 1) return alloc.dupe(u8, data) catch return error.ERR_NOSPC;
    if (predictor < 10 or cols == 0) return error.ERR_UNSUPPORTED;
    const stride = cols + 1;
    if (data.len % stride != 0) return error.ERR_INVALID_ARG;
    const rows = data.len / stride;
    const out = alloc.alloc(u8, rows * cols) catch return error.ERR_NOSPC;
    errdefer alloc.free(out);
    for (0..rows) |r| {
        const filt = data[r * stride];
        const src = data[r * stride + 1 .. (r + 1) * stride];
        const dst = out[r * cols .. (r + 1) * cols];
        const prev = if (r > 0) out[(r - 1) * cols .. r * cols] else null;
        for (0..cols) |c| {
            const left: u8 = if (c > 0) dst[c - 1] else 0;
            const up: u8 = if (prev) |p| p[c] else 0;
            const ul: u8 = if (prev != null and c > 0) prev.?[c - 1] else 0;
            dst[c] = switch (filt) {
                0 => src[c],
                1 => src[c] +% left,
                2 => src[c] +% up,
                3 => src[c] +% @as(u8, @intCast((@as(u16, left) + @as(u16, up)) / 2)),
                4 => src[c] +% paeth(left, up, ul),
                else => return error.ERR_UNSUPPORTED,
            };
        }
    }
    return out;
}

fn paeth(a: u8, b: u8, c: u8) u8 {
    const p: i32 = @as(i32, a) + @as(i32, b) - @as(i32, c);
    const pa = @abs(p - @as(i32, a));
    const pb = @abs(p - @as(i32, b));
    const pc_val = @abs(p - @as(i32, c));
    if (pa <= pb and pa <= pc_val) return a;
    if (pb <= pc_val) return b;
    return c;
}
