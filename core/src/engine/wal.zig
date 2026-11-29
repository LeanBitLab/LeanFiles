const std = @import("std");
const platform = @import("../platform/probe.zig");

pub const MAGIC = [4]u8{ 'L', 'F', 'W', 'L' };
pub const WAL_VERSION: u32 = 1;

pub const OpKind = enum(u16) {
    intent = 1,
    begin = 2,
    commit = 3,
    done = 4,
    abort = 5,
};

pub const RecordHeader = extern struct {
    magic: [4]u8 = MAGIC,
    version: u32 = WAL_VERSION,
    seq: u64,
    op_kind: u16,
    _pad: u16 = 0,
    payload_len: u32,
};

comptime {
    if (@sizeOf(RecordHeader) != 24) @compileError("RecordHeader size mismatch");
}

pub const InflightOp = struct {
    seq: u64,
    kind: OpKind,
    payload: []u8,
};

pub const RecoveryReport = struct {
    valid_records: usize,
    truncated_bytes: u64,
    inflight: []InflightOp,

    pub fn deinit(self: *RecoveryReport, alloc: std.mem.Allocator) void {
        for (self.inflight) |op| alloc.free(op.payload);
        alloc.free(self.inflight);
    }
};

pub const Wal = struct {
    fd: platform.sys.fd_t,

    pub fn openPath(path: []const u8) platform.CoreError!Wal {
        var pz: [std.posix.PATH_MAX]u8 = undefined;
        if (path.len == 0 or path.len >= std.posix.PATH_MAX) return error.ERR_INVALID_ARG;
        @memcpy(pz[0..path.len], path);
        pz[path.len] = 0;
        const fd = platform.sys.openZ(
            @ptrCast(&pz),
            .{ .ACCMODE = .RDWR, .CREAT = true, .CLOEXEC = true },
            0o644,
        ) catch |e| return platform.mapOpenError(e);
        return .{ .fd = fd };
    }

    pub fn openAt(dir_fd: std.posix.fd_t, name: []const u8) platform.CoreError!Wal {
        const fd = platform.openAtNoFollow(
            dir_fd,
            name,
            .{ .ACCMODE = .RDWR, .CREAT = true, .CLOEXEC = true },
            0o644,
        ) catch |e| return e;
        return .{ .fd = fd };
    }

    pub fn close(self: *Wal) void {
        platform.sys.close(self.fd);
    }

    pub fn append(self: *Wal, kind: OpKind, seq: u64, payload: []const u8, sync: bool) platform.CoreError!void {
        if (payload.len > 16 * 1024 * 1024) return error.ERR_INVALID_ARG;
        const hdr = RecordHeader{
            .magic = MAGIC,
            .version = WAL_VERSION,
            .seq = seq,
            .op_kind = @intFromEnum(kind),
            .payload_len = @intCast(payload.len),
        };
        const hdr_bytes = std.mem.asBytes(&hdr);

        var crc_calc = std.hash.crc.@"CRC-32/ISCSI".init();
        crc_calc.update(hdr_bytes);
        crc_calc.update(payload);
        const crc: u32 = crc_calc.final();

        var crc_buf: [4]u8 = undefined;
        std.mem.writeInt(u32, &crc_buf, crc, .little);

        platform.sys.seekEnd(self.fd) catch return error.ERR_IO;
        platform.sys.writeAll(self.fd, hdr_bytes) catch return error.ERR_IO;
        if (payload.len > 0) platform.sys.writeAll(self.fd, payload) catch return error.ERR_IO;
        platform.sys.writeAll(self.fd, &crc_buf) catch return error.ERR_IO;

        if (sync) {
            platform.fsyncFd(self.fd) catch |e| return e;
        }
    }

    /// Recover WAL after crash: scan valid CRC records, truncate torn tails,
    /// and report uncommitted in-flight operations (inv:FS-005).
    pub fn recover(self: *Wal, alloc: std.mem.Allocator) !RecoveryReport {
        platform.sys.seekTo(self.fd, 0) catch return error.ERR_IO;
        const file_size: u64 = @intCast((try platform.fstatFd(self.fd)).size);
        var valid_offset: u64 = 0;
        var valid_count: usize = 0;
        var map = std.AutoHashMap(u64, InflightOp).init(alloc);
        defer map.deinit();

        var cur_off: u64 = 0;
        while (cur_off + @sizeOf(RecordHeader) + 4 <= file_size) {
            platform.sys.seekTo(self.fd, cur_off) catch break;
            var hdr_buf: [@sizeOf(RecordHeader)]u8 = undefined;
            const r_hdr = platform.sys.readAll(self.fd, &hdr_buf) catch break;
            if (r_hdr < @sizeOf(RecordHeader)) break;
            const hdr = std.mem.bytesToValue(RecordHeader, &hdr_buf);
            if (!std.mem.eql(u8, &hdr.magic, &MAGIC) or hdr.version != WAL_VERSION) break;

            const rec_len = @sizeOf(RecordHeader) + @as(u64, hdr.payload_len) + 4;
            if (cur_off + rec_len > file_size) break;

            const p_buf = alloc.alloc(u8, hdr.payload_len) catch return error.ERR_NOSPC;
            defer alloc.free(p_buf);
            const r_p = platform.sys.readAll(self.fd, p_buf) catch break;
            if (r_p < hdr.payload_len) break;

            var crc_buf: [4]u8 = undefined;
            const r_c = platform.sys.readAll(self.fd, &crc_buf) catch break;
            if (r_c < 4) break;
            const stored_crc = std.mem.readInt(u32, &crc_buf, .little);

            var crc_calc = std.hash.crc.@"CRC-32/ISCSI".init();
            crc_calc.update(&hdr_buf);
            crc_calc.update(p_buf);
            if (crc_calc.final() != stored_crc) break;

            valid_offset = cur_off + rec_len;
            valid_count += 1;
            cur_off = valid_offset;

            const kind: OpKind = std.enums.fromInt(OpKind, hdr.op_kind) orelse .intent;
            if (kind == .done or kind == .abort) {
                if (map.fetchRemove(hdr.seq)) |kv| alloc.free(kv.value.payload);
            } else {
                const copy = alloc.alloc(u8, hdr.payload_len) catch return error.ERR_NOSPC;
                @memcpy(copy, p_buf);
                if (map.fetchRemove(hdr.seq)) |kv| alloc.free(kv.value.payload);
                try map.put(hdr.seq, .{ .seq = hdr.seq, .kind = kind, .payload = copy });
            }
        }

        var truncated: u64 = 0;
        if (valid_offset < file_size) {
            platform.sys.ftruncate(self.fd, valid_offset) catch return error.ERR_IO;
            truncated = file_size - valid_offset;
        }

        var inflight: std.ArrayList(InflightOp) = .empty;
        var it = map.valueIterator();
        while (it.next()) |val| try inflight.append(alloc, val.*);

        return .{
            .valid_records = valid_count,
            .truncated_bytes = truncated,
            .inflight = try inflight.toOwnedSlice(alloc),
        };
    }
};

test "inv:FS-005 WAL append, recover, and torn-tail truncation" {
    const alloc = std.testing.allocator;
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    var wal = try Wal.openAt(tmp.dir.handle, "test.wal");
    defer wal.close();

    try wal.append(.intent, 100, "/data/a -> /data/b", true);
    try wal.append(.begin, 100, "chunk-1", false);
    try wal.append(.commit, 100, "verify-ok", true);
    try wal.append(.done, 100, "done", false);

    try wal.append(.intent, 101, "/data/uncommitted", true);

    var rep1 = try wal.recover(alloc);
    defer rep1.deinit(alloc);
    try std.testing.expectEqual(@as(usize, 5), rep1.valid_records);
    try std.testing.expectEqual(@as(u64, 0), rep1.truncated_bytes);
    try std.testing.expectEqual(@as(usize, 1), rep1.inflight.len);
    try std.testing.expectEqual(@as(u64, 101), rep1.inflight[0].seq);

    // Simulate crash torn-tail by appending partial corrupted bytes
    const corrupt_garbage = "LFWL\x01\x00\x00\x00\x66\x00\x00\x00\x00\x00\x00\x00\x01\x00\x00\x00\x20\x00\x00\x00partial";
    try platform.sys.seekEnd(wal.fd);
    try platform.sys.writeAll(wal.fd, corrupt_garbage);

    var rep2 = try wal.recover(alloc);
    defer rep2.deinit(alloc);
    try std.testing.expectEqual(@as(usize, 5), rep2.valid_records);
    try std.testing.expectEqual(@as(u64, corrupt_garbage.len), rep2.truncated_bytes);
    try std.testing.expectEqual(@as(usize, 1), rep2.inflight.len);

    const size_after = (try platform.fstatFd(wal.fd)).size;
    try wal.append(.abort, 101, "rollback", true);
    const size_repaired = (try platform.fstatFd(wal.fd)).size;
    try std.testing.expect(size_repaired > size_after);

    var rep3 = try wal.recover(alloc);
    defer rep3.deinit(alloc);
    try std.testing.expectEqual(@as(usize, 6), rep3.valid_records);
    try std.testing.expectEqual(@as(usize, 0), rep3.inflight.len);
}
