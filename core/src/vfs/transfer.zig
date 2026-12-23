//! Resumable single file copy and move.
const std = @import("std");
const platform = @import("../platform/probe.zig");
const holt_mod = @import("../algo/holt.zig");
const TransferFlags = @import("ops.zig").TransferFlags;

/// Same source and destination give the same name across sessions, so a killed copy can resume.
pub fn partName(buf: []u8, src_path: []const u8, dst_path: []const u8) platform.CoreError![]const u8 {
    var h = std.crypto.hash.Blake3.init(.{});
    h.update(src_path);
    h.update(&.{0});
    h.update(dst_path);
    var key: [8]u8 = undefined;
    h.final(&key);
    const base = std.fs.path.basename(dst_path);
    return std.fmt.bufPrint(buf, ".lfpart.{x}.{s}", .{ std.mem.readInt(u64, &key, .little), base[0..@min(base.len, 200)] }) catch error.ERR_INVALID_ARG;
}

fn readFull(fd: std.posix.fd_t, buf: []u8) platform.CoreError!void {
    var got: usize = 0;
    while (got < buf.len) {
        const n = std.posix.read(fd, buf[got..]) catch |e| return platform.mapOpenError(e);
        if (n == 0) return error.ERR_IO;
        got += n;
    }
}

pub fn transferFile(mode_flags: u32, src_path: []const u8, dst_path: []const u8, cancel_flag: ?*const std.atomic.Value(bool), slab_opt: ?[]u8) platform.CoreError!u64 {
    var src_p = try platform.resolveParentOat(src_path);
    defer src_p.parent.close(platform.io);
    var dst_p = try platform.resolveParentOat(dst_path);
    defer dst_p.parent.close(platform.io);
    var part_buf: [std.posix.PATH_MAX]u8 = undefined;
    const part_name = try partName(&part_buf, src_path, dst_path);
    if ((mode_flags & TransferFlags.DISCARD_PARTIAL) != 0) {
        platform.unlinkAtRaw(dst_p.parent.handle, part_name, false) catch |e| if (e != error.ERR_NOENT) return e;
        return 0;
    }

    const src_fd = try platform.openAtNoFollow(src_p.parent.handle, src_p.basename, .{ .ACCMODE = .RDONLY }, 0);
    defer platform.sys.close(src_fd);
    const src_st = try platform.fstatFd(src_fd);
    if (src_st.is_dir) return error.ERR_INVALID_ARG;
    const src_size: u64 = if (src_st.size > 0) @intCast(src_st.size) else 0;

    // The destination may be the source under another name: writing it, and for a move unlinking the
    // source afterwards, would destroy the only copy.
    if (platform.fstatAtRaw(dst_p.parent.handle, dst_p.basename, false)) |dst_st| {
        if (dst_st.is_dir) return error.ERR_EXISTS;
        if ((mode_flags & TransferFlags.NO_CLOBBER) != 0 or (dst_st.dev == src_st.dev and dst_st.ino == src_st.ino)) return error.ERR_EXISTS;
    } else |_| {}

    if ((mode_flags & TransferFlags.MOVE) != 0 and !isCancelled(cancel_flag)) {
        if (try renameInstead(mode_flags, src_p, dst_p)) {
            // A part left by an earlier try of this pair is no longer needed.
            platform.unlinkAtRaw(dst_p.parent.handle, part_name, false) catch {};
            if (slab_opt) |sl| writeSlab(sl, src_size, src_size, 0, 0, 3);
            return src_size;
        }
    }

    const part_fd = try platform.openAtNoFollow(dst_p.parent.handle, part_name, .{ .ACCMODE = .RDWR, .CREAT = true }, 0o644);
    defer platform.sys.close(part_fd);
    errdefer if ((mode_flags & TransferFlags.KEEP_PARTIAL) == 0) platform.unlinkAtRaw(dst_p.parent.handle, part_name, false) catch {};

    var buf: [65536]u8 = undefined;
    var transferred: u64 = 0;

    const part_st = try platform.fstatFd(part_fd);
    if (part_st.size > 0 and part_st.size <= src_size) {
        // Resume only if the part really is a prefix of this source; otherwise start over.
        const half = buf.len / 2;
        transferred = @intCast(part_st.size);
        var done: u64 = 0;
        while (done < transferred) {
            const len: usize = @intCast(@min(half, transferred - done));
            try readFull(src_fd, buf[0..len]);
            try readFull(part_fd, buf[half..][0..len]);
            if (!std.mem.eql(u8, buf[0..len], buf[half..][0..len])) break;
            done += len;
        }
        if (done != transferred) {
            transferred = 0;
            platform.sys.ftruncate(part_fd, 0) catch return error.ERR_IO;
        }
        platform.sys.seekTo(src_fd, transferred) catch return error.ERR_IO;
        platform.sys.seekTo(part_fd, transferred) catch return error.ERR_IO;
    } else if (part_st.size > src_size) {
        platform.sys.ftruncate(part_fd, 0) catch return error.ERR_IO;
    }

    // Checked after the resume step: the bytes already in the part need no more room.
    if (try platform.availSpaceBytes(dst_p.parent.handle) < src_size - transferred) {
        if (transferred == 0) platform.unlinkAtRaw(dst_p.parent.handle, part_name, false) catch {};
        return error.ERR_NOSPC;
    }

    var h = holt_mod.Holt{ .tau_level = 0.35, .tau_trend = 1.0 };
    var last_tick_ns = platform.sys.nanoTimestamp();
    if (slab_opt) |sl| writeSlab(sl, transferred, src_size, 0, 0xFFFFFFFF, 1);

    while (true) {
        if (isCancelled(cancel_flag)) {
            if ((mode_flags & TransferFlags.KEEP_PARTIAL) != 0) try platform.fsyncFd(part_fd);
            return error.ERR_CANCELLED;
        }
        const n = std.posix.read(src_fd, &buf) catch |e| return platform.mapOpenError(e);
        if (n == 0) break;
        var written: usize = 0;
        while (written < n) {
            const w = platform.sys.write(part_fd, buf[written..n]) catch |e| return platform.mapOpenError(e);
            if (w == 0) return error.ERR_IO;
            written += w;
        }
        transferred += n;

        const now_ns = platform.sys.nanoTimestamp();
        const dt_s = @as(f64, @floatFromInt(now_ns - last_tick_ns)) / 1_000_000_000.0;
        if (dt_s >= 0.05) {
            h.update(@floatFromInt(transferred), dt_s);
            last_tick_ns = now_ns;
            if (slab_opt) |sl| {
                const rate: u64 = if (h.trend > 0) @intFromFloat(h.trend) else 0;
                const rem: f64 = if (src_size > transferred) @floatFromInt(src_size - transferred) else 0;
                const eta_val = h.eta(rem);
                const eta_s: u32 = if (std.math.isInf(eta_val) or eta_val < 0 or eta_val > 604800) 0xFFFFFFFF else @intFromFloat(@ceil(eta_val));
                writeSlab(sl, transferred, src_size, rate, eta_s, 1);
            }
        }
    }

    if (transferred != src_size) return error.ERR_IO;

    try platform.fsyncFd(part_fd);
    // After the flush, which would set a new modified time. Some FUSE and FAT mounts refuse this; the
    // copy is still complete, so it is kept with today's date.
    platform.sys.copyTimes(src_fd, part_fd) catch {};
    try platform.renameAtRaw(dst_p.parent.handle, part_name, dst_p.parent.handle, dst_p.basename);
    platform.fsyncDir(dst_p.parent.handle);
    if (slab_opt) |sl| writeSlab(sl, transferred, src_size, 0, 0, 3);

    if ((mode_flags & TransferFlags.MOVE) != 0) try platform.unlinkAtRaw(src_p.parent.handle, src_p.basename, false);
    return transferred;
}

fn isCancelled(flag: ?*const std.atomic.Value(bool)) bool {
    return if (flag) |f| f.load(.acquire) else false;
}

/// Moves by renaming, which needs no copy within one filesystem. False means the file must be copied.
fn renameInstead(mode_flags: u32, src: platform.ParentResolve, dst: platform.ParentResolve) platform.CoreError!bool {
    const rename = if ((mode_flags & TransferFlags.NO_CLOBBER) != 0) &platform.renameAtNoReplaceRaw else &platform.renameAtRaw;
    rename(src.parent.handle, src.basename, dst.parent.handle, dst.basename) catch |e| switch (e) {
        error.ERR_EXISTS, error.ERR_NOENT => return e,
        // Another filesystem, or a mount that refuses this rename but may allow a copy.
        else => return false,
    };
    platform.fsyncDir(dst.parent.handle);
    platform.fsyncDir(src.parent.handle);
    return true;
}

fn writeSlab(sl: []u8, cur: u64, total: u64, rate: u64, eta: u32, status: u32) void {
    if (sl.len < 32) return;
    std.mem.writeInt(u64, sl[0..8], cur, .little);
    std.mem.writeInt(u64, sl[8..16], total, .little);
    std.mem.writeInt(u64, sl[16..24], rate, .little);
    std.mem.writeInt(u32, sl[24..28], eta, .little);
    std.mem.writeInt(u32, sl[28..32], status, .little);
}
