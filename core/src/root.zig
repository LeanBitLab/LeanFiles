const std = @import("std");
pub const std_options_debug_threaded_io: ?*std.Io.Threaded = null;
pub const std_options_debug_io: std.Io = @import("platform/io.zig").io;
pub const panic = std.debug.FullPanic(@import("platform/io.zig").abortPanic);
const builtin = @import("builtin");
pub const proto = @import("generated/proto.zig");
pub const algo = @import("algo/radix_sort.zig");
pub const platform = @import("platform/probe.zig");
pub const vfs = @import("vfs/posix.zig");
pub const posix_test = if (builtin.is_test) @import("vfs/posix_test.zig") else struct {};
pub const vfs_ops = @import("vfs/ops.zig");
pub const trigram = @import("algo/trigram.zig");
pub const search = @import("index/search.zig");
pub const trash = @import("vfs/trash.zig");
pub const trash_test = if (builtin.is_test) @import("vfs/trash_test.zig") else struct {};
pub const cancel_test = if (builtin.is_test) @import("vfs/cancel_test.zig") else struct {};
pub const progress_test = if (builtin.is_test) @import("archive/progress_test.zig") else struct {};
pub const transfer_test = if (builtin.is_test) @import("vfs/transfer_test.zig") else struct {};
pub const pdf_parser_test = if (builtin.is_test) @import("algo/pdf_parser_test.zig") else struct {};
pub const sources_test = if (builtin.is_test) @import("archive/sources_test.zig") else struct {};
pub const tracker = @import("vfs/tracker.zig");
pub const stat_mod = @import("vfs/stat.zig");
pub const archive_sec = @import("archive/security.zig");
pub const archive_engine = @import("archive/engine.zig");
pub const saf = @import("vfs/saf.zig");
pub const saf_test = if (builtin.is_test) @import("vfs/saf_test.zig") else struct {};
pub const ring = @import("bridge/ring.zig");
pub const lanes_test = if (builtin.is_test) @import("bridge/lanes_test.zig") else struct {};
pub const cancel = @import("bridge/cancel.zig");
pub const progress = @import("bridge/progress.zig");
pub const host = @import("bridge/host.zig");
pub const jni = @import("bridge/jni.zig");

comptime {
    _ = jni;
}

test {
    _ = algo; _ = platform; _ = vfs; _ = posix_test; _ = vfs_ops; _ = progress; _ = cancel_test; _ = progress_test; _ = transfer_test; _ = lanes_test; _ = pdf_parser_test; _ = sources_test;
    _ = trigram; _ = search; _ = trash; _ = trash_test; _ = tracker; _ = stat_mod; _ = archive_sec; _ = archive_engine;
    _ = saf; _ = saf_test; _ = host;
    _ = @import("vfs/entry_meta.zig");
    _ = @import("algo/civil.zig"); _ = @import("algo/myers.zig");
    _ = @import("algo/fenwick.zig"); _ = @import("algo/ewma.zig");
    _ = @import("algo/holt.zig"); _ = @import("algo/spring.zig");
    _ = @import("algo/treemap.zig"); _ = @import("algo/sample.zig");
    _ = @import("algo/prefetch.zig"); _ = @import("algo/smith.zig");
    _ = @import("algo/pdf_inspect.zig");
    _ = @import("algo/pdf_aes.zig");
    _ = @import("algo/pdf_sha2.zig");
    _ = @import("algo/pdf_decrypt.zig");
    _ = @import("algo/pdf_decrypt_test.zig");
    _ = @import("archive/zip_crypto.zig");
    _ = @import("archive/zip_enc_test.zig");
    _ = @import("archive/sevenz.zig");
    _ = @import("archive/sevenz_test.zig");
    _ = @import("algo/audio_inspect.zig");
    _ = @import("algo/html_parse.zig");
    _ = @import("algo/html_parse_test.zig");
    _ = @import("algo/docx_parse.zig");
    _ = @import("algo/docx_parse_test.zig");
}

test "bridge module and proto contracts compile" {
    try std.testing.expectEqual(@as(i32, 0), @intFromEnum(proto.ErrorCode.OK));
    try std.testing.expectEqual(@as(u32, 1), @intFromEnum(proto.OpCode.echo));
    try std.testing.expectEqual(@as(usize, 32), @sizeOf(proto.CompletionEntry));
    try std.testing.expectEqual(@as(usize, proto.SNAPSHOT_HEADER_BYTES), @sizeOf(proto.SnapshotHeader));
    try std.testing.expectEqual(@as(usize, 192), @sizeOf(ring.RingHeader));
    try std.testing.expectEqual(@as(usize, 4), @offsetOf(ring.RingHeader, "active_slot"));
    try std.testing.expectEqual(@as(usize, 8), @offsetOf(ring.RingHeader, "active_req_id_lo"));
}

test "inv:BR-001 multi-producer MPSC ring, echo < 20 us, and list_dir bridge round-trip" {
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

    // 1. Echo latency microbench (< 20 us).
    const msg = "leanfiles2-echo";
    std.mem.writeInt(u32, req[0..4], @intFromEnum(proto.OpCode.echo), .little);
    @memcpy(req[16 .. 16 + msg.len], msg);
    const iters: u64 = 1000;
    const start_ns = platform.sys.nanoTimestamp();
    var i: u64 = 0;
    while (i < iters) : (i += 1) {
        const rid = state.submit(16 + msg.len);
        try std.testing.expect(rid > 0);
        const entry = &state.ring[@as(usize, @intCast(i)) & (ring.RING_SLOTS - 1)];
        try std.testing.expectEqual(@as(u32, @intCast(i + 1)), @atomicLoad(u32, &entry.seq, .acquire));
        try std.testing.expectEqualSlices(u8, msg, resp[entry.offset .. entry.offset + entry.len]);
        state.release(@intCast(rid));
    }
    try std.testing.expect(@divTrunc(platform.sys.nanoTimestamp() - start_ns, @as(i128, iters)) < 20_000);

    // 2. Backpressure: filling all 64 slots triggers ERR_RING_FULL.
    var ids: [ring.RING_SLOTS]u64 = undefined;
    for (&ids) |*slot_id| {
        const rid = state.submit(16 + msg.len);
        try std.testing.expect(rid > 0);
        slot_id.* = @intCast(rid);
    }
    try std.testing.expectEqual(@as(i64, @intFromEnum(proto.ErrorCode.ERR_RING_FULL)), state.submit(16 + msg.len));
    var rev: usize = ring.RING_SLOTS;
    while (rev > 0) : (rev -= 1) state.release(ids[rev - 1]);

    // 3. list_dir + sort_dir round-trip via BridgeState into RespRegion snapshot arena.
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "z_last.txt", .data = "hello" });
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "a_first.txt", .data = "hello world!!" });
    var path_buf: [std.fs.max_path_bytes]u8 = undefined;
    const abs_path = path_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &path_buf)];
    std.mem.writeInt(u32, req[0..4], @intFromEnum(proto.OpCode.list_dir), .little);
    std.mem.writeInt(u64, req[16..24], 99, .little);
    std.mem.writeInt(u32, req[24..28], 1, .little);
    std.mem.writeInt(u32, req[28..32], 0, .little);
    @memcpy(req[32 .. 32 + abs_path.len], abs_path);
    const list_rid = state.submit(32 + abs_path.len);
    try std.testing.expect(list_rid > 0);
    const list_idx = @as(usize, @intCast(iters + ring.RING_SLOTS)) & (ring.RING_SLOTS - 1);
    const list_entry = &state.ring[list_idx];
    try std.testing.expectEqual(@as(i32, 0), list_entry.status);
    try std.testing.expect(list_entry.offset >= ring.SNAPSHOT_BASE);
    const hdr = std.mem.bytesToValue(proto.SnapshotHeader, resp[list_entry.offset..][0..@sizeOf(proto.SnapshotHeader)]);
    try std.testing.expectEqual(@as(u32, 2), hdr.count);
    state.release(@intCast(list_rid));

    std.mem.writeInt(u32, req[0..4], @intFromEnum(proto.OpCode.sort_dir), .little);
    std.mem.writeInt(u64, req[16..24], hdr.generation, .little);
    std.mem.writeInt(u32, req[24..28], 2 | algo.FLAG_DESC, .little);
    std.mem.writeInt(u32, req[28..32], 0, .little);
    const sort_rid = state.submit(32);
    try std.testing.expect(sort_rid > 0);
    const sort_entry = &state.ring[(list_idx + 1) & (ring.RING_SLOTS - 1)];
    try std.testing.expectEqual(@as(i32, 0), sort_entry.status);
    try std.testing.expectEqual(hdr.generation, std.mem.readInt(u64, resp[sort_entry.offset..][0..8], .little));
    try std.testing.expectEqual(@as(u32, 2), std.mem.readInt(u32, resp[sort_entry.offset + 8 ..][0..4], .little));
    try std.testing.expect(std.mem.readInt(u32, resp[sort_entry.offset + 12 ..][0..4], .little) > hdr.perm_rev);
    state.release(@intCast(sort_rid));
}

test "inv:FS-001..006 mutation opcodes bridge round-trip" {
    const alloc = std.testing.allocator;
    const req = try alloc.alloc(u8, proto.REQ_ARENA_BYTES);
    defer alloc.free(req);
    const resp = try alloc.alloc(u8, proto.RESP_REGION_BYTES);
    defer alloc.free(resp);

    var state = try ring.BridgeState.init(req, resp, -1);
    defer state.deinit();

    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    var b_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base = b_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &b_buf)];

    var d_buf: [std.fs.max_path_bytes]u8 = undefined;
    const dir_path = try std.fmt.bufPrint(&d_buf, "{s}/bridge_dir", .{base});

    // 1. mkdir via opcode 6
    std.mem.writeInt(u32, req[0..4], @intFromEnum(proto.OpCode.mkdir), .little);
    @memcpy(req[16 .. 16 + dir_path.len], dir_path);
    const mk_rid = state.submit(16 + dir_path.len);
    try std.testing.expect(mk_rid > 0);
    const mk_entry = &state.ring[@as(usize, @intCast(mk_rid)) & (ring.RING_SLOTS - 1)];
    try std.testing.expectEqual(@as(i32, 0), mk_entry.status);
    state.release(@intCast(mk_rid));

    // 2. transfer (copy) via opcode 9
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "bridge_dir/src.txt", .data = "bridge transfer content" });
    var s_buf: [std.fs.max_path_bytes]u8 = undefined;
    const src_p = try std.fmt.bufPrint(&s_buf, "{s}/bridge_dir/src.txt", .{base});
    var dst_buf: [std.fs.max_path_bytes]u8 = undefined;
    const dst_p = try std.fmt.bufPrint(&dst_buf, "{s}/bridge_dir/dst.txt", .{base});

    std.mem.writeInt(u32, req[0..4], @intFromEnum(proto.OpCode.transfer), .little);
    std.mem.writeInt(u32, req[16..20], 0, .little); // mode flags
    std.mem.writeInt(u32, req[20..24], @intCast(src_p.len), .little);
    @memcpy(req[24 .. 24 + src_p.len], src_p);
    const d_off = 24 + src_p.len;
    std.mem.writeInt(u32, req[d_off..][0..4], @intCast(dst_p.len), .little);
    @memcpy(req[d_off + 4 .. d_off + 4 + dst_p.len], dst_p);
    const tr_rid = state.submit(d_off + 4 + dst_p.len);
    try std.testing.expect(tr_rid > 0);
    const tr_entry = &state.ring[@as(usize, @intCast(tr_rid)) & (ring.RING_SLOTS - 1)];
    try std.testing.expectEqual(@as(i32, 0), tr_entry.status);
    try std.testing.expectEqual(@as(u64, 23), std.mem.readInt(u64, resp[tr_entry.offset..][0..8], .little));
    state.release(@intCast(tr_rid));

    // 3. rename via opcode 7
    var ren_buf: [std.fs.max_path_bytes]u8 = undefined;
    const ren_p = try std.fmt.bufPrint(&ren_buf, "{s}/bridge_dir/renamed.txt", .{base});
    std.mem.writeInt(u32, req[0..4], @intFromEnum(proto.OpCode.rename), .little);
    std.mem.writeInt(u32, req[16..20], 0, .little);
    std.mem.writeInt(u32, req[20..24], @intCast(dst_p.len), .little);
    @memcpy(req[24 .. 24 + dst_p.len], dst_p);
    const r_off = 24 + dst_p.len;
    std.mem.writeInt(u32, req[r_off..][0..4], @intCast(ren_p.len), .little);
    @memcpy(req[r_off + 4 .. r_off + 4 + ren_p.len], ren_p);
    const ren_rid = state.submit(r_off + 4 + ren_p.len);
    try std.testing.expect(ren_rid > 0);
    const ren_entry = &state.ring[@as(usize, @intCast(ren_rid)) & (ring.RING_SLOTS - 1)];
    try std.testing.expectEqual(@as(i32, 0), ren_entry.status);
    state.release(@intCast(ren_rid));

    // 4. delete_entry via opcode 8
    std.mem.writeInt(u32, req[0..4], @intFromEnum(proto.OpCode.delete_entry), .little);
    std.mem.writeInt(u32, req[16..20], 0, .little);
    @memcpy(req[20 .. 20 + ren_p.len], ren_p);
    const del_rid = state.submit(20 + ren_p.len);
    try std.testing.expect(del_rid > 0);
    const del_entry = &state.ring[@as(usize, @intCast(del_rid)) & (ring.RING_SLOTS - 1)];
    try std.testing.expectEqual(@as(i32, 0), del_entry.status);
    state.release(@intCast(del_rid));

    // 5. delete_entry recursive via opcode 8
    std.mem.writeInt(u32, req[0..4], @intFromEnum(proto.OpCode.delete_entry), .little);
    std.mem.writeInt(u32, req[16..20], vfs_ops.DeleteFlags.RECURSIVE, .little);
    @memcpy(req[20 .. 20 + dir_path.len], dir_path);
    const rdel_rid = state.submit(20 + dir_path.len);
    try std.testing.expect(rdel_rid > 0);
    const rdel_entry = &state.ring[@as(usize, @intCast(rdel_rid)) & (ring.RING_SLOTS - 1)];
    try std.testing.expectEqual(@as(i32, 0), rdel_entry.status);
    state.release(@intCast(rdel_rid));
}

test "inv:FS-001, inv:BR-003 search opcode bridge round-trip" {
    const alloc = std.testing.allocator;
    const req = try alloc.alloc(u8, proto.REQ_ARENA_BYTES);
    defer alloc.free(req);
    const resp = try alloc.alloc(u8, proto.RESP_REGION_BYTES);
    defer alloc.free(resp);

    var state = try ring.BridgeState.init(req, resp, -1);
    defer state.deinit();

    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    try tmp.dir.createDirPath(std.testing.io, "dir1/nested");
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "dir1/nested/report_2026.txt", .data = "data" });
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "dir1/nested/photo.png", .data = "image" });

    var p_buf: [std.fs.max_path_bytes]u8 = undefined;
    const abs = p_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &p_buf)];

    std.mem.writeInt(u32, req[0..4], @intFromEnum(proto.OpCode.search), .little);
    std.mem.writeInt(u32, req[16..20], @intCast(abs.len), .little);
    @memcpy(req[20 .. 20 + abs.len], abs);
    const q = "report";
    @memcpy(req[20 + abs.len .. 20 + abs.len + q.len], q);

    const s_rid = state.submit(20 + abs.len + q.len);
    try std.testing.expect(s_rid > 0);

    const s_entry = &state.ring[@as(usize, @intCast(s_rid)) & (ring.RING_SLOTS - 1)];
    try std.testing.expectEqual(@as(i32, 0), s_entry.status);
    try std.testing.expect(s_entry.offset >= ring.SNAPSHOT_BASE);

    const hdr = std.mem.bytesToValue(proto.SnapshotHeader, resp[s_entry.offset..][0..@sizeOf(proto.SnapshotHeader)]);
    try std.testing.expectEqual(@as(u32, 1), hdr.count);
    state.release(@intCast(s_rid));
}

test "inv:BR-001 multi-thread concurrent producers into MPSC ring" {
    const alloc = std.testing.allocator;
    const req = try alloc.alloc(u8, proto.REQ_ARENA_BYTES);
    defer alloc.free(req);
    const resp = try alloc.alloc(u8, proto.RESP_REGION_BYTES);
    defer alloc.free(resp);
    var state = try ring.BridgeState.init(req, resp, -1);
    const Worker = struct {
        fn run(st: *ring.BridgeState, base_val: u64) void {
            var j: u64 = 0;
            while (j < 12) : (j += 1) {
                const slot = st.claimFreeSlot() orelse continue;
                const gen: u32 = @intCast(base_val * 100 + j + 1);
                const rid = (@as(u64, gen) << 6) | slot;
                st.slot_gen[slot] = gen;
                _ = st.pushCompletion(slot, rid, 0, 0, 0, 0);
            }
        }
    };
    var threads: [4]std.Thread = undefined;
    for (&threads, 0..) |*t, idx| t.* = try std.Thread.spawn(.{}, Worker.run, .{ &state, idx + 1 });
    for (threads) |t| t.join();
    try std.testing.expectEqual(@as(u32, 48), @atomicLoad(u32, &state.header.ring_tail, .acquire));
}
test "inv:BR-001 nativeInit asserts SnapshotHeader version and size" {
    var mock_fns = std.mem.zeroes(jni.c.JNINativeInterface);
    var mock_env_ptr: *const jni.c.JNINativeInterface = &mock_fns;
    const env: *jni.c.JNIEnv = @ptrCast(&mock_env_ptr);

    // Mismatched version
    const res_ver = jni.Java_org_leanbitlab_files2_generated_NativeBridge_nativeInit(
        env, null, null, null, -1, null, proto.SNAPSHOT_HEADER_VERSION + 1, @as(i32, @intCast(proto.SNAPSHOT_HEADER_BYTES)),
    );
    try std.testing.expectEqual(@as(jni.c.jlong, jni.c.JNI_ERR), res_ver);

    // Mismatched size
    const res_sz = jni.Java_org_leanbitlab_files2_generated_NativeBridge_nativeInit(
        env, null, null, null, -1, null, proto.SNAPSHOT_HEADER_VERSION, @as(i32, @intCast(proto.SNAPSHOT_HEADER_BYTES + 4)),
    );
    try std.testing.expectEqual(@as(jni.c.jlong, jni.c.JNI_ERR), res_sz);
}
