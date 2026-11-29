//! The smallest std.Io the core needs: blocking calls only, everything else
//! stays `std.Io.failing`. std.Io.Threaded must stay out of the library: it
//! imports symbols that API 23 bionic lacks (preadv64) and uses statx.
const std = @import("std");
const sys = @import("sys.zig");
const linux = std.os.linux;
const Dir = std.Io.Dir;
const File = std.Io.File;

const vtable: std.Io.VTable = blk: {
    var v = std.Io.failing.vtable.*;
    v.futexWait = futexWait;
    v.futexWaitUncancelable = futexWaitUncancelable;
    v.futexWake = futexWake;
    v.checkCancel = checkCancel;
    v.swapCancelProtection = swapCancelProtection;
    v.dirOpenDir = dirOpenDir;
    v.dirRead = dirRead;
    v.dirClose = dirClose;
    v.fileClose = fileClose;
    v.fileReadPositional = fileReadPositional;
    v.fileSeekTo = fileSeekTo;
    v.fileSeekBy = fileSeekBy;
    v.operate = operate;
    break :blk v;
};

pub const io: std.Io = .{ .userdata = null, .vtable = &vtable };

/// Spurious wakeups are allowed, so the result is ignored.
fn futexWaitUncancelable(_: ?*anyopaque, ptr: *const u32, expected: u32) void {
    _ = linux.futex_4arg(ptr, .{ .cmd = .WAIT, .private = true }, expected, null);
}

/// Only untimed waits are used by the core.
fn futexWait(userdata: ?*anyopaque, ptr: *const u32, expected: u32, _: std.Io.Timeout) std.Io.Cancelable!void {
    futexWaitUncancelable(userdata, ptr, expected);
}

fn futexWake(_: ?*anyopaque, ptr: *const u32, max_waiters: u32) void {
    _ = linux.futex_3arg(ptr, .{ .cmd = .WAKE, .private = true }, @min(max_waiters, std.math.maxInt(i32)));
}

fn checkCancel(_: ?*anyopaque) std.Io.Cancelable!void {}

fn swapCancelProtection(_: ?*anyopaque, new: std.Io.CancelProtection) std.Io.CancelProtection {
    return new;
}

fn dirOpenDir(_: ?*anyopaque, dir: Dir, sub_path: []const u8, options: Dir.OpenOptions) Dir.OpenError!Dir {
    var buf: [std.posix.PATH_MAX]u8 = undefined;
    if (sub_path.len >= buf.len) return error.NameTooLong;
    @memcpy(buf[0..sub_path.len], sub_path);
    buf[sub_path.len] = 0;
    var flags: std.posix.O = .{ .ACCMODE = .RDONLY, .DIRECTORY = true, .CLOEXEC = true };
    flags.NOFOLLOW = !options.follow_symlinks;
    const fd = sys.openatZ(dir.handle, buf[0..sub_path.len :0], flags, 0) catch |err| return switch (err) {
        error.FileNotFound => error.FileNotFound,
        error.NotDir => error.NotDir,
        error.AccessDenied, error.PermissionDenied => error.AccessDenied,
        error.SymLinkLoop => error.SymLinkLoop,
        else => error.Unexpected,
    };
    return .{ .handle = fd };
}

fn dirRead(_: ?*anyopaque, r: *Dir.Reader, out: []Dir.Entry) Dir.Reader.Error!usize {
    switch (r.state) {
        .finished => return 0,
        .reset => {
            sys.seekTo(r.dir.handle, 0) catch return error.Unexpected;
            r.state = .reading;
            r.index = 0;
            r.end = 0;
        },
        .reading => {},
    }
    while (true) {
        if (r.index >= r.end) {
            const rc = linux.getdents64(r.dir.handle, r.buffer.ptr, @intCast(r.buffer.len));
            switch (linux.errno(rc)) {
                .SUCCESS => {},
                .ACCES, .PERM => return error.AccessDenied,
                .NOMEM => return error.SystemResources,
                else => return error.Unexpected,
            }
            if (rc == 0) {
                r.state = .finished;
                return 0;
            }
            r.index = 0;
            r.end = rc;
        }
        const raw: *align(1) const linux.dirent64 = @ptrCast(&r.buffer[r.index]);
        const name_ptr: [*:0]const u8 = @ptrCast(&r.buffer[r.index + @offsetOf(linux.dirent64, "name")]);
        r.index += raw.reclen;
        const name = std.mem.span(name_ptr);
        if (std.mem.eql(u8, name, ".") or std.mem.eql(u8, name, "..")) continue;
        out[0] = .{ .name = name, .kind = kindOf(raw.type), .inode = @intCast(raw.ino) };
        return 1;
    }
}

fn kindOf(d_type: u8) File.Kind {
    return switch (d_type) {
        linux.DT.BLK => .block_device,
        linux.DT.CHR => .character_device,
        linux.DT.DIR => .directory,
        linux.DT.FIFO => .named_pipe,
        linux.DT.LNK => .sym_link,
        linux.DT.REG => .file,
        linux.DT.SOCK => .unix_domain_socket,
        else => .unknown,
    };
}

fn dirClose(_: ?*anyopaque, dirs: []const Dir) void {
    for (dirs) |d| sys.close(d.handle);
}

fn fileClose(_: ?*anyopaque, files: []const File) void {
    for (files) |f| sys.close(f.handle);
}

fn fileReadPositional(_: ?*anyopaque, file: File, data: []const []u8, offset: u64) File.ReadPositionalError!usize {
    for (data) |buf| {
        if (buf.len == 0) continue;
        return sys.pread(file.handle, buf, offset) catch error.InputOutput;
    }
    return 0;
}

fn fileSeekTo(_: ?*anyopaque, file: File, offset: u64) File.SeekError!void {
    sys.seekTo(file.handle, offset) catch return error.Unseekable;
}

fn fileSeekBy(_: ?*anyopaque, file: File, offset: i64) File.SeekError!void {
    sys.seekBy(file.handle, offset) catch return error.Unseekable;
}

fn operate(userdata: ?*anyopaque, operation: std.Io.Operation) std.Io.Cancelable!std.Io.Operation.Result {
    switch (operation) {
        .file_read_streaming => |op| return .{ .file_read_streaming = readStreaming(op) },
        .file_write_streaming => |op| return .{ .file_write_streaming = writeStreaming(op) },
        else => return std.Io.failing.vtable.operate(userdata, operation),
    }
}

fn readStreaming(op: std.Io.Operation.FileReadStreaming) std.Io.Operation.FileReadStreaming.Result {
    for (op.data) |buf| {
        if (buf.len == 0) continue;
        const n = sys.read(op.file.handle, buf) catch return error.InputOutput;
        return if (n == 0) error.EndOfStream else n;
    }
    return 0;
}

/// A short write is allowed, so only the first non-empty slice is written.
fn writeStreaming(op: std.Io.Operation.FileWriteStreaming) std.Io.Operation.FileWriteStreaming.Result {
    var bytes = op.header;
    if (bytes.len == 0 and op.data.len > 0) {
        for (op.data[0 .. op.data.len - 1]) |part| {
            if (part.len == 0) continue;
            bytes = part;
            break;
        }
        if (bytes.len == 0 and op.splat > 0) bytes = op.data[op.data.len - 1];
    }
    if (bytes.len == 0) return 0;
    return sys.write(op.file.handle, bytes) catch |err| switch (err) {
        error.NoSpaceLeft => error.NoSpaceLeft,
        else => error.InputOutput,
    };
}

/// Panic handler: abort without the std stack dumper, which needs a debug Io.
pub fn abortPanic(_: []const u8, _: ?usize) noreturn {
    std.c.abort();
}
