const std = @import("std");
const platform = @import("../platform/probe.zig");
const proto = @import("../generated/proto.zig");
const ring = @import("ring.zig");
const host = @import("host.zig");

pub const c = @import("ndk_c");

var g_vm: ?*c.JavaVM = null;
var g_host_obj: c.jobject = null;
var g_on_host_call: c.jmethodID = null;
var g_bridge: ?ring.BridgeState = null;
var g_init_lock: std.Io.Mutex = .init;

pub export fn JNI_OnLoad(vm: ?*c.JavaVM, reserved: ?*anyopaque) callconv(.c) c.jint {
    _ = reserved;
    if (vm == null) return c.JNI_ERR;
    g_vm = vm;
    return c.JNI_VERSION_1_6;
}

pub export fn Java_org_leanbitlab_files2_generated_NativeBridge_nativeInit(
    env_opt: ?*c.JNIEnv,
    thiz: c.jobject,
    req_arena_buf: c.jobject,
    resp_region_buf: c.jobject,
    wakeup_pipe_write_fd: c.jint,
    host_callback_obj: c.jobject,
    header_version: c.jint,
    header_bytes: c.jint,
) callconv(.c) c.jlong {
    _ = thiz;
    const env = env_opt orelse return 0;
    const fns = env.*.*;

    if (header_version != proto.SNAPSHOT_HEADER_VERSION or header_bytes != proto.SNAPSHOT_HEADER_BYTES) {
        if (fns.FindClass) |find_class| {
            const ex_cls = find_class(env, "java/lang/IllegalStateException");
            if (ex_cls != null) {
                if (fns.ThrowNew) |throw_new| {
                    _ = throw_new(env, ex_cls, "SnapshotHeader version or size mismatch between Kotlin and Zig");
                }
                if (fns.DeleteLocalRef) |del_ref| {
                    del_ref(env, ex_cls);
                }
            }
        }
        return c.JNI_ERR;
    }

    const req_ptr_opt = fns.GetDirectBufferAddress.?(env, req_arena_buf);
    const resp_ptr_opt = fns.GetDirectBufferAddress.?(env, resp_region_buf);
    const req_cap = fns.GetDirectBufferCapacity.?(env, req_arena_buf);
    const resp_cap = fns.GetDirectBufferCapacity.?(env, resp_region_buf);
    if (req_ptr_opt == null or resp_ptr_opt == null) return 0;
    if (req_cap < proto.REQ_ARENA_BYTES or resp_cap < proto.RESP_REGION_BYTES) return 0;

    g_init_lock.lockUncancelable(platform.io);
    defer g_init_lock.unlock(platform.io);

    if (g_host_obj != null) {
        fns.DeleteGlobalRef.?(env, g_host_obj);
        g_host_obj = null;
    }
    if (host_callback_obj != null) {
        g_host_obj = fns.NewGlobalRef.?(env, host_callback_obj);
        const cls = fns.GetObjectClass.?(env, host_callback_obj);
        if (cls != null) {
            g_on_host_call = fns.GetMethodID.?(env, cls, "onHostCall", "(JIII)I");
            fns.DeleteLocalRef.?(env, cls);
        }
        host.host_upcall_fn = invokeHostCall;
    } else {
        host.host_upcall_fn = null;
    }

    const req_slice: [*]u8 = @ptrCast(req_ptr_opt.?);
    const resp_slice: [*]u8 = @ptrCast(resp_ptr_opt.?);
    g_bridge = ring.BridgeState.init(
        req_slice[0..@intCast(req_cap)],
        resp_slice[0..@intCast(resp_cap)],
        @intCast(wakeup_pipe_write_fd),
    ) catch return 0;

    return @intCast(@intFromPtr(&g_bridge.?));
}

pub fn invokeHostCall(call_id: i64, kind: i32, offset: i32, len: i32) callconv(.c) i32 {
    const vm = g_vm orelse return -1;
    const host_obj = g_host_obj orelse return -1;
    const method_id = g_on_host_call orelse return -1;

    var env_ptr: ?*anyopaque = null;
    const get_res = vm.*.*.GetEnv.?(vm, &env_ptr, c.JNI_VERSION_1_6);
    var env: ?*c.JNIEnv = null;
    if (get_res == c.JNI_OK) {
        env = @ptrCast(@alignCast(env_ptr));
    } else if (get_res == c.JNI_EDETACHED) {
        if (vm.*.*.AttachCurrentThread.?(vm, &env, null) != c.JNI_OK) return -1;
    } else {
        return -1;
    }
    const e = env orelse return -1;
    return e.*.*.CallIntMethod.?(e, host_obj, method_id, @as(c.jlong, call_id), @as(c.jint, kind), @as(c.jint, offset), @as(c.jint, len));
}

// inv:BR-001 static primitive-only entry point. Not @CriticalNative: looked up by name, that aborts before Android 12.
pub export fn Java_org_leanbitlab_files2_generated_NativeBridge_nativeSubmit(_: ?*c.JNIEnv, _: c.jclass, len: c.jint) callconv(.c) c.jlong {
    const bridge = &(g_bridge orelse return @intFromEnum(proto.ErrorCode.ERR_INVALID_ARG));
    // A negative length names the second arena, for long operations (BridgeClient's second submit thread).
    return if (len < 0) bridge.submitLong(@abs(len)) else bridge.submit(@intCast(len));
}

// inv:BR-001 static primitive-only entry point. Not @CriticalNative: looked up by name, that aborts before Android 12.
pub export fn Java_org_leanbitlab_files2_generated_NativeBridge_nativeRelease(_: ?*c.JNIEnv, _: c.jclass, req_id: c.jlong) callconv(.c) void {
    if (req_id <= 0) return;
    const bridge = &(g_bridge orelse return);
    bridge.release(@intCast(req_id));
}

// inv:BR-002 callable from any thread while nativeSubmit runs; never touches the request arena
pub export fn Java_org_leanbitlab_files2_generated_NativeBridge_nativeCancel(_: ?*c.JNIEnv, _: c.jclass, req_id: c.jlong) callconv(.c) c.jboolean {
    if (req_id <= 0) return 0;
    const bridge = &(g_bridge orelse return 0);
    return @intFromBool(bridge.gate.request(@intCast(req_id), &bridge.cancel_flags));
}

pub export fn Java_org_leanbitlab_files2_generated_NativeBridge_nativeHostComplete(
    env: ?*c.JNIEnv,
    thiz: c.jobject,
    call_id: c.jlong,
    status: c.jint,
    len: c.jint,
) callconv(.c) void {
    _ = env;
    _ = thiz;
    if (call_id <= 0) return;
    host.hostComplete(@intCast(call_id), status, @intCast(@max(0, len)));
}
