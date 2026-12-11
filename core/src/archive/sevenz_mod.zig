//! Size-optimized (.ReleaseSmall) standalone 7z engine module imported by root archive glue.
const std = @import("std");
const codec = @import("sevenz_codec.zig");
const streams = @import("sevenz_streams.zig");
const hdr = @import("sevenz_header.zig");
pub const filter = @import("sevenz_filter.zig");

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

pub const HostOps = struct {
    ctx: ?*anyopaque = null,
    file_size: *const fn (fd: i32) CoreError!u64,
    pread: *const fn (fd: i32, buf: []u8, offset: u64) CoreError!usize,
    ensure_dir: *const fn (root_len: usize, path: []const u8) void,
    write_file: *const fn (root_len: usize, dest: []const u8, data: []const u8) CoreError!void,
    validate_path: *const fn (dest_root: []const u8, entry: []const u8, out_buf: []u8) CoreError![]const u8,
    decode_deflate: *const fn (alloc: std.mem.Allocator, src: []const u8, expected: usize) CoreError![]u8,
    aes_cbc_decrypt: *const fn (key: []const u8, iv: [16]u8, src: []const u8, dst: []u8) void,
    sha256_iter: *const fn (cycles_pow: u6, salt: []const u8, pw_u16: []const u8, out: *[32]u8) void,
    progress_start: *const fn (ctx: ?*anyopaque, total: u64) void,
    progress_step: *const fn (ctx: ?*anyopaque, bytes: usize, file_done: bool) void,
    progress_finish: *const fn (ctx: ?*anyopaque) void,
};

pub fn list7z(alloc: std.mem.Allocator, fd: i32, password: ?[]const u8, out_buf: []u8, ops: *const HostOps) CoreError!usize {
    if (out_buf.len < 24) return error.ERR_INVALID_ARG;
    const parsed = try hdr.parseArchiveHeaderFd(alloc, fd, password, ops);

    var count: u32 = 0;
    var total_uncomp: u64 = 0;
    var off: usize = 24;
    for (parsed.files) |f| {
        if (count >= 1000) break;
        const flags: u32 = @as(u32, @intFromBool(f.is_dir)) | (@as(u32, @intFromBool(f.encrypted)) << 2);
        if (off + 30 + f.name.len > out_buf.len or f.name.len > std.math.maxInt(u16)) break;
        total_uncomp +|= f.size;
        count += 1;
        {
            std.mem.writeInt(u16, out_buf[off..][0..2], @intCast(f.name.len), .little);
            @memcpy(out_buf[off + 2 .. off + 2 + f.name.len], f.name);
            off += 2 + f.name.len;
            std.mem.writeInt(u64, out_buf[off..][0..8], f.size, .little);
            std.mem.writeInt(u64, out_buf[off + 8 ..][0..8], f.size, .little);
            std.mem.writeInt(i64, out_buf[off + 16 ..][0..8], f.mtime_sec, .little);
            std.mem.writeInt(u32, out_buf[off + 24 ..][0..4], flags, .little);
            off += 28;
        }
    }
    std.mem.writeInt(u32, out_buf[0..4], 0x4152434C, .little);
    std.mem.writeInt(u32, out_buf[4..8], 5, .little);
    std.mem.writeInt(u32, out_buf[8..12], count, .little);
    std.mem.writeInt(u32, out_buf[12..16], 0, .little);
    std.mem.writeInt(u64, out_buf[16..24], total_uncomp, .little);
    return off;
}

fn decodeFolderByIdx(
    alloc: std.mem.Allocator,
    fd: i32,
    parsed: *const hdr.Parsed7zArchive,
    fi: usize,
    password: ?[]const u8,
    ops: *const HostOps,
) CoreError![]u8 {
    if (fi >= parsed.folders.len) return error.ERR_INVALID_ARG;
    var base_pack: usize = 0;
    for (0..fi) |i| base_pack += parsed.folders[i].pack_streams.len;
    const npacks = parsed.folders[fi].pack_streams.len;
    if (base_pack + npacks > parsed.pack_sizes.len) return error.ERR_INVALID_ARG;

    var file_off: u64 = 32 + parsed.pack_pos;
    for (0..base_pack) |i| file_off += parsed.pack_sizes[i];

    const packs = alloc.alloc([]u8, npacks) catch return error.ERR_NOSPC;
    @memset(packs, &.{});
    defer {
        for (packs) |p| if (p.len > 0) alloc.free(p);
        alloc.free(packs);
    }
    const views = alloc.alloc([]const u8, npacks) catch return error.ERR_NOSPC;
    defer alloc.free(views);
    for (0..npacks) |j| {
        const sz = parsed.pack_sizes[base_pack + j];
        if (sz > 64 * 1024 * 1024) return error.ERR_NOSPC;
        packs[j] = alloc.alloc(u8, @intCast(sz)) catch return error.ERR_NOSPC;
        try streams.preadExact(fd, packs[j], file_off, ops.pread);
        views[j] = packs[j];
        file_off += sz;
    }
    return codec.decodeFolder(alloc, views, parsed.folders[fi], password, ops);
}

fn writeCheckedSlice(dec: []const u8, f: hdr.SevenzFile, root_len: usize, dest: []const u8, ops: *const HostOps) CoreError!u64 {
    if (f.offset_in_folder > dec.len or f.size > dec.len - f.offset_in_folder) return error.ERR_INVALID_ARG;
    const ch = dec[@intCast(f.offset_in_folder) .. @intCast(f.offset_in_folder + f.size)];
    if (f.has_crc and std.hash.Crc32.hash(ch) != f.crc) return if (f.encrypted) error.ERR_ACCES else error.ERR_INVALID_ARG;
    try ops.write_file(root_len, dest, ch);
    return ch.len;
}

fn extractImpl(
    hdr_alloc: std.mem.Allocator,
    scratch: std.mem.Allocator,
    fd: i32,
    dest_root: []const u8,
    entry_path: ?[]const u8,
    dest_file: []const u8,
    password: ?[]const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    ops: *const HostOps,
) CoreError!u64 {
    var resolved_buf: [std.posix.PATH_MAX]u8 = undefined;
    var target: []const u8 = "";
    const entry_root: usize = if (std.mem.lastIndexOfScalar(u8, dest_file, '/')) |i| i else 0;
    if (entry_path) |ep| {
        target = std.mem.trim(u8, ep, "/\\");
        if (target.len == 0) return error.ERR_INVALID_ARG;
        _ = try ops.validate_path("/p", target, &resolved_buf);
    } else {
        ops.ensure_dir(dest_root.len, dest_root);
    }

    const parsed = try hdr.parseArchiveHeaderFd(hdr_alloc, fd, password, ops);

    if (entry_path != null) {
        var found: ?hdr.SevenzFile = null;
        for (parsed.files) |f| if (!f.is_dir and std.mem.eql(u8, std.mem.trim(u8, f.name, "/\\"), target)) {
            found = f;
            break;
        };
        const f = found orelse return error.ERR_NOENT;
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        if (f.folder_idx == null) {
            try ops.write_file(entry_root, dest_file, &.{});
            return 0;
        }
        const dec = try decodeFolderByIdx(scratch, fd, &parsed, f.folder_idx.?, password, ops);
        defer scratch.free(dec);
        return writeCheckedSlice(dec, f, entry_root, dest_file, ops);
    }

    var total_bytes: u64 = 0;
    for (parsed.files) |f| {
        if (f.name.len > 0) _ = try ops.validate_path(dest_root, f.name, &resolved_buf);
        if (!f.is_dir) total_bytes += f.size;
    }
    ops.progress_start(ops.ctx, total_bytes);
    defer ops.progress_finish(ops.ctx);

    for (parsed.files) |f| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        if (f.name.len == 0) continue;
        const resolved = try ops.validate_path(dest_root, f.name, &resolved_buf);
        if (f.is_dir) {
            ops.ensure_dir(dest_root.len, resolved);
            ops.progress_step(ops.ctx, 0, true);
        } else if (f.folder_idx == null) {
            try ops.write_file(dest_root.len, resolved, &.{});
            ops.progress_step(ops.ctx, 0, true);
        }
    }

    var written: u64 = 0;
    for (0..parsed.folders.len) |fi| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        var has_refs = false;
        for (parsed.files) |f| if (f.folder_idx == fi and !f.is_dir) {
            has_refs = true;
            break;
        };
        if (!has_refs) continue;
        const dec = try decodeFolderByIdx(scratch, fd, &parsed, fi, password, ops);
        defer scratch.free(dec);
        for (parsed.files) |f| {
            if (f.folder_idx != fi or f.is_dir or f.name.len == 0) continue;
            if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
            const n = try writeCheckedSlice(dec, f, dest_root.len, try ops.validate_path(dest_root, f.name, &resolved_buf), ops);
            written += n;
            ops.progress_step(ops.ctx, @intCast(n), true);
        }
    }
    return written;
}

pub fn extract7z(hdr_alloc: std.mem.Allocator, scratch: std.mem.Allocator, fd: i32, dest_root: []const u8, pw: ?[]const u8, cf: ?*const std.atomic.Value(bool), ops: *const HostOps) CoreError!u64 {
    return extractImpl(hdr_alloc, scratch, fd, dest_root, null, "", pw, cf, ops);
}

pub fn extract7zEntry(hdr_alloc: std.mem.Allocator, scratch: std.mem.Allocator, fd: i32, entry: []const u8, dest_file: []const u8, pw: ?[]const u8, cf: ?*const std.atomic.Value(bool), ops: *const HostOps) CoreError!u64 {
    return extractImpl(hdr_alloc, scratch, fd, "", entry, dest_file, pw, cf, ops);
}
