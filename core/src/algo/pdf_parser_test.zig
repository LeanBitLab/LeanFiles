const std = @import("std");
const pp = @import("pdf_parser.zig");

test "AC-AFIX-03 stray delimiters and deep nesting terminate" {
    inline for (.{ "[ ) ]", "[ > ]", "[ } { ]" }) |bad| try std.testing.expectEqual(bad.len, pp.skipValue(bad, 0));
    const deep: [100_000]u8 = @splat('[');
    try std.testing.expectEqual(deep.len, pp.skipValue(&deep, 0));
}

test "AUDIT-14 a string ending in a backslash stays inside the data" {
    const bad = "<< /A (x\\";
    try std.testing.expect(pp.skipBalancedDict(bad, 0) <= bad.len);
}
