//! Thin libc file calls (Zig 0.16 removed most of std.posix).
//! std.Io stat is deliberately unused: it needs statx, and minSdk is 23.
const std = @import("std");
const ndk = @import("ndk_c");
const c = std.posix.system;

pub const fd_t = std.posix.fd_t;
pub const Stat = ndk.struct_stat;

// std.c types off_t as 64-bit, but 32-bit bionic takes 32 bits in the
// unsuffixed calls, so bind the *64 variants explicitly.
extern "c" fn lseek64(fd: c_int, offset: i64, whence: c_int) i64;
extern "c" fn ftruncate64(fd: c_int, length: i64) c_int;
extern "c" fn pread64(fd: c_int, buf: [*]u8, count: usize, offset: i64) isize;

pub const Error = error{
    FileNotFound,
    AccessDenied,
    SymLinkLoop,
    NoSpaceLeft,
    PathAlreadyExists,
    ReadOnlyFileSystem,
    RenameAcrossMountPoints,
    NameTooLong,
    InvalidArg,
    WouldBlock,
    InputOutput,
};

fn fail(e: std.posix.E) Error {
    return switch (e) {
        .NOENT, .NOTDIR => error.FileNotFound,
        .ACCES, .PERM => error.AccessDenied,
        .LOOP => error.SymLinkLoop,
        .NOSPC, .DQUOT, .NOMEM => error.NoSpaceLeft,
        .EXIST, .NOTEMPTY => error.PathAlreadyExists,
        .ROFS => error.ReadOnlyFileSystem,
        .XDEV => error.RenameAcrossMountPoints,
        .NAMETOOLONG => error.NameTooLong,
        .INVAL => error.InvalidArg,
        .AGAIN => error.WouldBlock,
        else => error.InputOutput,
    };
}

fn check(rc: anytype) Error!void {
    const e = std.posix.errno(rc);
    if (e != .SUCCESS) return fail(e);
}

pub fn openatZ(dir_fd: fd_t, path: [*:0]const u8, flags: std.posix.O, mode: std.posix.mode_t) !fd_t {
    return std.posix.openatZ(dir_fd, path, flags, mode);
}

pub extern "c" fn getenv(name: [*:0]const u8) ?[*:0]u8;

pub fn openZ(path: [*:0]const u8, flags: std.posix.O, mode: std.posix.mode_t) !fd_t {
    return openatZ(std.posix.AT.FDCWD, path, flags, mode);
}

pub fn close(fd: fd_t) void {
    _ = c.close(fd);
}

pub fn read(fd: fd_t, buf: []u8) !usize {
    return std.posix.read(fd, buf);
}

pub fn write(fd: fd_t, bytes: []const u8) Error!usize {
    while (true) {
        const rc = c.write(fd, bytes.ptr, bytes.len);
        switch (std.posix.errno(rc)) {
            .SUCCESS => return @intCast(rc),
            .INTR => continue,
            else => |e| return fail(e),
        }
    }
}

pub fn seekTo(fd: fd_t, offset: u64) Error!void {
    try check(lseek64(fd, @intCast(offset), std.posix.SEEK.SET));
}

pub fn ftruncate(fd: fd_t, len: u64) Error!void {
    while (true) {
        const rc = ftruncate64(fd, @intCast(len));
        switch (std.posix.errno(rc)) {
            .SUCCESS => return,
            .INTR => continue,
            else => |e| return fail(e),
        }
    }
}

pub fn fsync(fd: fd_t) Error!void {
    while (true) {
        const rc = c.fsync(fd);
        switch (std.posix.errno(rc)) {
            .SUCCESS => return,
            .INTR => continue,
            else => |e| return fail(e),
        }
    }
}

/// Gives `to` the access and modification times of `from`. futimens is in bionic since API 19.
pub fn copyTimes(from: fd_t, to: fd_t) Error!void {
    const st = try fstat(from);
    const times = [2]ndk.struct_timespec{ st.st_atim, st.st_mtim };
    try check(ndk.futimens(to, &times));
}

pub fn fstat(fd: fd_t) Error!Stat {
    var st: Stat = undefined;
    try check(ndk.fstat(fd, &st));
    return st;
}

pub fn fstatatZ(dir_fd: fd_t, path: [*:0]const u8, flags: u32) Error!Stat {
    var st: Stat = undefined;
    try check(ndk.fstatat(dir_fd, path, &st, @intCast(flags)));
    return st;
}

pub fn mkdiratZ(dir_fd: fd_t, path: [*:0]const u8, mode: std.posix.mode_t) Error!void {
    try check(c.mkdirat(dir_fd, path, mode));
}

pub fn renameatZ(old_fd: fd_t, old: [*:0]const u8, new_fd: fd_t, new: [*:0]const u8) Error!void {
    try check(c.renameat(old_fd, old, new_fd, new));
}

/// Rename that fails with PathAlreadyExists instead of replacing `new`. Raw syscall (bionic has no
/// renameat2 before API 30). Filesystems that reject the flag (some FUSE/sdcardfs) get a plain rename,
/// so callers must still check for the target first.
pub fn renameatNoReplaceZ(old_fd: fd_t, old: [*:0]const u8, new_fd: fd_t, new: [*:0]const u8) Error!void {
    const rc = std.os.linux.renameat2(old_fd, old, new_fd, new, .{ .NOREPLACE = true });
    switch (std.os.linux.errno(rc)) {
        .SUCCESS => return,
        .INVAL, .NOSYS, .OPNOTSUPP => return renameatZ(old_fd, old, new_fd, new),
        else => |e| return fail(e),
    }
}

pub fn unlinkatZ(dir_fd: fd_t, path: [*:0]const u8, flags: u32) Error!void {
    try check(c.unlinkat(dir_fd, path, @intCast(flags)));
}

pub fn symlinkatZ(target: [*:0]const u8, dir_fd: fd_t, path: [*:0]const u8) Error!void {
    try check(c.symlinkat(target, dir_fd, path));
}

pub fn readlinkatZ(dir_fd: fd_t, path: [*:0]const u8, buf: []u8) Error![]u8 {
    const rc = c.readlinkat(dir_fd, path, buf.ptr, buf.len);
    try check(rc);
    return buf[0..@intCast(rc)];
}

pub fn pipeNonBlocking() Error![2]fd_t {
    var fds: [2]fd_t = undefined;
    try check(c.pipe2(&fds, .{ .NONBLOCK = true }));
    return fds;
}

/// Raw syscall: bionic only exports getrandom from API 28.
pub fn getrandom(buf: []u8) Error!void {
    const rc = std.os.linux.getrandom(buf.ptr, buf.len, 0);
    if (std.os.linux.errno(rc) != .SUCCESS or rc != buf.len) return error.InputOutput;
}

fn clockNs(id: std.posix.CLOCK) i128 {
    var ts: std.posix.timespec = undefined;
    _ = c.clock_gettime(id, &ts);
    return @as(i128, ts.sec) * std.time.ns_per_s + ts.nsec;
}

/// Wall clock, as std.time.nanoTimestamp / milliTimestamp were.
pub fn nanoTimestamp() i128 {
    return clockNs(.REALTIME);
}

pub fn milliTimestamp() i64 {
    return @intCast(@divFloor(nanoTimestamp(), std.time.ns_per_ms));
}

pub fn seekEnd(fd: fd_t) Error!void {
    try check(lseek64(fd, 0, std.posix.SEEK.END));
}

pub fn writeAll(fd: fd_t, bytes: []const u8) Error!void {
    var done: usize = 0;
    while (done < bytes.len) done += try write(fd, bytes[done..]);
}

/// Reads until `buf` is full or EOF; returns the byte count.
pub fn readAll(fd: fd_t, buf: []u8) !usize {
    var total: usize = 0;
    while (total < buf.len) {
        const n = try read(fd, buf[total..]);
        if (n == 0) break;
        total += n;
    }
    return total;
}

pub fn pread(fd: fd_t, buf: []u8, offset: u64) Error!usize {
    while (true) {
        const rc = pread64(fd, buf.ptr, buf.len, @intCast(offset));
        switch (std.posix.errno(rc)) {
            .SUCCESS => return @intCast(rc),
            .INTR => continue,
            else => |e| return fail(e),
        }
    }
}

pub fn seekBy(fd: fd_t, offset: i64) Error!void {
    try check(lseek64(fd, @intCast(offset), std.posix.SEEK.CUR));
}
