const std = @import("std");
const proto = @import("../generated/proto.zig");
const platform = @import("../platform/probe.zig");
const hp = @import("../algo/html_parse.zig");
const dp = @import("../algo/docx_parse.zig");

pub const MODE_PATH: u32 = 0;
pub const MODE_BYTES: u32 = 1;
pub const MODE_DOCX_PATH: u32 = 2;
pub const MODE_DOCX_BYTES: u32 = 3;
pub const MAX_HTML_INPUT_BYTES: usize = 2 * 1024 * 1024;

/// Handles ops.parse_html for HTML or DOCX, via POSIX file path or inline bytes.
pub fn handle(state: anytype, slot: u6, req_id: u64, payload: []const u8) i64 {
    if (payload.len < 5) {
        return state.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_INVALID_ARG), 0, 0);
    }
    const mode = std.mem.readInt(u32, payload[0..4], .little);
    const body = payload[4..];
    if (mode > MODE_DOCX_BYTES) {
        return state.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_INVALID_ARG), 0, 0);
    }

    const gap = state.reserveSnapGap(slot);
    if (gap.end <= gap.start) {
        return state.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_NOSPC), 0, 0);
    }
    const out_slice = state.resp_region[gap.start..gap.end];
    const alloc = std.heap.page_allocator;

    if (mode == MODE_DOCX_PATH or mode == MODE_DOCX_BYTES) {
        const written = parseDocxMode(alloc, mode, body, out_slice) catch |e| {
            state.freeSnapGap(slot);
            return state.finishOp(slot, req_id, @intFromEnum(mapDocxErr(e)), 0, 0);
        };
        state.commitSnapGap(slot, gap.start, @intCast(written));
        return state.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.OK), gap.start, @intCast(written));
    }

    var owned_input: ?[]u8 = null;
    defer if (owned_input) |b| alloc.free(b);

    var input_slice: []const u8 = body;
    var input_truncated = false;
    if (mode == MODE_PATH) {
        const res = readPosixBounded(alloc, body) catch |e| {
            state.freeSnapGap(slot);
            return state.finishOp(slot, req_id, @intFromEnum(platform.toErrorCode(e)), 0, 0);
        };
        owned_input = res.buf;
        input_slice = res.buf;
        input_truncated = res.truncated;
    }

    const written = hp.parse(alloc, input_slice, out_slice, input_truncated) catch |e| {
        state.freeSnapGap(slot);
        const code: proto.ErrorCode = switch (e) {
            error.ERR_NOSPC => .ERR_NOSPC,
            error.OutOfMemory => .ERR_NOSPC,
        };
        return state.finishOp(slot, req_id, @intFromEnum(code), 0, 0);
    };
    state.commitSnapGap(slot, gap.start, @intCast(written));
    return state.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.OK), gap.start, @intCast(written));
}

fn parseDocxMode(alloc: std.mem.Allocator, mode: u32, body: []const u8, out_slice: []u8) !usize {
    if (mode == MODE_DOCX_BYTES) {
        return dp.parseDocxStream(alloc, .{ .bytes = body }, out_slice);
    }
    var res = try platform.resolveParentOat(body);
    defer res.parent.close(platform.io);
    const st = platform.fstatAtRaw(res.parent.handle, res.basename, true) catch |e| return platform.mapOpenError(e);
    if (st.is_dir) return error.ERR_INVALID_ARG;
    const fd = try platform.openAtNoFollow(res.parent.handle, res.basename, .{ .ACCMODE = .RDONLY }, 0);
    defer platform.sys.close(fd);
    var read_buf: [4096]u8 = undefined;
    var reader = try platform.fileReader(fd, &read_buf);
    return dp.parseDocxStream(alloc, .{ .file = &reader }, out_slice);
}

fn mapDocxErr(e: anyerror) proto.ErrorCode {
    return switch (e) {
        error.ERR_INVALID_ARG => .ERR_INVALID_ARG,
        error.ERR_NOENT => .ERR_NOENT,
        error.ERR_ACCES => .ERR_ACCES,
        error.ERR_NOSPC, error.OutOfMemory => .ERR_NOSPC,
        error.ERR_SYMLINK_LOOP => .ERR_SYMLINK_LOOP,
        error.ERR_UNSUPPORTED => .ERR_UNSUPPORTED,
        else => .ERR_IO,
    };
}

fn readPosixBounded(alloc: std.mem.Allocator, path_bytes: []const u8) platform.CoreError!struct { buf: []u8, truncated: bool } {
    var res = try platform.resolveParentOat(path_bytes);
    defer res.parent.close(platform.io);
    const st = platform.fstatAtRaw(res.parent.handle, res.basename, true) catch |e| return platform.mapOpenError(e);
    if (st.is_dir) return error.ERR_INVALID_ARG;
    const fd = try platform.openAtNoFollow(res.parent.handle, res.basename, .{ .ACCMODE = .RDONLY }, 0);
    defer platform.sys.close(fd);

    var cap: usize = @intCast(@min(@as(u64, @intCast(@max(st.size, 0))), @as(u64, MAX_HTML_INPUT_BYTES + 1)));
    // Pseudo files report size 0: read them against the full limit.
    if (cap == 0) cap = MAX_HTML_INPUT_BYTES + 1;
    const buf = alloc.alloc(u8, cap) catch return error.ERR_IO;
    errdefer alloc.free(buf);

    var total: usize = 0;
    while (total < buf.len) {
        const n = platform.sys.read(fd, buf[total..]) catch return error.ERR_IO;
        if (n == 0) break;
        total += n;
    }
    const truncated = total > MAX_HTML_INPUT_BYTES;
    const keep = @min(total, MAX_HTML_INPUT_BYTES);
    if (keep == buf.len) return .{ .buf = buf, .truncated = truncated };
    const shrunk = alloc.realloc(buf, keep) catch return error.ERR_IO;
    return .{ .buf = shrunk, .truncated = truncated };
}
