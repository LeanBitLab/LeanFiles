//! ZIP creation.
const std = @import("std");
const platform = @import("../platform/probe.zig");
const deflate = @import("deflate.zig");
const progress = @import("../bridge/progress.zig");
const enc_io = @import("zip_enc_io.zig");
const sources = @import("sources.zig");

pub fn createZip(
    items: []const []const u8,
    dest_path: []const u8,
    level: u32,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    return createZipWithPassword(items, dest_path, level, null, cancel_flag, slab);
}

pub fn createZipWithPassword(
    items: []const []const u8,
    dest_path: []const u8,
    level: u32,
    password: ?[]const u8,
    cancel_flag: ?*const std.atomic.Value(bool),
    slab: ?[]u8,
) platform.CoreError!u64 {
    const use_enc = if (password) |pw| pw.len > 0 else false;
    const dest_fd = try platform.createTruncate(dest_path);
    defer platform.sys.close(dest_fd);
    errdefer if (cancel_flag == null or !cancel_flag.?.load(.acquire)) platform.removeFile(dest_path);

    const gpa = std.heap.page_allocator;
    var entries: std.ArrayList(ZipCdEntry) = .empty;
    defer entries.deinit(gpa);

    var current_offset: u32 = 0;
    var processed_count: u32 = 0;
    var arena = std.heap.ArenaAllocator.init(gpa);
    defer arena.deinit();
    const list = try sources.collect(arena.allocator(), items, try platform.fstatFd(dest_fd));
    // The classic ZIP records written here hold 16-bit counts and 32-bit sizes.
    // 0xFFFF in the end record means ZIP64.
    if (list.len >= std.math.maxInt(u16)) return error.ERR_UNSUPPORTED;
    var report = progress.Reporter.start(slab, sources.totalBytes(list));

    for (list) |source| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;

        // A folder is an empty entry whose name ends in a slash.
        const base_name = if (source.is_dir)
            std.mem.concat(arena.allocator(), u8, &.{ source.name, "/" }) catch return error.ERR_NOSPC
        else
            source.name;
        const uncomp_size = std.math.cast(u32, source.size) orelse return error.ERR_UNSUPPORTED;
        const encrypt = use_enc and !source.is_dir;

        // Read file contents
        const content = std.heap.page_allocator.alloc(u8, uncomp_size) catch return error.ERR_NOSPC;
        defer std.heap.page_allocator.free(content);
        if (!source.is_dir) {
            const src_fd = try platform.openRead(source.path);
            defer platform.sys.close(src_fd);
            const got = platform.sys.readAll(src_fd, content) catch return error.ERR_IO;
            if (got != content.len) return error.ERR_IO;
        }

        var crc = std.hash.Crc32.init();
        crc.update(content);
        const crc_val = crc.final();

        const method: u16 = if (level == 0 or source.is_dir) 0 else 8; // 0=store, 8=deflate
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

        var enc_owned: ?[]u8 = null;
        defer if (enc_owned) |eb| gpa.free(eb);
        var extra_buf: [11]u8 = undefined;
        const extra: []const u8 = if (encrypt) blk: {
            enc_owned = try enc_io.encryptWinZipAe2(gpa, password.?, actual_payload);
            extra_buf = enc_io.buildAe2Extra(actual_method);
            break :blk &extra_buf;
        } else &.{};
        const write_payload = enc_owned orelse actual_payload;
        const final_comp_size: u32 = @intCast(write_payload.len);
        const write_method: u16 = if (encrypt) 99 else actual_method;
        const write_flags: u16 = if (encrypt) 1 else 0;
        const write_ver: u16 = if (encrypt) 51 else 20;
        const write_crc: u32 = if (encrypt) 0 else crc_val;

        // Write Local File Header (30 bytes)
        var lfh: [30]u8 = undefined;
        @memcpy(lfh[0..4], &std.zip.local_file_header_sig);
        std.mem.writeInt(u16, lfh[4..6], write_ver, .little);
        std.mem.writeInt(u16, lfh[6..8], write_flags, .little);
        std.mem.writeInt(u16, lfh[8..10], write_method, .little);
        std.mem.writeInt(u16, lfh[10..12], 0, .little);
        std.mem.writeInt(u16, lfh[12..14], 0, .little);
        std.mem.writeInt(u32, lfh[14..18], write_crc, .little);
        std.mem.writeInt(u32, lfh[18..22], final_comp_size, .little);
        std.mem.writeInt(u32, lfh[22..26], uncomp_size, .little);
        std.mem.writeInt(u16, lfh[26..28], @intCast(base_name.len), .little);
        std.mem.writeInt(u16, lfh[28..30], @intCast(extra.len), .little);

        platform.sys.writeAll(dest_fd, &lfh) catch return error.ERR_IO;
        platform.sys.writeAll(dest_fd, base_name) catch return error.ERR_IO;
        if (extra.len > 0) platform.sys.writeAll(dest_fd, extra) catch return error.ERR_IO;
        // Deflated entries were counted while compressing; stored ones are counted as they are written.
        var rest = write_payload;
        while (rest.len > 0) {
            const n = @min(rest.len, 65536);
            platform.sys.writeAll(dest_fd, rest[0..n]) catch return error.ERR_IO;
            if (method == 0) report.add(n);
            rest = rest[n..];
        }

        const entry = ZipCdEntry{
            .name = base_name,
            .offset = current_offset,
            .crc = write_crc,
            .comp_size = final_comp_size,
            .uncomp_size = uncomp_size,
            .method = write_method,
            .flags = write_flags,
            .ver = write_ver,
            .actual_method = actual_method,
        };
        entries.append(gpa, entry) catch return error.ERR_NOSPC;

        const written = 30 + base_name.len + extra.len + @as(u64, final_comp_size);
        current_offset = std.math.cast(u32, current_offset + written) orelse return error.ERR_UNSUPPORTED;
        processed_count += 1;
        report.fileDone();
    }

    // Write Central Directory
    const cd_start = current_offset;
    for (entries.items) |e| {
        var cd_extra_buf: [11]u8 = undefined;
        const cd_extra: []const u8 = if (e.flags != 0) blk: {
            cd_extra_buf = enc_io.buildAe2Extra(e.actual_method);
            break :blk &cd_extra_buf;
        } else &.{};
        var cdh: [46]u8 = undefined;
        @memcpy(cdh[0..4], &std.zip.central_file_header_sig);
        std.mem.writeInt(u16, cdh[4..6], e.ver, .little);
        std.mem.writeInt(u16, cdh[6..8], e.ver, .little);
        std.mem.writeInt(u16, cdh[8..10], e.flags, .little);
        std.mem.writeInt(u16, cdh[10..12], e.method, .little);
        std.mem.writeInt(u16, cdh[12..14], 0, .little);
        std.mem.writeInt(u16, cdh[14..16], 0, .little);
        std.mem.writeInt(u32, cdh[16..20], e.crc, .little);
        std.mem.writeInt(u32, cdh[20..24], e.comp_size, .little);
        std.mem.writeInt(u32, cdh[24..28], e.uncomp_size, .little);
        std.mem.writeInt(u16, cdh[28..30], @intCast(e.name.len), .little);
        std.mem.writeInt(u16, cdh[30..32], @intCast(cd_extra.len), .little);
        std.mem.writeInt(u16, cdh[32..34], 0, .little);
        std.mem.writeInt(u16, cdh[34..36], 0, .little);
        std.mem.writeInt(u16, cdh[36..38], 0, .little);
        std.mem.writeInt(u32, cdh[38..42], 0, .little);
        std.mem.writeInt(u32, cdh[42..46], e.offset, .little);

        platform.sys.writeAll(dest_fd, &cdh) catch return error.ERR_IO;
        platform.sys.writeAll(dest_fd, e.name) catch return error.ERR_IO;
        if (cd_extra.len > 0) platform.sys.writeAll(dest_fd, cd_extra) catch return error.ERR_IO;
        current_offset += 46 + @as(u32, @intCast(e.name.len)) + @as(u32, @intCast(cd_extra.len));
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

const ZipCdEntry = struct {
    name: []const u8,
    offset: u32,
    crc: u32,
    comp_size: u32,
    uncomp_size: u32,
    method: u16,
    flags: u16,
    ver: u16,
    actual_method: u16,
};
