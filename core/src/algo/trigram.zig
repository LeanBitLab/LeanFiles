const std = @import("std");

pub inline fn toLower(c: u8) u8 {
    return if (c >= 'A' and c <= 'Z') c + 32 else c;
}

pub inline fn packTrigram(c0: u8, c1: u8, c2: u8) u32 {
    return (@as(u32, toLower(c0)) << 16) | (@as(u32, toLower(c1)) << 8) | @as(u32, toLower(c2));
}

/// Compute 64-bit Bloom filter bitmask over all 3-grams in text (Kernel #4).
pub fn computeBloom(text: []const u8) u64 {
    if (text.len < 3) return 0;
    var bloom: u64 = 0;
    var i: usize = 0;
    while (i + 2 < text.len) : (i += 1) {
        const tri = packTrigram(text[i], text[i + 1], text[i + 2]);
        const bit: u6 = @truncate(std.hash.Wyhash.hash(0x517cc1b727220a95, std.mem.asBytes(&tri)));
        bloom |= (@as(u64, 1) << bit);
    }
    return bloom;
}

/// Sound prefilter check: every query bit must be present in candidate (0 false negatives).
pub inline fn bloomQuickReject(query_bloom: u64, cand_bloom: u64) bool {
    return (query_bloom & ~cand_bloom) != 0;
}

/// Case-insensitive substring match with Bloom prefilter acceleration.
pub fn matchesQuery(text: []const u8, query: []const u8, cand_bloom: u64, query_bloom: u64) bool {
    if (query.len == 0) return true;
    if (text.len < query.len) return false;
    if (query.len >= 3 and bloomQuickReject(query_bloom, cand_bloom)) return false;
    var i: usize = 0;
    const max = text.len - query.len;
    while (i <= max) : (i += 1) {
        var match = true;
        for (query, 0..) |qc, qidx| {
            if (toLower(text[i + qidx]) != toLower(qc)) {
                match = false;
                break;
            }
        }
        if (match) return true;
    }
    return false;
}

fn naiveContainsCaseInsensitive(text: []const u8, query: []const u8) bool {
    if (query.len == 0) return true;
    if (text.len < query.len) return false;
    var i: usize = 0;
    while (i + query.len <= text.len) : (i += 1) {
        var m = true;
        for (query, 0..) |qc, qi| {
            if (toLower(text[i + qi]) != toLower(qc)) {
                m = false;
                break;
            }
        }
        if (m) return true;
    }
    return false;
}

test "oracle_linear_substring 10k random strings and queries" {
    var prng = std.Random.DefaultPrng.init(0x1337c0de);
    const rng = prng.random();
    const alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-.";

    var text_buf: [128]u8 = undefined;
    var query_buf: [16]u8 = undefined;

    var iter: usize = 0;
    while (iter < 10_000) : (iter += 1) {
        const t_len = rng.intRangeAtMost(usize, 1, 64);
        for (0..t_len) |i| text_buf[i] = alphabet[rng.intRangeLessThan(usize, 0, alphabet.len)];
        const text = text_buf[0..t_len];

        const q_len = rng.intRangeAtMost(usize, 1, 6);
        for (0..q_len) |i| query_buf[i] = alphabet[rng.intRangeLessThan(usize, 0, alphabet.len)];
        const query = query_buf[0..q_len];

        const cand_bloom = computeBloom(text);
        const query_bloom = computeBloom(query);

        const naive = naiveContainsCaseInsensitive(text, query);
        const optimized = matchesQuery(text, query, cand_bloom, query_bloom);

        try std.testing.expectEqual(naive, optimized);
    }
}
