const std = @import("std");
const platform = @import("../platform/probe.zig");
const pp = @import("pdf_parser.zig");

pub const EmittedObj = struct { num: u32, off: usize };

pub noinline fn writeHexString(alloc: std.mem.Allocator, bytes: []const u8, out: *std.ArrayList(u8)) platform.CoreError!void {
    const hex = "0123456789ABCDEF";
    out.append(alloc, '<') catch return error.ERR_NOSPC;
    for (bytes) |b| {
        out.append(alloc, hex[b >> 4]) catch return error.ERR_NOSPC;
        out.append(alloc, hex[b & 0x0F]) catch return error.ERR_NOSPC;
    }
    out.append(alloc, '>') catch return error.ERR_NOSPC;
}

pub noinline fn appendUint(alloc: std.mem.Allocator, out: *std.ArrayList(u8), val_in: usize) platform.CoreError!void {
    var buf: [24]u8 = undefined;
    var i: usize = buf.len;
    var v = val_in;
    while (true) {
        i -= 1;
        buf[i] = @intCast('0' + (v % 10));
        v /= 10;
        if (v == 0) break;
    }
    out.appendSlice(alloc, buf[i..]) catch return error.ERR_NOSPC;
}

noinline fn appendDec10(alloc: std.mem.Allocator, out: *std.ArrayList(u8), val_in: usize) platform.CoreError!void {
    var buf: [10]u8 = @splat('0');
    var i: usize = 10;
    var v = val_in;
    while (v > 0 and i > 0) {
        i -= 1;
        buf[i] = @intCast('0' + (v % 10));
        v /= 10;
    }
    out.appendSlice(alloc, &buf) catch return error.ERR_NOSPC;
}

pub noinline fn writeTrailer(alloc: std.mem.Allocator, out: *std.ArrayList(u8), items: []const EmittedObj, map: *const pp.XrefMap) platform.CoreError!void {
    const xref_off = out.items.len;
    const max_num: u32 = if (items.len > 0) items[items.len - 1].num else 0;
    out.appendSlice(alloc, "xref\n0 1\n0000000000 65535 f \n") catch return error.ERR_NOSPC;
    var i: usize = 0;
    while (i < items.len) {
        var j = i + 1;
        while (j < items.len and items[j].num == items[j - 1].num + 1) : (j += 1) {}
        try appendUint(alloc, out, items[i].num);
        out.append(alloc, ' ') catch return error.ERR_NOSPC;
        try appendUint(alloc, out, j - i);
        out.append(alloc, '\n') catch return error.ERR_NOSPC;
        for (items[i..j]) |it| {
            try appendDec10(alloc, out, it.off);
            out.appendSlice(alloc, " 00000 n \n") catch return error.ERR_NOSPC;
        }
        i = j;
    }
    const root = map.root_ref orelse return error.ERR_INVALID_ARG;
    out.appendSlice(alloc, "trailer\n<< /Size ") catch return error.ERR_NOSPC;
    try appendUint(alloc, out, max_num + 1);
    out.appendSlice(alloc, " /Root ") catch return error.ERR_NOSPC;
    try appendUint(alloc, out, root.num);
    out.append(alloc, ' ') catch return error.ERR_NOSPC;
    try appendUint(alloc, out, root.gen);
    out.appendSlice(alloc, " R") catch return error.ERR_NOSPC;
    if (map.info_ref) |ir| {
        out.appendSlice(alloc, " /Info ") catch return error.ERR_NOSPC;
        try appendUint(alloc, out, ir.num);
        out.append(alloc, ' ') catch return error.ERR_NOSPC;
        try appendUint(alloc, out, ir.gen);
        out.appendSlice(alloc, " R") catch return error.ERR_NOSPC;
    }
    if (map.id0.len > 0) {
        out.appendSlice(alloc, " /ID [") catch return error.ERR_NOSPC;
        try writeHexString(alloc, map.id0, out);
        out.append(alloc, ' ') catch return error.ERR_NOSPC;
        try writeHexString(alloc, map.id0, out);
        out.append(alloc, ']') catch return error.ERR_NOSPC;
    }
    out.appendSlice(alloc, " >>\nstartxref\n") catch return error.ERR_NOSPC;
    try appendUint(alloc, out, xref_off);
    out.appendSlice(alloc, "\n%%EOF\n") catch return error.ERR_NOSPC;
}
