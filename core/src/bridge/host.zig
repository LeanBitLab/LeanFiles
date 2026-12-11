const std = @import("std");
const proto = @import("../generated/proto.zig");
const platform = @import("../platform/probe.zig");
const saf = @import("../vfs/saf.zig");
const ring = @import("ring.zig");

pub const KIND_SAF_LIST: i32 = 1;

pub const HostUpcallFn = *const fn (call_id: i64, kind: i32, offset: i32, len: i32) callconv(.c) i32;

pub var host_upcall_fn: ?HostUpcallFn = null;

var host_events: [ring.RING_SLOTS]std.Io.Event = @as([ring.RING_SLOTS]std.Io.Event, @splat(.unset));
/// Request each slot is waiting for (low 32 bits, 32-bit targets have no wider atomics); a late or
/// repeated callback does not match and is dropped.
var host_pending: [ring.RING_SLOTS]std.atomic.Value(u32) = blk: {
    var arr: [ring.RING_SLOTS]std.atomic.Value(u32) = undefined;
    for (&arr) |*v| v.* = std.atomic.Value(u32).init(0);
    break :blk arr;
};
var host_status: [ring.RING_SLOTS]std.atomic.Value(i32) = blk: {
    var arr: [ring.RING_SLOTS]std.atomic.Value(i32) = undefined;
    for (&arr) |*v| v.* = std.atomic.Value(i32).init(0);
    break :blk arr;
};
var host_len: [ring.RING_SLOTS]std.atomic.Value(u32) = blk: {
    var arr: [ring.RING_SLOTS]std.atomic.Value(u32) = undefined;
    for (&arr) |*v| v.* = std.atomic.Value(u32).init(0);
    break :blk arr;
};

pub fn hostComplete(req_id: u64, status: i32, len: u32) void {
    const slot: u6 = @intCast(req_id & 63);
    if (host_pending[slot].cmpxchgStrong(@truncate(req_id), 0, .acq_rel, .acquire) != null) return;
    host_status[slot].store(status, .release);
    host_len[slot].store(len, .release);
    host_events[slot].set(platform.io);
}

pub fn executeSafList(
    state: *ring.BridgeState,
    slot: u6,
    req_id: u64,
    sort_mode: u32,
    filter_flags: u32,
    path: []const u8,
) i64 {
    const upcall = host_upcall_fn orelse return state.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_UNSUPPORTED), 0, 0);

    const gap = state.reserveSnapGap(slot);
    if (gap.end <= gap.start) return state.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_NOSPC), 0, 0);

    const slab_off = ring.HEADER_RESERVE_BYTES + @as(usize, slot) * ring.SMALL_SLOT_BYTES;
    if (12 + path.len > ring.SMALL_SLOT_BYTES) {
        state.freeSnapGap(slot);
        return state.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_INVALID_ARG), 0, 0);
    }

    std.mem.writeInt(u32, state.resp_region[slab_off..][0..4], @intCast(path.len), .little);
    std.mem.writeInt(u32, state.resp_region[slab_off + 4 ..][0..4], gap.start, .little);
    std.mem.writeInt(u32, state.resp_region[slab_off + 8 ..][0..4], gap.end - gap.start, .little);
    @memcpy(state.resp_region[slab_off + 12 .. slab_off + 12 + path.len], path);

    host_events[slot].reset();
    host_pending[slot].store(@truncate(req_id), .release);
    const call_res = upcall(@intCast(req_id), KIND_SAF_LIST, @intCast(slab_off), @intCast(12 + path.len));
    if (call_res != 0) {
        state.freeSnapGap(slot);
        return state.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_IO), 0, 0);
    }

    host_events[slot].waitUncancelable(platform.io);

    const status = host_status[slot].load(.acquire);
    const cursor_len = host_len[slot].load(.acquire);
    if (status != 0) {
        state.freeSnapGap(slot);
        return state.finishOp(slot, req_id, status, 0, 0);
    }

    if (cursor_len > gap.end - gap.start) {
        state.freeSnapGap(slot);
        return state.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_IO), 0, 0);
    }

    const wr = saf.parseCursor(
        state.resp_region[gap.start..gap.end],
        std.heap.page_allocator,
        sort_mode,
        filter_flags,
        path,
        state.resp_region[gap.start .. gap.start + cursor_len],
        &state.cancel_flags[slot],
    ) catch |e| {
        state.freeSnapGap(slot);
        return state.finishOp(slot, req_id, @intFromEnum(platform.toErrorCode(e)), 0, 0);
    };

    state.commitSnapGap(slot, gap.start, wr);
    const hdr = std.mem.bytesToValue(proto.SnapshotHeader, state.resp_region[gap.start..][0..@sizeOf(proto.SnapshotHeader)]);
    state.cacheSnapshot(hdr.generation, state.resp_region[gap.start .. gap.start + wr]);
    return state.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.OK), gap.start, wr);
}

test "AC-SAF-03: host upcall round-trip under 200 us" {
    const alloc = std.testing.allocator;
    const req = try alloc.alloc(u8, proto.REQ_ARENA_BYTES);
    defer alloc.free(req);
    const resp = try alloc.alloc(u8, proto.RESP_REGION_BYTES);
    defer alloc.free(resp);

    const fds = try platform.sys.pipeNonBlocking();
    defer platform.sys.close(fds[0]);
    defer platform.sys.close(fds[1]);

    var state = try ring.BridgeState.init(req, resp, fds[1]);
    defer state.deinit();

    const Mock = struct {
        var resp_buf: []u8 = undefined;
        fn upcall(call_id: i64, kind: i32, offset: i32, len: i32) callconv(.c) i32 {
            _ = kind; _ = len;
            const u_off: usize = @intCast(offset);
            const out_offset = std.mem.readInt(u32, resp_buf[u_off + 4 ..][0..4], .little);
            const c_off: usize = @intCast(out_offset);
            std.mem.writeInt(u32, resp_buf[c_off..][0..4], saf.MAGIC, .little);
            std.mem.writeInt(u32, resp_buf[c_off + 4 ..][0..4], 0, .little);
            std.mem.writeInt(u32, resp_buf[c_off + 8 ..][0..4], 0, .little);
            std.mem.writeInt(u32, resp_buf[c_off + 12 ..][0..4], 16, .little);
            hostComplete(@intCast(call_id), 0, 16);
            return 0;
        }
    };
    Mock.resp_buf = resp;
    host_upcall_fn = Mock.upcall;
    defer { host_upcall_fn = null; }

    const uri = "saf:content://tree";
    std.mem.writeInt(u32, req[0..4], @intFromEnum(proto.OpCode.list_dir), .little);
    std.mem.writeInt(u32, req[4..8], 0, .little);
    std.mem.writeInt(u64, req[8..16], 0, .little);
    std.mem.writeInt(u64, req[16..24], 0, .little);
    std.mem.writeInt(u32, req[24..28], 0, .little);
    std.mem.writeInt(u32, req[28..32], 0, .little);
    @memcpy(req[32 .. 32 + uri.len], uri);

    const iters: u64 = 200;
    const start_ns = platform.sys.nanoTimestamp();
    var i: u64 = 0;
    while (i < iters) : (i += 1) {
        const rid = state.submit(32 + uri.len);
        try std.testing.expect(rid > 0);
        state.release(@intCast(rid));
    }
    const elapsed_ns = platform.sys.nanoTimestamp() - start_ns;
    const avg_us = @divTrunc(@divTrunc(elapsed_ns, @as(i128, iters)), 1000);
    try std.testing.expect(avg_us < 200);
}
