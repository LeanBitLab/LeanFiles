const std = @import("std");
const proto = @import("../generated/proto.zig");
const platform = @import("../platform/probe.zig");
const ops = @import("ops.zig");

pub const MAGIC: [4]u8 = "LFTR".*;
pub const VERSION: u16 = 1;

pub const TrashFlags = struct {
    pub const IS_DIR: u16 = 1 << 0;
    pub const IS_SYMLINK: u16 = 1 << 1;
};

pub const SidecarHeader = extern struct {
    magic: [4]u8,
    version: u16,
    flags: u16,
    id: u64,
    deleted_at: i64,
    orig_mtime: i64,
    size: i64,
    st_dev: u64,
    mode: u32,
    path_len: u32,
};

pub const TrashResult = struct {
    id: u64,
    st_dev: u64,
    size: i64,
    mtime_ms: i64,
    deleted_at: i64,
    flags: u32,
};

fn generateUniqueId() u64 {
    var seed: u64 = 0;
    platform.sys.getrandom(std.mem.asBytes(&seed)) catch {
        seed = @intCast(platform.sys.nanoTimestamp());
    };
    if (seed == 0) seed = 1;
    return seed;
}

fn hexU64(buf: *[16]u8, v: u64) []const u8 {
    const hex = "0123456789abcdef";
    var val = v;
    var i: usize = 16;
    while (i > 0) {
        i -= 1;
        buf[i] = hex[@as(usize, @intCast(val & 0x0f))];
        val >>= 4;
    }
    return buf;
}

pub fn ensureNoMedia(trash_dir_fd: std.posix.fd_t) void {
    if (platform.fstatAtRaw(trash_dir_fd, ".nomedia", false)) |_| {
        return;
    } else |_| {
        var b: [std.posix.PATH_MAX]u8 = undefined;
        const z = platform.toZ(&b, ".nomedia") catch return;
        const fd = std.posix.openatZ(trash_dir_fd, z, .{ .ACCMODE = .WRONLY, .CREAT = true, .EXCL = true, .CLOEXEC = true }, 0o644) catch return;
        platform.sys.close(fd);
    }
}

pub fn resolveTrashDir(src_path: []const u8, trash_dir_override: ?[]const u8, buf: []u8) platform.CoreError![]const u8 {
    if (trash_dir_override) |t| {
        if (t.len == 0 or t.len >= buf.len) return error.ERR_INVALID_ARG;
        @memcpy(buf[0..t.len], t);
        return buf[0..t.len];
    }
    if (src_path.len == 0 or src_path[0] != '/') return error.ERR_INVALID_ARG;
    var trimmed = src_path;
    while (trimmed.len > 1 and trimmed[trimmed.len - 1] == '/') trimmed = trimmed[0 .. trimmed.len - 1];
    const slash = std.mem.lastIndexOfScalar(u8, trimmed, '/') orelse return error.ERR_INVALID_ARG;
    const parent_path = if (slash == 0) "/" else trimmed[0..slash];
    const trash_name = ".leanfiles_trash";
    const total = if (std.mem.eql(u8, parent_path, "/")) trash_name.len + 1 else parent_path.len + 1 + trash_name.len;
    if (total >= buf.len) return error.ERR_INVALID_ARG;
    if (std.mem.eql(u8, parent_path, "/")) {
        buf[0] = '/';
        @memcpy(buf[1..total], trash_name);
    } else {
        @memcpy(buf[0..parent_path.len], parent_path);
        buf[parent_path.len] = '/';
        @memcpy(buf[parent_path.len + 1 .. total], trash_name);
    }
    return buf[0..total];
}

pub fn serializeSidecar(
    fd: std.posix.fd_t,
    hdr: *const SidecarHeader,
    src_path: []const u8,
) platform.CoreError!u32 {
    var crc = std.hash.crc.@"CRC-32/ISCSI".init();
    crc.update(std.mem.asBytes(hdr));
    crc.update(src_path);
    const checksum = crc.final();

    platform.sys.writeAll(fd, std.mem.asBytes(hdr)) catch |e| return platform.mapOpenError(e);
    platform.sys.writeAll(fd, src_path) catch |e| return platform.mapOpenError(e);
    platform.sys.writeAll(fd, std.mem.asBytes(&checksum)) catch |e| return platform.mapOpenError(e);
    return checksum;
}

pub fn trashEntry(
    flags: u32,
    src_path: []const u8,
    trash_dir_override: ?[]const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    chaos_boundary: u32,
) platform.CoreError!TrashResult {
    _ = flags;
    if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;

    var src_p = try platform.resolveParentOat(src_path);
    defer src_p.parent.close(platform.io);

    const st = platform.fstatAtRaw(src_p.parent.handle, src_p.basename, false) catch |e| return platform.mapOpenError(e);

    var tdir_buf: [std.fs.max_path_bytes]u8 = undefined;
    const trash_dir_path = try resolveTrashDir(src_path, trash_dir_override, &tdir_buf);

    var trash_p = platform.resolveParentOat(trash_dir_path) catch return error.ERR_ACCES;
    defer trash_p.parent.close(platform.io);

    const trash_st = platform.fstatAtRaw(trash_p.parent.handle, trash_p.basename, false) catch |e| switch (e) {
        error.FileNotFound => blk: {
            try platform.mkdirAtRaw(trash_p.parent.handle, trash_p.basename, 0o700);
            break :blk platform.fstatAtRaw(trash_p.parent.handle, trash_p.basename, false) catch |err| return platform.mapOpenError(err);
        },
        else => return platform.mapOpenError(e),
    };
    if (trash_st.dev != st.dev) return error.ERR_XDEV;

    const trash_fd = try platform.openAtNoFollow(trash_p.parent.handle, trash_p.basename, .{ .ACCMODE = .RDONLY, .DIRECTORY = true }, 0);
    defer platform.sys.close(trash_fd);
    ensureNoMedia(trash_fd);

    var sidecar_flags: u16 = 0;
    if (st.is_dir) sidecar_flags |= TrashFlags.IS_DIR;
    if (st.is_symlink) sidecar_flags |= TrashFlags.IS_SYMLINK;

    const id = generateUniqueId();
    var hex_id_buf: [16]u8 = undefined;
    const id_str = hexU64(&hex_id_buf, id);

    var sidecar_name_buf: [32]u8 = undefined;
    @memcpy(sidecar_name_buf[0..16], id_str);
    @memcpy(sidecar_name_buf[16..24], ".lftrash");
    const sidecar_name = sidecar_name_buf[0..24];

    var payload_name_buf: [32]u8 = undefined;
    @memcpy(payload_name_buf[0..16], id_str);
    @memcpy(payload_name_buf[16..24], ".payload");
    const payload_name = payload_name_buf[0..24];

    const now_ms = platform.sys.milliTimestamp();
    const hdr = SidecarHeader{
        .magic = MAGIC,
        .version = VERSION,
        .flags = sidecar_flags,
        .id = id,
        .deleted_at = now_ms,
        .orig_mtime = st.mtime_ms,
        .size = if (st.is_dir) -1 else st.size,
        .st_dev = st.dev,
        .mode = st.mode,
        .path_len = @intCast(src_path.len),
    };

    if (chaos_boundary == 1) return error.ERR_IO;

    const sc_fd = try platform.openAtNoFollow(trash_fd, sidecar_name, .{ .ACCMODE = .WRONLY, .CREAT = true, .EXCL = true }, 0o600);
    var sc_closed = false;
    errdefer if (chaos_boundary == 0) {
        if (!sc_closed) platform.sys.close(sc_fd);
        platform.unlinkAtRaw(trash_fd, sidecar_name, false) catch {};
    };

    _ = try serializeSidecar(sc_fd, &hdr, src_path);

    try platform.fsyncFd(sc_fd);
    platform.sys.close(sc_fd);
    sc_closed = true;
    platform.fsyncDir(trash_fd);

    if (chaos_boundary == 2) return error.ERR_IO;

    try platform.renameAtRaw(src_p.parent.handle, src_p.basename, trash_fd, payload_name);

    if (chaos_boundary == 3) return error.ERR_IO;

    platform.fsyncDir(trash_fd);

    if (chaos_boundary == 4) return error.ERR_IO;

    platform.fsyncDir(src_p.parent.handle);

    if (chaos_boundary == 5) return error.ERR_IO;

    return .{
        .id = id,
        .st_dev = st.dev,
        .size = hdr.size,
        .mtime_ms = st.mtime_ms,
        .deleted_at = now_ms,
        .flags = sidecar_flags,
    };
}

pub fn restoreEntry(trash_dir_path: []const u8, trash_id: u64, dst_path_override: ?[]const u8) platform.CoreError!void {
    var trash_p = try platform.resolveParentOat(trash_dir_path);
    defer trash_p.parent.close(platform.io);
    const trash_fd = try platform.openAtNoFollow(trash_p.parent.handle, trash_p.basename, .{ .ACCMODE = .RDONLY, .DIRECTORY = true }, 0);
    defer platform.sys.close(trash_fd);

    var hex_id_buf: [16]u8 = undefined;
    const id_str = hexU64(&hex_id_buf, trash_id);
    var sc_buf: [32]u8 = undefined;
    @memcpy(sc_buf[0..16], id_str);
    @memcpy(sc_buf[16..24], ".lftrash");
    const sidecar_name = sc_buf[0..24];
    var pl_buf: [32]u8 = undefined;
    @memcpy(pl_buf[0..16], id_str);
    @memcpy(pl_buf[16..24], ".payload");
    const payload_name = pl_buf[0..24];

    const sc_fd = try platform.openAtNoFollow(trash_fd, sidecar_name, .{ .ACCMODE = .RDONLY }, 0);
    defer platform.sys.close(sc_fd);

    var hdr: SidecarHeader = undefined;
    const n_hdr = platform.sys.readAll(sc_fd, std.mem.asBytes(&hdr)) catch |e| return platform.mapOpenError(e);
    if (n_hdr != @sizeOf(SidecarHeader)) return error.ERR_IO;
    if (!std.mem.eql(u8, &hdr.magic, &MAGIC) or hdr.version != VERSION) return error.ERR_IO;

    var path_store: [std.posix.PATH_MAX]u8 = undefined;
    if (hdr.path_len >= path_store.len) return error.ERR_INVALID_ARG;
    const n_path = platform.sys.readAll(sc_fd, path_store[0..hdr.path_len]) catch |e| return platform.mapOpenError(e);
    if (n_path != hdr.path_len) return error.ERR_IO;

    var expected_crc: u32 = 0;
    const n_crc = platform.sys.readAll(sc_fd, std.mem.asBytes(&expected_crc)) catch |e| return platform.mapOpenError(e);
    if (n_crc != 4) return error.ERR_IO;

    var crc = std.hash.crc.@"CRC-32/ISCSI".init();
    crc.update(std.mem.asBytes(&hdr));
    crc.update(path_store[0..hdr.path_len]);
    if (crc.final() != expected_crc) return error.ERR_IO;

    const t_st = try platform.fstatFd(trash_fd);
    if (t_st.dev != hdr.st_dev) return error.ERR_XDEV;

    const target_path = dst_path_override orelse path_store[0..hdr.path_len];
    var dst_p = try platform.resolveParentOat(target_path);
    defer dst_p.parent.close(platform.io);

    if (platform.fstatAtRaw(dst_p.parent.handle, dst_p.basename, false)) |_| {
        return error.ERR_EXISTS;
    } else |_| {}

    try platform.renameAtNoReplaceRaw(trash_fd, payload_name, dst_p.parent.handle, dst_p.basename);
    platform.fsyncDir(dst_p.parent.handle);
    try platform.unlinkAtRaw(trash_fd, sidecar_name, false);
    platform.fsyncDir(trash_fd);
}

pub fn reconcileTrash(trash_dir_path: []const u8) platform.CoreError!struct { recovered: u32, stale_sidecars_pruned: u32, orphan_payloads: u32 } {
    var trash_p = try platform.resolveParentOat(trash_dir_path);
    defer trash_p.parent.close(platform.io);
    const trash_fd = try platform.openAtNoFollow(trash_p.parent.handle, trash_p.basename, .{ .ACCMODE = .RDONLY, .DIRECTORY = true }, 0);
    var dir = std.Io.Dir{ .handle = trash_fd };
    defer dir.close(platform.io);

    var recovered: u32 = 0;
    var pruned: u32 = 0;
    var orphans: u32 = 0;

    var iter = dir.iterate();
    while (iter.next(platform.io) catch return error.ERR_IO) |entry| {
        if (std.mem.endsWith(u8, entry.name, ".lftrash")) {
            const prefix = entry.name[0 .. entry.name.len - 8];
            var p_name_buf: [64]u8 = undefined;
            if (prefix.len + 8 > p_name_buf.len) continue;
            @memcpy(p_name_buf[0..prefix.len], prefix);
            @memcpy(p_name_buf[prefix.len .. prefix.len + 8], ".payload");
            const p_name = p_name_buf[0 .. prefix.len + 8];
            if (platform.fstatAtRaw(dir.handle, p_name, false)) |_| {
                recovered += 1;
            } else |_| {
                platform.unlinkAtRaw(dir.handle, entry.name, false) catch {};
                pruned += 1;
            }
        } else if (std.mem.endsWith(u8, entry.name, ".payload")) {
            const prefix = entry.name[0 .. entry.name.len - 8];
            var sc_name_buf: [64]u8 = undefined;
            if (prefix.len + 8 > sc_name_buf.len) continue;
            @memcpy(sc_name_buf[0..prefix.len], prefix);
            @memcpy(sc_name_buf[prefix.len .. prefix.len + 8], ".lftrash");
            const sc_name = sc_name_buf[0 .. prefix.len + 8];
            if (platform.fstatAtRaw(dir.handle, sc_name, false)) |_| {} else |_| {
                orphans += 1;
            }
        }
    }
    return .{ .recovered = recovered, .stale_sidecars_pruned = pruned, .orphan_payloads = orphans };
}
