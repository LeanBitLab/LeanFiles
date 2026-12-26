const std = @import("std");
const hp = @import("html_parse.zig");
const dz = @import("docx_zip.zig");
pub const Source = dz.Source;
const platform = @import("../platform/probe.zig");

pub const MAX_XML_BYTES: usize = 4 * 1024 * 1024;
const MAX_RELS_BYTES: usize = 256 * 1024;
const MAX_CORE_BYTES: usize = 32 * 1024;

const RelEntry = struct { id: []const u8, target: []const u8 };
const PKind = enum { p, h1, h2, h3, li };

const CappedBuf = struct {
    alloc: std.mem.Allocator,
    list: std.ArrayList(u8) = .empty,
    max: usize,
    truncated: bool = false,

    fn add(self: *CappedBuf, data: []const u8) error{OutOfMemory}!void {
        if (self.list.items.len < self.max) {
            const take = @min(data.len, self.max - self.list.items.len);
            try self.list.appendSlice(self.alloc, data[0..take]);
            if (take < data.len) self.truncated = true;
        } else if (data.len > 0) {
            self.truncated = true;
        }
    }

    /// Stops at the cap, so an oversized entry is not inflated past it.
    fn drain(self: *CappedBuf, reader: *std.Io.Reader) platform.CoreError!void {
        var buf: [16384]u8 = undefined;
        while (!self.truncated) {
            const n = reader.readSliceShort(&buf) catch return error.ERR_IO;
            if (n == 0) break;
            self.add(buf[0..n]) catch return error.ERR_IO;
        }
    }

    fn deinit(self: *CappedBuf) void {
        self.list.deinit(self.alloc);
    }
};

/// Unpacks word/document.xml (+ rels/title) from a POSIX .docx file or in-memory bytes and
/// emits the HTML wire format via html_parse.
/// Invariant inv:DOCX-001: bounded decompression prevents ZIP bombs; preserves headings/lists/runs.
pub fn parseDocxStream(alloc: std.mem.Allocator, src: Source, out: []u8) !usize {
    var iter = dz.Iterator.init(src) catch return error.ERR_INVALID_ARG;
    var doc_xml = CappedBuf{ .alloc = alloc, .max = MAX_XML_BYTES };
    defer doc_xml.deinit();
    var rels_xml = CappedBuf{ .alloc = alloc, .max = MAX_RELS_BYTES };
    defer rels_xml.deinit();
    var core_xml = CappedBuf{ .alloc = alloc, .max = MAX_CORE_BYTES };
    defer core_xml.deinit();

    var found_doc = false;
    var name_buf: [512]u8 = undefined;
    while (iter.next() catch return error.ERR_INVALID_ARG) |entry| {
        if (entry.name_len > name_buf.len) continue;
        const name = name_buf[0..entry.name_len];
        src.readAt(entry.name_offset, name) catch return error.ERR_IO;

        if (std.mem.eql(u8, name, "word/document.xml")) {
            try extractEntry(src, entry, &doc_xml);
            found_doc = true;
        } else if (std.mem.eql(u8, name, "word/_rels/document.xml.rels")) {
            try extractEntry(src, entry, &rels_xml);
        } else if (std.mem.eql(u8, name, "docProps/core.xml")) {
            try extractEntry(src, entry, &core_xml);
        }
    }
    if (!found_doc) return error.ERR_INVALID_ARG;

    var rels_buf: [128]RelEntry = undefined;
    const rels = parseRels(rels_xml.list.items, &rels_buf);
    const title = extractXmlTagText(core_xml.list.items, "dc:title");

    var html: std.ArrayList(u8) = .empty;
    defer html.deinit(alloc);
    const xml = doc_xml.list.items;
    const xml_len = if (doc_xml.truncated) hp.wholeLen(xml) else xml.len;
    try ooxmlToHtml(alloc, xml[0..xml_len], doc_xml.truncated, title, rels, &html);
    return hp.parse(alloc, html.items, out, doc_xml.truncated) catch |e| switch (e) {
        error.ERR_NOSPC => return error.ERR_NOSPC,
        error.OutOfMemory => return error.ERR_NOSPC,
    };
}

fn extractEntry(src: Source, entry: dz.Entry, dst: *CappedBuf) platform.CoreError!void {
    if (entry.encrypted) return error.ERR_UNSUPPORTED;
    const data_off = dz.dataOffset(src, entry) catch return error.ERR_IO;
    switch (src) {
        .bytes => |bytes| {
            if (data_off > bytes.len or entry.compressed_size > bytes.len - data_off) return error.ERR_IO;
            var fixed = std.Io.Reader.fixed(bytes[@intCast(data_off)..][0..entry.compressed_size]);
            try inflateEntry(&fixed, entry.method, dst);
        },
        .file => |fr| {
            fr.seekTo(data_off) catch return error.ERR_IO;
            var lim_buf: [4096]u8 = undefined;
            var lim = fr.interface.limited(.limited(entry.compressed_size), &lim_buf);
            try inflateEntry(&lim.interface, entry.method, dst);
        },
    }
}

fn inflateEntry(input: *std.Io.Reader, method: u16, dst: *CappedBuf) platform.CoreError!void {
    switch (method) {
        0 => try dst.drain(input),
        8 => {
            var window: [std.compress.flate.max_window_len]u8 = undefined;
            var inflate = std.compress.flate.Decompress.init(input, .raw, &window);
            try dst.drain(&inflate.reader);
        },
        else => return error.ERR_UNSUPPORTED,
    }
}

fn ooxmlToHtml(alloc: std.mem.Allocator, xml: []const u8, cut: bool, title: []const u8, rels: []const RelEntry, out: *std.ArrayList(u8)) !void {
    if (title.len > 0) {
        try out.appendSlice(alloc, "<head><title>");
        try out.appendSlice(alloc, title);
        try out.appendSlice(alloc, "</title></head>");
    }
    try out.appendSlice(alloc, "<body>");

    var p_kind: PKind = .p;
    var open: ?PKind = null;
    var fresh = true; // no text of this paragraph was written yet
    var in_row = false;
    var cells: u32 = 0; // cells started since the last text of this row
    var bold = false;
    var italic = false;
    var code = false;
    var href: []const u8 = "";

    var i: usize = 0;
    while (i < xml.len) {
        if (xml[i] != '<') { i += 1; continue; }
        const gt = findTagEnd(xml, i + 1) orelse break;
        const raw = std.mem.trim(u8, xml[i + 1 .. gt], " \t\r\n");
        i = gt + 1;
        if (raw.len == 0 or raw[0] == '?' or raw[0] == '!') continue;

        const is_close = raw[0] == '/';
        const body = std.mem.trimStart(u8, if (is_close) raw[1..] else raw, " \t\r\n");
        const name_end = scanIdentEnd(body);
        if (name_end == 0) continue;
        const tag = body[0..name_end];
        const attrs = body[name_end..];

        if (std.mem.eql(u8, tag, "w:p") and !is_close) {
            p_kind = .p; fresh = true; bold = false; italic = false; code = false; href = "";
        } else if (std.mem.eql(u8, tag, "w:p") and is_close) {
            // Inside a table row the paragraph stays open, the next cell may join it.
            if (!in_row) {
                if (open) |k| try out.appendSlice(alloc, closeTagFor(k));
                open = null;
            }
        } else if (std.mem.eql(u8, tag, "w:pStyle") and !is_close) {
            if (attrVal(attrs, "w:val")) |v| p_kind = headingKind(v);
        } else if (std.mem.eql(u8, tag, "w:numPr") and !is_close) {
            if (p_kind == .p) p_kind = .li;
        } else if (std.mem.eql(u8, tag, "w:r") and !is_close) {
            bold = false; italic = false; code = false;
        } else if (std.mem.eql(u8, tag, "w:b") and !is_close) {
            bold = !isFalseAttr(attrs);
        } else if (std.mem.eql(u8, tag, "w:i") and !is_close) {
            italic = !isFalseAttr(attrs);
        } else if ((std.mem.eql(u8, tag, "w:rFonts") or std.mem.eql(u8, tag, "w:rStyle")) and !is_close) {
            if (isMonoFontOrStyle(attrs)) code = true;
        } else if (std.mem.eql(u8, tag, "w:hyperlink") and !is_close) {
            if (attrVal(attrs, "r:id")) |rid| href = lookupRel(rels, rid);
        } else if (std.mem.eql(u8, tag, "w:hyperlink") and is_close) {
            href = "";
        } else if ((std.mem.eql(u8, tag, "w:br") or std.mem.eql(u8, tag, "w:cr")) and !is_close) {
            if (open != null and !fresh) try out.appendSlice(alloc, "<br/>");
        } else if (std.mem.eql(u8, tag, "w:tab") and !is_close) {
            if (open != null and !fresh) try out.appendSlice(alloc, " ");
        } else if (std.mem.eql(u8, tag, "w:tc") and !is_close) {
            if (open != null) cells += 1;
        } else if (std.mem.eql(u8, tag, "w:tr")) {
            try out.appendSlice(alloc, if (is_close) "</div>" else "<div>");
            in_row = !is_close; open = null; cells = 0;
        } else if (std.mem.eql(u8, tag, "w:t") and !is_close and raw[raw.len - 1] != '/') {
            const end_t = std.mem.indexOfPos(u8, xml, i, "</w:t>") orelse if (cut) std.mem.indexOfScalarPos(u8, xml, i, '<') orelse xml.len else continue;
            const txt = xml[i..end_t];
            i = end_t + 6;
            if (txt.len > 0) {
                if (open != null and fresh) {
                    if (cells > 0 and open == .p and p_kind == .p) {
                        for (0..cells) |_| try out.appendSlice(alloc, "<td>");
                    } else {
                        try out.appendSlice(alloc, closeTagFor(open.?));
                        open = null;
                    }
                }
                if (open == null) { try out.appendSlice(alloc, openTagFor(p_kind)); open = p_kind; }
                fresh = false; cells = 0;
                try emitRun(alloc, out, txt, bold, italic, code, href);
            }
        }
    }
    try out.appendSlice(alloc, "</body>");
}

fn emitRun(alloc: std.mem.Allocator, out: *std.ArrayList(u8), txt: []const u8, bold: bool, italic: bool, code: bool, href: []const u8) !void {
    if (href.len > 0) { try out.appendSlice(alloc, "<a href=\""); try out.appendSlice(alloc, href); try out.appendSlice(alloc, "\">"); }
    if (bold) try out.appendSlice(alloc, "<b>");
    if (italic) try out.appendSlice(alloc, "<i>");
    if (code) try out.appendSlice(alloc, "<code>");
    try out.appendSlice(alloc, txt);
    if (code) try out.appendSlice(alloc, "</code>");
    if (italic) try out.appendSlice(alloc, "</i>");
    if (bold) try out.appendSlice(alloc, "</b>");
    if (href.len > 0) try out.appendSlice(alloc, "</a>");
}

fn parseRels(rels_xml: []const u8, out: *[128]RelEntry) []const RelEntry {
    var count: usize = 0;
    var i: usize = 0;
    while (i < rels_xml.len and count < out.len) {
        if (rels_xml[i] != '<') { i += 1; continue; }
        const gt = findTagEnd(rels_xml, i + 1) orelse break;
        const body = std.mem.trim(u8, rels_xml[i + 1 .. gt], " \t\r\n");
        i = gt + 1;
        if (!std.mem.startsWith(u8, body, "Relationship")) continue;
        const id = attrVal(body[12..], "Id") orelse continue;
        const target = attrVal(body[12..], "Target") orelse continue;
        out[count] = .{ .id = id, .target = target };
        count += 1;
    }
    return out[0..count];
}

fn lookupRel(rels: []const RelEntry, rid: []const u8) []const u8 {
    for (rels) |r| if (std.mem.eql(u8, r.id, rid)) return r.target;
    return "";
}

fn attrVal(attrs: []const u8, key: []const u8) ?[]const u8 {
    var i: usize = 0;
    while (i < attrs.len) {
        while (i < attrs.len and (attrs[i] == ' ' or attrs[i] == '\t' or attrs[i] == '/')) : (i += 1) {}
        const ks = i;
        while (i < attrs.len and attrs[i] != '=' and attrs[i] != ' ') : (i += 1) {}
        const k = attrs[ks..i];
        while (i < attrs.len and attrs[i] != '=') : (i += 1) {}
        if (i >= attrs.len) break;
        i += 1;
        while (i < attrs.len and attrs[i] == ' ') : (i += 1) {}
        if (i >= attrs.len) break;
        const q = attrs[i];
        if (q != '"' and q != '\'') continue;
        i += 1;
        const vs = i;
        while (i < attrs.len and attrs[i] != q) : (i += 1) {}
        const v = attrs[vs..i];
        if (i < attrs.len) i += 1;
        if (std.mem.eql(u8, k, key)) return v;
    }
    return null;
}

fn extractXmlTagText(xml: []const u8, tag: []const u8) []const u8 {
    var open_pat: [40]u8 = undefined;
    var close_pat: [40]u8 = undefined;
    const o = std.fmt.bufPrint(&open_pat, "<{s}>", .{tag}) catch return "";
    const c = std.fmt.bufPrint(&close_pat, "</{s}>", .{tag}) catch return "";
    const s = std.mem.indexOf(u8, xml, o) orelse return "";
    const e = std.mem.indexOfPos(u8, xml, s + o.len, c) orelse return "";
    return std.mem.trim(u8, xml[s + o.len .. e], " \t\r\n");
}

fn findTagEnd(buf: []const u8, start: usize) ?usize {
    var q: u8 = 0;
    var i = start;
    while (i < buf.len) : (i += 1) {
        if (q != 0) { if (buf[i] == q) q = 0; } else if (buf[i] == '"' or buf[i] == '\'') q = buf[i] else if (buf[i] == '>') return i;
    }
    return null;
}

fn scanIdentEnd(s: []const u8) usize {
    var n: usize = 0;
    while (n < s.len and s[n] != ' ' and s[n] != '\t' and s[n] != '/' and s[n] != '>') : (n += 1) {}
    return n;
}

fn isFalseAttr(attrs: []const u8) bool {
    const v = attrVal(attrs, "w:val") orelse return false;
    return std.mem.eql(u8, v, "0") or std.ascii.eqlIgnoreCase(v, "false");
}

fn headingKind(val: []const u8) PKind {
    if (std.ascii.eqlIgnoreCase(val, "Title") or std.ascii.eqlIgnoreCase(val, "Heading1") or std.ascii.eqlIgnoreCase(val, "heading 1") or std.mem.eql(u8, val, "1")) return .h1;
    if (std.ascii.eqlIgnoreCase(val, "Subtitle") or std.ascii.eqlIgnoreCase(val, "Heading2") or std.ascii.eqlIgnoreCase(val, "heading 2") or std.mem.eql(u8, val, "2")) return .h2;
    if (std.ascii.startsWithIgnoreCase(val, "Heading") or std.ascii.startsWithIgnoreCase(val, "heading ")) return .h3;
    return .p;
}

fn isMonoFontOrStyle(attrs: []const u8) bool {
    const hay = attrVal(attrs, "w:ascii") orelse attrVal(attrs, "w:val") orelse return false;
    return std.ascii.findIgnoreCase(hay, "mono") != null or std.ascii.findIgnoreCase(hay, "courier") != null or std.ascii.findIgnoreCase(hay, "consolas") != null or std.ascii.findIgnoreCase(hay, "code") != null;
}

fn openTagFor(k: PKind) []const u8 {
    return switch (k) { .h1 => "<h1>", .h2 => "<h2>", .h3 => "<h3>", .li => "<li>", .p => "<p>" };
}
fn closeTagFor(k: PKind) []const u8 {
    return switch (k) { .h1 => "</h1>", .h2 => "</h2>", .h3 => "</h3>", .li => "</li>", .p => "</p>" };
}
