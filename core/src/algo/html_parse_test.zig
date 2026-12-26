const std = @import("std");
const hp = @import("html_parse.zig");

const OracleSpan = struct { start: u32, end: u32, style: u8, href: []const u8 };
const OracleBlock = struct { kind: hp.BlockKind, text: []const u8, spans: []const OracleSpan };

const DecodedDoc = struct {
    blocks: std.array_list.Managed(OracleBlock),
    spans_mem: std.array_list.Managed(OracleSpan),
    flags: u32,
    title: []const u8,
};

fn decodeWire(alloc: std.mem.Allocator, buf: []const u8) !DecodedDoc {
    try std.testing.expect(buf.len >= 14);
    try std.testing.expectEqual(hp.MAGIC, std.mem.readInt(u32, buf[0..4], .little));
    const block_count = std.mem.readInt(u32, buf[4..8], .little);
    const flags = std.mem.readInt(u32, buf[8..12], .little);
    const tlen = std.mem.readInt(u16, buf[12..14], .little);
    var pos: usize = 14;
    const title = buf[pos .. pos + tlen];
    pos += tlen;

    var doc = DecodedDoc{
        .blocks = .init(alloc),
        .spans_mem = .init(alloc),
        .flags = flags,
        .title = title,
    };
    var b: u32 = 0;
    while (b < block_count) : (b += 1) {
        const kind: hp.BlockKind = @enumFromInt(buf[pos]);
        const sc = std.mem.readInt(u16, buf[pos + 1 ..][0..2], .little);
        const tl = std.mem.readInt(u32, buf[pos + 3 ..][0..4], .little);
        pos += 7;
        const txt = buf[pos .. pos + tl];
        pos += tl;
        const s_start = doc.spans_mem.items.len;
        var s: u16 = 0;
        while (s < sc) : (s += 1) {
            const st = std.mem.readInt(u32, buf[pos..][0..4], .little);
            const en = std.mem.readInt(u32, buf[pos + 4 ..][0..4], .little);
            const sty = buf[pos + 8];
            pos += 9;
            var href: []const u8 = "";
            if ((sty & hp.StyleBits.LINK) != 0) {
                const hl = std.mem.readInt(u16, buf[pos..][0..2], .little);
                pos += 2;
                href = buf[pos .. pos + hl];
                pos += hl;
            }
            try doc.spans_mem.append(.{ .start = st, .end = en, .style = sty, .href = href });
        }
        try doc.blocks.append(.{ .kind = kind, .text = txt, .spans = doc.spans_mem.items[s_start .. s_start + sc] });
    }
    try std.testing.expectEqual(buf.len, pos);
    return doc;
}

/// Naive independent oracle stripping tags/scripts/styles for plain-text equivalence checks.
fn naiveStripTextOracle(alloc: std.mem.Allocator, html: []const u8) ![]u8 {
    var out: std.array_list.Managed(u8) = .init(alloc);
    var i: usize = 0;
    var in_ign = false;
    var ign_end: []const u8 = "";
    while (i < html.len) {
        if (in_ign) {
            if (i + ign_end.len <= html.len and std.ascii.eqlIgnoreCase(html[i .. i + ign_end.len], ign_end)) {
                in_ign = false;
                i += ign_end.len;
            } else i += 1;
        } else if (html[i] == '<') {
            if (i + 7 <= html.len and std.ascii.eqlIgnoreCase(html[i .. i + 7], "<script")) {
                in_ign = true;
                ign_end = "</script>";
            } else if (i + 6 <= html.len and std.ascii.eqlIgnoreCase(html[i .. i + 6], "<style")) {
                in_ign = true;
                ign_end = "</style>";
            } else if (i + 5 <= html.len and std.ascii.eqlIgnoreCase(html[i .. i + 5], "<head")) {
                in_ign = true;
                ign_end = "</head>";
            }
            while (i < html.len and html[i] != '>') : (i += 1) {}
            if (i < html.len) i += 1;
            try out.append(' ');
        } else if (html[i] == '&') {
            if (std.mem.indexOfScalarPos(u8, html, i + 1, ';')) |semi| {
                var tmp: [8]u8 = undefined;
                if (hp.decodeEntity(html[i + 1 .. semi], &tmp)) |d| {
                    try out.appendSlice(d);
                    i = semi + 1;
                    continue;
                }
            }
            try out.append('&');
            i += 1;
        } else {
            try out.append(html[i]);
            i += 1;
        }
    }
    var norm: std.array_list.Managed(u8) = .init(alloc);
    var sp = false;
    for (out.items) |c| {
        if (c == ' ' or c == '\n' or c == '\r' or c == '\t') {
            sp = true;
        } else {
            if (sp and norm.items.len > 0) try norm.append(' ');
            sp = false;
            try norm.append(c);
        }
    }
    out.deinit();
    return norm.toOwnedSlice();
}

test "inv:HTML-001 html_parse matches oracle, preserves structure, spans, and entity decoding" {
    const T = std.testing;
    const alloc = T.allocator;
    const html =
        \\<!doctype html>
        \\<html><head><title lang="en">Docs &amp; Notes</title><style>body{color:red;}</style></head>
        \\<body>
        \\<!-- ignored comment -->
        \\<h1>Hello &lt;World&gt;</h1>
        \\<p>Visit <a href="https://example.com/?a=1&amp;b=2">Example &#x41;</a> and <b>bold <code>fn()</code></b>.</p>
        \\<script>const z = "<p>ignored</p>";</script>
        \\<ul><li>First item</li><li>Second item</li></ul>
        \\<hr/>
        \\<blockquote>Quote &#65; line</blockquote>
        \\<pre>line1
        \\  line2</pre>
        \\</body></html>
    ;
    var wire: [16384]u8 = undefined;
    const wr = try hp.parse(alloc, html, &wire, false);
    var doc = try decodeWire(alloc, wire[0..wr]);
    defer doc.blocks.deinit();
    defer doc.spans_mem.deinit();

    try T.expectEqual(@as(u32, 0), doc.flags);
    try T.expectEqualStrings("Docs & Notes", doc.title);
    try T.expectEqual(@as(usize, 7), doc.blocks.items.len);
    try T.expectEqual(hp.BlockKind.h1, doc.blocks.items[0].kind);
    try T.expectEqualStrings("Hello <World>", doc.blocks.items[0].text);
    try T.expectEqual(hp.BlockKind.p, doc.blocks.items[1].kind);
    try T.expectEqualStrings("Visit Example A and bold fn().", doc.blocks.items[1].text);
    try T.expectEqual(@as(usize, 3), doc.blocks.items[1].spans.len);
    try T.expectEqualStrings("https://example.com/?a=1&b=2", doc.blocks.items[1].spans[0].href);
    try T.expectEqual(hp.StyleBits.BOLD, doc.blocks.items[1].spans[1].style);
    try T.expectEqual(hp.StyleBits.BOLD | hp.StyleBits.CODE, doc.blocks.items[1].spans[2].style);
    try T.expectEqual(hp.BlockKind.li, doc.blocks.items[2].kind);
    try T.expectEqual(hp.BlockKind.li, doc.blocks.items[3].kind);
    try T.expectEqual(hp.BlockKind.hr, doc.blocks.items[4].kind);
    try T.expectEqual(hp.BlockKind.quote, doc.blocks.items[5].kind);
    try T.expectEqual(hp.BlockKind.pre, doc.blocks.items[6].kind);
    try T.expectEqualStrings("line1\n  line2", doc.blocks.items[6].text);

    // Compare joined plain text against naive stripper on prose subset.
    const simple = "<head><style>x{}</style></head><p>Alpha &amp; <b>Beta</b></p><script>bad</script><p>Gamma &#66;</p>";
    const wr2 = try hp.parse(alloc, simple, &wire, false);
    var d2 = try decodeWire(alloc, wire[0..wr2]);
    defer d2.blocks.deinit();
    defer d2.spans_mem.deinit();
    const oracle = try naiveStripTextOracle(alloc, simple);
    defer alloc.free(oracle);
    var joined: std.array_list.Managed(u8) = .init(alloc);
    defer joined.deinit();
    for (d2.blocks.items, 0..) |blk, idx| {
        if (idx > 0) try joined.append(' ');
        try joined.appendSlice(blk.text);
    }
    try T.expectEqualStrings(oracle, joined.items);

    // Bounded tiny buffer sets truncated flag without crashing.
    var tiny: [64]u8 = undefined;
    const wr3 = try hp.parse(alloc, html, &tiny, false);
    var d3 = try decodeWire(alloc, tiny[0..wr3]);
    defer d3.blocks.deinit();
    defer d3.spans_mem.deinit();
    try T.expect((d3.flags & hp.FLAG_TRUNCATED) != 0);
    try T.expectError(error.ERR_NOSPC, hp.parse(alloc, html, tiny[0..16], false));
}

/// Block texts, one per line. A cut input must set the truncated flag.
fn expectBlocks(expected: []const u8, html: []const u8, cut: bool) !void {
    const T = std.testing;
    var wire: [4096]u8 = undefined;
    const n = try hp.parse(T.allocator, html, &wire, cut);
    var doc = try decodeWire(T.allocator, wire[0..n]);
    defer doc.blocks.deinit();
    defer doc.spans_mem.deinit();
    var joined: std.array_list.Managed(u8) = .init(T.allocator);
    defer joined.deinit();
    for (doc.blocks.items, 0..) |blk, idx| {
        if (idx > 0) try joined.append('\n');
        try joined.appendSlice(blk.text);
    }
    try T.expectEqualStrings(expected, joined.items);
    try T.expectEqual(if (cut) hp.FLAG_TRUNCATED else 0, doc.flags);
}

test "a < inside a script or in plain text is not read as a tag" {
    try expectBlocks("one\ntwo", "<p>one</p><script>for(i=0;i<n;i++){s='it'}</script><p>two</p>", false);
    try expectBlocks("one\ntwo", "<p>one</p><SCRIPT>a='</p>'; b=\"</scripts>\"; c<d</Script ><p>two</p>", false);
    try expectBlocks("one\ntwo", "<p>one</p><style>a:after{content:'<'}</style><p>two</p>", false);
    try expectBlocks("if x <5 then stop\na < b and c > d\nend <", "<p>if x <5 then stop</p><p>a < b and c > d</p>end <", false);
    try expectBlocks("one", "<p>one</p><script>if(i<n){", false);
    // A quote that is never closed ends with its tag.
    try expectBlocks("one\ntwo", "<p title=\"x>one</p><p>two</p>", false);
}

test "a head without its closing tag does not hide the page" {
    try expectBlocks("one", "<html><head><title>T</title><body><p>one</p></body></html>", false);
    try expectBlocks("one", "<head><meta charset=utf-8><link rel=x><title>a <b> c</title><p>one", false);
    try expectBlocks("one two", "<head><title>T</title>\n one two", false);
    try expectBlocks("one", "<head><script>if(i<n){a('<p>')}</script><style>p{}</style><title>T</title></head><body>one", false);
    try expectBlocks("one", "<head><noscript><p>no</p></noscript><template><p>no</p></template></head><body>one", false);
    try expectBlocks("one", "<head><noscript><link></head><body>one", false);
}

test "a cut input shows what was read, without half a tag, entity or character" {
    try expectBlocks("one\ntwo", "<p>one</p><p>two", true);
    try expectBlocks("one\ntwo", "<p>one</p><p>two<a href=\"http://x", true);
    try expectBlocks("one\ntwo", "<p>one</p><p>two<", true);
    try expectBlocks("one\ntwo", "<p>one</p><p>two&am", true);
    try expectBlocks("one\ntwo", "<p>one</p><p>two\xE2\x82", true);
    try expectBlocks("one\ntwo\xE2\x82\xAC", "<p>one</p><p>two\xE2\x82\xAC", true);
    try expectBlocks("one & two", "one &amp; two", true);
    try expectBlocks("", "", true);
}

test "many tags that never end are read once, not once per tag" {
    const T = std.testing;
    const html = try T.allocator.alloc(u8, 2 * 1024 * 1024);
    defer T.allocator.free(html);
    for (html, 0..) |*c, i| c.* = "<a "[i % 3];
    const wire = try T.allocator.alloc(u8, html.len + 65536);
    defer T.allocator.free(wire);
    _ = try hp.parse(T.allocator, html, wire, false);
    try T.expect(std.mem.readInt(u32, wire[4..8], .little) > 0);
}
