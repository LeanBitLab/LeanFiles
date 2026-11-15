const std = @import("std");

const AndroidAbi = struct {
    jni_name: []const u8,
    ndk_triple: []const u8,
    query: std.Target.Query,
};

const android_abis = [_]AndroidAbi{
    .{
        .jni_name = "arm64-v8a",
        .ndk_triple = "aarch64-linux-android",
        .query = .{
            .cpu_arch = .aarch64,
            .os_tag = .linux,
            .abi = .android,
            .os_version_min = .{ .semver = .{ .major = 23, .minor = 0, .patch = 0 } },
        },
    },
    .{
        .jni_name = "armeabi-v7a",
        .ndk_triple = "arm-linux-androideabi",
        .query = .{
            .cpu_arch = .arm,
            .os_tag = .linux,
            .abi = .androideabi,
            .os_version_min = .{ .semver = .{ .major = 23, .minor = 0, .patch = 0 } },
        },
    },
    .{
        .jni_name = "x86_64",
        .ndk_triple = "x86_64-linux-android",
        .query = .{
            .cpu_arch = .x86_64,
            .os_tag = .linux,
            .abi = .android,
            .os_version_min = .{ .semver = .{ .major = 23, .minor = 0, .patch = 0 } },
        },
    },
};

const pinned_ndk_version = "28.0.13004108";

pub fn build(b: *std.Build) void {
    const optimize = b.standardOptimizeOption(.{});
    const ndk_root = findPinnedNdk(b.allocator) catch @panic("Android NDK 28.0.13004108 not found");
    const sysroot = b.fmt("{s}/toolchains/llvm/prebuilt/linux-x86_64/sysroot", .{ndk_root});
    const inc_dir = b.fmt("{s}/usr/include", .{sysroot});

    const wf = b.addWriteFiles();

    for (android_abis) |abi| {
        const target = b.resolveTargetQuery(abi.query);
        const crt_dir = b.fmt("{s}/usr/lib/{s}/23", .{ sysroot, abi.ndk_triple });
        const arch_inc_dir = b.fmt("{s}/{s}", .{ inc_dir, abi.ndk_triple });

        const libc_conf = b.fmt(
            \\include_dir={s}
            \\sys_include_dir={s}
            \\crt_dir={s}
            \\msvc_lib_dir=
            \\kernel32_lib_dir=
            \\gcc_dir=
            \\
        , .{ inc_dir, arch_inc_dir, crt_dir });

        const libc_file = wf.add(b.fmt("libc_{s}.conf", .{abi.jni_name}), libc_conf);

        const lib = b.addSharedLibrary(.{
            .name = "lfcore",
            .root_source_file = b.path("core/src/root.zig"),
            .target = target,
            .optimize = optimize,
            .strip = false,
            .pic = true,
        });

        // Mandatory 16 KB ELF alignment and reproducible build ID removal (UQ-003).
        lib.link_z_max_page_size = 16384;
        lib.build_id = .none;
        lib.version_script = b.path("core/lfcore.version");
        lib.setLibCFile(libc_file);
        lib.linkLibC();
        lib.addIncludePath(.{ .cwd_relative = inc_dir });
        lib.addLibraryPath(.{ .cwd_relative = crt_dir });
        lib.linkSystemLibrary("log");
        lib.linkSystemLibrary("android");
        lib.forceUndefinedSymbol("JNI_OnLoad");
        lib.forceUndefinedSymbol("Java_org_leanbitlab_files2_generated_NativeBridge_nativeInit");
        lib.forceUndefinedSymbol("Java_org_leanbitlab_files2_generated_NativeBridge_nativeSubmit");
        lib.forceUndefinedSymbol("Java_org_leanbitlab_files2_generated_NativeBridge_nativeRelease");
        lib.forceUndefinedSymbol("Java_org_leanbitlab_files2_generated_NativeBridge_nativeHostComplete");

        // Keep unstripped binary in zig-out/symbols/<abi>/liblfcore.so for tombstones.
        const install_sym = b.addInstallFile(
            lib.getEmittedBin(),
            b.fmt("symbols/{s}/liblfcore.so", .{abi.jni_name}),
        );
        b.getInstallStep().dependOn(&install_sym.step);

        // Emit stripped .so into app/src/main/jniLibs/<abi>/liblfcore.so for packaging.
        const stripped = lib.addObjCopy(.{ .strip = .debug_and_symbols });
        const copy_jni = b.addInstallFileWithDir(
            stripped.getOutput(),
            .{ .custom = "../app/src/main/jniLibs" },
            b.fmt("{s}/liblfcore.so", .{abi.jni_name}),
        );
        b.getInstallStep().dependOn(&copy_jni.step);
    }

    const codegen_exe = b.addExecutable(.{
        .name = "codegen",
        .root_source_file = b.path("codegen/main.zig"),
        .target = b.graph.host,
        .optimize = .Debug,
    });
    const run_codegen = b.addRunArtifact(codegen_exe);
    const codegen_step = b.step("codegen", "Generate Zig, Kotlin, docs, and MANIFEST.json from spec/*.json");
    codegen_step.dependOn(&run_codegen.step);

    const fixtures_exe = b.addExecutable(.{
        .name = "gen_fixtures",
        .root_source_file = b.path("core/src/gen_fixtures.zig"),
        .target = b.graph.host,
        .optimize = .Debug,
    });
    const run_fixtures = b.addRunArtifact(fixtures_exe);
    const fixtures_step = b.step("gen-fixtures", "Regenerate binary test fixtures via production sidecar writer");
    fixtures_step.dependOn(&run_fixtures.step);

    const host_tests = b.addTest(.{
        .root_source_file = b.path("core/src/root.zig"),
        .target = b.graph.host,
        .optimize = optimize,
    });
    const host_ndk_inc = b.fmt("{s}/usr/include", .{sysroot});
    host_tests.addIncludePath(.{ .cwd_relative = host_ndk_inc });
    const run_host_tests = b.addRunArtifact(host_tests);

    const codegen_tests = b.addTest(.{
        .root_source_file = b.path("codegen/main.zig"),
        .target = b.graph.host,
        .optimize = .Debug,
    });
    const run_codegen_tests = b.addRunArtifact(codegen_tests);

    const release_tests = b.addTest(.{
        .root_source_file = b.path("core/src/root.zig"),
        .target = b.graph.host,
        .optimize = .ReleaseFast,
    });
    release_tests.addIncludePath(.{ .cwd_relative = host_ndk_inc });
    const run_release_tests = b.addRunArtifact(release_tests);

    const test_step = b.step("test", "Run native and codegen unit tests on host");
    test_step.dependOn(&run_host_tests.step);
    test_step.dependOn(&run_codegen_tests.step);
    test_step.dependOn(&run_release_tests.step);
}

fn findPinnedNdk(allocator: std.mem.Allocator) ![]const u8 {
    if (std.process.getEnvVarOwned(allocator, "ANDROID_NDK_HOME")) |path| return path else |_| {}
    const android_home = std.process.getEnvVarOwned(allocator, "ANDROID_HOME") catch
        try allocator.dupe(u8, "/home/user/Android/Sdk");
    defer allocator.free(android_home);
    return std.fs.path.join(allocator, &.{ android_home, "ndk", pinned_ndk_version });
}
