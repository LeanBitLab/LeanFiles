const std = @import("std");
const proto = @import("../generated/proto.zig");
const ring = @import("ring.zig");
const platform = @import("../platform/probe.zig");

const io = std.testing.io;
const alloc = std.testing.allocator;

fn putPath(arena: []u8, op: proto.OpCode, head: []const u32, path: []const u8) usize {
    @memset(arena[0..16], 0);
    std.mem.writeInt(u32, arena[0..4], @intFromEnum(op), .little);
    var at: usize = 16;
    for (head) |v| {
        std.mem.writeInt(u32, arena[at..][0..4], v, .little);
        at += 4;
    }
    @memcpy(arena[at..][0..path.len], path);
    return at + path.len;
}

test "BRIDGE-LANES-01 a folder lists while a long transfer runs" {
    const req = try alloc.alloc(u8, 2 * proto.REQ_ARENA_BYTES);
    defer alloc.free(req);
    const resp = try alloc.alignedAlloc(u8, .@"8", proto.RESP_REGION_BYTES);
    defer alloc.free(resp);
    var state = try ring.BridgeState.init(req, resp, -1);
    defer state.deinit();
    var tmp = std.testing.tmpDir(.{ .iterate = true });
    defer tmp.cleanup();
    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = base_buf[0..try tmp.dir.realPathFile(io, ".", &base_buf)];

    // Opening a pipe without a writer blocks, so the transfer stays running until the test ends it.
    try std.testing.expectEqual(@as(usize, 0), std.os.linux.mknodat(tmp.dir.handle, "src", std.posix.S.IFIFO | 0o600, 0));
    const long = req[proto.REQ_ARENA_BYTES..];
    @memset(long[0..20], 0);
    std.mem.writeInt(u32, long[0..4], @intFromEnum(proto.OpCode.transfer), .little);
    var at: usize = 20;
    for ([_][]const u8{ "src", "dst" }) |name| {
        const path = try std.fmt.bufPrint(long[at + 4 ..], "{s}/{s}", .{ base, name });
        std.mem.writeInt(u32, long[at..][0..4], @intCast(path.len), .little);
        at += 4 + path.len;
    }
    const Long = struct {
        fn run(st: *ring.BridgeState, len: usize, out: *i64) void {
            out.* = st.submitLong(len);
        }
    };
    var long_id: i64 = 0;
    const thread = try std.Thread.spawn(.{}, Long.run, .{ &state, at, &long_id });
    while (@atomicLoad(u32, &state.header.active_req_id_lo, .acquire) == 0) std.atomic.spinLoopHint();
    const active = @atomicLoad(u32, &state.header.active_req_id_lo, .acquire);

    const list_id = state.submit(putPath(req, .list_dir, &.{ 0, 0, 0, 0 }, base));
    const list_status = state.ring[0].status;
    const still_active = @atomicLoad(u32, &state.header.active_req_id_lo, .acquire);

    const writer = try platform.openAtNoFollow(tmp.dir.handle, "src", .{ .ACCMODE = .WRONLY }, 0);
    platform.sys.close(writer);
    thread.join();

    try std.testing.expect(list_id > 0);
    try std.testing.expectEqual(@as(i32, 0), list_status);
    // Progress and cancel still find the transfer, not the listing.
    try std.testing.expectEqual(active, still_active);
    try std.testing.expect(long_id > 0);
    try std.testing.expectEqual(@as(u32, @truncate(@as(u64, @intCast(long_id)))), active);
    try std.testing.expectEqual(@as(u32, 0), state.header.active_req_id_lo);
    state.release(@intCast(list_id));
    state.release(@intCast(long_id));
}

test "BRIDGE-LANES-01 the long lane refuses other operations and a missing arena" {
    const req = try alloc.alloc(u8, 2 * proto.REQ_ARENA_BYTES);
    defer alloc.free(req);
    const resp = try alloc.alignedAlloc(u8, .@"8", proto.RESP_REGION_BYTES);
    defer alloc.free(resp);
    const invalid: i64 = @intFromEnum(proto.ErrorCode.ERR_INVALID_ARG);
    var state = try ring.BridgeState.init(req, resp, -1);
    try std.testing.expectEqual(invalid, state.submitLong(putPath(req[proto.REQ_ARENA_BYTES..], .list_dir, &.{ 0, 0, 0, 0 }, "/")));
    var single = try ring.BridgeState.init(req[0..proto.REQ_ARENA_BYTES], resp, -1);
    try std.testing.expectEqual(invalid, single.submitLong(16));
}

test "BRIDGE-LANES-01 no completion is left without a wakeup" {
    const req = try alloc.alloc(u8, proto.REQ_ARENA_BYTES);
    defer alloc.free(req);
    const resp = try alloc.alignedAlloc(u8, .@"8", proto.RESP_REGION_BYTES);
    defer alloc.free(resp);
    const pipe = try platform.sys.pipeNonBlocking();
    defer for (pipe) |fd| platform.sys.close(fd);
    var state = try ring.BridgeState.init(req, resp, pipe[1]);
    const per_thread = 200_000;
    const Producer = struct {
        fn run(st: *ring.BridgeState, stop: *std.atomic.Value(bool)) void {
            var sent: u32 = 0;
            while (sent < per_thread and !stop.load(.acquire)) {
                const slot = st.claimFreeSlot() orelse continue;
                const gen = st.next_gen.fetchAdd(1, .monotonic);
                st.slot_gen[slot] = gen;
                st.slot_pushed[slot] = false;
                _ = st.pushCompletion(slot, (@as(u64, gen) << 6) | slot, 0, 0, 0, 0);
                sent += 1;
            }
        }
    };
    var stop = std.atomic.Value(bool).init(false);
    var threads: [2]std.Thread = undefined;
    for (&threads) |*t| t.* = try std.Thread.spawn(.{}, Producer.run, .{ &state, &stop });

    // Reads like BridgeClient.drainLoop: sleep on the pipe, then take entries until one is not ready.
    var head: u32 = 0;
    var stalled = false;
    while (head < threads.len * per_thread) {
        var pfd = [1]std.posix.pollfd{.{ .fd = pipe[0], .events = std.posix.POLL.IN, .revents = 0 }};
        if (try std.posix.poll(&pfd, 2000) == 0) {
            stalled = true;
            break;
        }
        var byte: [1]u8 = undefined;
        _ = try platform.sys.read(pipe[0], &byte);
        while (true) {
            const entry = &state.ring[head & (ring.RING_SLOTS - 1)];
            if (@atomicLoad(u32, &entry.seq, .acquire) != head +% 1) break;
            state.release(entry.req_id);
            head += 1;
        }
    }
    stop.store(true, .release);
    for (threads) |t| t.join();
    try std.testing.expect(!stalled);
}
