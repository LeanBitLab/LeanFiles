# @generated spec-hash:ccb1d29928fe30c2c205f2d98fd1bf77e32a87b3d5c51d8806d073a742b87a24 DO NOT EDIT
# ProGuard / R8 keep rules derived from spec/jni.json

-keepattributes *Annotation*
-keepattributes RuntimeVisibleAnnotations
-keepattributes RuntimeInvisibleAnnotations
-keepattributes Signature
-keepattributes InnerClasses
-keepattributes EnclosingMethod
-keep class dalvik.annotation.optimization.** { *; }
-keep @interface dalvik.annotation.optimization.**

# Boundary interfaces and implementations
-keep interface org.leanbitlab.files2.generated.HostBridge {
    *;
}

-keep class * implements org.leanbitlab.files2.generated.HostBridge {
    *** onHostCall(...);
}

# Boundary classes and JNI entry points
-keep class org.leanbitlab.files2.generated.NativeBridge {
    *** nativeInit(...);
    *** nativeSubmit(...);
    *** nativeRelease(...);
    *** nativeHostComplete(...);
}

-keep class org.leanbitlab.files2.generated.NativeBridge$Companion {
    *;
}

-keep class org.leanbitlab.files2.host.BridgeClient {
    *** onHostCall(...);
}

# Native methods preservation across any class
-keepclasseswithmembers,includedescriptorclasses class * {
    native <methods>;
}
