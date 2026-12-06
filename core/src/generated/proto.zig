// @generated spec-hash:82bd51cfeea93c5572dc8f66f6e76a67db774db06c389d9d26575b0cf758c729 DO NOT EDIT
const std = @import("std");

pub const REQ_ARENA_BYTES: usize = 1048576;
pub const RESP_REGION_BYTES: usize = 8388608;
pub const RING_SLOTS: usize = 64;
pub const MAX_IN_FLIGHT: usize = 64;
pub const HOST_TLS_CHUNK_BYTES: usize = 262144;
pub const SNAPSHOT_HEADER_VERSION: u32 = 1;
pub const SNAPSHOT_HEADER_BYTES: usize = 56;

pub const OpCode = enum(u32) {
    echo = 1,
    list_dir = 2,
    sort_dir = 3,
    cancel = 4,
    stats = 5,
    mkdir = 6,
    rename = 7,
    delete_entry = 8,
    transfer = 9,
    search = 10,
    trash_entry = 11,
    stat = 12,
    hash = 13,
    dir_size = 14,
    archive_list = 15,
    archive_extract = 16,
    archive_create = 17,
    parse_html = 18,
    archive_extract_entry = 19,
    decrypt_pdf = 20,
};

pub const ErrorCode = enum(i32) {
    OK = 0,
    ERR_INVALID_ARG = -1,
    ERR_NOENT = -2,
    ERR_ACCES = -3,
    ERR_NOSPC = -4,
    ERR_XDEV = -5,
    ERR_EXISTS = -6,
    ERR_ROFS = -7,
    ERR_CANCELLED = -8,
    ERR_IO = -9,
    ERR_RING_FULL = -10,
    ERR_ZIP_SLIP = -11,
    ERR_SYMLINK_LOOP = -12,
    ERR_UNSUPPORTED = -13,
    ERR_SAF_INTERNING_OVERFLOW = -14,
};

pub const EntryFlags = struct {
    pub const IS_DIR: u32 = @as(u32, 1) << 0;
    pub const IS_SYMLINK: u32 = @as(u32, 1) << 1;
    pub const IS_HIDDEN: u32 = @as(u32, 1) << 2;
    pub const IS_READABLE: u32 = @as(u32, 1) << 3;
    pub const IS_WRITABLE: u32 = @as(u32, 1) << 4;
    pub const IS_EXECUTABLE: u32 = @as(u32, 1) << 5;
};

pub const CompletionEntry = extern struct {
    req_id: u64,
    status: i32,
    offset: u32,
    len: u32,
    seq: u32,
    flags: u64,
};
comptime {
    if (@sizeOf(CompletionEntry) != 32) @compileError("size mismatch");
}

pub const SnapshotHeader = extern struct {
    generation: u64,
    count: u32,
    flags: u32,
    ids_off: u32,
    perm_off: u32,
    sizes_off: u32,
    mtimes_off: u32,
    entry_flags_off: u32,
    name_off_off: u32,
    name_blob_off: u32,
    meta_off_off: u32,
    meta_blob_off: u32,
    perm_rev: u32,
};
comptime {
    if (@sizeOf(SnapshotHeader) != 56) @compileError("size mismatch");
}

