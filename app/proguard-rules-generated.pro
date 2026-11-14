# @generated spec-hash:7204cb64bd2249b70252509d6b383833be4b24529379b2d8b408f4c576cf13f3 DO NOT EDIT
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
