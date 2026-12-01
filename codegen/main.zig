const std = @import("std");

const SpecFiles = [_][]const u8{
    "spec/budgets.json",
    "spec/capabilities.json",
    "spec/entities.json",
    "spec/errors.json",
    "spec/jni.json",
    "spec/ops.json",
};

const JniMethod = struct {
    name: []const u8,
    descriptor: []const u8,
    kotlin_decl: ?[]const u8 = null,
    is_static: bool = false,
    is_native: bool = false,
    annotation: ?[]const u8 = null,
};

const JniInterface = struct {
    name: []const u8,
    methods: []const JniMethod,
};

const JniClass = struct {
    name: []const u8,
    is_interface: ?bool = false,
    implements: ?[]const u8 = null,
    methods: []const JniMethod,
};

const JniLookup = struct {
    type: []const u8,
    owner: []const u8,
    name: []const u8,
    descriptor: []const u8,
    is_static: bool = false,
};

const JniSpec = struct {
    version: u32,
    keep_attributes: []const []const u8,
    keep_packages: []const []const u8,
    interfaces: []const JniInterface,
    classes: []const JniClass,
    native_lookups: []const JniLookup,
};

const ErrorsSpec = struct {
    version: u32,
    codes: []const struct { name: []const u8, code: i32, description: []const u8 },
};

const OpsSpec = struct {
    version: u32,
    invariants: []const []const u8,
    ops: []const struct {
        id: []const u8,
        opcode: u32,
        args: []const u8,
        result: []const u8,
        errors: []const []const u8,
        invariants: []const []const u8,
        cancel_ms_max: u32,
    },
};

const EntitiesSpec = struct {
    version: u32,
    constants: struct {
        REQ_ARENA_BYTES: u32,
        RESP_REGION_BYTES: u32,
        RING_SLOTS: u32,
        MAX_IN_FLIGHT: u32,
        HOST_TLS_CHUNK_BYTES: u32,
        SNAPSHOT_HEADER_VERSION: u32,
        SNAPSHOT_HEADER_BYTES: u32,
    },
    entry_flags: []const struct { name: []const u8, bit: u5 },
    structs: []const struct {
        name: []const u8,
        size_bytes: u32,
        fields: []const struct { name: []const u8, type: []const u8 },
    },
};

const CapabilitiesSpec = struct {
    version: u32,
    min_sdk: u32,
    compile_sdk: u32,
    target_sdk: u32,
    preview_sdk: u32,
    features: []const struct { name: []const u8, min_api: u32, note: []const u8 },
    permissions: struct {
        MANAGE_EXTERNAL_STORAGE: []const u8,
    },
};

const BudgetsSpec = struct {
    version: u32,
    phase0: struct { apk_bytes_max: u64, dex_methods_max: u64, arm64_so_bytes_max: u64 },
    release_1_0: struct {
        apk_bytes_max: u64,
        dex_methods_max: u64,
        arm64_so_bytes_max: u64,
        cold_ttid_mid_ms: u32,
        cold_ttid_api23_ms: u32,
        dir_10k_first_paint_ms: u32,
        dir_10k_sorted_ms: u32,
        scroll_p95_ms: u32,
        jank_pct_max: f64,
        pss_100k_mb_max: u32,
        scroll_gc_count_max: u32,
        cancel_latency_ms_max: u32,
        idle_wakeups_max: u32,
        fuzzy_search_1m_p95_ms: u32,
    },
};

/// Build tool: single-threaded blocking I/O is all it needs.
const io = std.Io.Threaded.global_single_threaded.io();

pub fn main() !void {
    var arena_impl = std.heap.ArenaAllocator.init(std.heap.page_allocator);
    defer arena_impl.deinit();
    const alloc = arena_impl.allocator();

    const spec_hash = try computeSpecHash(alloc);
    const errors_spec = try parseSpec(ErrorsSpec, alloc, "spec/errors.json");
    const ops_spec = try parseSpec(OpsSpec, alloc, "spec/ops.json");
    const entities_spec = try parseSpec(EntitiesSpec, alloc, "spec/entities.json");
    const caps_spec = try parseSpec(CapabilitiesSpec, alloc, "spec/capabilities.json");
    const budgets_spec = try parseSpec(BudgetsSpec, alloc, "spec/budgets.json");
    const jni_spec = try parseSpec(JniSpec, alloc, "spec/jni.json");

    try emitProtoZig(alloc, spec_hash, errors_spec, ops_spec, entities_spec);
    try emitErrorsKt(alloc, spec_hash, errors_spec);
    try emitCapabilitiesKt(alloc, spec_hash, caps_spec);
    try emitNativeBridgeKt(alloc, spec_hash, ops_spec, entities_spec, jni_spec);
    try emitProguardRules(alloc, spec_hash, jni_spec);
    try emitApiMd(alloc, spec_hash, errors_spec, ops_spec, entities_spec, caps_spec, budgets_spec);
    try emitManifest(alloc, spec_hash, errors_spec, ops_spec, budgets_spec);
}

fn computeSpecHash(alloc: std.mem.Allocator) ![64]u8 {
    var hasher = std.crypto.hash.sha2.Sha256.init(.{});
    for (SpecFiles) |path| {
        const bytes = try std.Io.Dir.cwd().readFileAlloc(io, path, alloc, .limited(1024 * 1024));
        hasher.update(path);
        hasher.update("\n");
        hasher.update(bytes);
    }
    var digest: [32]u8 = undefined;
    hasher.final(&digest);
    return std.fmt.bytesToHex(digest, .lower);
}

fn parseSpec(comptime T: type, alloc: std.mem.Allocator, path: []const u8) !T {
    const bytes = try std.Io.Dir.cwd().readFileAlloc(io, path, alloc, .limited(1024 * 1024));
    const parsed = try std.json.parseFromSlice(T, alloc, bytes, .{});
    return parsed.value;
}

fn writeGeneratedFile(path: []const u8, content: []const u8) !void {
    if (std.fs.path.dirname(path)) |dir| {
        try std.Io.Dir.cwd().createDirPath(io, dir);
    }
    try std.Io.Dir.cwd().writeFile(io, .{ .sub_path = path, .data = content });
}

fn opConstName(alloc: std.mem.Allocator, id: []const u8) ![]const u8 {
    const raw = if (std.mem.startsWith(u8, id, "ops.")) id[4..] else id;
    const out = try alloc.alloc(u8, raw.len);
    for (raw, 0..) |ch, i| {
        out[i] = std.ascii.toUpper(ch);
    }
    return out;
}

fn emitProtoZig(
    alloc: std.mem.Allocator,
    hash: [64]u8,
    errors_spec: ErrorsSpec,
    ops_spec: OpsSpec,
    entities_spec: EntitiesSpec,
) !void {
    var buf: std.Io.Writer.Allocating = .init(alloc);
    const w = &buf.writer;
    try w.print("// @generated spec-hash:{s} DO NOT EDIT\nconst std = @import(\"std\");\n\n", .{hash});
    const c = entities_spec.constants;
    try w.print(
        \\pub const REQ_ARENA_BYTES: usize = {d};
        \\pub const RESP_REGION_BYTES: usize = {d};
        \\pub const RING_SLOTS: usize = {d};
        \\pub const MAX_IN_FLIGHT: usize = {d};
        \\pub const HOST_TLS_CHUNK_BYTES: usize = {d};
        \\pub const SNAPSHOT_HEADER_VERSION: u32 = {d};
        \\pub const SNAPSHOT_HEADER_BYTES: usize = {d};
        \\
        \\
    , .{
        c.REQ_ARENA_BYTES,
        c.RESP_REGION_BYTES,
        c.RING_SLOTS,
        c.MAX_IN_FLIGHT,
        c.HOST_TLS_CHUNK_BYTES,
        c.SNAPSHOT_HEADER_VERSION,
        c.SNAPSHOT_HEADER_BYTES,
    });

    try w.writeAll("pub const OpCode = enum(u32) {\n");
    for (ops_spec.ops) |op| {
        const name = if (std.mem.startsWith(u8, op.id, "ops.")) op.id[4..] else op.id;
        try w.print("    {s} = {d},\n", .{ name, op.opcode });
    }
    try w.writeAll("};\n\npub const ErrorCode = enum(i32) {\n");
    for (errors_spec.codes) |err| {
        try w.print("    {s} = {d},\n", .{ err.name, err.code });
    }
    try w.writeAll("};\n\npub const EntryFlags = struct {\n");
    for (entities_spec.entry_flags) |flag| {
        try w.print("    pub const {s}: u32 = @as(u32, 1) << {d};\n", .{ flag.name, flag.bit });
    }
    try w.writeAll("};\n\n");
    for (entities_spec.structs) |st| {
        try w.print("pub const {s} = extern struct {{\n", .{st.name});
        for (st.fields) |f| {
            try w.print("    {s}: {s},\n", .{ f.name, f.type });
        }
        try w.print(
            "}};\ncomptime {{\n    if (@sizeOf({s}) != {d}) @compileError(\"size mismatch\");\n}}\n\n",
            .{ st.name, st.size_bytes },
        );
    }
    try writeGeneratedFile("core/src/generated/proto.zig", buf.written());
}

fn emitErrorsKt(alloc: std.mem.Allocator, hash: [64]u8, errors_spec: ErrorsSpec) !void {
    var buf: std.Io.Writer.Allocating = .init(alloc);
    const w = &buf.writer;
    try w.print("// @generated spec-hash:{s} DO NOT EDIT\npackage org.leanbitlab.files2.generated\n\nobject Errors {{\n", .{hash});
    for (errors_spec.codes) |err| {
        try w.print("    const val {s}: Int = {d}\n", .{ err.name, err.code });
    }
    try w.writeAll("\n    fun nameOf(code: Int): String = when (code) {\n");
    for (errors_spec.codes) |err| {
        try w.print("        {s} -> \"{s}\"\n", .{ err.name, err.name });
    }
    try w.writeAll("        else -> \"ERR_UNKNOWN($code)\"\n    }\n}\n");
    try writeGeneratedFile("app/src/main/kotlin/org/leanbitlab/files2/generated/Errors.kt", buf.written());
}

fn emitCapabilitiesKt(alloc: std.mem.Allocator, hash: [64]u8, caps: CapabilitiesSpec) !void {
    var buf: std.Io.Writer.Allocating = .init(alloc);
    const w = &buf.writer;
    try w.print(
        \\// @generated spec-hash:{s} DO NOT EDIT
        \\package org.leanbitlab.files2.generated
        \\
        \\import android.os.Build
        \\
        \\enum class StorageMode {{ ALL_FILES, SAF_TREE, APP_SCOPED }}
        \\
        \\object Capabilities {{
        \\    const val MIN_SDK: Int = {d}
        \\    const val COMPILE_SDK: Int = {d}
        \\    const val TARGET_SDK: Int = {d}
        \\    const val PREVIEW_SDK: Int = {d}
        \\    const val PERMISSION_MANAGE_EXTERNAL_STORAGE: String = "{s}"
        \\
        \\    fun sdkIntFull(): Int =
        \\        if (Build.VERSION.SDK_INT >= 36) Build.VERSION.SDK_INT_FULL else Build.VERSION.SDK_INT * 100000
        \\
        \\
    , .{
        hash,
        caps.min_sdk,
        caps.compile_sdk,
        caps.target_sdk,
        caps.preview_sdk,
        caps.permissions.MANAGE_EXTERNAL_STORAGE,
    });
    for (caps.features) |feat| {
        try w.print("    fun {s}(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk >= {d}\n", .{ feat.name, feat.min_api });
    }
    try w.writeAll("}\n");
    try writeGeneratedFile("app/src/main/kotlin/org/leanbitlab/files2/generated/Capabilities.kt", buf.written());
}

fn emitNativeBridgeKt(alloc: std.mem.Allocator, hash: [64]u8, ops_spec: OpsSpec, entities_spec: EntitiesSpec, jni_spec: JniSpec) !void {
    var buf: std.Io.Writer.Allocating = .init(alloc);
    const w = &buf.writer;
    const c = entities_spec.constants;
    try w.print(
        \\// @generated spec-hash:{s} DO NOT EDIT
        \\package org.leanbitlab.files2.generated
        \\
        \\import dalvik.annotation.optimization.CriticalNative
        \\import java.nio.ByteBuffer
        \\
        \\
    , .{hash});

    for (jni_spec.interfaces) |iface| {
        const simple_name = if (std.mem.lastIndexOfScalar(u8, iface.name, '.')) |idx| iface.name[idx + 1 ..] else iface.name;
        try w.print("interface {s} {{\n", .{simple_name});
        for (iface.methods) |m| {
            if (m.kotlin_decl) |decl| {
                try w.print("    {s}\n", .{decl});
            }
        }
        try w.writeAll("}\n\n");
    }

    try w.print(
        \\object BridgeConstants {{
        \\    const val REQ_ARENA_BYTES: Int = {d}
        \\    const val RESP_REGION_BYTES: Int = {d}
        \\    const val RING_SLOTS: Int = {d}
        \\    const val MAX_IN_FLIGHT: Int = {d}
        \\    const val SNAPSHOT_HEADER_VERSION: Int = {d}
        \\    const val SNAPSHOT_HEADER_BYTES: Int = {d}
        \\}}
        \\
        \\object OpCode {{
        \\
    , .{
        c.REQ_ARENA_BYTES,
        c.RESP_REGION_BYTES,
        c.RING_SLOTS,
        c.MAX_IN_FLIGHT,
        c.SNAPSHOT_HEADER_VERSION,
        c.SNAPSHOT_HEADER_BYTES,
    });
    for (ops_spec.ops) |op| {
        const cname = try opConstName(alloc, op.id);
        try w.print("    const val {s}: Int = {d}\n", .{ cname, op.opcode });
    }
    try w.writeAll(
        \\}
        \\
        \\class NativeBridge {
        \\    external fun nativeInit(
        \\        reqArena: ByteBuffer,
        \\        respRegion: ByteBuffer,
        \\        wakeupPipeWriteFd: Int,
        \\        hostCallbackObj: HostBridge,
        \\        headerVersion: Int,
        \\        headerBytes: Int,
        \\    ): Long
        \\
        \\    external fun nativeHostComplete(callId: Long, status: Int, len: Int)
        \\
        \\    companion object {
        \\        init {
        \\            System.loadLibrary("lfcore")
        \\        }
        \\
        \\        @JvmStatic
        \\        @CriticalNative
        \\        external fun nativeSubmit(len: Int): Long
        \\
        \\        @JvmStatic
        \\        @CriticalNative
        \\        external fun nativeRelease(reqId: Long)
        \\
        \\        @JvmStatic
        \\        @CriticalNative
        \\        external fun nativeCancel(reqId: Long): Boolean
        \\    }
        \\}
        \\
    );
    try writeGeneratedFile("app/src/main/kotlin/org/leanbitlab/files2/generated/NativeBridge.kt", buf.written());
}

fn formatProguardRules(w: anytype, hash: []const u8, jni_spec: JniSpec) !void {
    try w.print(
        \\# @generated spec-hash:{s} DO NOT EDIT
        \\# ProGuard / R8 keep rules derived from spec/jni.json
        \\
        \\
    , .{hash});

    for (jni_spec.keep_attributes) |attr| {
        try w.print("-keepattributes {s}\n", .{attr});
    }
    for (jni_spec.keep_packages) |pkg| {
        try w.print("-keep class {s} {{ *; }}\n", .{pkg});
        try w.print("-keep @interface {s}\n", .{pkg});
    }

    try w.writeAll("\n# Boundary interfaces and implementations\n");
    for (jni_spec.interfaces) |iface| {
        try w.print("-keep interface {s} {{\n    *;\n}}\n\n", .{iface.name});
        try w.print("-keep class * implements {s} {{\n", .{iface.name});
        for (iface.methods) |m| {
            try w.print("    *** {s}(...);\n", .{m.name});
        }
        try w.writeAll("}\n\n");
    }

    try w.writeAll("# Boundary classes and JNI entry points\n");
    for (jni_spec.classes) |cls| {
        try w.print("-keep class {s} {{\n", .{cls.name});
        for (cls.methods) |m| {
            try w.print("    *** {s}(...);\n", .{m.name});
        }
        try w.writeAll("}\n\n");
        if (std.mem.endsWith(u8, cls.name, "NativeBridge")) {
            try w.print("-keep class {s}$Companion {{\n    *;\n}}\n\n", .{cls.name});
        }
    }

    try w.writeAll(
        \\# Native methods preservation across any class
        \\-keepclasseswithmembers,includedescriptorclasses class * {
        \\    native <methods>;
        \\}
        \\
    );
}

fn emitProguardRules(alloc: std.mem.Allocator, hash: [64]u8, jni_spec: JniSpec) !void {
    var buf: std.Io.Writer.Allocating = .init(alloc);
    try formatProguardRules(&buf.writer, &hash, jni_spec);
    try writeGeneratedFile("app/proguard-rules-generated.pro", buf.written());
}

fn emitApiMd(
    alloc: std.mem.Allocator,
    hash: [64]u8,
    errors_spec: ErrorsSpec,
    ops_spec: OpsSpec,
    entities_spec: EntitiesSpec,
    caps: CapabilitiesSpec,
    budgets: BudgetsSpec,
) !void {
    var buf: std.Io.Writer.Allocating = .init(alloc);
    const w = &buf.writer;
    try w.print("<!-- @generated spec-hash:{s} DO NOT EDIT -->\n# LeanFiles2 Generated Bridge & Spec API\n\n", .{hash});
    try w.writeAll("## Operations\n\n| Op ID | Opcode | Cancel Max | Invariants |\n|---|---|---|---|\n");
    for (ops_spec.ops) |op| {
        try w.print("| `{s}` | `{d}` | `{d} ms` | ", .{ op.id, op.opcode, op.cancel_ms_max });
        for (op.invariants, 0..) |inv, idx| {
            if (idx > 0) try w.writeAll(", ");
            try w.print("`{s}`", .{inv});
        }
        try w.writeAll(" |\n");
    }
    try w.writeAll("\n## Errors\n\n| Name | Code | Description |\n|---|---|---|\n");
    for (errors_spec.codes) |err| {
        try w.print("| `{s}` | `{d}` | {s} |\n", .{ err.name, err.code, err.description });
    }
    try w.print(
        "\n## Budgets & Capabilities\n\n- Phase 0: APK `< {d}` B, Dex `< {d}`, arm64 `.so <= {d}` B\n- Arena: Req `{d}` B, Resp `{d}` B, Ring `{d}` slots\n- SDK: min `{d}`, compile/target `{d}`, preview `{d}`\n",
        .{
            budgets.phase0.apk_bytes_max,
            budgets.phase0.dex_methods_max,
            budgets.phase0.arm64_so_bytes_max,
            entities_spec.constants.REQ_ARENA_BYTES,
            entities_spec.constants.RESP_REGION_BYTES,
            entities_spec.constants.RING_SLOTS,
            caps.min_sdk,
            caps.compile_sdk,
            caps.preview_sdk,
        },
    );
    try writeGeneratedFile("docs/api.md", buf.written());
}

fn emitManifest(alloc: std.mem.Allocator, hash: [64]u8, errors_spec: ErrorsSpec, ops_spec: OpsSpec, budgets: BudgetsSpec) !void {
    var buf: std.Io.Writer.Allocating = .init(alloc);
    const w = &buf.writer;
    try w.print(
        \\{{
        \\  "generated": true,
        \\  "spec_hash": "{s}",
        \\  "specs": ["spec/budgets.json", "spec/capabilities.json", "spec/entities.json", "spec/errors.json", "spec/jni.json", "spec/ops.json"],
        \\  "generated_files": [
        \\    "core/src/generated/proto.zig",
        \\    "app/src/main/kotlin/org/leanbitlab/files2/generated/Errors.kt",
        \\    "app/src/main/kotlin/org/leanbitlab/files2/generated/Capabilities.kt",
        \\    "app/src/main/kotlin/org/leanbitlab/files2/generated/NativeBridge.kt",
        \\    "app/proguard-rules-generated.pro",
        \\    "docs/api.md",
        \\    "MANIFEST.json"
        \\  ],
        \\  "op_count": {d},
        \\  "error_count": {d},
        \\  "invariant_count": {d},
        \\  "phase0_budgets": {{ "apk_bytes_max": {d}, "dex_methods_max": {d}, "arm64_so_bytes_max": {d} }}
        \\}}
        \\
    , .{
        hash,
        ops_spec.ops.len,
        errors_spec.codes.len,
        ops_spec.invariants.len,
        budgets.phase0.apk_bytes_max,
        budgets.phase0.dex_methods_max,
        budgets.phase0.arm64_so_bytes_max,
    });
    try writeGeneratedFile("MANIFEST.json", buf.written());
}

test "spec hash and json specs parse cleanly" {
    var arena_impl = std.heap.ArenaAllocator.init(std.testing.allocator);
    defer arena_impl.deinit();
    const alloc = arena_impl.allocator();
    const h1 = try computeSpecHash(alloc);
    const h2 = try computeSpecHash(alloc);
    try std.testing.expectEqualSlices(u8, &h1, &h2);
    const errs = try parseSpec(ErrorsSpec, alloc, "spec/errors.json");
    try std.testing.expectEqual(@as(i32, 0), errs.codes[0].code);
    const jni = try parseSpec(JniSpec, alloc, "spec/jni.json");
    try std.testing.expect(jni.interfaces.len > 0);
}

test "codegen keep rules match jni spec" {
    var arena_impl = std.heap.ArenaAllocator.init(std.testing.allocator);
    defer arena_impl.deinit();
    const alloc = arena_impl.allocator();
    const jni = try parseSpec(JniSpec, alloc, "spec/jni.json");

    var buf: std.Io.Writer.Allocating = .init(alloc);
    try formatProguardRules(&buf.writer, "test-hash", jni);
    const rules = buf.written();

    for (jni.interfaces) |iface| {
        try std.testing.expect(std.mem.indexOf(u8, rules, iface.name) != null);
        for (iface.methods) |m| {
            try std.testing.expect(std.mem.indexOf(u8, rules, m.name) != null);
        }
    }

    for (jni.classes) |cls| {
        try std.testing.expect(std.mem.indexOf(u8, rules, cls.name) != null);
        for (cls.methods) |m| {
            try std.testing.expect(std.mem.indexOf(u8, rules, m.name) != null);
        }
    }
}
