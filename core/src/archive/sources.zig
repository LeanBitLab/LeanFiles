//! Expands the items picked for compression into the files and folders to store.
const std = @import("std");
const platform = @import("../platform/probe.zig");

pub const Source = struct { path: []const u8, name: []const u8, size: u64, is_dir: bool };

const List = std.ArrayList(Source);

fn isRegular(st: platform.PosixStat) bool {
    return (st.mode & 0o170000) == 0o100000;
}

/// `dest` is the archive being written, left out if it sits inside a picked folder.
/// All strings live in `arena`.
pub noinline fn collect(arena: std.mem.Allocator, items: []const []const u8, dest: platform.PosixStat) platform.CoreError![]const Source {
    var list: List = .empty;
    for (items) |path| {
        const st = platform.fstatAtRaw(std.posix.AT.FDCWD, path, true) catch |e| return platform.mapOpenError(e);
        // A picked link to a folder is followed: the trailing slash gets it past the no-follow open.
        const root = if (st.is_dir) std.mem.concat(arena, u8, &.{ path, "/" }) catch return error.ERR_NOSPC else path;
        try add(arena, &list, root, std.fs.path.basename(path), st, dest);
    }
    return list.items;
}

pub noinline fn totalBytes(list: []const Source) u64 {
    var total: u64 = 0;
    for (list) |s| total +|= s.size;
    return total;
}

noinline fn add(arena: std.mem.Allocator, list: *List, path: []const u8, name: []const u8, st: platform.PosixStat, dest: platform.PosixStat) platform.CoreError!void {
    if (st.dev == dest.dev and st.ino == dest.ino) return;
    const size: u64 = if (st.is_dir) 0 else @intCast(@max(st.size, 0));
    list.append(arena, .{ .path = path, .name = name, .size = size, .is_dir = st.is_dir }) catch return error.ERR_NOSPC;
    if (!st.is_dir) return;

    const fd = try platform.openAtNoFollow(std.posix.AT.FDCWD, path, .{ .ACCMODE = .RDONLY, .DIRECTORY = true }, 0);
    var dir = std.Io.Dir{ .handle = fd };
    defer dir.close(platform.io);
    var iter = dir.iterate();
    while (iter.next(platform.io) catch return error.ERR_IO) |entry| {
        const child = platform.fstatAtRaw(dir.handle, entry.name, false) catch |e| return platform.mapOpenError(e);
        // shortcut: links and special files inside a folder are left out (following links can loop);
        // store them as links when a user needs that.
        if (!child.is_dir and !isRegular(child)) continue;
        const child_path = std.mem.concat(arena, u8, &.{ path, "/", entry.name }) catch return error.ERR_NOSPC;
        const child_name = std.mem.concat(arena, u8, &.{ name, "/", entry.name }) catch return error.ERR_NOSPC;
        try add(arena, list, child_path, child_name, child, dest);
    }
}
