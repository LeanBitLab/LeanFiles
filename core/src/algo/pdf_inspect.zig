const std = @import("std");

pub const PdfInfo = struct {
    valid_header: bool = false,
    major: u8 = 0,
    minor: u8 = 0,
    encrypted: bool = false,
    page_hint: u32 = 0,
};

/// Inspects a PDF byte slice for header version, /Encrypt dictionary, and /Type /Page count hint.
/// Invariant inv:PDF-001: zero allocations, bounded header scan (first 1024 bytes), safe on arbitrary input.
pub fn inspect(data: []const u8) PdfInfo {
    var info = PdfInfo{};
    const header_limit = @min(data.len, 1024);
    if (findHeader(data[0..header_limit])) |ver| {
        info.valid_header = true;
        info.major = ver.major;
        info.minor = ver.minor;
    } else {
        return info;
    }

    info.encrypted = std.mem.indexOf(u8, data, "/Encrypt") != null;
    info.page_hint = countPageObjects(data);
    return info;
}

const Version = struct { major: u8, minor: u8 };

fn findHeader(prefix: []const u8) ?Version {
    const tag = "%PDF-";
    const pos = std.mem.indexOf(u8, prefix, tag) orelse return null;
    const after = pos + tag.len;
    if (after + 3 > prefix.len) return null;
    const maj = prefix[after];
    const dot = prefix[after + 1];
    const min = prefix[after + 2];
    if (dot != '.' or !std.ascii.isDigit(maj) or !std.ascii.isDigit(min)) return null;
    return .{ .major = maj - '0', .minor = min - '0' };
}

fn countPageObjects(data: []const u8) u32 {
    var count: u32 = 0;
    var i: usize = 0;
    while (i + 5 <= data.len) : (i += 1) {
        if (std.mem.eql(u8, data[i .. i + 5], "/Type")) {
            var j = i + 5;
            while (j < data.len and isPdfSpace(data[j])) : (j += 1) {}
            if (j + 5 <= data.len and std.mem.eql(u8, data[j .. j + 5], "/Page")) {
                const next_idx = j + 5;
                if (next_idx == data.len or !std.ascii.isAlphabetic(data[next_idx])) {
                    count += 1;
                }
            }
        }
    }
    return count;
}

fn isPdfSpace(b: u8) bool {
    return b == ' ' or b == '\t' or b == '\r' or b == '\n';
}

fn naiveInspectOracle(data: []const u8) PdfInfo {
    var out = PdfInfo{};
    const lim = if (data.len < 1024) data.len else 1024;
    var idx: usize = 0;
    while (idx + 8 <= lim) : (idx += 1) {
        if (data[idx] == '%' and data[idx + 1] == 'P' and data[idx + 2] == 'D' and
            data[idx + 3] == 'F' and data[idx + 4] == '-' and
            data[idx + 6] == '.' and
            data[idx + 5] >= '0' and data[idx + 5] <= '9' and
            data[idx + 7] >= '0' and data[idx + 7] <= '9')
        {
            out.valid_header = true;
            out.major = data[idx + 5] - '0';
            out.minor = data[idx + 7] - '0';
            break;
        }
    }
    if (!out.valid_header) return out;
    out.encrypted = std.mem.indexOf(u8, data, "/Encrypt") != null;
    out.page_hint = countPageObjects(data);
    return out;
}

test "inv:PDF-001 pdf_inspect matches naive oracle on valid, encrypted, and invalid inputs" {
    const T = std.testing;
    const sample = "%PDF-1.7\n1 0 obj << /Type /Pages /Count 2 >> endobj\n2 0 obj << /Type /Page >> endobj\n3 0 obj << /Type/Page >> endobj\n";
    const info = inspect(sample);
    try T.expect(info.valid_header);
    try T.expectEqual(@as(u8, 1), info.major);
    try T.expectEqual(@as(u8, 7), info.minor);
    try T.expect(!info.encrypted);
    try T.expectEqual(@as(u32, 2), info.page_hint);
    try T.expectEqual(naiveInspectOracle(sample), info);

    const enc = "%PDF-2.0\n<< /Encrypt 4 0 R /Type /Page >>";
    const enc_info = inspect(enc);
    try T.expect(enc_info.valid_header);
    try T.expectEqual(@as(u8, 2), enc_info.major);
    try T.expect(enc_info.encrypted);
    try T.expectEqual(@as(u32, 1), enc_info.page_hint);
    try T.expectEqual(naiveInspectOracle(enc), enc_info);

    const bad = "NOT A PDF FILE";
    const bad_info = inspect(bad);
    try T.expect(!bad_info.valid_header);
    try T.expectEqual(naiveInspectOracle(bad), bad_info);
}
