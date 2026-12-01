const std = @import("std");

pub const SLOTS = 64;

/// Maps each slot to the request currently running in it, so another thread can cancel it without
/// the request arena. The lock stops a reused slot from receiving an older request's cancel.
pub const Gate = struct {
    running: [SLOTS]u64 = @splat(0),
    busy: std.atomic.Value(bool) = .init(false),

    fn lock(self: *Gate) void {
        while (self.busy.swap(true, .acquire)) std.atomic.spinLoopHint();
    }

    fn unlock(self: *Gate) void {
        self.busy.store(false, .release);
    }

    pub fn begin(self: *Gate, req_id: u64, flag: *std.atomic.Value(bool)) void {
        self.lock();
        defer self.unlock();
        flag.store(false, .release);
        self.running[@intCast(req_id & (SLOTS - 1))] = req_id;
    }

    pub fn end(self: *Gate, req_id: u64) void {
        self.lock();
        defer self.unlock();
        const slot: usize = @intCast(req_id & (SLOTS - 1));
        if (self.running[slot] == req_id) self.running[slot] = 0;
    }

    /// Sets the slot's flag only while `req_id` is the request running there. No allocation.
    pub fn request(self: *Gate, req_id: u64, flags: *[SLOTS]std.atomic.Value(bool)) bool {
        if (req_id == 0) return false;
        const slot: usize = @intCast(req_id & (SLOTS - 1));
        self.lock();
        defer self.unlock();
        if (self.running[slot] != req_id) return false;
        flags[slot].store(true, .release);
        return true;
    }
};

fn idleFlags() [SLOTS]std.atomic.Value(bool) {
    return @splat(.init(false));
}

test "inv:BR-002 cancel reaches a running request" {
    var gate: Gate = .{};
    var flags = idleFlags();
    const id: u64 = (7 << 6) | 3;
    gate.begin(id, &flags[3]);
    try std.testing.expect(gate.request(id, &flags));
    try std.testing.expect(flags[3].load(.acquire));
}

test "inv:BR-002 cancel ignores a finished request" {
    var gate: Gate = .{};
    var flags = idleFlags();
    const id: u64 = (7 << 6) | 3;
    gate.begin(id, &flags[3]);
    gate.end(id);
    try std.testing.expect(!gate.request(id, &flags));
    try std.testing.expect(!flags[3].load(.acquire));
    try std.testing.expect(!gate.request(0, &flags));
}

test "inv:BR-002 an old id cannot cancel the request reusing its slot" {
    var gate: Gate = .{};
    var flags = idleFlags();
    const old: u64 = (7 << 6) | 3;
    const new: u64 = (8 << 6) | 3;
    gate.begin(old, &flags[3]);
    gate.end(old);
    gate.begin(new, &flags[3]);
    try std.testing.expect(!gate.request(old, &flags));
    try std.testing.expect(!flags[3].load(.acquire));
    try std.testing.expect(gate.request(new, &flags));
}
