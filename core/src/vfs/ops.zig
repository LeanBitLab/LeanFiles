const std = @import("std");
const proto = @import("../generated/proto.zig");
const platform = @import("../platform/probe.zig");
const wal = @import("../engine/wal.zig");
const trash = @import("trash.zig");
const transfer = @import("transfer.zig");
const stat_mod = @import("stat.zig");
const archive = @import("../archive/engine.zig");
const pdf_decrypt = @import("../algo/pdf_decrypt.zig");

pub const transferFile = transfer.transferFile;
pub const TransferFlags = struct {
    pub const MOVE: u32 = 1 << 0;
    pub const NO_CLOBBER: u32 = 1 << 1;
    pub const KEEP_PARTIAL: u32 = 1 << 2;
};
pub const DeleteFlags = struct {
    pub const RECURSIVE: u32 = 1 << 0;
};
pub fn mkdir(path_bytes: []const u8, wal_opt: ?*wal.Wal, seq: u64) platform.CoreError!void {
    if (wal_opt) |w| try w.append(.intent, seq, path_bytes, true);
    var res = try platform.resolveParentOat(path_bytes);
    defer res.parent.close(platform.io);
    try platform.mkdirAtRaw(res.parent.handle, res.basename, 0o755);
    if (wal_opt) |w| try w.append(.done, seq, path_bytes, false);
}

pub fn deleteEntry(flags: u32, path_bytes: []const u8, wal_opt: ?*wal.Wal, seq: u64, cancel_flag: ?*const std.atomic.Value(bool)) platform.CoreError!void {
    if (wal_opt) |w| try w.append(.intent, seq, path_bytes, true);
    var res = try platform.resolveParentOat(path_bytes);
    defer res.parent.close(platform.io);
    const st = platform.fstatAtRaw(res.parent.handle, res.basename, false) catch |e| return platform.mapOpenError(e);
    if (!st.is_dir) {
        try platform.unlinkAtRaw(res.parent.handle, res.basename, false);
    } else if ((flags & DeleteFlags.RECURSIVE) == 0) {
        try platform.unlinkAtRaw(res.parent.handle, res.basename, true);
    } else {
        try deleteRecursiveInternal(res.parent.handle, res.basename, cancel_flag);
    }
    if (wal_opt) |w| try w.append(.done, seq, path_bytes, false);
}

fn deleteRecursiveInternal(parent_fd: std.posix.fd_t, name: []const u8, cancel_flag: ?*const std.atomic.Value(bool)) platform.CoreError!void {
    const fd = try platform.openAtNoFollow(parent_fd, name, .{ .ACCMODE = .RDONLY, .DIRECTORY = true }, 0);
    var dir = std.Io.Dir{ .handle = fd };
    defer dir.close(platform.io);

    var iter = dir.iterate();
    var count: usize = 0;
    while (iter.next(platform.io) catch return error.ERR_IO) |entry| {
        if ((count & 63) == 0 and cancel_flag != null and cancel_flag.?.load(.acquire)) return error.ERR_CANCELLED;
        count += 1;
        // Some FUSE filesystems report no d_type.
        const is_dir = entry.kind == .directory or (entry.kind == .unknown and
            (platform.fstatAtRaw(dir.handle, entry.name, false) catch |e| return platform.mapOpenError(e)).is_dir);
        if (is_dir) {
            try deleteRecursiveInternal(dir.handle, entry.name, cancel_flag);
        } else {
            try platform.unlinkAtRaw(dir.handle, entry.name, false);
        }
    }
    try platform.unlinkAtRaw(parent_fd, name, true);
}

pub fn renameEntry(flags: u32, src_path: []const u8, dst_path: []const u8, wal_opt: ?*wal.Wal, seq: u64, cancel_flag: ?*const std.atomic.Value(bool)) platform.CoreError!void {
    if (wal_opt) |w| try w.append(.intent, seq, src_path, true);
    var src_p = try platform.resolveParentOat(src_path);
    defer src_p.parent.close(platform.io);
    var dst_p = try platform.resolveParentOat(dst_path);
    defer dst_p.parent.close(platform.io);

    platform.renameAtRaw(src_p.parent.handle, src_p.basename, dst_p.parent.handle, dst_p.basename) catch |err| {
        if (err == error.ERR_XDEV) {
            _ = try transferFile(TransferFlags.MOVE | flags, src_path, dst_path, wal_opt, seq, cancel_flag, null);
            return;
        }
        return err;
    };
    if (wal_opt) |w| try w.append(.done, seq, dst_path, false);
}

pub fn parseTwoPaths(payload: []const u8) platform.CoreError!struct { flags: u32, src: []const u8, dst: []const u8 } {
    if (payload.len < 12) return error.ERR_INVALID_ARG;
    const flags = std.mem.readInt(u32, payload[0..4], .little);
    const s_len = std.mem.readInt(u32, payload[4..8], .little);
    if (payload.len < 8 + s_len + 4) return error.ERR_INVALID_ARG;
    const d_len = std.mem.readInt(u32, payload[8 + s_len ..][0..4], .little);
    if (payload.len < 12 + s_len + d_len) return error.ERR_INVALID_ARG;
    return .{ .flags = flags, .src = payload[8 .. 8 + s_len], .dst = payload[12 + s_len .. 12 + s_len + d_len] };
}

pub fn parseTrashPayload(payload: []const u8) platform.CoreError!struct { flags: u32, src: []const u8, trash_dir: ?[]const u8 } {
    if (payload.len < 8) return error.ERR_INVALID_ARG;
    const flags = std.mem.readInt(u32, payload[0..4], .little);
    const s_len = std.mem.readInt(u32, payload[4..8], .little);
    if (payload.len < 8 + s_len) return error.ERR_INVALID_ARG;
    if (payload.len >= 12 + s_len) {
        const t_len = std.mem.readInt(u32, payload[8 + s_len ..][0..4], .little);
        if (payload.len < 12 + s_len + t_len) return error.ERR_INVALID_ARG;
        const t_dir = payload[12 + s_len .. 12 + s_len + t_len];
        return .{ .flags = flags, .src = payload[8 .. 8 + s_len], .trash_dir = if (t_dir.len > 0) t_dir else null };
    }
    return .{ .flags = flags, .src = payload[8 .. 8 + s_len], .trash_dir = null };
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
            deleteEntry(std.mem.readInt(u32, payload[0..4], .little), payload[4..], null, req_id, cancel_flag) catch |e| return .{ .status = @intFromEnum(platform.toErrorCode(e)), .len = 0 };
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
            const bytes = transferFile(p.flags, p.src, p.dst, null, req_id, cancel_flag, slab) catch |e| return .{ .status = @intFromEnum(platform.toErrorCode(e)), .len = 0 };
            if (slab.len >= 8) std.mem.writeInt(u64, slab[0..8], bytes, .little);
            return .{ .status = @intFromEnum(proto.ErrorCode.OK), .len = 32 };
        },
        @intFromEnum(proto.OpCode.stat), @intFromEnum(proto.OpCode.hash), @intFromEnum(proto.OpCode.dir_size) => {
            const res = switch (op) {
                @intFromEnum(proto.OpCode.stat) => stat_mod.statPath(payload, slab),
                @intFromEnum(proto.OpCode.hash) => stat_mod.hashFile(payload, cancel_flag, slab),
                else => stat_mod.dirSize(payload, cancel_flag, slab),
            };
            const len = res catch |e| return .{ .status = @intFromEnum(platform.toErrorCode(e)), .len = 0 };
            return .{ .status = @intFromEnum(proto.ErrorCode.OK), .len = @intCast(len) };
        },
        @intFromEnum(proto.OpCode.archive_list), @intFromEnum(proto.OpCode.archive_extract), @intFromEnum(proto.OpCode.archive_extract_entry), @intFromEnum(proto.OpCode.archive_create) => {
            const res = switch (op) {
                @intFromEnum(proto.OpCode.archive_list) => archive.dispatchArchiveList(payload, slab),
                @intFromEnum(proto.OpCode.archive_extract) => archive.dispatchArchiveExtract(payload, cancel_flag, slab),
                @intFromEnum(proto.OpCode.archive_extract_entry) => archive.dispatchArchiveExtractEntry(payload, cancel_flag),
                else => archive.dispatchArchiveCreate(payload, cancel_flag, slab),
            };
            const val = res catch |e| return .{ .status = @intFromEnum(platform.toErrorCode(e)), .len = 0 };
            if (op != @intFromEnum(proto.OpCode.archive_list) and slab.len >= 8) std.mem.writeInt(u64, slab[0..8], val, .little);
            return .{ .status = @intFromEnum(proto.ErrorCode.OK), .len = if (op == @intFromEnum(proto.OpCode.archive_list)) @intCast(val) else 8 };
        },
        @intFromEnum(proto.OpCode.decrypt_pdf) => {
            const bytes = pdf_decrypt.dispatchDecryptPdf(payload) catch |e| return .{ .status = @intFromEnum(platform.toErrorCode(e)), .len = 0 };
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
    const base_path = base_buf[0..try tmp.dir.realPathFile(std.testing.io, ".", &base_buf)];
    var wal_file = try wal.Wal.openAt(tmp.dir.handle, "ops.wal");
    defer wal_file.close();
    var b1: [std.fs.max_path_bytes]u8 = undefined;
    var b2: [std.fs.max_path_bytes]u8 = undefined;
    const test_dir = try std.fmt.bufPrint(&b1, "{s}/test_mkdir", .{base_path});
    try mkdir(test_dir, &wal_file, 1);
    const f1 = try std.fmt.bufPrint(&b1, "{s}/test_mkdir/file1.txt", .{base_path});
    const f2 = try std.fmt.bufPrint(&b2, "{s}/test_mkdir/file2.txt", .{base_path});
    try tmp.dir.writeFile(std.testing.io, .{ .sub_path = "test_mkdir/file1.txt", .data = "leanfiles2 mutation engine test content" });
    var slab: [64]u8 = undefined;
    const copied = try transferFile(0, f1, f2, &wal_file, 2, null, &slab);
    try std.testing.expectEqual(@as(u64, 39), copied);
    try std.testing.expectEqual(@as(u64, 39), std.mem.readInt(u64, slab[0..8], .little));
    try std.testing.expectEqual(@as(u32, 3), std.mem.readInt(u32, slab[28..32], .little));
    var vbuf: [100]u8 = undefined;
    try std.testing.expectEqualSlices(u8, "leanfiles2 mutation engine test content", try tmp.dir.readFile(std.testing.io, "test_mkdir/file2.txt", &vbuf));
    const f3 = try std.fmt.bufPrint(&b1, "{s}/test_mkdir/file3.txt", .{base_path});
    try renameEntry(0, f2, f3, &wal_file, 3, null);
    try deleteEntry(0, f3, &wal_file, 4, null);
    try deleteEntry(DeleteFlags.RECURSIVE, test_dir, &wal_file, 5, null);
}
