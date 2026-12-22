# @generated spec-hash:7e6b17a948ff200682c4a72ecfb3a8604ad633afd9561aff68bc28e3d470b97f DO NOT EDIT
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
