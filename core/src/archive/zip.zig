const std = @import("std");
const platform = @import("../platform/probe.zig");
const security = @import("security.zig");

pub const ZIP_MAGIC: u32 = 0x4152434C; // "ARCL"
pub const FORMAT_ZIP: u32 = 1;

pub fn listZip(file: std.fs.File, out_buf: []u8) platform.CoreError!usize {
    var iter = std.zip.Iterator(@TypeOf(file.seekableStream())).init(file.seekableStream()) catch return error.ERR_INVALID_ARG;

    var name_buf: [std.posix.PATH_MAX]u8 = undefined;
    var count: u32 = 0;
    var total_uncomp: u64 = 0;
    var off: usize = 24;

    while (iter.next() catch return error.ERR_INVALID_ARG) |entry| {
        if (count >= 1000) break; // Small-archive ceiling per Amendment A4
        if (entry.filename_len > name_buf.len) continue;

        const name = name_buf[0..entry.filename_len];
        file.seekTo(entry.header_zip_offset + @sizeOf(std.zip.CentralDirectoryFileHeader)) catch return error.ERR_IO;
        _ = file.readAll(name) catch return error.ERR_IO;

        const is_dir = name.len > 0 and (name[name.len - 1] == '/' or name[name.len - 1] == '\\');
        var flags: u32 = 0;
        if (is_dir) flags |= 1;
        if (entry.flags.encrypted) flags |= 4;

        total_uncomp += entry.uncompressed_size;
        count += 1;

        const needed = off + 2 + name.len + 8 + 8 + 8 + 4;
        if (needed <= out_buf.len) {
            std.mem.writeInt(u16, out_buf[off..][0..2], @intCast(name.len), .little);
            off += 2;
            @memcpy(out_buf[off .. off + name.len], name);
            off += name.len;
            std.mem.writeInt(u64, out_buf[off..][0..8], entry.uncompressed_size, .little);
            off += 8;
            std.mem.writeInt(u64, out_buf[off..][0..8], entry.compressed_size, .little);
            off += 8;
            std.mem.writeInt(i64, out_buf[off..][0..8], 0, .little); // mtime
            off += 8;
            std.mem.writeInt(u32, out_buf[off..][0..4], flags, .little);
            off += 4;
        }
    }

    if (out_buf.len < 24) return error.ERR_INVALID_ARG;
    std.mem.writeInt(u32, out_buf[0..4], ZIP_MAGIC, .little);
    std.mem.writeInt(u32, out_buf[4..8], FORMAT_ZIP, .little);
    std.mem.writeInt(u32, out_buf[8..12], count, .little);
    std.mem.writeInt(u32, out_buf[12..16], 0, .little);
    std.mem.writeInt(u64, out_buf[16..24], total_uncomp, .little);

    return off;
}

pub fn extractZip(
    file: std.fs.File,
    dest_root: []const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    var iter = std.zip.Iterator(@TypeOf(file.seekableStream())).init(file.seekableStream()) catch return error.ERR_INVALID_ARG;

    var name_buf: [std.posix.PATH_MAX]u8 = undefined;
    var resolved_buf: [std.posix.PATH_MAX]u8 = undefined;
    var extracted_count: u64 = 0;
    var extracted_bytes: u64 = 0;

    while (iter.next() catch return error.ERR_INVALID_ARG) |entry| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;

        if (entry.filename_len > name_buf.len) return error.ERR_INVALID_ARG;
        const name = name_buf[0..entry.filename_len];
        file.seekTo(entry.header_zip_offset + @sizeOf(std.zip.CentralDirectoryFileHeader)) catch return error.ERR_IO;
        _ = file.readAll(name) catch return error.ERR_IO;

        // Security check: inv:SEC-001 Zip-Slip Traversal rejection
        const full_path = try security.validateAndResolvePath(dest_root, name, &resolved_buf);

        const is_dir = name.len > 0 and (name[name.len - 1] == '/' or name[name.len - 1] == '\\');
        if (is_dir) {
            std.fs.makeDirAbsolute(full_path) catch |e| switch (e) {
                error.PathAlreadyExists => {},
                else => return platform.mapOpenError(e),
            };
        } else {
            // Ensure parent directory exists
            if (std.fs.path.dirname(full_path)) |parent_dir| {
                std.fs.makeDirAbsolute(parent_dir) catch |e| switch (e) {
                    error.PathAlreadyExists => {},
                    else => {},
                };
            }

            var dest_file = std.fs.createFileAbsolute(full_path, .{ .truncate = true }) catch |e| return platform.mapOpenError(e);
            defer dest_file.close();

            const local_hdr_off = entry.file_offset;
            file.seekTo(local_hdr_off) catch return error.ERR_IO;
            const loc = file.reader().readStructEndian(std.zip.LocalFileHeader, .little) catch return error.ERR_IO;
            const data_offset = local_hdr_off + @sizeOf(std.zip.LocalFileHeader) + loc.filename_len + loc.extra_len;

            file.seekTo(data_offset) catch return error.ERR_IO;
            var lim_reader = std.io.limitedReader(file.reader(), entry.compressed_size);

            switch (entry.compression_method) {
                .store => {
                    var chunk: [65536]u8 = undefined;
                    var rem = entry.uncompressed_size;
                    while (rem > 0) {
                        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
                        const to_read = @min(rem, chunk.len);
                        const n = lim_reader.reader().read(chunk[0..to_read]) catch return error.ERR_IO;
                        if (n == 0) break;
                        dest_file.writeAll(chunk[0..n]) catch return error.ERR_IO;
                        rem -= n;
                        extracted_bytes += n;
                    }
                },
                .deflate => {
                    std.compress.flate.decompress(lim_reader.reader(), dest_file.writer()) catch return error.ERR_IO;
                    extracted_bytes += entry.uncompressed_size;
                },
                else => return error.ERR_UNSUPPORTED,
            }
            extracted_count += 1;
        }

        // Export progress to slab
        if (slab) |s| if (s.len >= 32) {
            std.mem.writeInt(u64, s[0..8], extracted_bytes, .little);
            std.mem.writeInt(u32, s[28..32], 2, .little); // 2 = RUNNING
            std.mem.writeInt(u32, s[32..36], @intCast(extracted_count), .little);
        };
    }

    if (slab) |s| if (s.len >= 32) std.mem.writeInt(u32, s[28..32], 3, .little); // 3 = COMPLETED
    return extracted_count;
}

pub fn createZip(
    items: []const []const u8,
    dest_path: []const u8,
    level: u32,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    var dest_file = std.fs.createFileAbsolute(dest_path, .{ .truncate = true }) catch |e| return platform.mapOpenError(e);
    defer dest_file.close();

    var entries = std.ArrayList(ZipCdEntry).init(std.heap.page_allocator);
    defer entries.deinit();

    var current_offset: u32 = 0;
    var processed_count: u32 = 0;
    var total_written: u64 = 0;

    for (items) |item_path| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;

        const base_name = std.fs.path.basename(item_path);
        const src_file = std.fs.openFileAbsolute(item_path, .{ .mode = .read_only }) catch continue;
        defer src_file.close();

        const st = src_file.stat() catch continue;
        const uncomp_size: u32 = @intCast(st.size);

        // Read file contents
        const content = std.heap.page_allocator.alloc(u8, uncomp_size) catch return error.ERR_NOSPC;
        defer std.heap.page_allocator.free(content);
        _ = src_file.readAll(content) catch continue;

        var crc = std.hash.Crc32.init();
        crc.update(content);
        const crc_val = crc.final();

        const method: u16 = if (level == 0) 0 else 8; // 0=store, 8=deflate
        var comp_buf = std.ArrayList(u8).init(std.heap.page_allocator);
        defer comp_buf.deinit();

        if (method == 8) {
            var fbs = std.io.fixedBufferStream(content);
            const comp_opt = std.compress.flate.deflate.Options{
                .level = if (level <= 3) .fast else if (level >= 9) .best else .default,
            };
            std.compress.flate.compress(fbs.reader(), comp_buf.writer(), comp_opt) catch {
                comp_buf.clearRetainingCapacity();
                comp_buf.appendSlice(content) catch return error.ERR_NOSPC;
            };
        } else {
            comp_buf.appendSlice(content) catch return error.ERR_NOSPC;
        }

        const comp_size: u32 = @intCast(comp_buf.items.len);
        const actual_method: u16 = if (comp_size >= uncomp_size and method == 8) 0 else method;
        const actual_payload = if (actual_method == 0) content else comp_buf.items;
        const final_comp_size: u32 = @intCast(actual_payload.len);

        // Write Local File Header (30 bytes)
        var lfh: [30]u8 = undefined;
        @memcpy(lfh[0..4], &std.zip.local_file_header_sig);
        std.mem.writeInt(u16, lfh[4..6], 20, .little);
        std.mem.writeInt(u16, lfh[6..8], 0, .little);
        std.mem.writeInt(u16, lfh[8..10], actual_method, .little);
        std.mem.writeInt(u16, lfh[10..12], 0, .little);
        std.mem.writeInt(u16, lfh[12..14], 0, .little);
        std.mem.writeInt(u32, lfh[14..18], crc_val, .little);
        std.mem.writeInt(u32, lfh[18..22], final_comp_size, .little);
        std.mem.writeInt(u32, lfh[22..26], uncomp_size, .little);
        std.mem.writeInt(u16, lfh[26..28], @intCast(base_name.len), .little);
        std.mem.writeInt(u16, lfh[28..30], 0, .little);

        dest_file.writeAll(&lfh) catch return error.ERR_IO;
        dest_file.writeAll(base_name) catch return error.ERR_IO;
        dest_file.writeAll(actual_payload) catch return error.ERR_IO;

        const entry = ZipCdEntry{
            .name = std.heap.page_allocator.dupe(u8, base_name) catch return error.ERR_NOSPC,
            .offset = current_offset,
            .crc = crc_val,
            .comp_size = final_comp_size,
            .uncomp_size = uncomp_size,
            .method = actual_method,
        };
        entries.append(entry) catch return error.ERR_NOSPC;

        current_offset += 30 + @as(u32, @intCast(base_name.len)) + final_comp_size;
        processed_count += 1;
        total_written = current_offset;

        if (slab) |s| if (s.len >= 36) {
            std.mem.writeInt(u64, s[0..8], total_written, .little);
            std.mem.writeInt(u32, s[28..32], 2, .little);
            std.mem.writeInt(u32, s[32..36], processed_count, .little);
        };
    }

    // Write Central Directory
    const cd_start = current_offset;
    for (entries.items) |e| {
        defer std.heap.page_allocator.free(e.name);
        var cdh: [46]u8 = undefined;
        @memcpy(cdh[0..4], &std.zip.central_file_header_sig);
        std.mem.writeInt(u16, cdh[4..6], 20, .little);
        std.mem.writeInt(u16, cdh[6..8], 20, .little);
        std.mem.writeInt(u16, cdh[8..10], 0, .little);
        std.mem.writeInt(u16, cdh[10..12], e.method, .little);
        std.mem.writeInt(u16, cdh[12..14], 0, .little);
        std.mem.writeInt(u16, cdh[14..16], 0, .little);
        std.mem.writeInt(u32, cdh[16..20], e.crc, .little);
        std.mem.writeInt(u32, cdh[20..24], e.comp_size, .little);
        std.mem.writeInt(u32, cdh[24..28], e.uncomp_size, .little);
        std.mem.writeInt(u16, cdh[28..30], @intCast(e.name.len), .little);
        std.mem.writeInt(u16, cdh[30..32], 0, .little);
        std.mem.writeInt(u16, cdh[32..34], 0, .little);
        std.mem.writeInt(u16, cdh[34..36], 0, .little);
        std.mem.writeInt(u16, cdh[36..38], 0, .little);
        std.mem.writeInt(u32, cdh[38..42], 0, .little);
        std.mem.writeInt(u32, cdh[42..46], e.offset, .little);

        dest_file.writeAll(&cdh) catch return error.ERR_IO;
        dest_file.writeAll(e.name) catch return error.ERR_IO;
        current_offset += 46 + @as(u32, @intCast(e.name.len));
    }

    const cd_len = current_offset - cd_start;
    // End of central directory record (22 bytes)
    var eocd: [22]u8 = undefined;
    @memcpy(eocd[0..4], &std.zip.end_record_sig);
    std.mem.writeInt(u16, eocd[4..6], 0, .little);
    std.mem.writeInt(u16, eocd[6..8], 0, .little);
    std.mem.writeInt(u16, eocd[8..10], @intCast(entries.items.len), .little);
    std.mem.writeInt(u16, eocd[10..12], @intCast(entries.items.len), .little);
    std.mem.writeInt(u32, eocd[12..16], cd_len, .little);
    std.mem.writeInt(u32, eocd[16..20], cd_start, .little);
    std.mem.writeInt(u16, eocd[20..22], 0, .little);

    dest_file.writeAll(&eocd) catch return error.ERR_IO;
    total_written = current_offset + 22;

    if (slab) |s| if (s.len >= 32) std.mem.writeInt(u32, s[28..32], 3, .little);
    return total_written;
}

const ZipCdEntry = struct {
    name: []const u8,
    offset: u32,
    crc: u32,
    comp_size: u32,
    uncomp_size: u32,
    method: u16,
};
