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

    var pos: u64 = 0;
    var processed_count: u32 = 0;
    var arena = std.heap.ArenaAllocator.init(gpa);
    defer arena.deinit();
    const list = try sources.collect(arena.allocator(), items, try platform.fstatFd(dest_fd));
    var report = progress.Reporter.start(slab, sources.totalBytes(list));

    // Bodies are streamed through this buffer: memory stays flat whatever the file size.
    const io_buf = gpa.alloc(u8, 64 * 1024) catch return error.ERR_NOSPC;
    defer gpa.free(io_buf);
    const dest: std.Io.File = .{ .handle = dest_fd, .flags = .{ .nonblocking = false } };
    // Encryption reads each finished body back from the file it is writing.
    const read_fd: platform.sys.fd_t = if (use_enc) try platform.openRead(dest_path) else -1;
    defer if (use_enc) platform.sys.close(read_fd);
    var out_buf: [4096]u8 = undefined;
    var out = dest.writerStreaming(platform.io, &out_buf);

    for (list) |source| {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;

        // A folder is an empty entry whose name ends in a slash.
        const base_name = if (source.is_dir)
            std.mem.concat(arena.allocator(), u8, &.{ source.name, "/" }) catch return error.ERR_NOSPC
        else
            source.name;
        const uncomp_size: u64 = source.size;
        const encrypt = use_enc and !source.is_dir;
        // Stored or deflated, a body never exceeds its file by more than the 28 bytes of encryption framing.
        const zip64 = uncomp_size >= zip64_at -| 32;
        const entry_off = pos;
        const data_start = pos + 30 + base_name.len + extraLen(encrypt, zip64);
        const gap: u64 = if (encrypt) 18 else 0; // salt and check value, filled in after the body

        // Placeholder header; rewritten below once method, size and checksum are known.
        try writeHeader(dest_fd, entry_off, base_name, encrypt, zip64, 0, 0, 0, uncomp_size);
        if (gap > 0) platform.sys.writeAll(dest_fd, &@as([18]u8, @splat(0))) catch |e| return platform.mapOpenError(e);

        var crc = std.hash.Crc32.init();
        var method: u16 = 0; // 0=store, 8=deflate
        var body_len: u64 = 0;
        if (!source.is_dir and uncomp_size > 0) {
            method = if (level == 0) 0 else 8;
            copyFile(source.path, method, level, &out.interface, io_buf, &crc, uncomp_size, cancel_flag, &report) catch |e| return if (out.err) |we| platform.mapOpenError(we) else e;
            out.interface.flush() catch return platform.mapOpenError(out.err orelse error.Unexpected);
            body_len = @as(u64, @intCast((try platform.fstatFd(dest_fd)).size)) - data_start - gap;
            if (method == 8 and body_len >= uncomp_size) {
                // Deflate did not help: write the file again, stored.
                platform.sys.ftruncate(dest_fd, data_start + gap) catch |e| return platform.mapOpenError(e);
                platform.sys.seekTo(dest_fd, data_start + gap) catch |e| return platform.mapOpenError(e);
                var again = std.hash.Crc32.init();
                copyFile(source.path, 0, level, &out.interface, io_buf, &again, uncomp_size, cancel_flag, null) catch |e| return if (out.err) |we| platform.mapOpenError(we) else e;
                out.interface.flush() catch return platform.mapOpenError(out.err orelse error.Unexpected);
                method = 0;
                body_len = uncomp_size;
                crc = again; // the header must match the bytes this pass wrote
            }
        }
        if (encrypt) try enc_io.encryptFdRegion(dest_fd, read_fd, data_start, body_len, password.?, io_buf);
        const final_comp_size = body_len + @as(u64, if (encrypt) 28 else 0);
        const write_crc: u32 = if (encrypt) 0 else crc.final();
        try writeHeader(dest_fd, entry_off, base_name, encrypt, zip64, method, write_crc, final_comp_size, uncomp_size);
        platform.sys.seekEnd(dest_fd) catch |e| return platform.mapOpenError(e);

        entries.append(gpa, .{
            .name = base_name,
            .offset = entry_off,
            .crc = write_crc,
            .comp_size = final_comp_size,
            .uncomp_size = uncomp_size,
            .method = if (encrypt) 99 else method,
            .flags = if (encrypt) 1 else 0,
            .ver = entryVersion(encrypt, zip64),
            .actual_method = method,
            .zip64 = zip64,
        }) catch return error.ERR_NOSPC;

        pos = data_start + final_comp_size;
        processed_count += 1;
        report.fileDone();
    }

    // Write Central Directory
    const cd_start = pos;
    var cd_end = pos;
    for (entries.items) |e| {
        // Fields too big for 32 bits are 0xFFFFFFFF here and live in a ZIP64 extra field.
        const big_offset = e.offset >= zip64_at;
        var extra: [4 + 24 + 11]u8 = undefined;
        var n: usize = 0;
        if (e.zip64 or big_offset) {
            std.mem.writeInt(u16, extra[0..2], 1, .little);
            n = 4;
            if (e.zip64) {
                std.mem.writeInt(u64, extra[n..][0..8], e.uncomp_size, .little);
                std.mem.writeInt(u64, extra[n + 8 ..][0..8], e.comp_size, .little);
                n += 16;
            }
            if (big_offset) {
                std.mem.writeInt(u64, extra[n..][0..8], e.offset, .little);
                n += 8;
            }
            std.mem.writeInt(u16, extra[2..4], @intCast(n - 4), .little);
        }
        if (e.flags != 0) {
            const ae2 = enc_io.buildAe2Extra(e.actual_method);
            @memcpy(extra[n..][0..ae2.len], &ae2);
            n += ae2.len;
        }
        const ver: u16 = if (big_offset) @max(e.ver, 45) else e.ver;
        var cdh: [46]u8 = undefined;
        @memcpy(cdh[0..4], &std.zip.central_file_header_sig);
        std.mem.writeInt(u16, cdh[4..6], ver, .little);
        std.mem.writeInt(u16, cdh[6..8], ver, .little);
        std.mem.writeInt(u16, cdh[8..10], e.flags, .little);
        std.mem.writeInt(u16, cdh[10..12], e.method, .little);
        std.mem.writeInt(u16, cdh[12..14], 0, .little);
        std.mem.writeInt(u16, cdh[14..16], 0, .little);
        std.mem.writeInt(u32, cdh[16..20], e.crc, .little);
        std.mem.writeInt(u32, cdh[20..24], if (e.zip64) @as(u32, big) else @intCast(e.comp_size), .little);
        std.mem.writeInt(u32, cdh[24..28], if (e.zip64) @as(u32, big) else @intCast(e.uncomp_size), .little);
        std.mem.writeInt(u16, cdh[28..30], @intCast(e.name.len), .little);
        std.mem.writeInt(u16, cdh[30..32], @intCast(n), .little);
        std.mem.writeInt(u16, cdh[32..34], 0, .little);
        std.mem.writeInt(u16, cdh[34..36], 0, .little);
        std.mem.writeInt(u16, cdh[36..38], 0, .little);
        std.mem.writeInt(u32, cdh[38..42], 0, .little);
        std.mem.writeInt(u32, cdh[42..46], if (big_offset) @as(u32, big) else @intCast(e.offset), .little);

        platform.sys.writeAll(dest_fd, &cdh) catch |err| return platform.mapOpenError(err);
        platform.sys.writeAll(dest_fd, e.name) catch |err| return platform.mapOpenError(err);
        if (n > 0) platform.sys.writeAll(dest_fd, extra[0..n]) catch |err| return platform.mapOpenError(err);
        cd_end += 46 + e.name.len + n;
    }

    const cd_len = cd_end - cd_start;
    const count: u64 = entries.items.len;
    var total = cd_end;
    // Counts or offsets that do not fit the classic record go to a ZIP64 record and locator first.
    const need64 = count >= 0xFFFF or cd_start >= zip64_at or cd_len >= zip64_at;
    if (need64) {
        var r64: [56 + 20]u8 = undefined;
        @memcpy(r64[0..4], &std.zip.end_record64_sig);
        std.mem.writeInt(u64, r64[4..12], 44, .little);
        std.mem.writeInt(u16, r64[12..14], 45, .little);
        std.mem.writeInt(u16, r64[14..16], 45, .little);
        std.mem.writeInt(u32, r64[16..20], 0, .little);
        std.mem.writeInt(u32, r64[20..24], 0, .little);
        std.mem.writeInt(u64, r64[24..32], count, .little);
        std.mem.writeInt(u64, r64[32..40], count, .little);
        std.mem.writeInt(u64, r64[40..48], cd_len, .little);
        std.mem.writeInt(u64, r64[48..56], cd_start, .little);
        @memcpy(r64[56..60], &std.zip.end_locator64_sig);
        std.mem.writeInt(u32, r64[60..64], 0, .little);
        std.mem.writeInt(u64, r64[64..72], cd_end, .little);
        std.mem.writeInt(u32, r64[72..76], 1, .little);
        platform.sys.writeAll(dest_fd, &r64) catch |err| return platform.mapOpenError(err);
        total += r64.len;
    }

    // End of central directory record (22 bytes)
    var eocd: [22]u8 = undefined;
    @memcpy(eocd[0..4], &std.zip.end_record_sig);
    std.mem.writeInt(u16, eocd[4..6], 0, .little);
    std.mem.writeInt(u16, eocd[6..8], 0, .little);
    std.mem.writeInt(u16, eocd[8..10], if (need64) 0xFFFF else @intCast(count), .little);
    std.mem.writeInt(u16, eocd[10..12], if (need64) 0xFFFF else @intCast(count), .little);
    std.mem.writeInt(u32, eocd[12..16], if (need64) @as(u32, big) else @intCast(cd_len), .little);
    std.mem.writeInt(u32, eocd[16..20], if (need64) @as(u32, big) else @intCast(cd_start), .little);
    std.mem.writeInt(u16, eocd[20..22], 0, .little);

    platform.sys.writeAll(dest_fd, &eocd) catch |err| return platform.mapOpenError(err);

    report.finish();
    return total + 22;
}

/// 0xFFFFFFFF in a classic ZIP field means the real value is in a ZIP64 record.
const big: u64 = 0xFFFFFFFF;

/// Sizes and offsets from this value up are written as ZIP64. Only tests lower it, to reach
/// the ZIP64 records without creating files of 4 GB.
pub var zip64_at: u64 = big;

fn extraLen(encrypt: bool, zip64: bool) u64 {
    return (if (zip64) @as(u64, 20) else 0) + (if (encrypt) @as(u64, 11) else 0);
}

fn entryVersion(encrypt: bool, zip64: bool) u16 {
    return if (encrypt) 51 else if (zip64) 45 else 20;
}

/// Writes (or rewrites in place) the local header, name and extra fields of an entry at `off`.
fn writeHeader(fd: platform.sys.fd_t, off: u64, name: []const u8, encrypt: bool, zip64: bool, method: u16, crc: u32, comp_size: u64, uncomp_size: u64) platform.CoreError!void {
    var lfh: [30]u8 = undefined;
    @memcpy(lfh[0..4], &std.zip.local_file_header_sig);
    std.mem.writeInt(u16, lfh[4..6], entryVersion(encrypt, zip64), .little);
    std.mem.writeInt(u16, lfh[6..8], if (encrypt) 1 else 0, .little);
    std.mem.writeInt(u16, lfh[8..10], if (encrypt) 99 else method, .little);
    std.mem.writeInt(u16, lfh[10..12], 0, .little);
    std.mem.writeInt(u16, lfh[12..14], 0, .little);
    std.mem.writeInt(u32, lfh[14..18], crc, .little);
    std.mem.writeInt(u32, lfh[18..22], if (zip64) @as(u32, big) else @intCast(comp_size), .little);
    std.mem.writeInt(u32, lfh[22..26], if (zip64) @as(u32, big) else @intCast(uncomp_size), .little);
    std.mem.writeInt(u16, lfh[26..28], @intCast(name.len), .little);
    std.mem.writeInt(u16, lfh[28..30], @intCast(extraLen(encrypt, zip64)), .little);
    platform.sys.seekTo(fd, off) catch |err| return platform.mapOpenError(err);
    platform.sys.writeAll(fd, &lfh) catch |err| return platform.mapOpenError(err);
    platform.sys.writeAll(fd, name) catch |err| return platform.mapOpenError(err);
    if (zip64) {
        var z: [20]u8 = undefined;
        std.mem.writeInt(u16, z[0..2], 1, .little);
        std.mem.writeInt(u16, z[2..4], 16, .little);
        std.mem.writeInt(u64, z[4..12], uncomp_size, .little);
        std.mem.writeInt(u64, z[12..20], comp_size, .little);
        platform.sys.writeAll(fd, &z) catch |err| return platform.mapOpenError(err);
    }
    if (encrypt) platform.sys.writeAll(fd, &enc_io.buildAe2Extra(method)) catch |err| return platform.mapOpenError(err);
}

/// Streams one source file into `out`, stored (method 0) or deflated (method 8), updating `crc`.
fn copyFile(
    path: []const u8,
    method: u16,
    level: u32,
    out: *std.Io.Writer,
    buf: []u8,
    crc: *std.hash.Crc32,
    expect: u64,
    cancel_flag: ?*const std.atomic.Value(bool),
    report: ?*progress.Reporter,
) platform.CoreError!void {
    const fd = try platform.openRead(path);
    defer platform.sys.close(fd);
    const flate = std.compress.flate;
    var window: [flate.max_window_len]u8 = undefined;
    var comp: flate.Compress = undefined;
    if (method == 8) comp = flate.Compress.init(out, &window, .raw, deflate.options(level)) catch return error.ERR_IO;
    const sink: *std.Io.Writer = if (method == 8) &comp.writer else out;
    var total: u64 = 0;
    while (true) {
        if (cancel_flag) |cf| if (cf.load(.acquire)) return error.ERR_CANCELLED;
        const n = platform.sys.read(fd, buf) catch return error.ERR_IO;
        if (n == 0) break;
        crc.update(buf[0..n]);
        sink.writeAll(buf[0..n]) catch return error.ERR_IO;
        if (report) |r| r.add(n);
        total += n;
    }
    // The file changed size while it was being read.
    if (total != expect) return error.ERR_IO;
    if (method == 8) comp.finish() catch return error.ERR_IO;
}

const ZipCdEntry = struct {
    name: []const u8,
    offset: u64,
    crc: u32,
    comp_size: u64,
    uncomp_size: u64,
    zip64: bool,
    method: u16,
    flags: u16,
    ver: u16,
    actual_method: u16,
};
