const std = @import("std");
const platform = @import("../platform/probe.zig");
const security = @import("security.zig");

pub const TAR_MAGIC: u32 = 0x4152434C; // "ARCL"

pub fn listTar(file: std.fs.File, is_gzip: bool, is_xz: bool, out_buf: []u8) platform.CoreError!usize {
    file.seekTo(0) catch return error.ERR_IO;

    var name_buf: [std.posix.PATH_MAX]u8 = undefined;
    var link_buf: [std.posix.PATH_MAX]u8 = undefined;
    const opts = std.tar.IteratorOptions{
        .file_name_buffer = &name_buf,
        .link_name_buffer = &link_buf,
    };

    if (is_gzip) {
        var gz = std.compress.gzip.decompressor(file.reader());
        return listTarGeneric(gz.reader(), opts, 3, out_buf);
    } else if (is_xz) {
        var xz = std.compress.xz.decompress(std.heap.page_allocator, file.reader()) catch return error.ERR_INVALID_ARG;
        defer xz.deinit();
        return listTarGeneric(xz.reader(), opts, 4, out_buf);
    } else {
        return listTarGeneric(file.reader(), opts, 2, out_buf);
    }
}

fn listTarGeneric(reader: anytype, opts: std.tar.IteratorOptions, format_id: u32, out_buf: []u8) platform.CoreError!usize {
    var iter = std.tar.iterator(reader, opts);
    var count: u32 = 0;
    var total_uncomp: u64 = 0;
    var off: usize = 24;

    while (iter.next() catch return error.ERR_INVALID_ARG) |entry| {
        if (count >= 1000) break; // Small archive ceiling per Amendment A4

        var flags: u32 = 0;
        if (entry.kind == .directory) flags |= 1;
        if (entry.kind == .sym_link) flags |= 2;

        total_uncomp += entry.size;
        count += 1;

        const needed = off + 2 + entry.name.len + 8 + 8 + 8 + 4;
        if (needed <= out_buf.len) {
            std.mem.writeInt(u16, out_buf[off..][0..2], @intCast(entry.name.len), .little);
            off += 2;
            @memcpy(out_buf[off .. off + entry.name.len], entry.name);
            off += entry.name.len;
            std.mem.writeInt(u64, out_buf[off..][0..8], entry.size, .little);
            off += 8;
            std.mem.writeInt(u64, out_buf[off..][0..8], entry.size, .little);
            off += 8;
            std.mem.writeInt(i64, out_buf[off..][0..8], 0, .little); // mtime
            off += 8;
            std.mem.writeInt(u32, out_buf[off..][0..4], flags, .little);
            off += 4;
        }
    }

    if (out_buf.len < 24) return error.ERR_INVALID_ARG;
    std.mem.writeInt(u32, out_buf[0..4], TAR_MAGIC, .little);
    std.mem.writeInt(u32, out_buf[4..8], format_id, .little);
    std.mem.writeInt(u32, out_buf[8..12], count, .little);
    std.mem.writeInt(u32, out_buf[12..16], 0, .little);
    std.mem.writeInt(u64, out_buf[16..24], total_uncomp, .little);
    return off;
}

pub fn extractTar(
    file: std.fs.File,
    dest_root: []const u8,
    is_gzip: bool,
    is_xz: bool,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    file.seekTo(0) catch return error.ERR_IO;

    var name_buf: [std.posix.PATH_MAX]u8 = undefined;
    var link_buf: [std.posix.PATH_MAX]u8 = undefined;
    const opts = std.tar.IteratorOptions{
        .file_name_buffer = &name_buf,
        .link_name_buffer = &link_buf,
    };

    if (is_gzip) {
        var gz = std.compress.gzip.decompressor(file.reader());
        return extractTarGeneric(gz.reader(), opts, dest_root, cancel_flag, slab);
    } else if (is_xz) {
        var xz = std.compress.xz.decompress(std.heap.page_allocator, file.reader()) catch return error.ERR_INVALID_ARG;
        defer xz.deinit();
        return extractTarGeneric(xz.reader(), opts, dest_root, cancel_flag, slab);
    } else {
        return extractTarGeneric(file.reader(), opts, dest_root, cancel_flag, slab);
    }
}

fn extractTarGeneric(
    reader: anytype,
    opts: std.tar.IteratorOptions,
    dest_root: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    var iter = std.tar.iterator(reader, opts);
    var resolved_buf: [std.posix.PATH_MAX]u8 = undefined;
    var extracted_count: u64 = 0;
    var extracted_bytes: u64 = 0;

    while (iter.next() catch return error.ERR_INVALID_ARG) |entry| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;

        // Security check: inv:SEC-001 Zip-Slip Traversal rejection
        const full_path = try security.validateAndResolvePath(dest_root, entry.name, &resolved_buf);

        if (entry.kind == .directory) {
            std.fs.makeDirAbsolute(full_path) catch |e| switch (e) {
                error.PathAlreadyExists => {},
                else => return platform.mapOpenError(e),
            };
        } else if (entry.kind == .sym_link) {
            // Security check: inv:SEC-002 Symlink escape prevention
            try security.validateSymlinkTarget(dest_root, entry.link_name);
            var parent_res = try platform.resolveParentOat(full_path);
            defer parent_res.parent.close();
            var target_z: [std.posix.PATH_MAX]u8 = undefined;
            const tz = try platform.toZ(&target_z, entry.link_name);
            var base_z: [std.posix.PATH_MAX]u8 = undefined;
            const bz = try platform.toZ(&base_z, parent_res.basename);
            _ = std.posix.symlinkatZ(tz, parent_res.parent.fd, bz) catch {};
            extracted_count += 1;
        } else {
            if (std.fs.path.dirname(full_path)) |parent_dir| {
                std.fs.makeDirAbsolute(parent_dir) catch |e| switch (e) {
                    error.PathAlreadyExists => {},
                    else => {},
                };
            }
            var dest_file = std.fs.createFileAbsolute(full_path, .{ .truncate = true }) catch |e| return platform.mapOpenError(e);
            defer dest_file.close();

            var chunk: [65536]u8 = undefined;
            var rem = entry.size;
            while (rem > 0) {
                if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
                const to_read = @min(rem, chunk.len);
                const n = entry.read(chunk[0..to_read]) catch return error.ERR_IO;
                if (n == 0) break;
                dest_file.writeAll(chunk[0..n]) catch return error.ERR_IO;
                rem -= n;
                extracted_bytes += n;
            }
            extracted_count += 1;
        }

        if (slab) |s| if (s.len >= 32) {
            std.mem.writeInt(u64, s[0..8], extracted_bytes, .little);
            std.mem.writeInt(u32, s[28..32], 2, .little); // RUNNING
            std.mem.writeInt(u32, s[32..36], @intCast(extracted_count), .little);
        };
    }

    if (slab) |s| if (s.len >= 32) std.mem.writeInt(u32, s[28..32], 3, .little); // COMPLETED
    return extracted_count;
}

pub fn createTar(
    items: []const []const u8,
    dest_path: []const u8,
    is_gzip: bool,
    level: u32,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    var dest_file = std.fs.createFileAbsolute(dest_path, .{ .truncate = true }) catch |e| return platform.mapOpenError(e);
    defer dest_file.close();

    if (is_gzip) {
        const gz_opt = std.compress.gzip.Options{
            .level = if (level <= 3) .fast else if (level >= 9) .best else .default,
        };
        var gz = std.compress.gzip.compressor(dest_file.writer(), gz_opt) catch return error.ERR_IO;
        const count = try createTarGeneric(items, gz.writer(), cancel_flag, slab);
        gz.finish() catch return error.ERR_IO;
        _ = count;
    } else {
        _ = try createTarGeneric(items, dest_file.writer(), cancel_flag, slab);
    }

    const st = dest_file.stat() catch return error.ERR_IO;
    return st.size;
}

fn createTarGeneric(
    items: []const []const u8,
    writer: anytype,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    var tar_w = std.tar.writer(writer);
    var processed: u32 = 0;
    var written_bytes: u64 = 0;

    for (items) |item_path| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;

        const base_name = std.fs.path.basename(item_path);
        const src_file = std.fs.openFileAbsolute(item_path, .{ .mode = .read_only }) catch continue;
        defer src_file.close();

        const st = src_file.stat() catch continue;
        tar_w.writeFileStream(base_name, @intCast(st.size), src_file.reader(), .{}) catch return error.ERR_IO;
        written_bytes += st.size;

        processed += 1;
        if (slab) |s| if (s.len >= 36) {
            std.mem.writeInt(u64, s[0..8], written_bytes, .little);
            std.mem.writeInt(u32, s[28..32], 2, .little);
            std.mem.writeInt(u32, s[32..36], processed, .little);
        };
    }

    tar_w.finish() catch return error.ERR_IO;

    if (slab) |s| if (s.len >= 32) std.mem.writeInt(u32, s[28..32], 3, .little);
    return processed;
}
