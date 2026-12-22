# @generated spec-hash:a0520f176d062dbb31eddd6bfcb454d9364b5ea58a6ffd24600511c78f6d296c DO NOT EDIT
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
