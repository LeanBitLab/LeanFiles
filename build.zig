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
    const ndk_root = findPinnedNdk(b);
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
            \\cc_dir={s}
            \\darwin_sdk_dir=
            \\
        , .{ inc_dir, arch_inc_dir, crt_dir, crt_dir });

        const libc_file = wf.add(b.fmt("libc_{s}.conf", .{abi.jni_name}), libc_conf);

        const lib = b.addLibrary(.{
            .linkage = .dynamic,
            .name = "lfcore",
            .root_module = b.createModule(.{
                .root_source_file = b.path("core/src/root.zig"),
                .target = target,
                .optimize = optimize,
                .strip = false,
                .pic = true,
                .link_libc = true,
            }),
        });
        lib.root_module.addImport("ndk_c", jniModule(b, target, optimize, inc_dir, arch_inc_dir));
        lib.link_function_sections = true;
        lib.link_data_sections = true;
        lib.link_gc_sections = true;
        // APK size: 32-bit ARM ships without unwind tables, so its native crash traces are shorter.
        if (target.result.cpu.arch == .arm) lib.root_module.unwind_tables = .none;
        lib.root_module.addImport("sevenz", sevenzModule(b, target, optimize));

        // Mandatory 16 KB ELF alignment and reproducible build ID removal (UQ-003).
        lib.link_z_max_page_size = 16384;
        lib.build_id = .none;
        lib.setVersionScript(b.path("core/lfcore.version"));
        lib.setLibCFile(libc_file);
        lib.root_module.addIncludePath(.{ .cwd_relative = inc_dir });
        lib.root_module.addLibraryPath(.{ .cwd_relative = crt_dir });
        lib.root_module.linkSystemLibrary("log", .{});
        lib.root_module.linkSystemLibrary("android", .{});
        lib.forceUndefinedSymbol("JNI_OnLoad");
        lib.forceUndefinedSymbol("Java_org_leanbitlab_files2_generated_NativeBridge_nativeInit");
        lib.forceUndefinedSymbol("Java_org_leanbitlab_files2_generated_NativeBridge_nativeSubmit");
        lib.forceUndefinedSymbol("Java_org_leanbitlab_files2_generated_NativeBridge_nativeRelease");
        lib.forceUndefinedSymbol("Java_org_leanbitlab_files2_generated_NativeBridge_nativeCancel");
        lib.forceUndefinedSymbol("Java_org_leanbitlab_files2_generated_NativeBridge_nativeHostComplete");

        // Keep unstripped binary in zig-out/symbols/<abi>/liblfcore.so for tombstones.
        const install_sym = b.addInstallFile(
            lib.getEmittedBin(),
            b.fmt("symbols/{s}/liblfcore.so", .{abi.jni_name}),
        );
        b.getInstallStep().dependOn(&install_sym.step);

        // Emit stripped .so into app/src/main/jniLibs/<abi>/liblfcore.so for packaging.
        // zig objcopy cannot strip ELF in 0.17; use llvm-strip from the pinned NDK.
        const strip = b.addSystemCommand(&.{b.fmt("{s}/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip", .{ndk_root})});
        strip.addArgs(&.{ "--strip-all", "-o" });
        const stripped = strip.addOutputFileArg("liblfcore.so");
        strip.addFileArg(lib.getEmittedBin());
        const copy_jni = b.addInstallFileWithDir(
            stripped,
            .{ .custom = "../app/src/main/jniLibs" },
            b.fmt("{s}/liblfcore.so", .{abi.jni_name}),
        );
        b.getInstallStep().dependOn(&copy_jni.step);
    }

    const codegen_exe = b.addExecutable(.{
        .name = "codegen",
        .root_module = hostModule(b, "codegen/main.zig", .Debug),
    });
    const run_codegen = b.addRunArtifact(codegen_exe);
    const codegen_step = b.step("codegen", "Generate Zig, Kotlin, docs, and MANIFEST.json from spec/*.json");
    codegen_step.dependOn(&run_codegen.step);

    const fixtures_exe = b.addExecutable(.{
        .name = "gen_fixtures",
        .root_module = hostModule(b, "core/src/gen_fixtures.zig", .Debug),
    });
    fixtures_exe.root_module.link_libc = true;
    fixtures_exe.root_module.addImport("ndk_c", jniModule(b, b.graph.host, .Debug, b.fmt("{s}/usr/include", .{sysroot}), b.fmt("{s}/usr/include/x86_64-linux-android", .{sysroot})));
    const run_fixtures = b.addRunArtifact(fixtures_exe);
    const fixtures_step = b.step("gen-fixtures", "Regenerate binary test fixtures via production sidecar writer");
    fixtures_step.dependOn(&run_fixtures.step);

    const host_ndk_inc = b.fmt("{s}/usr/include", .{sysroot});
    const host_arch_inc = b.fmt("{s}/x86_64-linux-android", .{host_ndk_inc});

    const host_tests = b.addTest(.{ .root_module = hostModule(b, "core/src/root.zig", optimize) });
    host_tests.root_module.link_libc = true;
    host_tests.root_module.addImport("ndk_c", jniModule(b, b.graph.host, optimize, host_ndk_inc, host_arch_inc));
    host_tests.root_module.addImport("sevenz", sevenzModule(b, b.graph.host, optimize));
    const run_host_tests = b.addRunArtifact(host_tests);

    const codegen_tests = b.addTest(.{ .root_module = hostModule(b, "codegen/main.zig", .Debug) });
    const run_codegen_tests = b.addRunArtifact(codegen_tests);

    const release_tests = b.addTest(.{ .root_module = hostModule(b, "core/src/root.zig", .ReleaseFast) });
    release_tests.root_module.link_libc = true;
    release_tests.root_module.addImport("ndk_c", jniModule(b, b.graph.host, .ReleaseFast, host_ndk_inc, host_arch_inc));
    release_tests.root_module.addImport("sevenz", sevenzModule(b, b.graph.host, .ReleaseFast));
    const run_release_tests = b.addRunArtifact(release_tests);

    const test_step = b.step("test", "Run native and codegen unit tests on host");
    test_step.dependOn(&run_host_tests.step);
    test_step.dependOn(&run_codegen_tests.step);
    test_step.dependOn(&run_release_tests.step);
}

fn hostModule(b: *std.Build, path: []const u8, optimize: std.builtin.OptimizeMode) *std.Build.Module {
    return b.createModule(.{
        .root_source_file = b.path(path),
        .target = b.graph.host,
        .optimize = optimize,
    });
}

fn sevenzModule(b: *std.Build, target: std.Build.ResolvedTarget, optimize: std.builtin.OptimizeMode) *std.Build.Module {
    return b.createModule(.{
        .root_source_file = b.path("core/src/archive/sevenz_mod.zig"),
        .target = target,
        .optimize = if (optimize == .debug) .debug else .small,
        .unwind_tables = .none,
    });
}

/// NDK declarations (jni.h, bionic struct stat) from the pinned sysroot headers.
fn jniModule(
    b: *std.Build,
    target: std.Build.ResolvedTarget,
    optimize: std.builtin.OptimizeMode,
    inc_dir: []const u8,
    arch_inc_dir: []const u8,
) *std.Build.Module {
    const translate = b.addTranslateC(.{
        .root_source_file = b.path("core/src/platform/ndk_c.h"),
        .target = target,
        .optimize = optimize,
        .link_libc = false,
    });
    translate.addSystemIncludePath(.{ .cwd_relative = inc_dir });
    translate.addSystemIncludePath(.{ .cwd_relative = arch_inc_dir });
    return translate.createModule();
}

fn findPinnedNdk(b: *std.Build) []const u8 {
    const env = &b.graph.environ_map;
    if (env.get("ANDROID_NDK_HOME")) |path| return path;
    const android_home = env.get("ANDROID_HOME") orelse
        b.pathJoin(&.{ env.get("HOME") orelse "", "Android", "Sdk" });
    return b.pathJoin(&.{ android_home, "ndk", pinned_ndk_version });
}
