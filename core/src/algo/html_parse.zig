const std = @import("std");
const he = @import("html_entity.zig");

pub const MAGIC: u32 = 0x4C464854; // "LFHT"
pub const FLAG_TRUNCATED: u32 = 1 << 0;
pub const BlockKind = enum(u8) { h1 = 0, h2 = 1, h3 = 2, p = 3, li = 4, quote = 5, pre = 6, hr = 7 };

pub const StyleBits = struct {
    pub const BOLD: u8 = 1 << 0;
    pub const ITALIC: u8 = 1 << 1;
    pub const CODE: u8 = 1 << 2;
    pub const LINK: u8 = 1 << 3;
};

const MAX_BLOCK_TEXT = 16 * 1024;
const MAX_BLOCK_SPANS = 256;
const MAX_HREF_POOL = 4096;

const Span = struct { start: u32, end: u32, style: u8, href_off: u16, href_len: u16 };
const IgnoreTag = enum { none, noscript, svg, template };

const Parser = struct {
    out: []u8,
    pos: usize = 0,
    blocks: u32 = 0,
    truncated: bool = false,
    kind: BlockKind = .p,
    pre: bool = false,
    ignore: IgnoreTag = .none,
    in_head: bool = false,
    cut: bool, // the input stops before the end of the file
    no_more_gt: bool = false,
    pending_space: bool = false,
    space_style: u8 = 0,
    text: [MAX_BLOCK_TEXT]u8 = undefined,
    text_len: usize = 0,
    spans: [MAX_BLOCK_SPANS]Span = undefined,
    span_count: usize = 0,
    href_pool: [MAX_HREF_POOL]u8 = undefined,
    href_pool_len: usize = 0,
    b_depth: u16 = 0,
    i_depth: u16 = 0,
    c_depth: u16 = 0,
    link_on: bool = false,
    link_href: [512]u8 = undefined,
    link_len: u16 = 0,
};

pub const ParseError = error{ ERR_NOSPC, OutOfMemory };
pub const decodeEntity = he.decodeEntity;
pub const wholeLen = he.wholeLen;

/// Single-pass bounded HTML to styled-block parser.
/// Invariant inv:HTML-001: bounded output into caller buffer, skips script/style, decodes entities.
pub fn parse(allocator: std.mem.Allocator, full_input: []const u8, out: []u8, input_truncated: bool) ParseError!usize {
    if (out.len < 32) return error.ERR_NOSPC;
    const input = if (input_truncated) full_input[0..he.wholeLen(full_input)] else full_input;
    const st = try allocator.create(Parser);
    defer allocator.destroy(st);
    st.* = .{ .out = out, .cut = input_truncated };

    var title_buf: [256]u8 = undefined;
    const title = he.extractTitle(input[0..@min(input.len, 16384)], &title_buf);
    if (14 + title.len > out.len) return error.ERR_NOSPC;
    std.mem.writeInt(u32, out[0..4], MAGIC, .little);
    std.mem.writeInt(u16, out[12..14], @intCast(title.len), .little);
    if (title.len > 0) @memcpy(out[14 .. 14 + title.len], title);
    st.pos = 14 + title.len;

    var i: usize = 0;
    while (i < input.len and !st.truncated) {
        if (input[i] == '<') {
            i = handleTag(st, input, i);
        } else if (st.ignore != .none or (st.in_head and he.isWs(input[i]))) {
            i += 1;
        } else if (st.in_head) {
            st.in_head = false; // text cannot be in the head, so the body has started
        } else if (input[i] == '&') {
            i = handleEntity(st, input, i);
        } else if (!st.pre and he.isWs(input[i])) {
            if (st.text_len > 0 and !st.pending_space) {
                st.pending_space = true;
                st.space_style = curStyle(st);
            }
            i += 1;
        } else {
            const start = i;
            while (i < input.len and input[i] != '<' and input[i] != '&' and (st.pre or !he.isWs(input[i]))) : (i += 1) {}
            emitText(st, input[start..i]);
        }
    }
    flushBlock(st, .p);
    std.mem.writeInt(u32, out[4..8], st.blocks, .little);
    std.mem.writeInt(u32, out[8..12], if (st.truncated or st.cut) FLAG_TRUNCATED else 0, .little);
    return st.pos;
}

fn curStyle(st: *const Parser) u8 {
    return (if (st.b_depth > 0) StyleBits.BOLD else 0) |
        (if (st.i_depth > 0) StyleBits.ITALIC else 0) |
        (if (st.c_depth > 0) StyleBits.CODE else 0) |
        (if (st.link_on) StyleBits.LINK else 0);
}

fn emitRawSpace(st: *Parser) void {
    if (!st.pending_space) return;
    st.pending_space = false;
    if (st.text_len == 0) return;
    if (st.text_len + 1 > MAX_BLOCK_TEXT) flushBlock(st, st.kind);
    const p: u32 = @intCast(st.text_len);
    st.text[st.text_len] = ' ';
    st.text_len += 1;
    addSpanStyled(st, p, p + 1, st.space_style);
}

fn emitText(st: *Parser, chunk: []const u8) void {
    if (chunk.len == 0 or st.truncated) return;
    emitRawSpace(st);
    const style = curStyle(st);
    var rem = chunk;
    while (rem.len > 0 and !st.truncated) {
        if (st.text_len >= MAX_BLOCK_TEXT) flushBlock(st, st.kind);
        if (st.truncated) return;
        const take = @min(rem.len, MAX_BLOCK_TEXT - st.text_len);
        const start: u32 = @intCast(st.text_len);
        @memcpy(st.text[st.text_len .. st.text_len + take], rem[0..take]);
        st.text_len += take;
        addSpanStyled(st, start, start + @as(u32, @intCast(take)), style);
        rem = rem[take..];
    }
}

fn addSpanStyled(st: *Parser, start: u32, end: u32, style: u8) void {
    if (style == 0 or end <= start) return;
    const href = if ((style & StyleBits.LINK) != 0) st.link_href[0..st.link_len] else "";
    if (st.span_count > 0) {
        const last = &st.spans[st.span_count - 1];
        const prev_href = st.href_pool[last.href_off .. last.href_off + last.href_len];
        if (last.style == style and last.end == start and std.mem.eql(u8, prev_href, href)) {
            last.end = end;
            return;
        }
    }
    if (st.span_count >= MAX_BLOCK_SPANS) return;
    var h_off: u16 = 0;
    var h_len: u16 = 0;
    if (href.len > 0 and st.href_pool_len + href.len <= MAX_HREF_POOL) {
        h_off = @intCast(st.href_pool_len);
        h_len = @intCast(href.len);
        @memcpy(st.href_pool[st.href_pool_len .. st.href_pool_len + href.len], href);
        st.href_pool_len += href.len;
    }
    st.spans[st.span_count] = .{ .start = start, .end = end, .style = style, .href_off = h_off, .href_len = h_len };
    st.span_count += 1;
}

fn flushBlock(st: *Parser, next_kind: BlockKind) void {
    defer {
        st.text_len = 0;
        st.span_count = 0;
        st.href_pool_len = 0;
        st.pending_space = false;
        st.kind = next_kind;
        st.pre = (next_kind == .pre);
    }
    if (st.truncated) return;
    const body = if (st.kind == .pre) std.mem.trim(u8, st.text[0..st.text_len], "\r\n") else std.mem.trimEnd(u8, st.text[0..st.text_len], " \t\r\n");
    if (st.kind != .hr and body.len == 0) return;
    // Spans index into the untrimmed text, and <pre> also trims from the front.
    if (st.kind == .pre and body.len > 0) {
        const lead: u32 = @intCast(@intFromPtr(body.ptr) - @intFromPtr(&st.text));
        for (st.spans[0..st.span_count]) |*sp| {
            sp.start -|= lead;
            sp.end -|= lead;
        }
    }
    var spans_out: usize = 0;
    var span_bytes: usize = 0;
    for (st.spans[0..st.span_count]) |sp| {
        if (sp.start >= body.len) continue;
        spans_out += 1;
        span_bytes += 9 + if ((sp.style & StyleBits.LINK) != 0) @as(usize, 2) + sp.href_len else 0;
    }
    if (st.pos + 7 + body.len + span_bytes > st.out.len) {
        st.truncated = true;
        return;
    }
    st.out[st.pos] = @intFromEnum(st.kind);
    std.mem.writeInt(u16, st.out[st.pos + 1 ..][0..2], @intCast(spans_out), .little);
    std.mem.writeInt(u32, st.out[st.pos + 3 ..][0..4], @intCast(body.len), .little);
    st.pos += 7;
    if (body.len > 0) @memcpy(st.out[st.pos .. st.pos + body.len], body);
    st.pos += body.len;
    for (st.spans[0..st.span_count]) |sp| {
        if (sp.start >= body.len) continue;
        std.mem.writeInt(u32, st.out[st.pos..][0..4], sp.start, .little);
        std.mem.writeInt(u32, st.out[st.pos + 4 ..][0..4], @min(sp.end, @as(u32, @intCast(body.len))), .little);
        st.out[st.pos + 8] = sp.style;
        st.pos += 9;
        if ((sp.style & StyleBits.LINK) != 0) {
            std.mem.writeInt(u16, st.out[st.pos..][0..2], sp.href_len, .little);
            st.pos += 2;
            if (sp.href_len > 0) @memcpy(st.out[st.pos .. st.pos + sp.href_len], st.href_pool[sp.href_off .. sp.href_off + sp.href_len]);
            st.pos += sp.href_len;
        }
    }
    st.blocks += 1;
}

fn handleEntity(st: *Parser, input: []const u8, i: usize) usize {
    const lim = @min(input.len, i + 14);
    const semi = std.mem.indexOfScalarPos(u8, input[0..lim], i + 1, ';') orelse {
        emitText(st, "&");
        return i + 1;
    };
    var tmp: [8]u8 = undefined;
    if (he.decodeEntity(input[i + 1 .. semi], &tmp)) |d| {
        emitText(st, d);
        return semi + 1;
    }
    emitText(st, "&");
    return i + 1;
}

fn handleTag(st: *Parser, input: []const u8, start: usize) usize {
    if (start + 4 <= input.len and std.mem.eql(u8, input[start .. start + 4], "<!--")) {
        return if (std.mem.indexOfPos(u8, input, start + 4, "-->")) |end| end + 3 else input.len;
    }
    if (start + 1 < input.len and (input[start + 1] == '!' or input[start + 1] == '?')) {
        return if (std.mem.indexOfScalarPos(u8, input, start + 2, '>')) |gt| gt + 1 else input.len;
    }
    const is_tag = start + 1 < input.len and (input[start + 1] == '/' or std.ascii.isAlphabetic(input[start + 1]));
    const gt = (if (is_tag and !st.no_more_gt) tagEnd(st, input, start + 1) else null) orelse {
        if (st.cut and (is_tag or start + 1 == input.len)) return input.len; // tag cut in half
        if (st.ignore == .none) {
            st.in_head = false;
            emitText(st, "<");
        }
        return start + 1;
    };
    const raw = std.mem.trim(u8, input[start + 1 .. gt], " \t\r\n");
    if (raw.len == 0) return gt + 1;
    const is_close = raw[0] == '/';
    const after_slash = std.mem.trimStart(u8, if (is_close) raw[1..] else raw, " \t\r\n");
    var name_end: usize = 0;
    while (name_end < after_slash.len and (std.ascii.isAlphanumeric(after_slash[name_end]) or after_slash[name_end] == '-' or after_slash[name_end] == '_')) : (name_end += 1) {}
    if (name_end == 0) return gt + 1;
    var name_buf: [24]u8 = undefined;
    const nlen = @min(name_end, name_buf.len);
    const tag = std.ascii.lowerString(name_buf[0..nlen], after_slash[0..nlen]);
    const self_closing = raw[raw.len - 1] == '/';

    // Their content is not markup, so a `<` in it must not be read as a tag.
    if (!is_close and !self_closing and isOneOf(tag, &.{ "script", "style", "title" })) return skipRawText(input, gt + 1, tag);
    if (std.mem.eql(u8, tag, "head") or std.mem.eql(u8, tag, "body")) {
        if (st.in_head) st.ignore = .none;
        st.in_head = !is_close and !self_closing and tag[0] == 'h';
        return gt + 1;
    }
    if (st.ignore != .none) {
        if (is_close and ignoreKind(tag) == st.ignore) st.ignore = .none;
        return gt + 1;
    }
    // `</head>` is optional: the first element that cannot be in the head ends it.
    if (st.in_head) {
        if (is_close or isOneOf(tag, &.{ "html", "meta", "link", "base" })) return gt + 1;
        if (ignoreKind(tag) == .none) st.in_head = false;
    }
    if (!is_close and !self_closing) {
        const ik = ignoreKind(tag);
        if (ik != .none) { st.ignore = ik; return gt + 1; }
    }
    applyTag(st, tag, is_close, self_closing, after_slash[name_end..]);
    return gt + 1;
}

/// A quote that is never closed must not hide the end of the tag. Without any `>` left, later tags are not searched again.
fn tagEnd(st: *Parser, input: []const u8, start: usize) ?usize {
    if (findTagEnd(input, start)) |gt| return gt;
    const gt = std.mem.indexOfScalarPos(u8, input, start, '>');
    st.no_more_gt = gt == null;
    return gt;
}

fn skipRawText(input: []const u8, start: usize, tag: []const u8) usize {
    var i = start;
    while (std.mem.indexOfPos(u8, input, i, "</")) |lt| {
        i = lt + 2;
        const end = i + tag.len;
        if (end < input.len and std.ascii.eqlIgnoreCase(input[i..end], tag) and !std.ascii.isAlphanumeric(input[end])) {
            return if (std.mem.indexOfScalarPos(u8, input, end, '>')) |gt| gt + 1 else input.len;
        }
    }
    return input.len;
}

fn findTagEnd(input: []const u8, start: usize) ?usize {
    var quote: u8 = 0;
    var i = start;
    while (i < input.len) : (i += 1) {
        const c = input[i];
        if (quote != 0) { if (c == quote) quote = 0; } else if (c == '"' or c == '\'') { quote = c; } else if (c == '>') return i;
    }
    return null;
}

fn ignoreKind(tag: []const u8) IgnoreTag {
    if (std.mem.eql(u8, tag, "noscript")) return .noscript;
    if (std.mem.eql(u8, tag, "svg")) return .svg;
    if (std.mem.eql(u8, tag, "template")) return .template;
    return .none;
}

fn applyTag(st: *Parser, tag: []const u8, is_close: bool, self_closing: bool, attrs: []const u8) void {
    if (std.mem.eql(u8, tag, "h1")) { flushBlock(st, if (is_close) .p else .h1); return; }
    if (std.mem.eql(u8, tag, "h2")) { flushBlock(st, if (is_close) .p else .h2); return; }
    if (tag.len == 2 and tag[0] == 'h' and tag[1] >= '3' and tag[1] <= '6') { flushBlock(st, if (is_close) .p else .h3); return; }
    if (std.mem.eql(u8, tag, "li")) { flushBlock(st, if (is_close) .p else .li); return; }
    if (std.mem.eql(u8, tag, "blockquote")) { flushBlock(st, if (is_close) .p else .quote); return; }
    if (std.mem.eql(u8, tag, "pre")) { flushBlock(st, if (is_close) .p else .pre); return; }
    if (std.mem.eql(u8, tag, "hr") and !is_close) { flushBlock(st, .hr); flushBlock(st, .p); return; }
    if (std.mem.eql(u8, tag, "br") and !is_close) { st.pending_space = false; emitText(st, "\n"); return; }
    if ((std.mem.eql(u8, tag, "td") or std.mem.eql(u8, tag, "th")) and !is_close) {
        if (st.text_len > 0) { st.pending_space = false; emitText(st, " | "); }
        return;
    }
    if (isBlockBoundary(tag)) { flushBlock(st, .p); return; }
    if (std.mem.eql(u8, tag, "b") or std.mem.eql(u8, tag, "strong")) {
        if (is_close) { st.b_depth -|= 1; } else if (!self_closing) st.b_depth +|= 1;
    } else if (std.mem.eql(u8, tag, "i") or std.mem.eql(u8, tag, "em")) {
        if (is_close) { st.i_depth -|= 1; } else if (!self_closing) st.i_depth +|= 1;
    } else if (std.mem.eql(u8, tag, "code") or std.mem.eql(u8, tag, "kbd") or std.mem.eql(u8, tag, "samp") or std.mem.eql(u8, tag, "tt")) {
        if (is_close) { st.c_depth -|= 1; } else if (!self_closing) st.c_depth +|= 1;
    } else if (std.mem.eql(u8, tag, "a")) {
        if (is_close) { st.link_on = false; st.link_len = 0; } else if (!self_closing) {
            st.link_on = true;
            st.link_len = @intCast(he.extractHref(attrs, &st.link_href).len);
        }
    }
}

fn isBlockBoundary(tag: []const u8) bool {
    return isOneOf(tag, &.{ "p", "div", "section", "article", "header", "footer", "main", "aside", "nav", "tr", "table", "ul", "ol", "dl", "dt", "dd", "figure", "figcaption" });
}

fn isOneOf(tag: []const u8, names: []const []const u8) bool {
    for (names) |n| if (std.mem.eql(u8, tag, n)) return true;
    return false;
}
