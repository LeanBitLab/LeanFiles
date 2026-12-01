//! ZIP creation.
const std = @import("std");
const platform = @import("../platform/probe.zig");
const deflate = @import("deflate.zig");
const progress = @import("../bridge/progress.zig");

pub fn createZip(
    items: []const []const u8,
    dest_path: []const u8,
    level: u32,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    const dest_fd = try platform.createTruncate(dest_path);
    defer platform.sys.close(dest_fd);

    const gpa = std.heap.page_allocator;
    var entries: std.ArrayList(ZipCdEntry) = .empty;
    defer entries.deinit(gpa);

    var current_offset: u32 = 0;
    var processed_count: u32 = 0;
    var report = progress.Reporter.start(slab, sourceBytes(items));

    for (items) |item_path| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;

        const base_name = std.fs.path.basename(item_path);
        const src_fd = platform.openRead(item_path) catch continue;
        defer platform.sys.close(src_fd);

        const st = platform.fstatFd(src_fd) catch continue;
        const uncomp_size: u32 = @intCast(st.size);

        // Read file contents
        const content = std.heap.page_allocator.alloc(u8, uncomp_size) catch return error.ERR_NOSPC;
        defer std.heap.page_allocator.free(content);
        _ = platform.sys.readAll(src_fd, content) catch continue;

        var crc = std.hash.Crc32.init();
        crc.update(content);
        const crc_val = crc.final();

        const method: u16 = if (level == 0) 0 else 8; // 0=store, 8=deflate
        var comp_buf: std.Io.Writer.Allocating = .init(gpa);
        defer comp_buf.deinit();

        if (method == 8) {
            deflate.compressRaw(&comp_buf.writer, content, level, &report) catch {
                comp_buf.clearRetainingCapacity();
                comp_buf.writer.writeAll(content) catch return error.ERR_NOSPC;
            };
        } else {
            comp_buf.writer.writeAll(content) catch return error.ERR_NOSPC;
        }

        const comp_size: u32 = @intCast(comp_buf.written().len);
        const actual_method: u16 = if (comp_size >= uncomp_size and method == 8) 0 else method;
        const actual_payload = if (actual_method == 0) content else comp_buf.written();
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

        platform.sys.writeAll(dest_fd, &lfh) catch return error.ERR_IO;
        platform.sys.writeAll(dest_fd, base_name) catch return error.ERR_IO;
        // Deflated entries were counted while compressing; stored ones are counted as they are written.
        var rest = actual_payload;
        while (rest.len > 0) {
            const n = @min(rest.len, 65536);
            platform.sys.writeAll(dest_fd, rest[0..n]) catch return error.ERR_IO;
            if (method == 0) report.add(n);
            rest = rest[n..];
        }

        const entry = ZipCdEntry{
            .name = std.heap.page_allocator.dupe(u8, base_name) catch return error.ERR_NOSPC,
            .offset = current_offset,
            .crc = crc_val,
            .comp_size = final_comp_size,
            .uncomp_size = uncomp_size,
            .method = actual_method,
        };
        entries.append(gpa, entry) catch return error.ERR_NOSPC;

        current_offset += 30 + @as(u32, @intCast(base_name.len)) + final_comp_size;
        processed_count += 1;
        report.fileDone();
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

        platform.sys.writeAll(dest_fd, &cdh) catch return error.ERR_IO;
        platform.sys.writeAll(dest_fd, e.name) catch return error.ERR_IO;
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

    platform.sys.writeAll(dest_fd, &eocd) catch return error.ERR_IO;

    report.finish();
    return current_offset + 22;
}

/// Total size of the regular files that will be added.
pub fn sourceBytes(items: []const []const u8) u64 {
    var total: u64 = 0;
    for (items) |path| {
        const fd = platform.openRead(path) catch continue;
        defer platform.sys.close(fd);
        const st = platform.fstatFd(fd) catch continue;
        if (!st.is_dir and st.size > 0) total +|= @intCast(st.size);
    }
    return total;
}

const ZipCdEntry = struct {
    name: []const u8,
    offset: u32,
    crc: u32,
    comp_size: u32,
    uncomp_size: u32,
    method: u16,
};
