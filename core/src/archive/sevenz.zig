//! Thin root-module glue wiring platform/security/crypto HostOps into the ReleaseSmall sevenz module.
const std = @import("std");
const platform = @import("../platform/probe.zig");
const security = @import("security.zig");
const progress = @import("../bridge/progress.zig");
const pa = @import("../algo/pdf_aes.zig");
const ps2 = @import("../algo/pdf_sha2.zig");
const sz = @import("sevenz");

const ProgressBox = struct {
    slab: ?[]u8,
    rep: ?progress.Reporter = null,
};

fn hostFileSize(fd: i32) sz.CoreError!u64 {
    const st = platform.sys.fstat(fd) catch return error.ERR_IO;
    return @intCast(@max(st.st_size, 0));
}

fn hostPread(fd: i32, buf: []u8, offset: u64) sz.CoreError!usize {
    return platform.sys.pread(fd, buf, offset) catch return error.ERR_IO;
}

fn hostWriteFile(root_len: usize, dest: []const u8, data: []const u8) sz.CoreError!void {
    platform.ensureDir(dest[0..root_len]);
    const out_fd = try platform.createBeneath(root_len, dest);
    defer platform.sys.close(out_fd);
    errdefer platform.removeFile(dest);
    platform.sys.writeAll(out_fd, data) catch |e| return platform.mapOpenError(e);
}

fn hostDecodeDeflate(alloc: std.mem.Allocator, src: []const u8, expected: usize) sz.CoreError![]u8 {
    var reader = std.Io.Reader.fixed(src);
    var window: [std.compress.flate.max_window_len]u8 = undefined;
    var dec = std.compress.flate.Decompress.init(&reader, .raw, &window);
    const out = alloc.alloc(u8, expected) catch return error.ERR_NOSPC;
    var got: usize = 0;
    while (got < expected) {
        const n = dec.reader.readSliceShort(out[got..]) catch {
            alloc.free(out);
            return error.ERR_INVALID_ARG;
        };
        if (n == 0) break;
        got += n;
    }
    if (got == expected) return out;
    const res = alloc.dupe(u8, out[0..got]) catch {
        alloc.free(out);
        return error.ERR_NOSPC;
    };
    alloc.free(out);
    return res;
}

pub fn derive7zAesKey(cycles_pow: u6, salt: []const u8, pw_u16: []const u8, out: *[32]u8) void {
    if (cycles_pow == 0x3F) {
        @memset(out, 0);
        const s = @min(salt.len, 32);
        @memcpy(out[0..s], salt[0..s]);
        const p = @min(pw_u16.len, 32 - s);
        @memcpy(out[s .. s + p], pw_u16[0..p]);
        return;
    }
    var ctx = ps2.Sha256Ctx{};
    const rounds: u64 = @as(u64, 1) << cycles_pow;
    var r: u64 = 0;
    while (r < rounds) : (r += 1) {
        if (salt.len > 0) ctx.update(salt);
        if (pw_u16.len > 0) ctx.update(pw_u16);
        var rb: [8]u8 = undefined;
        std.mem.writeInt(u64, &rb, r, .little);
        ctx.update(&rb);
    }
    ctx.final(out);
}

fn hostProgressStart(ctx: ?*anyopaque, total: u64) void {
    const box: *ProgressBox = @ptrCast(@alignCast(ctx orelse return));
    box.rep = progress.Reporter.start(box.slab, total);
}

fn hostProgressStep(ctx: ?*anyopaque, bytes: usize, file_done: bool) void {
    const box: *ProgressBox = @ptrCast(@alignCast(ctx orelse return));
    if (box.rep) |*rep| {
        if (bytes > 0) rep.add(bytes);
        if (file_done) rep.fileDone();
    }
}

fn hostProgressFinish(ctx: ?*anyopaque) void {
    const box: *ProgressBox = @ptrCast(@alignCast(ctx orelse return));
    if (box.rep) |*rep| rep.finish();
}

const base_ops = sz.HostOps{
    .file_size = hostFileSize,
    .pread = hostPread,
    .ensure_dir = platform.ensureDirBeneath,
    .write_file = hostWriteFile,
    .validate_path = security.validateAndResolvePath,
    .decode_deflate = hostDecodeDeflate,
    .aes_cbc_decrypt = pa.cbcDecryptRaw,
    .sha256_iter = derive7zAesKey,
    .progress_start = hostProgressStart,
    .progress_step = hostProgressStep,
    .progress_finish = hostProgressFinish,
};

pub noinline fn list7z(fd: platform.sys.fd_t, password: ?[]const u8, out_buf: []u8) platform.CoreError!usize {
    var arena = std.heap.ArenaAllocator.init(std.heap.page_allocator);
    defer arena.deinit();
    return sz.list7z(arena.allocator(), fd, password, out_buf, &base_ops);
}

pub noinline fn extract7z(fd: platform.sys.fd_t, dest_root: []const u8, pw: ?[]const u8, cf: ?*const std.atomic.Value(bool), slab: ?[]u8) platform.CoreError!u64 {
    var arena = std.heap.ArenaAllocator.init(std.heap.page_allocator);
    defer arena.deinit();
    var box = ProgressBox{ .slab = slab };
    var ops = base_ops;
    ops.ctx = &box;
    return sz.extract7z(arena.allocator(), std.heap.page_allocator, fd, dest_root, pw, cf, &ops);
}

pub noinline fn extract7zEntry(fd: platform.sys.fd_t, entry: []const u8, dest_file: []const u8, pw: ?[]const u8, cf: ?*const std.atomic.Value(bool)) platform.CoreError!u64 {
    var arena = std.heap.ArenaAllocator.init(std.heap.page_allocator);
    defer arena.deinit();
    return sz.extract7zEntry(arena.allocator(), std.heap.page_allocator, fd, entry, dest_file, pw, cf, &base_ops);
}
