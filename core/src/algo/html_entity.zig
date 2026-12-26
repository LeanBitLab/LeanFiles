const std = @import("std");

pub fn isWs(b: u8) bool {
    return b == ' ' or b == '\t' or b == '\r' or b == '\n' or b == '\x0c';
}

pub fn extractHref(attrs: []const u8, out: *[512]u8) []const u8 {
    var i: usize = 0;
    while (i < attrs.len) {
        while (i < attrs.len and isWs(attrs[i])) : (i += 1) {}
        const k_start = i;
        while (i < attrs.len and attrs[i] != '=' and !isWs(attrs[i])) : (i += 1) {}
        const key = attrs[k_start..i];
        while (i < attrs.len and isWs(attrs[i])) : (i += 1) {}
        if (i >= attrs.len or attrs[i] != '=') continue;
        i += 1;
        while (i < attrs.len and isWs(attrs[i])) : (i += 1) {}
        if (i >= attrs.len) break;
        const val = if (attrs[i] == '"' or attrs[i] == '\'') blk: {
            const q = attrs[i];
            i += 1;
            const s = i;
            while (i < attrs.len and attrs[i] != q) : (i += 1) {}
            const v = attrs[s..i];
            if (i < attrs.len) i += 1;
            break :blk v;
        } else blk: {
            const s = i;
            while (i < attrs.len and !isWs(attrs[i])) : (i += 1) {}
            break :blk attrs[s..i];
        };
        if (std.ascii.eqlIgnoreCase(key, "href")) return decodeEntitiesSlice(val, out);
    }
    return "";
}

pub fn extractTitle(prefix: []const u8, out: *[256]u8) []const u8 {
    var i: usize = 0;
    while (i + 7 <= prefix.len) : (i += 1) {
        if (prefix[i] == '<' and std.ascii.eqlIgnoreCase(prefix[i + 1 .. i + 6], "title") and
            (prefix[i + 6] == '>' or isWs(prefix[i + 6])))
        {
            const gt = std.mem.indexOfScalarPos(u8, prefix, i + 6, '>') orelse return "";
            const body_start = gt + 1;
            var j = body_start;
            while (j + 8 <= prefix.len) : (j += 1) {
                if (prefix[j] == '<' and prefix[j + 1] == '/' and std.ascii.eqlIgnoreCase(prefix[j + 2 .. j + 8], "title>")) {
                    return decodeEntitiesSlice(std.mem.trim(u8, prefix[body_start..j], " \t\r\n"), out);
                }
            }
        }
    }
    return "";
}

pub fn decodeEntitiesSlice(src: []const u8, out: []u8) []const u8 {
    var n: usize = 0;
    var i: usize = 0;
    while (i < src.len and n < out.len) {
        if (src[i] == '&') {
            const lim = @min(src.len, i + 14);
            if (std.mem.indexOfScalarPos(u8, src[0..lim], i + 1, ';')) |semi| {
                var tmp: [8]u8 = undefined;
                if (decodeEntity(src[i + 1 .. semi], &tmp)) |d| {
                    const take = @min(d.len, out.len - n);
                    @memcpy(out[n .. n + take], d[0..take]);
                    n += take;
                    i = semi + 1;
                    continue;
                }
            }
        }
        out[n] = src[i];
        n += 1;
        i += 1;
    }
    return out[0..n];
}

pub fn decodeEntity(name: []const u8, out: *[8]u8) ?[]const u8 {
    if (name.len == 0) return null;
    if (name[0] == '#') {
        const is_hex = name.len >= 2 and (name[1] == 'x' or name[1] == 'X');
        const digits = if (is_hex) name[2..] else name[1..];
        if (digits.len == 0) return null;
        const cp = std.fmt.parseInt(u21, digits, if (is_hex) 16 else 10) catch return null;
        if (cp == 0 or (cp >= 0xD800 and cp <= 0xDFFF)) return "\xEF\xBF\xBD";
        const len = std.unicode.utf8Encode(cp, out) catch return null;
        return out[0..len];
    }
    const entries = .{
        .{ "amp", "&" }, .{ "lt", "<" }, .{ "gt", ">" }, .{ "quot", "\"" }, .{ "apos", "'" },
        .{ "nbsp", " " }, .{ "ndash", "-" }, .{ "mdash", "--" }, .{ "hellip", "..." },
        .{ "copy", "(c)" }, .{ "reg", "(R)" }, .{ "trade", "(TM)" }, .{ "bull", "*" },
        .{ "middot", "·" }, .{ "laquo", "<<" }, .{ "raquo", ">>" },
    };
    inline for (entries) |e| if (std.mem.eql(u8, name, e[0])) return e[1];
    return null;
}

/// Length without a character or entity that was cut in half at the end of the input.
pub fn wholeLen(s: []const u8) usize {
    var n = s.len;
    var lead = n;
    while (lead > 0 and n - lead < 3 and s[lead - 1] & 0xC0 == 0x80) lead -= 1;
    if (lead > 0) {
        const size = std.unicode.utf8ByteSequenceLength(s[lead - 1]) catch 1;
        if (n - (lead - 1) < size) n = lead - 1;
    }
    const from = n -| 13;
    const amp = std.mem.lastIndexOfScalar(u8, s[from..n], '&') orelse return n;
    return if (std.mem.indexOfScalar(u8, s[from + amp .. n], ';') == null) from + amp else n;
}
