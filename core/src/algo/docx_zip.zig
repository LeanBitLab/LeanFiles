//! Central-directory walk over a ZIP held in memory or in a file. std.zip only
//! reads from files, and DOCX input also arrives as bytes. ZIP64 is rejected.
const std = @import("std");
const platform = @import("../platform/probe.zig");

pub const Source = union(enum) {
    bytes: []const u8,
    file: *std.Io.File.Reader,

    fn size(self: Source) u64 {
        return switch (self) {
            .bytes => |b| b.len,
            .file => |f| f.size orelse 0,
        };
    }

    pub fn readAt(self: Source, off: u64, out: []u8) platform.CoreError!void {
        if (off > self.size() or out.len > self.size() - off) return error.ERR_INVALID_ARG;
        switch (self) {
            .bytes => |b| @memcpy(out, b[@intCast(off)..][0..out.len]),
            .file => |f| {
                f.seekTo(off) catch return error.ERR_IO;
                f.interface.readSliceAll(out) catch return error.ERR_IO;
            },
        }
    }
};

pub const Entry = struct {
    encrypted: bool,
    method: u16,
    compressed_size: u32,
    local_offset: u32,
    name_offset: u64,
    name_len: u16,
};

pub const Iterator = struct {
    src: Source,
    next_offset: u64,
    remaining: u16,

    pub fn init(src: Source) platform.CoreError!Iterator {
        const total = src.size();
        if (total < 22) return error.ERR_INVALID_ARG;
        // End record: 22 bytes plus a comment of at most 65535 bytes.
        const lowest = total -| (22 + 65535);
        var pos = total - 22;
        while (true) : (pos -= 1) {
            var rec: [22]u8 = undefined;
            try src.readAt(pos, &rec);
            if (std.mem.eql(u8, rec[0..4], &std.zip.end_record_sig) and
                pos + 22 + std.mem.readInt(u16, rec[20..22], .little) == total)
            {
                const count = std.mem.readInt(u16, rec[10..12], .little);
                const cd_off = std.mem.readInt(u32, rec[16..20], .little);
                if (count == 0xFFFF or cd_off == 0xFFFFFFFF) return error.ERR_UNSUPPORTED;
                return .{ .src = src, .next_offset = cd_off, .remaining = count };
            }
            if (pos == lowest) return error.ERR_INVALID_ARG;
        }
    }

    pub fn next(self: *Iterator) platform.CoreError!?Entry {
        if (self.remaining == 0) return null;
        var h: [46]u8 = undefined;
        try self.src.readAt(self.next_offset, &h);
        if (!std.mem.eql(u8, h[0..4], &std.zip.central_file_header_sig)) return error.ERR_INVALID_ARG;
        const entry = Entry{
            .encrypted = (h[8] & 1) != 0,
            .method = std.mem.readInt(u16, h[10..12], .little),
            .compressed_size = std.mem.readInt(u32, h[20..24], .little),
            .local_offset = std.mem.readInt(u32, h[42..46], .little),
            .name_offset = self.next_offset + h.len,
            .name_len = std.mem.readInt(u16, h[28..30], .little),
        };
        if (entry.compressed_size == 0xFFFFFFFF or entry.local_offset == 0xFFFFFFFF) return error.ERR_UNSUPPORTED;
        self.next_offset += h.len + @as(u64, entry.name_len) +
            std.mem.readInt(u16, h[30..32], .little) + std.mem.readInt(u16, h[32..34], .little);
        self.remaining -= 1;
        return entry;
    }
};

/// Offset of an entry's compressed bytes, past its local header.
pub fn dataOffset(src: Source, entry: Entry) platform.CoreError!u64 {
    var h: [30]u8 = undefined;
    try src.readAt(entry.local_offset, &h);
    if (!std.mem.eql(u8, h[0..4], &std.zip.local_file_header_sig)) return error.ERR_INVALID_ARG;
    return @as(u64, entry.local_offset) + h.len +
        std.mem.readInt(u16, h[26..28], .little) + std.mem.readInt(u16, h[28..30], .little);
}
