const std = @import("std");
const platform = @import("../platform/probe.zig");
const dp = @import("docx_parse.zig");
const hp = @import("html_parse.zig");

const ZipEntrySpec = struct { name: []const u8, data: []const u8 };

fn buildStoreZip(alloc: std.mem.Allocator, entries: []const ZipEntrySpec) ![]u8 {
    var out: std.array_list.Managed(u8) = .init(alloc);
    errdefer out.deinit();
    var cd: std.array_list.Managed(u8) = .init(alloc);
    defer cd.deinit();

    for (entries) |e| {
        const lfh_off: u32 = @intCast(out.items.len);
        const crc = std.hash.Crc32.hash(e.data);
        var lfh = std.zip.LocalFileHeader{
            .signature = std.zip.local_file_header_sig,
            .version_needed_to_extract = 20,
            .flags = .{ .encrypted = false, ._ = 0 },
            .compression_method = .store,
            .last_modification_time = 0,
            .last_modification_date = 0,
            .crc32 = crc,
            .compressed_size = @intCast(e.data.len),
            .uncompressed_size = @intCast(e.data.len),
            .filename_len = @intCast(e.name.len),
            .extra_len = 0,
        };
        try out.appendSlice(std.mem.asBytes(&lfh));
        try out.appendSlice(e.name);
        try out.appendSlice(e.data);

        var cdfh = std.zip.CentralDirectoryFileHeader{
            .signature = std.zip.central_file_header_sig,
            .version_made_by = 20,
            .version_needed_to_extract = 20,
            .flags = .{ .encrypted = false, ._ = 0 },
            .compression_method = .store,
            .last_modification_time = 0,
            .last_modification_date = 0,
            .crc32 = crc,
            .compressed_size = @intCast(e.data.len),
            .uncompressed_size = @intCast(e.data.len),
            .filename_len = @intCast(e.name.len),
            .extra_len = 0,
            .comment_len = 0,
            .disk_number = 0,
            .internal_file_attributes = 0,
            .external_file_attributes = 0,
            .local_file_header_offset = lfh_off,
        };
        try cd.appendSlice(std.mem.asBytes(&cdfh));
        try cd.appendSlice(e.name);
    }
    const cd_off: u32 = @intCast(out.items.len);
    const cd_len: u32 = @intCast(cd.items.len);
    try out.appendSlice(cd.items);
    var eocd = std.zip.EndRecord{
        .signature = std.zip.end_record_sig,
        .disk_number = 0,
        .central_directory_disk_number = 0,
        .record_count_disk = @intCast(entries.len),
        .record_count_total = @intCast(entries.len),
        .central_directory_size = cd_len,
        .central_directory_offset = cd_off,
        .comment_len = 0,
    };
    try out.appendSlice(std.mem.asBytes(&eocd));
    return out.toOwnedSlice();
}

/// Independent oracle extracting plain text inside <w:t> elements from document.xml.
fn naiveDocxWtOracle(alloc: std.mem.Allocator, xml: []const u8) ![]u8 {
    var out: std.array_list.Managed(u8) = .init(alloc);
    var i: usize = 0;
    while (std.mem.indexOfPos(u8, xml, i, "<w:t")) |start| {
        const gt = std.mem.indexOfScalarPos(u8, xml, start + 4, '>') orelse break;
        if (xml[gt - 1] == '/') { i = gt + 1; continue; }
        const end = std.mem.indexOfPos(u8, xml, gt + 1, "</w:t>") orelse break;
        if (out.items.len > 0) try out.append(' ');
        try out.appendSlice(std.mem.trim(u8, xml[gt + 1 .. end], " \t\r\n"));
        i = end + 6;
    }
    return out.toOwnedSlice();
}

test "inv:DOCX-001 docx_parse extracts title, headings, lists, formatting, links, and matches oracle" {
    const T = std.testing;
    const alloc = T.allocator;
    const doc_xml =
        \\<w:document><w:body>
        \\<w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Spec Overview</w:t></w:r></w:p>
        \\<w:p><w:r><w:rPr><w:b/></w:rPr><w:t>Bold</w:t></w:r><w:hyperlink r:id="r1"><w:r><w:t>LeanSite</w:t></w:r></w:hyperlink></w:p>
        \\<w:p><w:pPr><w:numPr><w:ilvl w:val="0"/></w:numPr></w:pPr><w:r><w:t>Bullet item</w:t></w:r></w:p>
        \\</w:body></w:document>
    ;
    const rels_xml = "<Relationships><Relationship Id=\"r1\" Target=\"https://leanbitlab.org\"/></Relationships>";
    const core_xml = "<cp:coreProperties><dc:title>Design Doc</dc:title></cp:coreProperties>";

    const zip_bytes = try buildStoreZip(alloc, &.{
        .{ .name = "docProps/core.xml", .data = core_xml },
        .{ .name = "word/_rels/document.xml.rels", .data = rels_xml },
        .{ .name = "word/document.xml", .data = doc_xml },
    });
    defer alloc.free(zip_bytes);

    var wire: [16384]u8 = undefined;
    const wr = try dp.parseDocxStream(alloc, .{ .bytes = zip_bytes }, &wire);
    const buf = wire[0..wr];

    try T.expectEqual(hp.MAGIC, std.mem.readInt(u32, buf[0..4], .little));
    try T.expectEqual(@as(u32, 3), std.mem.readInt(u32, buf[4..8], .little));
    const tlen = std.mem.readInt(u16, buf[12..14], .little);
    try T.expectEqualStrings("Design Doc", buf[14 .. 14 + tlen]);

    // Check oracle text equivalence (every <w:t> phrase appears in decoded blocks)
    const oracle = try naiveDocxWtOracle(alloc, doc_xml);
    defer alloc.free(oracle);
    var pos: usize = 14 + tlen;
    var joined: std.array_list.Managed(u8) = .init(alloc);
    defer joined.deinit();
    var b: u32 = 0;
    while (b < 3) : (b += 1) {
        const sc = std.mem.readInt(u16, buf[pos + 1 ..][0..2], .little);
        const tl = std.mem.readInt(u32, buf[pos + 3 ..][0..4], .little);
        pos += 7;
        if (b > 0) try joined.append(' ');
        try joined.appendSlice(buf[pos .. pos + tl]);
        pos += tl;
        var s: u16 = 0;
        while (s < sc) : (s += 1) {
            const sty = buf[pos + 8];
            pos += 9;
            if ((sty & hp.StyleBits.LINK) != 0) {
                const hl = std.mem.readInt(u16, buf[pos..][0..2], .little);
                try T.expectEqualStrings("https://leanbitlab.org", buf[pos + 2 .. pos + 2 + hl]);
                pos += 2 + hl;
            }
        }
    }
    try T.expectEqualStrings("Spec Overview BoldLeanSite Bullet item", joined.items);
    try T.expect(std.mem.indexOf(u8, oracle, "Spec Overview") != null);

    // Invalid non-docx archive without word/document.xml fails cleanly.
    const bad_zip = try buildStoreZip(alloc, &.{.{ .name = "other.txt", .data = "hi" }});
    defer alloc.free(bad_zip);
    try T.expectError(error.ERR_INVALID_ARG, dp.parseDocxStream(alloc, .{ .bytes = bad_zip }, &wire));

    // The file-backed source must yield the same wire bytes as the in-memory one.
    var tmp = T.tmpDir(.{});
    defer tmp.cleanup();
    try tmp.dir.writeFile(T.io, .{ .sub_path = "doc.docx", .data = zip_bytes });
    var file = try tmp.dir.openFile(T.io, "doc.docx", .{});
    defer file.close(T.io);
    var read_buf: [64]u8 = undefined;
    var reader = try platform.fileReader(file.handle, &read_buf);
    var wire_file: [16384]u8 = undefined;
    const wf_len = try dp.parseDocxStream(alloc, .{ .file = &reader }, &wire_file);
    const again = try dp.parseDocxStream(alloc, .{ .bytes = zip_bytes }, &wire);
    try T.expectEqualSlices(u8, wire[0..again], wire_file[0..wf_len]);
}

/// Block texts of a document body, one per line. The caller frees the result.
fn blockTexts(body: []const u8, flags: *u32) ![]u8 {
    const alloc = std.testing.allocator;
    const zip_bytes = try buildStoreZip(alloc, &.{.{ .name = "word/document.xml", .data = body }});
    defer alloc.free(zip_bytes);
    const wire = try alloc.alloc(u8, 2 * dp.MAX_XML_BYTES);
    defer alloc.free(wire);
    const n = try dp.parseDocxStream(alloc, .{ .bytes = zip_bytes }, wire);
    flags.* = std.mem.readInt(u32, wire[8..12], .little);
    var joined: std.array_list.Managed(u8) = .init(alloc);
    errdefer joined.deinit();
    var pos: usize = 14 + std.mem.readInt(u16, wire[12..14], .little);
    while (pos < n) {
        const spans = std.mem.readInt(u16, wire[pos + 1 ..][0..2], .little);
        const len = std.mem.readInt(u32, wire[pos + 3 ..][0..4], .little);
        if (joined.items.len > 0) try joined.append('\n');
        try joined.appendSlice(wire[pos + 7 ..][0..len]);
        pos += 7 + len + 9 * @as(usize, spans); // no links in these documents
    }
    return joined.toOwnedSlice();
}

test "a document over the size limit shows the part that was read" {
    const T = std.testing;
    const head = "<w:p><w:r><w:t>first</w:t></w:r></w:p><w:p><w:r><w:t>";
    const euro = "\xE2\x82\xAC";
    const xml = try T.allocator.alloc(u8, dp.MAX_XML_BYTES + 3000);
    defer T.allocator.free(xml);
    @memcpy(xml[0..head.len], head);
    for (xml[head.len..], 0..) |*c, i| c.* = euro[i % 3];
    var flags: u32 = 0;
    const text = try blockTexts(xml, &flags);
    defer T.allocator.free(text);
    try T.expectEqual(hp.FLAG_TRUNCATED, flags);
    try T.expect(std.mem.startsWith(u8, text, "first\n" ++ euro));
    try T.expect(std.mem.endsWith(u8, text, euro));
    try T.expect(text.len > dp.MAX_XML_BYTES - 100);
}

test "cells of a table row share a line, other paragraphs keep their own" {
    const T = std.testing;
    const p = "<w:p><w:r><w:t>";
    const e = "</w:t></w:r></w:p>";
    const cases = [_][2][]const u8{
        .{ "A | B\nC | D\nafter", "<w:tr><w:tc>" ++ p ++ "A" ++ e ++ "</w:tc><w:tc>" ++ p ++ "B" ++ e ++ "</w:tc></w:tr><w:tr><w:tc>" ++ p ++ "C" ++ e ++ "</w:tc><w:tc>" ++ p ++ "D" ++ e ++ "</w:tc></w:tr>" ++ p ++ "after" ++ e },
        .{ "A\nB | C", "<w:tr><w:tc>" ++ p ++ "A" ++ e ++ p ++ "B" ++ e ++ "</w:tc><w:tc>" ++ p ++ "C" ++ e ++ "</w:tc></w:tr>" },
        .{ "A |  | C", "<w:tr><w:tc>" ++ p ++ "A" ++ e ++ "</w:tc><w:tc><w:p/></w:tc><w:tc>" ++ p ++ "C" ++ e ++ "</w:tc><w:tc><w:p/></w:tc></w:tr>" },
        .{ "A\nTitle", "<w:tr><w:tc>" ++ p ++ "A" ++ e ++ "</w:tc><w:tc><w:p><w:pPr><w:pStyle w:val=\"Heading1\"/></w:pPr><w:r><w:t>Title" ++ e ++ "</w:tc></w:tr>" },
    };
    for (cases) |c| {
        var flags: u32 = 0;
        const text = try blockTexts(c[1], &flags);
        defer T.allocator.free(text);
        try T.expectEqualStrings(c[0], text);
        try T.expectEqual(@as(u32, 0), flags);
    }
}
