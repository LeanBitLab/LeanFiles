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
    return sys.openZ(z, .{ .ACCMODE = .WRONLY, .CREAT = true, .TRUNC = true, .CLOEXEC = true }, 0o666) catch |e| return platform.mapOpenError(e);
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

fn mkdirBestEffort(path: []const u8) void {
    platform.mkdirAtRaw(std.posix.AT.FDCWD, path, 0o755) catch {};
}
