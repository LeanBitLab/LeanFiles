# @generated spec-hash:544047c23ab18b906f6db203c5340093f02c591edc2cb13e38793e4a093fe6b0 DO NOT EDIT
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
    *** nativeCancel(...);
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
