const std = @import("std");
const progress = @import("../bridge/progress.zig");

/// Passes `inner` through in 64 KiB steps so a large tar member reports while it is streamed.
pub const CountingReader = struct {
    inner: *std.Io.Reader,
    report: *progress.Reporter,
    reader: std.Io.Reader,

    pub fn init(inner: *std.Io.Reader, report: *progress.Reporter) CountingReader {
        return .{
            .inner = inner,
            .report = report,
            .reader = .{ .vtable = &.{ .stream = stream }, .buffer = &.{}, .seek = 0, .end = 0 },
        };
    }

    fn stream(r: *std.Io.Reader, w: *std.Io.Writer, limit: std.Io.Limit) std.Io.Reader.StreamError!usize {
        const self: *CountingReader = @alignCast(@fieldParentPtr("reader", r));
        const n = try self.inner.stream(w, limit.min(.limited(65536)));
        self.report.add(n);
        return n;
    }
};
