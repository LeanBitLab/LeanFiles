const std = @import("std");
const platform = @import("../platform/probe.zig");

pub noinline fn validateAndResolvePath(
    dest_root: []const u8,
    entry_name: []const u8,
    out_buf: []u8,
) platform.CoreError![]const u8 {
    // 1. Check for null byte injection
    if (std.mem.indexOfScalar(u8, entry_name, 0) != null) {
        return error.ERR_ZIP_SLIP;
    }

    // 2. Reject absolute paths (POSIX or Windows UNC)
    if (entry_name.len > 0 and (entry_name[0] == '/' or entry_name[0] == '\\')) {
        return error.ERR_ZIP_SLIP;
    }

    // 3. Reject Windows drive letters (e.g. C:...)
    if (entry_name.len >= 2 and std.ascii.isAlphabetic(entry_name[0]) and entry_name[1] == ':') {
        return error.ERR_ZIP_SLIP;
    }

    // 4. Normalize separators and validate traversal depth
    var depth: i32 = 0;
    var clean_buf: [std.posix.PATH_MAX]u8 = undefined;
    var clean_len: usize = 0;

    var i: usize = 0;
    while (i < entry_name.len) {
        // Find next token separated by '/' or '\'
        var end = i;
        while (end < entry_name.len and entry_name[end] != '/' and entry_name[end] != '\\') : (end += 1) {}
        const token = entry_name[i..end];
        i = end + 1;

        if (token.len == 0 or std.mem.eql(u8, token, ".")) {
            continue;
        }

        if (std.mem.eql(u8, token, "..")) {
            depth -= 1;
            if (depth < 0) {
                // Escapes root directory!
                return error.ERR_ZIP_SLIP;
            }
            // Remove last component from clean_buf
            if (clean_len > 0) {
                const prev = std.mem.lastIndexOfScalar(u8, clean_buf[0..clean_len], '/');
                clean_len = prev orelse 0;
            }
        } else {
            depth += 1;
            if (clean_len > 0 and clean_len < clean_buf.len) {
                clean_buf[clean_len] = '/';
                clean_len += 1;
            }
            if (clean_len + token.len > clean_buf.len) return error.ERR_INVALID_ARG;
            @memcpy(clean_buf[clean_len .. clean_len + token.len], token);
            clean_len += token.len;
        }
    }

    if (depth < 0) return error.ERR_ZIP_SLIP;

    // 5. Construct resolved full path
    const sep = if (std.mem.endsWith(u8, dest_root, "/")) "" else "/";
    const needed = dest_root.len + sep.len + clean_len;
    if (out_buf.len < needed) return error.ERR_INVALID_ARG;

    @memcpy(out_buf[0..dest_root.len], dest_root);
    var off = dest_root.len;
    if (sep.len > 0) {
        out_buf[off] = '/';
        off += 1;
    }
    if (clean_len > 0) {
        @memcpy(out_buf[off .. off + clean_len], clean_buf[0..clean_len]);
        off += clean_len;
    }

    const res = out_buf[0..off];
    // Final boundary assertion
    if (!std.mem.startsWith(u8, res, dest_root)) return error.ERR_ZIP_SLIP;
    return res;
}

pub fn validateSymlinkTarget(target: []const u8) platform.CoreError!void {
    if (std.mem.indexOfScalar(u8, target, 0) != null) return error.ERR_ZIP_SLIP;

    // Absolute targets are rejected: a prefix check passes `root/../..` and `root-evil`,
    // and a later entry written through the link would land outside dest_root.
    if (target.len > 0 and target[0] == '/') return error.ERR_ZIP_SLIP;

    // Relative symlink: check traversal depth
    var depth: i32 = 0;
    var i: usize = 0;
    while (i < target.len) {
        var end = i;
        while (end < target.len and target[end] != '/') : (end += 1) {}
        const token = target[i..end];
        i = end + 1;
        if (token.len == 0 or std.mem.eql(u8, token, ".")) continue;
        if (std.mem.eql(u8, token, "..")) {
            depth -= 1;
            if (depth < 0) return error.ERR_ZIP_SLIP;
        } else {
            depth += 1;
        }
    }
}

test "oracle_zip_slip_rejection" {
    const root = "/target/extracted";
    var buf: [std.posix.PATH_MAX]u8 = undefined;

    // Vector 1: relative traversal
    try std.testing.expectError(error.ERR_ZIP_SLIP, validateAndResolvePath(root, "../../../etc/passwd", &buf));

    // Vector 2: absolute path
    try std.testing.expectError(error.ERR_ZIP_SLIP, validateAndResolvePath(root, "/etc/passwd", &buf));

    // Vector 3: Windows drive letter
    try std.testing.expectError(error.ERR_ZIP_SLIP, validateAndResolvePath(root, "C:\\Windows\\System32\\config", &buf));

    // Vector 4: mixed valid/invalid traversal
    try std.testing.expectError(error.ERR_ZIP_SLIP, validateAndResolvePath(root, "foo/../../../etc/passwd", &buf));

    // Vector 5: backslash variant
    try std.testing.expectError(error.ERR_ZIP_SLIP, validateAndResolvePath(root, "foo\\..\\..\\..\\etc\\passwd", &buf));

    // Vector 6: symlink targeting system path
    try std.testing.expectError(error.ERR_ZIP_SLIP, validateSymlinkTarget("/data/data/com.android.settings"));

    // Vector 6b: absolute target that only looks like it is inside the root
    try std.testing.expectError(error.ERR_ZIP_SLIP, validateSymlinkTarget("/target/extracted/../../x"));
    try std.testing.expectError(error.ERR_ZIP_SLIP, validateSymlinkTarget("/target/extracted-evil/x"));
    try std.testing.expectError(error.ERR_ZIP_SLIP, validateSymlinkTarget("/target/extracted/sub"));
    try validateSymlinkTarget("sub/file.txt");

    // Vector 7: null byte injection
    try std.testing.expectError(error.ERR_ZIP_SLIP, validateAndResolvePath(root, "foo\x00.txt", &buf));

    // Valid paths succeed
    const valid1 = try validateAndResolvePath(root, "sub/file.txt", &buf);
    try std.testing.expectEqualStrings("/target/extracted/sub/file.txt", valid1);

    const valid2 = try validateAndResolvePath(root, "foo/bar/../baz.txt", &buf);
    try std.testing.expectEqualStrings("/target/extracted/foo/baz.txt", valid2);
}
