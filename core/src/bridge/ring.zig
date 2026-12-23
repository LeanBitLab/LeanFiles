const std = @import("std");
const cancel = @import("cancel.zig");
const progress = @import("progress.zig");
const proto = @import("../generated/proto.zig");
const platform = @import("../platform/probe.zig");
const posix = @import("../vfs/posix.zig");
const vfs_ops = @import("../vfs/ops.zig");
const archive = @import("../archive/engine.zig");
const search = @import("../index/search.zig");
const host = @import("host.zig"); const html_op = @import("html_op.zig");

pub const RING_SLOTS = proto.RING_SLOTS;
pub const HEADER_RESERVE_BYTES: usize = 4096;
pub const SMALL_SLOT_BYTES: usize = 8192;
pub const SNAPSHOT_BASE: usize = HEADER_RESERVE_BYTES + RING_SLOTS * SMALL_SLOT_BYTES;

pub const RingHeader = extern struct {
    ring_head: u32, active_slot: u32 = 0xFFFFFFFF, active_req_id_lo: u32 = 0, active_req_id_hi: u32 = 0, _pad0: [48]u8 = @splat(0),
    ring_tail: u32, _pad1: [60]u8,
    pending_wakeups: u32, _pad2: [60]u8,
};

comptime {
    if (HEADER_RESERVE_BYTES < @sizeOf(RingHeader) + RING_SLOTS * @sizeOf(proto.CompletionEntry)) @compileError("RespRegion header reserve too small");
    if (SNAPSHOT_BASE >= proto.RESP_REGION_BYTES or (SNAPSHOT_BASE & 7) != 0) @compileError("RespRegion snapshot base misaligned");
}

pub const BridgeState = struct {
    req_arena: []u8,
    resp_region: []u8,
    wakeup_fd: std.posix.fd_t,
    header: *RingHeader,
    ring: *[RING_SLOTS]proto.CompletionEntry,
    // Bit (i & 31) of word (i >> 5) == 1 means slot i is free; 0 means in-flight. inv:BR-001
    free_slots: [2]std.atomic.Value(u32),
    release_lock: std.Io.Mutex = .init, push_lock: std.Io.Mutex = .init, snap_lock: std.Io.Mutex = .init, cache_lock: std.Io.Mutex = .init,
    snap_off: [RING_SLOTS]u32 = @splat(0), snap_end: [RING_SLOTS]u32 = @splat(0),
    snap_cache_gen: [2]u64 = .{ 0, 0 }, snap_cache_buf: [2]?[]u8 = .{ null, null }, snap_cache_cursor: u1 = 0,
    ring_consumed_mask: u64 = 0, next_gen: std.atomic.Value(u32),
    slot_ring_idx: [RING_SLOTS]u8 = @splat(0), slot_pushed: [RING_SLOTS]bool = @splat(false), slot_gen: [RING_SLOTS]u32 = @splat(0),
    gate: cancel.Gate = .{}, cancel_flags: [RING_SLOTS]std.atomic.Value(bool), native_alloc_count: std.atomic.Value(usize), scroll_alloc_count: std.atomic.Value(usize),

    pub fn init(req_arena: []u8, resp_region: []u8, wakeup_fd: std.posix.fd_t) !BridgeState {
        if (req_arena.len < proto.REQ_ARENA_BYTES or resp_region.len < proto.RESP_REGION_BYTES) return error.BufferTooSmall;
        @memset(resp_region[0..HEADER_RESERVE_BYTES], 0);
        const header: *RingHeader = @ptrCast(@alignCast(resp_region.ptr));
        const ring_ptr: [*]proto.CompletionEntry = @ptrCast(@alignCast(resp_region.ptr + @sizeOf(RingHeader)));
        const ring: *[RING_SLOTS]proto.CompletionEntry = ring_ptr[0..RING_SLOTS];
        for (ring, 0..) |*slot, i| slot.seq = @intCast(i);
        var cancels: [RING_SLOTS]std.atomic.Value(bool) = undefined;
        for (&cancels) |*c| c.* = std.atomic.Value(bool).init(false);
        return .{
            .req_arena = req_arena, .resp_region = resp_region, .wakeup_fd = wakeup_fd,
            .header = header, .ring = ring,
            .free_slots = .{ std.atomic.Value(u32).init(std.math.maxInt(u32)), std.atomic.Value(u32).init(std.math.maxInt(u32)) },
            .next_gen = std.atomic.Value(u32).init(1), .cancel_flags = cancels,
            .native_alloc_count = std.atomic.Value(usize).init(0), .scroll_alloc_count = std.atomic.Value(usize).init(0),
        };
    }

    pub fn deinit(self: *BridgeState) void {
        self.cache_lock.lockUncancelable(platform.io);
        defer self.cache_lock.unlock(platform.io);
        for (&self.snap_cache_buf, 0..) |*slot, i| {
            if (slot.*) |b| std.heap.page_allocator.free(b);
            slot.* = null; self.snap_cache_gen[i] = 0;
        }
    }

    /// Runs a request from the first arena. One thread at a time.
    pub fn submit(self: *BridgeState, len: usize) i64 {
        return self.run(self.req_arena[0..proto.REQ_ARENA_BYTES], len, false);
    }

    /// Runs a long file operation from the second arena, on its own thread, so listing goes on meanwhile.
    pub fn submitLong(self: *BridgeState, len: usize) i64 {
        return self.run(self.req_arena[proto.REQ_ARENA_BYTES..], len, true);
    }

    /// Operations that answer in their small slot. The others reserve the shared snapshot space, which
    /// would leave a listing running at the same time without room.
    fn isLongOp(op: u32) bool {
        return switch (op) {
            @intFromEnum(proto.OpCode.transfer), @intFromEnum(proto.OpCode.hash), @intFromEnum(proto.OpCode.dir_size), @intFromEnum(proto.OpCode.archive_extract), @intFromEnum(proto.OpCode.archive_extract_entry), @intFromEnum(proto.OpCode.archive_create), @intFromEnum(proto.OpCode.decrypt_pdf) => true,
            else => false,
        };
    }

    fn run(self: *BridgeState, arena: []const u8, len: usize, long: bool) i64 {
        // inv:BR-001 bounded 64 in-flight slots, zero allocations on hot submit path
        if (len < 16 or len > arena.len) return @intFromEnum(proto.ErrorCode.ERR_INVALID_ARG);
        const op_raw = std.mem.readInt(u32, arena[0..4], .little);
        if (long and !isLongOp(op_raw)) return @intFromEnum(proto.ErrorCode.ERR_INVALID_ARG);
        const slot = self.claimFreeSlot() orelse return @intFromEnum(proto.ErrorCode.ERR_RING_FULL);
        var gen = self.next_gen.fetchAdd(1, .monotonic);
        if (gen == 0) gen = self.next_gen.fetchAdd(1, .monotonic);
        const req_id: u64 = (@as(u64, gen) << 6) | @as(u64, slot);
        self.slot_gen[slot] = gen;
        self.slot_pushed[slot] = false;
        progress.reset(self.resp_region[HEADER_RESERVE_BYTES + @as(usize, slot) * SMALL_SLOT_BYTES ..]);
        self.gate.begin(req_id, &self.cancel_flags[slot]);
        // Progress and cancel follow the long operation, so a listing beside it must not take its place.
        if (long) {
            @atomicStore(u32, &self.header.active_slot, slot, .release); @atomicStore(u32, &self.header.active_req_id_lo, @truncate(req_id), .release); @atomicStore(u32, &self.header.active_req_id_hi, @truncate(req_id >> 32), .release);
        }

        const payload = arena[16..len];
        switch (op_raw) {
            @intFromEnum(proto.OpCode.echo) => {
                const slab_off = HEADER_RESERVE_BYTES + @as(usize, slot) * SMALL_SLOT_BYTES;
                const copy_len = @min(payload.len, SMALL_SLOT_BYTES);
                if (copy_len > 0) @memcpy(self.resp_region[slab_off .. slab_off + copy_len], payload[0..copy_len]);
                return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.OK), @intCast(slab_off), @intCast(copy_len));
            },
            @intFromEnum(proto.OpCode.list_dir) => return self.handleListDir(slot, req_id, payload),
            @intFromEnum(proto.OpCode.sort_dir) => return self.handleSortDir(slot, req_id, payload),
            @intFromEnum(proto.OpCode.search) => return self.handleSearch(slot, req_id, payload),
            @intFromEnum(proto.OpCode.archive_list) => return self.handleArchiveList(slot, req_id, payload),
            @intFromEnum(proto.OpCode.parse_html) => return html_op.handle(self, slot, req_id, payload),
            @intFromEnum(proto.OpCode.cancel) => {
                const found = payload.len >= 8 and self.gate.request(std.mem.readInt(u64, payload[0..8], .little), &self.cancel_flags);
                return self.finishOp(slot, req_id, @intFromEnum(if (found) proto.ErrorCode.OK else proto.ErrorCode.ERR_NOENT), 0, 0);
            },
            @intFromEnum(proto.OpCode.stats) => {
                const s_off = HEADER_RESERVE_BYTES + @as(usize, slot) * SMALL_SLOT_BYTES;
                std.mem.writeInt(u64, self.resp_region[s_off..][0..8], self.native_alloc_count.load(.monotonic), .little);
                std.mem.writeInt(u64, self.resp_region[s_off + 8 ..][0..8], self.scroll_alloc_count.load(.monotonic), .little);
                std.mem.writeInt(u64, self.resp_region[s_off + 16 ..][0..8], platform.probeCapabilities(), .little);
                return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.OK), @intCast(s_off), 24);
            },
            @intFromEnum(proto.OpCode.mkdir), @intFromEnum(proto.OpCode.rename), @intFromEnum(proto.OpCode.delete_entry), @intFromEnum(proto.OpCode.trash_entry), @intFromEnum(proto.OpCode.transfer), @intFromEnum(proto.OpCode.stat), @intFromEnum(proto.OpCode.hash), @intFromEnum(proto.OpCode.dir_size), @intFromEnum(proto.OpCode.archive_extract), @intFromEnum(proto.OpCode.archive_extract_entry), @intFromEnum(proto.OpCode.archive_create), @intFromEnum(proto.OpCode.decrypt_pdf) => {
                const slab_off = HEADER_RESERVE_BYTES + @as(usize, slot) * SMALL_SLOT_BYTES;
                const res = vfs_ops.dispatchOp(op_raw, payload, self.resp_region[slab_off .. slab_off + SMALL_SLOT_BYTES], &self.cancel_flags[slot]);
                return self.finishOp(slot, req_id, res.status, @intCast(slab_off), res.len);
            },
            else => return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_UNSUPPORTED), 0, 0),
        }
    }

    pub fn finishOp(self: *BridgeState, slot: u6, req_id: u64, status: i32, off: u32, len: u32) i64 {
        self.gate.end(req_id);
        if (@atomicLoad(u32, &self.header.active_slot, .acquire) == slot) {
            @atomicStore(u32, &self.header.active_slot, 0xFFFFFFFF, .release); @atomicStore(u32, &self.header.active_req_id_lo, 0, .release); @atomicStore(u32, &self.header.active_req_id_hi, 0, .release);
        }
        const err = self.pushCompletion(slot, req_id, status, off, len, 0);
        if (err != 0) {
            self.freeSnapGap(slot);
            self.releaseSlotBit(slot);
            return err;
        }
        return @intCast(req_id);
    }

    fn handleListDir(self: *BridgeState, slot: u6, req_id: u64, payload: []const u8) i64 {
        if (payload.len < 16) return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_INVALID_ARG), 0, 0);
        const parent_id = std.mem.readInt(u64, payload[0..8], .little);
        const sort_mode = std.mem.readInt(u32, payload[8..12], .little);
        const filter_flags = std.mem.readInt(u32, payload[12..16], .little);
        const path = payload[16..];
        if (std.mem.startsWith(u8, path, "saf:") or std.mem.startsWith(u8, path, "content://")) return host.executeSafList(self, slot, req_id, sort_mode, filter_flags, path);
        const gap = self.reserveSnapGap(slot);
        if (gap.end <= gap.start) return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_NOSPC), 0, 0);
        const wr = posix.listDir(self.resp_region[gap.start..gap.end], std.heap.page_allocator, parent_id, sort_mode, filter_flags, path, &self.cancel_flags[slot]) catch |e| {
            self.freeSnapGap(slot);
            return self.finishOp(slot, req_id, @intFromEnum(platform.toErrorCode(e)), 0, 0);
        };
        self.commitSnapGap(slot, gap.start, wr);
        const hdr = std.mem.bytesToValue(proto.SnapshotHeader, self.resp_region[gap.start..][0..@sizeOf(proto.SnapshotHeader)]);
        self.cacheSnapshot(hdr.generation, self.resp_region[gap.start .. gap.start + wr]);
        return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.OK), gap.start, wr);
    }

    fn handleSortDir(self: *BridgeState, slot: u6, req_id: u64, payload: []const u8) i64 {
        if (payload.len < 16) return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_INVALID_ARG), 0, 0);
        const snap_gen = std.mem.readInt(u64, payload[0..8], .little);
        const sort_mode = std.mem.readInt(u32, payload[8..12], .little);
        const filter_flags = std.mem.readInt(u32, payload[12..16], .little);
        const gap = self.reserveSnapGap(slot);
        if (gap.end <= gap.start) return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_NOSPC), 0, 0);
        self.cache_lock.lockUncancelable(platform.io);
        const found: ?usize = for (self.snap_cache_gen, 0..) |g, idx| {
            if (g == snap_gen and self.snap_cache_buf[idx] != null) break idx;
        } else null;
        const idx = found orelse {
            self.cache_lock.unlock(platform.io);
            self.freeSnapGap(slot);
            return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_INVALID_ARG), 0, 0);
        };
        const wr = posix.sortSnapshot(self.snap_cache_buf[idx].?, self.resp_region[gap.start..gap.end], std.heap.page_allocator, sort_mode, filter_flags, &self.cancel_flags[slot]) catch |e| {
            self.cache_lock.unlock(platform.io);
            self.freeSnapGap(slot);
            return self.finishOp(slot, req_id, @intFromEnum(platform.toErrorCode(e)), 0, 0);
        };
        self.snap_cache_gen[idx] = snap_gen;
        self.cache_lock.unlock(platform.io);
        self.commitSnapGap(slot, gap.start, wr);
        return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.OK), gap.start, wr);
    }

    pub fn cacheSnapshot(self: *BridgeState, gen: u64, bytes: []const u8) void {
        const copy = std.heap.page_allocator.alloc(u8, bytes.len) catch return;
        @memcpy(copy, bytes);
        _ = self.native_alloc_count.fetchAdd(1, .monotonic);
        self.cache_lock.lockUncancelable(platform.io);
        defer self.cache_lock.unlock(platform.io);
        const idx = self.snap_cache_cursor;
        self.snap_cache_cursor +%= 1;
        if (self.snap_cache_buf[idx]) |old| std.heap.page_allocator.free(old);
        self.snap_cache_buf[idx] = copy; self.snap_cache_gen[idx] = gen;
    }

    pub fn release(self: *BridgeState, req_id: u64) void {
        if (req_id == 0) return;
        const slot: u6 = @intCast(req_id & 63);
        const gen: u32 = @truncate(req_id >> 6);
        if ((req_id >> 6) != gen or self.slot_gen[slot] != gen) return;
        self.release_lock.lockUncancelable(platform.io);
        defer self.release_lock.unlock(platform.io);
        if (self.slot_pushed[slot]) {
            self.slot_pushed[slot] = false;
            self.ring_consumed_mask |= (@as(u64, 1) << @as(u6, @intCast(self.slot_ring_idx[slot] & 63)));
            var head = self.header.ring_head;
            while (true) {
                const bit: u6 = @intCast(head & (RING_SLOTS - 1));
                const mask = @as(u64, 1) << bit;
                if ((self.ring_consumed_mask & mask) == 0) break;
                self.ring_consumed_mask &= ~mask;
                @atomicStore(u32, &self.ring[bit].seq, head +% @as(u32, @intCast(RING_SLOTS)), .release);
                head +%= 1;
            }
            @atomicStore(u32, &self.header.ring_head, head, .release);
            _ = @atomicRmw(u32, &self.header.pending_wakeups, .Sub, 1, .acq_rel);
        }
        self.freeSnapGap(slot);
        self.releaseSlotBit(slot);
    }

    fn handleSearch(self: *BridgeState, slot: u6, req_id: u64, payload: []const u8) i64 {
        if (payload.len < 4) return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_INVALID_ARG), 0, 0);
        const p_len = std.mem.readInt(u32, payload[0..4], .little);
        if (payload.len < 4 + p_len) return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_INVALID_ARG), 0, 0);
        const gap = self.reserveSnapGap(slot);
        if (gap.end <= gap.start) return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_NOSPC), 0, 0);
        const wr = search.searchDir(self.resp_region[gap.start..gap.end], std.heap.page_allocator, payload[4 .. 4 + p_len], payload[4 + p_len ..], &self.cancel_flags[slot], req_id) catch |e| {
            self.freeSnapGap(slot);
            return self.finishOp(slot, req_id, @intFromEnum(platform.toErrorCode(e)), 0, 0);
        };
        self.commitSnapGap(slot, gap.start, wr);
        return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.OK), gap.start, wr);
    }

    fn handleArchiveList(self: *BridgeState, slot: u6, req_id: u64, payload: []const u8) i64 {
        const gap = self.reserveSnapGap(slot);
        if (gap.end <= gap.start) return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.ERR_NOSPC), 0, 0);
        const len = archive.dispatchArchiveList(payload, self.resp_region[gap.start..gap.end]) catch |e| {
            self.freeSnapGap(slot);
            return self.finishOp(slot, req_id, @intFromEnum(platform.toErrorCode(e)), 0, 0);
        };
        const wr: u32 = @intCast(len);
        self.commitSnapGap(slot, gap.start, wr);
        return self.finishOp(slot, req_id, @intFromEnum(proto.ErrorCode.OK), gap.start, wr);
    }

    pub fn reserveSnapGap(self: *BridgeState, slot: u6) struct { start: u32, end: u32 } {
        const Iv = struct { s: u32, e: u32 };
        self.snap_lock.lockUncancelable(platform.io);
        defer self.snap_lock.unlock(platform.io);
        var items: [RING_SLOTS]Iv = undefined;
        var count: usize = 0;
        for (0..RING_SLOTS) |i| if (self.snap_end[i] > self.snap_off[i]) {
            items[count] = .{ .s = self.snap_off[i], .e = self.snap_end[i] };
            count += 1;
        };
        var i_idx: usize = 1;
        while (i_idx < count) : (i_idx += 1) {
            const key = items[i_idx];
            var j = i_idx;
            while (j > 0 and items[j - 1].s > key.s) : (j -= 1) items[j] = items[j - 1];
            items[j] = key;
        }
        var cur: u32 = @intCast(SNAPSHOT_BASE);
        var best_s: u32 = 0; var best_e: u32 = 0;
        const limit: u32 = @intCast(self.resp_region.len);
        for (items[0..count]) |iv| {
            if (iv.s > cur and (iv.s - cur) > (best_e - best_s)) { best_s = cur; best_e = iv.s; }
            if (iv.e > cur) cur = iv.e;
        }
        if (limit > cur and (limit - cur) > (best_e - best_s)) { best_s = cur; best_e = limit; }
        if (best_e > best_s) { self.snap_off[slot] = best_s; self.snap_end[slot] = best_e; }
        return .{ .start = best_s, .end = best_e };
    }

    pub fn commitSnapGap(self: *BridgeState, slot: u6, start: u32, written: u32) void {
        self.snap_lock.lockUncancelable(platform.io); defer self.snap_lock.unlock(platform.io);
        self.snap_off[slot] = start;
        self.snap_end[slot] = @min(@as(u32, @intCast(self.resp_region.len)), start + ((written + 7) & ~@as(u32, 7)));
    }

    pub fn freeSnapGap(self: *BridgeState, slot: u6) void {
        if (self.snap_end[slot] == 0) return;
        self.snap_lock.lockUncancelable(platform.io); defer self.snap_lock.unlock(platform.io);
        self.snap_off[slot] = 0; self.snap_end[slot] = 0;
    }

    pub fn claimFreeSlot(self: *BridgeState) ?u6 {
        for (0..2) |half| {
            var mask = self.free_slots[half].load(.acquire);
            while (mask != 0) {
                const bit: u5 = @intCast(@ctz(mask));
                if (self.free_slots[half].cmpxchgWeak(mask, mask & ~(@as(u32, 1) << bit), .acq_rel, .acquire)) |u| { mask = u; } else return @intCast(half * 32 + @as(usize, bit));
            }
        }
        return null;
    }

    fn releaseSlotBit(self: *BridgeState, slot: u6) void {
        _ = self.free_slots[slot >> 5].fetchOr(@as(u32, 1) << @as(u5, @intCast(slot & 31)), .release);
    }

    pub fn pushCompletion(self: *BridgeState, slot_id: u6, req_id: u64, status: i32, offset: u32, len: u32, flags: u64) i32 {
        // Entries must be published in order. If a later one came first, the reader would stop at the gap,
        // and the entry filling it would send no wakeup because one is already counted.
        self.push_lock.lockUncancelable(platform.io);
        defer self.push_lock.unlock(platform.io);
        var pos = @atomicLoad(u32, &self.header.ring_tail, .monotonic);
        while (true) {
            const r_idx = pos & (RING_SLOTS - 1);
            const entry = &self.ring[r_idx];
            const diff: i32 = @as(i32, @bitCast(@atomicLoad(u32, &entry.seq, .acquire))) -% @as(i32, @bitCast(pos));
            if (diff == 0) {
                if (@cmpxchgWeak(u32, &self.header.ring_tail, pos, pos +% 1, .acq_rel, .monotonic)) |cur| { pos = cur; continue; }
                self.slot_ring_idx[slot_id] = @intCast(r_idx);
                self.slot_pushed[slot_id] = true;
                entry.* = .{ .req_id = req_id, .status = status, .offset = offset, .len = len, .seq = entry.seq, .flags = flags };
                @atomicStore(u32, &entry.seq, pos +% 1, .release);
                // Coalesced pipe wakeup: write 1 byte only when transitioning 0 -> 1.
                if (@atomicRmw(u32, &self.header.pending_wakeups, .Add, 1, .acq_rel) == 0 and self.wakeup_fd >= 0) {
                    _ = platform.sys.write(self.wakeup_fd, &[_]u8{1}) catch {};
                }
                return @intFromEnum(proto.ErrorCode.OK);
            } else if (diff < 0) return @intFromEnum(proto.ErrorCode.ERR_RING_FULL) else pos = @atomicLoad(u32, &self.header.ring_tail, .monotonic);
        }
    }
};
