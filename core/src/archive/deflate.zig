//! Deflate settings shared by ZIP and tar.gz creation.
const std = @import("std");
const flate = std.compress.flate;

/// Same three tiers as before 0.17: "fast" has always meant level 4.
pub fn options(level: u32) flate.Compress.Options {
    return if (level <= 3) .level_4 else if (level >= 9) .best else .default;
}

/// Raw deflate of `content`, as stored in a ZIP entry.
pub fn compressRaw(output: *std.Io.Writer, content: []const u8, level: u32) !void {
    var window: [flate.max_window_len]u8 = undefined;
    // Compress needs output buffer space, which an Allocating writer lacks until grown.
    try output.rebase(0, 64);
    var compressor = try flate.Compress.init(output, &window, .raw, options(level));
    try compressor.writer.writeAll(content);
    try compressor.finish();
}
