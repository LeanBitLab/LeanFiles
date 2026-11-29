const std = @import("std");
const platform = @import("platform/probe.zig");
const trash = @import("vfs/trash.zig");

pub fn main() !void {
    const io = std.Io.Threaded.global_single_threaded.io();
    const fixture_dir_path = "app/src/test/resources/fixtures";
    var dir = try std.Io.Dir.cwd().openDir(io, fixture_dir_path, .{});
    defer dir.close(io);

    const id: u64 = 0x42;
    const orig_path = "/storage/emulated/0/Documents/budget.xlsx";
    const hdr = trash.SidecarHeader{
        .magic = trash.MAGIC,
        .version = trash.VERSION,
        .flags = 0,
        .id = id,
        .deleted_at = 1731600000000,
        .orig_mtime = 1731500000000,
        .size = 2048,
        .st_dev = 12345,
        .mode = 0o100644,
        .path_len = @intCast(orig_path.len),
    };

    var sc_file = try dir.createFile(io, "0000000000000042.lftrash", .{});
    defer sc_file.close(io);

    _ = try trash.serializeSidecar(sc_file.handle, &hdr, orig_path);

    var pl_file = try dir.createFile(io, "0000000000000042.payload", .{});
    defer pl_file.close(io);
    try pl_file.writeStreamingAll(io, "test payload bytes for cross-language verification\n");
}
