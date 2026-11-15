-include proguard-rules-generated.pro

-keepclasseswithmembers,includedescriptorclasses class * {
    native <methods>;
}
-keepattributes *Annotation*,RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,Signature,InnerClasses,EnclosingMethod
-keep @interface dalvik.annotation.optimization.CriticalNative
-keep @interface dalvik.annotation.optimization.FastNative
-keep class dalvik.annotation.optimization.** { *; }

-keep class androidx.tracing.** { *; }
-dontwarn com.google.errorprone.annotations.**
