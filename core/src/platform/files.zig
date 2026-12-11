//! Path and handle helpers for archive and document code.
const std = @import("std");
const platform = @import("probe.zig");
const sys = @import("sys.zig");
const CoreError = platform.CoreError;

/// Positional reader over an open fd. The size comes from fstat so that
/// std.Io never queries it itself (that path uses statx).
pub noinline fn fileReader(fd: std.posix.fd_t, buffer: []u8) CoreError!std.Io.File.Reader {
    const st = try platform.fstatFd(fd);
    const file: std.Io.File = .{ .handle = fd, .flags = .{ .nonblocking = false } };
    return .initSize(file, platform.io, buffer, @intCast(@max(st.size, 0)));
}

/// Open an existing file by absolute path, read-only.
pub noinline fn openRead(path_bytes: []const u8) CoreError!std.posix.fd_t {
    var buf: [std.posix.PATH_MAX]u8 = undefined;
    const z = try platform.toZ(&buf, path_bytes);
    return sys.openZ(z, .{ .ACCMODE = .RDONLY, .CLOEXEC = true }, 0) catch |e| return platform.mapOpenError(e);
}

/// Create or truncate a file by path for writing.
pub noinline fn createTruncate(path_bytes: []const u8) CoreError!std.posix.fd_t {
    var buf: [std.posix.PATH_MAX]u8 = undefined;
    const z = try platform.toZ(&buf, path_bytes);
    return sys.openZ(z, .{ .ACCMODE = .WRONLY, .CREAT = true, .TRUNC = true, .NOFOLLOW = true, .CLOEXEC = true }, 0o666) catch |e| return platform.mapOpenError(e);
}

/// Best effort removal of a half-written output file.
pub noinline fn removeFile(path: []const u8) void {
    platform.unlinkAtRaw(std.posix.AT.FDCWD, path, false) catch {};
}

/// Create `path` and any missing parents. Failures (typically: already
/// exists) are ignored; the following file open reports real problems.
pub noinline fn ensureDir(path: []const u8) void {
    var i: usize = 1;
    while (i < path.len) : (i += 1) {
        if (path[i] == '/') mkdirBestEffort(path[0..i]);
    }
    mkdirBestEffort(path);
}

/// Walks `rel` below `root`, creating directories and refusing to pass through a symlink, so
/// archive content cannot leave the folder the user chose. `root` itself may be a symlink.
fn openDirBeneath(root: []const u8, rel: []const u8) CoreError!std.posix.fd_t {
    var buf: [std.posix.PATH_MAX]u8 = undefined;
    const z = try platform.toZ(&buf, root);
    var fd = sys.openZ(z, .{ .ACCMODE = .RDONLY, .DIRECTORY = true, .CLOEXEC = true }, 0) catch |e| return platform.mapOpenError(e);
    errdefer sys.close(fd);
    var parts = std.mem.tokenizeScalar(u8, rel, '/');
    while (parts.next()) |part| {
        platform.mkdirAtRaw(fd, part, 0o755) catch {};
        const next = try platform.openAtNoFollow(fd, part, .{ .ACCMODE = .RDONLY, .DIRECTORY = true }, 0);
        sys.close(fd);
        fd = next;
    }
    return fd;
}

/// `path[0..root_len]` is the trusted destination folder, the rest comes from the archive.
pub noinline fn openParentBeneath(root_len: usize, path: []const u8) CoreError!platform.ParentResolve {
    const rel = std.mem.trimStart(u8, path[root_len..], "/");
    if (rel.len == 0) return error.ERR_INVALID_ARG;
    const fd = try openDirBeneath(path[0..root_len], std.fs.path.dirname(rel) orelse "");
    return .{ .parent = .{ .handle = fd }, .basename = std.fs.path.basename(rel) };
}

pub noinline fn createBeneath(root_len: usize, path: []const u8) CoreError!std.posix.fd_t {
    const p = try openParentBeneath(root_len, path);
    defer sys.close(p.parent.handle);
    return platform.openAtNoFollow(p.parent.handle, p.basename, .{ .ACCMODE = .WRONLY, .CREAT = true, .TRUNC = true }, 0o666);
}

/// Best effort like `ensureDir`: the following file open reports real problems.
pub noinline fn ensureDirBeneath(root_len: usize, path: []const u8) void {
    ensureDir(path[0..root_len]);
    const fd = openDirBeneath(path[0..root_len], path[root_len..]) catch return;
    sys.close(fd);
}

fn mkdirBestEffort(path: []const u8) void {
    platform.mkdirAtRaw(std.posix.AT.FDCWD, path, 0o755) catch {};
}
