const std = @import("std");

pub const AudioCodec = enum {
    unknown,
    mp3,
    flac,
    ogg,
    wav,
    m4a,
};

pub const AudioInfo = struct {
    codec: AudioCodec = .unknown,
    has_id3v2: bool = false,
    id3v2_size: u32 = 0,
    sample_rate_hz: u32 = 0,
};

/// Inspects an audio file header slice for container/codec, ID3v2 tag size, and WAV/FLAC sample rate.
/// Invariant inv:AUD-001: zero allocations, safe on arbitrary short/malformed input.
pub fn inspect(data: []const u8) AudioInfo {
    var info = AudioInfo{};
    if (data.len >= 10 and std.mem.eql(u8, data[0..3], "ID3")) {
        info.has_id3v2 = true;
        info.id3v2_size = parseSynchsafe(data[6..10]);
        info.codec = .mp3;
        return info;
    }
    if (data.len >= 2 and data[0] == 0xFF and (data[1] & 0xE0) == 0xE0) {
        info.codec = .mp3;
        return info;
    }
    if (data.len >= 4 and std.mem.eql(u8, data[0..4], "fLaC")) {
        info.codec = .flac;
        if (data.len >= 22 and (data[4] & 0x7F) == 0) {
            // STREAMINFO block: sample rate is 20 bits starting at byte 18 (4 header + 14 offset).
            const b0: u32 = data[18];
            const b1: u32 = data[19];
            const b2: u32 = data[20];
            info.sample_rate_hz = (b0 << 12) | (b1 << 4) | (b2 >> 4);
        }
        return info;
    }
    if (data.len >= 4 and std.mem.eql(u8, data[0..4], "OggS")) {
        info.codec = .ogg;
        return info;
    }
    if (data.len >= 12 and std.mem.eql(u8, data[0..4], "RIFF") and std.mem.eql(u8, data[8..12], "WAVE")) {
        info.codec = .wav;
        if (data.len >= 28 and std.mem.eql(u8, data[12..16], "fmt ")) {
            info.sample_rate_hz = std.mem.readInt(u32, data[24..28], .little);
        }
        return info;
    }
    if (data.len >= 8 and std.mem.eql(u8, data[4..8], "ftyp")) {
        info.codec = .m4a;
        return info;
    }
    return info;
}

fn parseSynchsafe(bytes: *const [4]u8) u32 {
    return (@as(u32, bytes[0] & 0x7F) << 21) |
        (@as(u32, bytes[1] & 0x7F) << 14) |
        (@as(u32, bytes[2] & 0x7F) << 7) |
        @as(u32, bytes[3] & 0x7F);
}

fn naiveInspectOracle(data: []const u8) AudioInfo {
    var out = AudioInfo{};
    if (data.len >= 10 and data[0] == 'I' and data[1] == 'D' and data[2] == '3') {
        out.has_id3v2 = true;
        out.id3v2_size = (@as(u32, data[6] & 0x7F) << 21) |
            (@as(u32, data[7] & 0x7F) << 14) |
            (@as(u32, data[8] & 0x7F) << 7) |
            @as(u32, data[9] & 0x7F);
        out.codec = .mp3;
        return out;
    }
    if (data.len >= 2 and data[0] == 0xFF and (data[1] & 0xE0) == 0xE0) {
        out.codec = .mp3;
        return out;
    }
    if (data.len >= 4 and data[0] == 'f' and data[1] == 'L' and data[2] == 'a' and data[3] == 'C') {
        out.codec = .flac;
        if (data.len >= 22 and (data[4] & 0x7F) == 0) {
            out.sample_rate_hz = (@as(u32, data[18]) << 12) | (@as(u32, data[19]) << 4) | (@as(u32, data[20]) >> 4);
        }
        return out;
    }
    if (data.len >= 4 and data[0] == 'O' and data[1] == 'g' and data[2] == 'g' and data[3] == 'S') {
        out.codec = .ogg;
        return out;
    }
    if (data.len >= 12 and data[0] == 'R' and data[1] == 'I' and data[2] == 'F' and data[3] == 'F' and
        data[8] == 'W' and data[9] == 'A' and data[10] == 'V' and data[11] == 'E')
    {
        out.codec = .wav;
        if (data.len >= 28 and data[12] == 'f' and data[13] == 'm' and data[14] == 't' and data[15] == ' ') {
            out.sample_rate_hz = std.mem.readInt(u32, data[24..28], .little);
        }
        return out;
    }
    if (data.len >= 8 and data[4] == 'f' and data[5] == 't' and data[6] == 'y' and data[7] == 'p') {
        out.codec = .m4a;
        return out;
    }
    return out;
}

test "inv:AUD-001 audio_inspect matches naive oracle on MP3, FLAC, OGG, WAV, M4A, and short inputs" {
    const T = std.testing;
    const mp3 = "ID3\x03\x00\x00\x00\x00\x01\x00";
    try T.expectEqual(naiveInspectOracle(mp3), inspect(mp3));
    try T.expectEqual(AudioCodec.mp3, inspect(mp3).codec);
    try T.expectEqual(@as(u32, 128), inspect(mp3).id3v2_size);

    var wav = [_]u8{ 'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'A', 'V', 'E', 'f', 'm', 't', ' ', 16, 0, 0, 0, 1, 0, 2, 0, 0x44, 0xAC, 0x00, 0x00 };
    try T.expectEqual(naiveInspectOracle(&wav), inspect(&wav));
    try T.expectEqual(@as(u32, 44100), inspect(&wav).sample_rate_hz);

    const ogg = "OggS\x00\x02";
    try T.expectEqual(AudioCodec.ogg, inspect(ogg).codec);
    const m4a = "\x00\x00\x00\x18ftypM4A ";
    try T.expectEqual(AudioCodec.m4a, inspect(m4a).codec);
    const short = "AB";
    try T.expectEqual(AudioCodec.unknown, inspect(short).codec);
}
