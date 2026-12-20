const std = @import("std");
const builtin = @import("builtin");
const proto = @import("../generated/proto.zig");
pub const sys = @import("sys.zig");

/// Blocking Io for locks, events and file handles (see io.zig).
pub const io = @import("io.zig").io;

pub const CapBits = struct {
    pub const STATX: u64 = 1 << 0;
    pub const COPY_FILE_RANGE: u64 = 1 << 1;
    pub const ANDROID_TARGET: u64 = 1 << 2;
};

pub const PosixStat = struct {
    dev: u64,
    ino: u64,
    size: i64,
    mtime_ms: i64,
    mode: u32,
    uid: u32,
    is_dir: bool,
    is_symlink: bool,
};

pub const CoreError = error{
    ERR_INVALID_ARG,
    ERR_NOENT,
    ERR_ACCES,
    ERR_NOSPC,
    ERR_XDEV,
    ERR_EXISTS,
    ERR_ROFS,
    ERR_SYMLINK_LOOP,
    ERR_CANCELLED,
    ERR_IO,
    ERR_ZIP_SLIP,
    ERR_UNSUPPORTED,
    ERR_SAF_INTERNING_OVERFLOW,
};

pub fn toErrorCode(err: CoreError) proto.ErrorCode {
    return switch (err) {
        error.ERR_INVALID_ARG => .ERR_INVALID_ARG,
        error.ERR_NOENT => .ERR_NOENT,
        error.ERR_ACCES => .ERR_ACCES,
        error.ERR_NOSPC => .ERR_NOSPC,
        error.ERR_XDEV => .ERR_XDEV,
        error.ERR_EXISTS => .ERR_EXISTS,
        error.ERR_ROFS => .ERR_ROFS,
        error.ERR_SYMLINK_LOOP => .ERR_SYMLINK_LOOP,
        error.ERR_CANCELLED => .ERR_CANCELLED,
        error.ERR_IO => .ERR_IO,
        error.ERR_ZIP_SLIP => .ERR_ZIP_SLIP,
        error.ERR_UNSUPPORTED => .ERR_UNSUPPORTED,
        error.ERR_SAF_INTERNING_OVERFLOW => .ERR_SAF_INTERNING_OVERFLOW,
    };
}

var caps_lock: std.Io.Mutex = .init;
var caps_ready = false;
var cached_caps: u64 = 0;

fn initCaps() void {
    var bits: u64 = 0;
    if (builtin.os.tag == .linux) {
        var stx = std.mem.zeroes(std.os.linux.Statx);
        const rc = std.os.linux.statx(std.posix.AT.FDCWD, ".", 0, std.os.linux.STATX.BASIC_STATS, &stx);
        if (std.os.linux.errno(rc) == .SUCCESS) bits |= CapBits.STATX;
        const cfr_rc = std.os.linux.syscall6(.copy_file_range, @as(usize, @bitCast(@as(isize, -1))), 0, @as(usize, @bitCast(@as(isize, -1))), 0, 0, 0);
        if (std.os.linux.errno(cfr_rc) != .NOSYS and std.os.linux.errno(cfr_rc) != .PERM) bits |= CapBits.COPY_FILE_RANGE;
    }
    if (builtin.abi.isAndroid()) bits |= CapBits.ANDROID_TARGET;
    cached_caps = bits;
}

/// Probe kernel syscall support once; safe fallback under API 23 kernels and seccomp.
pub fn probeCapabilities() u64 {
    caps_lock.lockUncancelable(io);
    defer caps_lock.unlock(io);
    if (!caps_ready) {
        initCaps();
        caps_ready = true;
    }
    return cached_caps;
}

pub fn faultSeed() ?u64 {
    const raw = std.mem.span(sys.getenv("LF_FAULT_SEED") orelse return null);
    return std.fmt.parseInt(u64, raw, 10) catch null;
}

pub fn traceBegin(_: []const u8) void {}
pub fn traceEnd() void {}

pub fn currentUid() u32 {
    if (builtin.os.tag == .linux) return std.os.linux.getuid();
    return 0;
}

pub noinline fn mapOpenError(err: anyerror) CoreError {
    return switch (err) {
        error.InvalidArg, error.NameTooLong, error.BadPathName => error.ERR_INVALID_ARG,
        error.FileNotFound, error.NotDir => error.ERR_NOENT,
        error.AccessDenied, error.PermissionDenied => error.ERR_ACCES,
        error.SymLinkLoop => error.ERR_SYMLINK_LOOP,
        error.NoSpaceLeft, error.DiskQuota, error.SystemResources => error.ERR_NOSPC,
        error.PathAlreadyExists => error.ERR_EXISTS,
        error.ReadOnlyFileSystem => error.ERR_ROFS,
        error.RenameAcrossMountPoints => error.ERR_XDEV,
        else => error.ERR_IO,
    };
}

pub noinline fn toZ(buf: *[std.posix.PATH_MAX]u8, s: []const u8) CoreError![*:0]const u8 {
    if (s.len == 0 or s.len >= std.posix.PATH_MAX) return error.ERR_INVALID_ARG;
    if (std.mem.indexOfScalar(u8, s, 0) != null) return error.ERR_INVALID_ARG;
    @memcpy(buf[0..s.len], s);
    buf[s.len] = 0;
    return @ptrCast(buf);
}

fn statToPosix(st: sys.Stat) PosixStat {
    const sec_ms: i64 = @as(i64, @intCast(st.st_mtim.tv_sec)) * 1000;
    const nsec_ms: i64 = @divFloor(@as(i64, @intCast(st.st_mtim.tv_nsec)), 1_000_000);
    const mode: u32 = @intCast(st.st_mode);
    const fmt = mode & std.posix.S.IFMT;
    return .{
        .dev = @intCast(st.st_dev),
        .ino = @intCast(st.st_ino),
        .size = @intCast(st.st_size),
        .mtime_ms = sec_ms + nsec_ms,
        .mode = mode,
        .uid = @intCast(st.st_uid),
        .is_dir = fmt == std.posix.S.IFDIR,
        .is_symlink = fmt == std.posix.S.IFLNK,
    };
}

/// Open a directory from raw non-UTF-8 POSIX bytes without NUL bytes.
pub fn openDirRaw(path_bytes: []const u8) CoreError!std.Io.Dir {
    var path_z: [std.posix.PATH_MAX]u8 = undefined;
    const z = try toZ(&path_z, path_bytes);
    const fd = sys.openZ(z, .{ .ACCMODE = .RDONLY, .DIRECTORY = true, .CLOEXEC = true }, 0) catch |e| return mapOpenError(e);
    return .{ .handle = fd };
}

pub fn fstatAtRaw(dir_fd: std.posix.fd_t, name: []const u8, follow_symlink: bool) !PosixStat {
    if (name.len == 0 or name.len >= std.posix.PATH_MAX) return error.NameTooLong;
    if (std.mem.indexOfScalar(u8, name, 0) != null) return error.InvalidName;
    var name_z: [std.posix.PATH_MAX]u8 = undefined;
    @memcpy(name_z[0..name.len], name);
    name_z[name.len] = 0;
    const flags: u32 = if (follow_symlink) 0 else std.posix.AT.SYMLINK_NOFOLLOW;
    return statToPosix(try sys.fstatatZ(dir_fd, @ptrCast(&name_z), flags));
}

pub fn fstatFd(fd: std.posix.fd_t) CoreError!PosixStat {
    const st = sys.fstat(fd) catch |e| return mapOpenError(e);
    return statToPosix(st);
}

pub const ParentResolve = struct {
    parent: std.Io.Dir,
    basename: []const u8,
};

/// inv:FS-001 component-by-component openat + O_NOFOLLOW from root (no TOCTOU string concat opens).
pub fn resolveParentOat(path_bytes: []const u8) CoreError!ParentResolve {
    if (path_bytes.len < 2 or path_bytes.len >= std.posix.PATH_MAX) return error.ERR_INVALID_ARG;
    if (std.mem.indexOfScalar(u8, path_bytes, 0) != null or path_bytes[0] != '/') return error.ERR_INVALID_ARG;
    var trimmed = path_bytes;
    while (trimmed.len > 1 and trimmed[trimmed.len - 1] == '/') trimmed = trimmed[0 .. trimmed.len - 1];
    if (std.mem.eql(u8, trimmed, "/")) return error.ERR_INVALID_ARG;
    const slash = std.mem.lastIndexOfScalar(u8, trimmed, '/') orelse return error.ERR_INVALID_ARG;
    const base = trimmed[slash + 1 ..];
    if (base.len == 0 or base.len > 255 or std.mem.eql(u8, base, ".") or std.mem.eql(u8, base, "..")) return error.ERR_INVALID_ARG;

    const parent_path = if (slash == 0) "/" else trimmed[0..slash];
    var parent_z: [std.posix.PATH_MAX]u8 = undefined;
    const z = try toZ(&parent_z, parent_path);
    const parent_fd = sys.openZ(z, .{ .ACCMODE = .RDONLY, .DIRECTORY = true, .CLOEXEC = true }, 0) catch |e| return mapOpenError(e);
    return .{ .parent = .{ .handle = parent_fd }, .basename = base };
}

pub noinline fn mkdirAtRaw(dir_fd: std.posix.fd_t, name: []const u8, mode: std.posix.mode_t) CoreError!void {
    var b: [std.posix.PATH_MAX]u8 = undefined;
    sys.mkdiratZ(dir_fd, try toZ(&b, name), mode) catch |e| return mapOpenError(e);
}

pub fn renameAtRaw(old_fd: std.posix.fd_t, old_name: []const u8, new_fd: std.posix.fd_t, new_name: []const u8) CoreError!void {
    var ob: [std.posix.PATH_MAX]u8 = undefined;
    var nb: [std.posix.PATH_MAX]u8 = undefined;
    sys.renameatZ(old_fd, try toZ(&ob, old_name), new_fd, try toZ(&nb, new_name)) catch |e| return mapOpenError(e);
}

/// Like renameAtRaw but never replaces an existing target (ERR_EXISTS).
pub fn renameAtNoReplaceRaw(old_fd: std.posix.fd_t, old_name: []const u8, new_fd: std.posix.fd_t, new_name: []const u8) CoreError!void {
    var ob: [std.posix.PATH_MAX]u8 = undefined;
    var nb: [std.posix.PATH_MAX]u8 = undefined;
    sys.renameatNoReplaceZ(old_fd, try toZ(&ob, old_name), new_fd, try toZ(&nb, new_name)) catch |e| return mapOpenError(e);
}

pub fn unlinkAtRaw(dir_fd: std.posix.fd_t, name: []const u8, is_dir: bool) CoreError!void {
    var b: [std.posix.PATH_MAX]u8 = undefined;
    const flags: u32 = if (is_dir) std.posix.AT.REMOVEDIR else 0;
    sys.unlinkatZ(dir_fd, try toZ(&b, name), flags) catch |e| return mapOpenError(e);
}

pub fn openAtNoFollow(dir_fd: std.posix.fd_t, name: []const u8, flags: std.posix.O, mode: std.posix.mode_t) CoreError!std.posix.fd_t {
    var b: [std.posix.PATH_MAX]u8 = undefined;
    var f = flags;
    f.NOFOLLOW = true;
    f.CLOEXEC = true;
    return sys.openatZ(dir_fd, try toZ(&b, name), f, mode) catch |e| return mapOpenError(e);
}

pub fn fsyncFd(fd: std.posix.fd_t) CoreError!void {
    sys.fsync(fd) catch |e| return mapOpenError(e);
}

pub fn fsyncDir(fd: std.posix.fd_t) void {
    // Directory fsync on Android FUSE (/storage/emulated/0) can return EINVAL, ENOSYS, or EACCES.
    // Invariant: directory fsync failure on FUSE is non-fatal.
    sys.fsync(fd) catch {};
}

const KernelStatFs = extern struct {
    f_type: i64,
    f_bsize: i64,
    f_blocks: u64,
    f_bfree: u64,
    f_bavail: u64,
    f_files: u64,
    f_ffree: u64,
    f_fsid: [2]i32,
    f_namelen: i64,
    f_frsize: i64,
    f_flags: i64,
    f_spare: [4]i64,
};

const KernelStatFs64 = extern struct {
    f_type: u32,
    f_bsize: u32,
    f_blocks: u64 align(4),
    f_bfree: u64 align(4),
    f_bavail: u64 align(4),
    f_files: u64 align(4),
    f_ffree: u64 align(4),
    f_fsid: [2]i32,
    f_namelen: u32,
    f_frsize: u32,
    f_flags: u32,
    f_spare: [4]u32,
};

/// inv:FS-006 cross-ABI filesystem free space query via kernel fstatfs / fstatfs64 (zero libc).
pub fn availSpaceBytes(fd: std.posix.fd_t) CoreError!u64 {
    if (builtin.os.tag != .linux) return std.math.maxInt(u64);
    const ufd: usize = @bitCast(@as(isize, fd));
    if (@sizeOf(usize) == 4) {
        var st: KernelStatFs64 = undefined;
        const rc = std.os.linux.syscall3(.fstatfs64, ufd, @sizeOf(KernelStatFs64), @intFromPtr(&st));
        if (std.os.linux.errno(rc) != .SUCCESS) return error.ERR_IO;
        const unit: u64 = if (st.f_frsize > 0) st.f_frsize else st.f_bsize;
        return st.f_bavail *| unit;
    } else {
        var st: KernelStatFs = undefined;
        const rc = std.os.linux.syscall2(.fstatfs, ufd, @intFromPtr(&st));
        if (std.os.linux.errno(rc) != .SUCCESS) return error.ERR_IO;
        const unit: u64 = @intCast(if (st.f_frsize > 0) st.f_frsize else st.f_bsize);
        return st.f_bavail *| unit;
    }
}

test "platform capability probe and openDirRaw error mapping" {
    _ = probeCapabilities();
    try std.testing.expectError(error.ERR_INVALID_ARG, openDirRaw(""));
    try std.testing.expectError(error.ERR_INVALID_ARG, openDirRaw("/tmp\x00evil"));
    try std.testing.expectError(error.ERR_NOENT, openDirRaw("/definitely_nonexistent_leanfiles2_path"));

    var tmp = std.testing.tmpDir(.{});
    defer tmp.cleanup();
    const avail = try availSpaceBytes(tmp.dir.handle);
    try std.testing.expect(avail > 0);
}

const files = @import("files.zig");
pub const fileReader = files.fileReader;
pub const openRead = files.openRead;
pub const createTruncate = files.createTruncate;
pub const removeFile = files.removeFile;
pub const ensureDir = files.ensureDir;
pub const ensureDirBeneath = files.ensureDirBeneath;
pub const createBeneath = files.createBeneath;
pub const openParentBeneath = files.openParentBeneath;
