const std = @import("std");
const proto = @import("../generated/proto.zig");
const platform = @import("../platform/probe.zig");
const wal = @import("../engine/wal.zig");
const trash = @import("trash.zig");

pub const TransferFlags = struct {
    pub const MOVE: u32 = 1 << 0;
    pub const NO_CLOBBER: u32 = 1 << 1;
};

pub const DeleteFlags = struct {
    pub const RECURSIVE: u32 = 1 << 0;
};

pub fn mkdir(path_bytes: []const u8, wal_opt: ?*wal.Wal, seq: u64) platform.CoreError!void {
    if (wal_opt) |w| try w.append(.intent, seq, path_bytes, true);
    var res = try platform.resolveParentOat(path_bytes);
    defer res.parent.close();
    try platform.mkdirAtRaw(res.parent.fd, res.basename, 0o755);
    if (wal_opt) |w| try w.append(.done, seq, path_bytes, false);
}

pub fn deleteEntry(flags: u32, path_bytes: []const u8, wal_opt: ?*wal.Wal, seq: u64, cancel_flag: ?*const std.atomic.Value(bool)) platform.CoreError!void {
    if (wal_opt) |w| try w.append(.intent, seq, path_bytes, true);
    var res = try platform.resolveParentOat(path_bytes);
    defer res.parent.close();
    const st = platform.fstatAtRaw(res.parent.fd, res.basename, false) catch |e| return platform.mapOpenError(e);
    if (!st.is_dir) {
        try platform.unlinkAtRaw(res.parent.fd, res.basename, false);
    } else {
        if ((flags & DeleteFlags.RECURSIVE) == 0) {
            try platform.unlinkAtRaw(res.parent.fd, res.basename, true);
        } else {
            try deleteRecursiveInternal(res.parent.fd, res.basename, cancel_flag);
        }
    }
    if (wal_opt) |w| try w.append(.done, seq, path_bytes, false);
}

fn deleteRecursiveInternal(parent_fd: std.posix.fd_t, name: []const u8, cancel_flag: ?*const std.atomic.Value(bool)) platform.CoreError!void {
    const fd = try platform.openAtNoFollow(parent_fd, name, .{ .ACCMODE = .RDONLY, .DIRECTORY = true }, 0);
    var dir = std.fs.Dir{ .fd = fd };
    defer dir.close();

    var iter = dir.iterate();
    var count: usize = 0;
    while (iter.next() catch return error.ERR_IO) |entry| {
        if ((count & 63) == 0) {
            if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        }
        count += 1;
        if (entry.kind == .directory) {
            try deleteRecursiveInternal(dir.fd, entry.name, cancel_flag);
        } else {
            try platform.unlinkAtRaw(dir.fd, entry.name, false);
        }
    }
    try platform.unlinkAtRaw(parent_fd, name, true);
}

pub fn renameEntry(flags: u32, src_path: []const u8, dst_path: []const u8, wal_opt: ?*wal.Wal, seq: u64, cancel_flag: ?*const std.atomic.Value(bool)) platform.CoreError!void {
    if (wal_opt) |w| try w.append(.intent, seq, src_path, true);
    var src_p = try platform.resolveParentOat(src_path);
    defer src_p.parent.close();
    var dst_p = try platform.resolveParentOat(dst_path);
    defer dst_p.parent.close();

    platform.renameAtRaw(src_p.parent.fd, src_p.basename, dst_p.parent.fd, dst_p.basename) catch |err| {
        if (err == error.ERR_XDEV) {
            _ = try transferFile(TransferFlags.MOVE | flags, src_path, dst_path, wal_opt, seq, cancel_flag);
            return;
        }
        return err;
    };
    if (wal_opt) |w| try w.append(.done, seq, dst_path, false);
}

pub fn transferFile(mode_flags: u32, src_path: []const u8, dst_path: []const u8, wal_opt: ?*wal.Wal, seq: u64, cancel_flag: ?*const std.atomic.Value(bool)) platform.CoreError!u64 {
    var src_p = try platform.resolveParentOat(src_path);
    defer src_p.parent.close();
    var dst_p = try platform.resolveParentOat(dst_path);
    defer dst_p.parent.close();

    const src_fd = try platform.openAtNoFollow(src_p.parent.fd, src_p.basename, .{ .ACCMODE = .RDONLY }, 0);
    defer std.posix.close(src_fd);
    const src_st = try platform.fstatFd(src_fd);
    if (src_st.is_dir) return error.ERR_INVALID_ARG;
    const src_size: u64 = if (src_st.size > 0) @intCast(src_st.size) else 0;

    if ((mode_flags & TransferFlags.NO_CLOBBER) != 0) {
        if (platform.fstatAtRaw(dst_p.parent.fd, dst_p.basename, false)) |_| {
            return error.ERR_EXISTS;
        } else |_| {}
    }

    const free_bytes = try platform.availSpaceBytes(dst_p.parent.fd);
    if (free_bytes < src_size) return error.ERR_NOSPC;

    if (wal_opt) |w| try w.append(.intent, seq, dst_path, true);

    var part_buf: [std.posix.PATH_MAX]u8 = undefined;
    const part_name = std.fmt.bufPrint(&part_buf, ".lfpart.{x}.{s}", .{ seq, dst_p.basename[0..@min(dst_p.basename.len, 200)] }) catch return error.ERR_INVALID_ARG;
    const part_fd = try platform.openAtNoFollow(dst_p.parent.fd, part_name, .{ .ACCMODE = .RDWR, .CREAT = true, .TRUNC = true }, 0o644);
    defer std.posix.close(part_fd);

    var buf: [65536]u8 = undefined;
    var hasher_src = std.crypto.hash.Blake3.init(.{});
    var hasher_dst = std.crypto.hash.Blake3.init(.{});
    var transferred: u64 = 0;

    while (true) {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        const n = std.posix.read(src_fd, &buf) catch |e| return platform.mapOpenError(e);
        if (n == 0) break;
        hasher_src.update(buf[0..n]);
        var written: usize = 0;
        while (written < n) {
            const w = std.posix.write(part_fd, buf[written..n]) catch |e| return platform.mapOpenError(e);
            if (w == 0) return error.ERR_IO;
            written += w;
        }
        hasher_dst.update(buf[0..n]);
        transferred += n;
    }

    if (transferred != src_size) return error.ERR_IO;
    var d_src: [32]u8 = undefined;
    hasher_src.final(&d_src);
    var d_dst: [32]u8 = undefined;
    hasher_dst.final(&d_dst);
    if (!std.mem.eql(u8, &d_src, &d_dst)) return error.ERR_IO;

    try platform.fsyncFd(part_fd);
    try platform.renameAtRaw(dst_p.parent.fd, part_name, dst_p.parent.fd, dst_p.basename);
    try platform.fsyncFd(dst_p.parent.fd);

    if ((mode_flags & TransferFlags.MOVE) != 0) {
        try platform.unlinkAtRaw(src_p.parent.fd, src_p.basename, false);
    }
    if (wal_opt) |w| try w.append(.done, seq, dst_path, false);
    return transferred;
}

pub fn parseTwoPaths(payload: []const u8) platform.CoreError!struct { flags: u32, src: []const u8, dst: []const u8 } {
    if (payload.len < 12) return error.ERR_INVALID_ARG;
    const flags = std.mem.readInt(u32, payload[0..4], .little);
    const s_len = std.mem.readInt(u32, payload[4..8], .little);
    if (payload.len < 8 + s_len + 4) return error.ERR_INVALID_ARG;
    const src = payload[8 .. 8 + s_len];
    const d_len = std.mem.readInt(u32, payload[8 + s_len ..][0..4], .little);
    if (payload.len < 12 + s_len + d_len) return error.ERR_INVALID_ARG;
    const dst = payload[12 + s_len .. 12 + s_len + d_len];
    return .{ .flags = flags, .src = src, .dst = dst };
}

pub fn parseTrashPayload(payload: []const u8) platform.CoreError!struct { flags: u32, src: []const u8, trash_dir: ?[]const u8 } {
    if (payload.len < 8) return error.ERR_INVALID_ARG;
    const flags = std.mem.readInt(u32, payload[0..4], .little);
    const s_len = std.mem.readInt(u32, payload[4..8], .little);
    if (payload.len < 8 + s_len) return error.ERR_INVALID_ARG;
    const src = payload[8 .. 8 + s_len];
    if (payload.len >= 12 + s_len) {
        const t_len = std.mem.readInt(u32, payload[8 + s_len ..][0..4], .little);
        if (payload.len < 12 + s_len + t_len) return error.ERR_INVALID_ARG;
        const t_dir = payload[12 + s_len .. 12 + s_len + t_len];
        return .{ .flags = flags, .src = src, .trash_dir = if (t_dir.len > 0) t_dir else null };
    }
    return .{ .flags = flags, .src = src, .trash_dir = null };
}

pub fn dispatchOp(op: u32, payload: []const u8, slab: []u8, cancel_flag: *const std.atomic.Value(bool), req_id: u64) struct { status: i32, len: u32 } {
    switch (op) {
        @intFromEnum(proto.OpCode.mkdir) => {
            mkdir(payload, null, req_id) catch |e| return .{ .status = @intFromEnum(platform.toErrorCode(e)), .len = 0 };
            return .{ .status = @intFromEnum(proto.ErrorCode.OK), .len = 0 };
        },
        @intFromEnum(proto.OpCode.rename) => {
            const p = parseTwoPaths(payload) catch |e| return .{ .status = @intFromEnum(platform.toErrorCode(e)), .len = 0 };
            renameEntry(p.flags, p.src, p.dst, null, req_id, cancel_flag) catch |e| return .{ .status = @intFromEnum(platform.toErrorCode(e)), .len = 0 };
            return .{ .status = @intFromEnum(proto.ErrorCode.OK), .len = 0 };
        },
        @intFromEnum(proto.OpCode.delete_entry) => {
            if (payload.len < 4) return .{ .status = @intFromEnum(proto.ErrorCode.ERR_INVALID_ARG), .len = 0 };
            const flags = std.mem.readInt(u32, payload[0..4], .little);
            deleteEntry(flags, payload[4..], null, req_id, cancel_flag) catch |e| return .{ .status = @intFromEnum(platform.toErrorCode(e)), .len = 0 };
            return .{ .status = @intFromEnum(proto.ErrorCode.OK), .len = 0 };
        },
        @intFromEnum(proto.OpCode.trash_entry) => {
            const p = parseTrashPayload(payload) catch |e| return .{ .status = @intFromEnum(platform.toErrorCode(e)), .len = 0 };
            const res = trash.trashEntry(p.flags, p.src, p.trash_dir, cancel_flag, 0) catch |e| return .{ .status = @intFromEnum(platform.toErrorCode(e)), .len = 0 };
            if (slab.len >= 8) std.mem.writeInt(u64, slab[0..8], res.id, .little);
            return .{ .status = @intFromEnum(proto.ErrorCode.OK), .len = 8 };
        },
        @intFromEnum(proto.OpCode.transfer) => {
            const p = parseTwoPaths(payload) catch |e| return .{ .status = @intFromEnum(platform.toErrorCode(e)), .len = 0 };
            const bytes = transferFile(p.flags, p.src, p.dst, null, req_id, cancel_flag) catch |e| return .{ .status = @intFromEnum(platform.toErrorCode(e)), .len = 0 };
            if (slab.len >= 8) std.mem.writeInt(u64, slab[0..8], bytes, .little);
            return .{ .status = @intFromEnum(proto.ErrorCode.OK), .len = 8 };
        },
        else => return .{ .status = @intFromEnum(proto.ErrorCode.ERR_UNSUPPORTED), .len = 0 },
    }
}

test "inv:FS-001, inv:FS-004, inv:FS-005, inv:FS-006 file mutation engine" {
    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();

    var base_buf: [std.fs.max_path_bytes]u8 = undefined;
    const base_path = try tmp.dir.realpath(".", &base_buf);

    var wal_file = try wal.Wal.openAt(tmp.dir.fd, "ops.wal");
    defer wal_file.close();

    var d_buf: [std.fs.max_path_bytes]u8 = undefined;
    const test_dir = try std.fmt.bufPrint(&d_buf, "{s}/test_mkdir", .{base_path});
    try mkdir(test_dir, &wal_file, 1);

    var f1_buf: [std.fs.max_path_bytes]u8 = undefined;
    const f1_path = try std.fmt.bufPrint(&f1_buf, "{s}/test_mkdir/file1.txt", .{base_path});
    var f2_buf: [std.fs.max_path_bytes]u8 = undefined;
    const f2_path = try std.fmt.bufPrint(&f2_buf, "{s}/test_mkdir/file2.txt", .{base_path});

    try tmp.dir.writeFile(.{ .sub_path = "test_mkdir/file1.txt", .data = "leanfiles2 mutation engine test content" });

    const copied = try transferFile(0, f1_path, f2_path, &wal_file, 2, null);
    try std.testing.expectEqual(@as(u64, 39), copied);

    var verify_buf: [100]u8 = undefined;
    const read_data = try tmp.dir.readFile("test_mkdir/file2.txt", &verify_buf);
    try std.testing.expectEqualSlices(u8, "leanfiles2 mutation engine test content", read_data);

    var f3_buf: [std.fs.max_path_bytes]u8 = undefined;
    const f3_path = try std.fmt.bufPrint(&f3_buf, "{s}/test_mkdir/file3.txt", .{base_path});
    try renameEntry(0, f2_path, f3_path, &wal_file, 3, null);

    try deleteEntry(0, f3_path, &wal_file, 4, null);
    try deleteEntry(DeleteFlags.RECURSIVE, test_dir, &wal_file, 5, null);
}
