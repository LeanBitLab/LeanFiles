-include proguard-rules-generated.pro

-keepclasseswithmembers,includedescriptorclasses class * {
    native <methods>;
}
-keepattributes *Annotation*,RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,Signature,InnerClasses,EnclosingMethod
-keep @interface dalvik.annotation.optimization.CriticalNative
-keep @interface dalvik.annotation.optimization.FastNative
-keep class dalvik.annotation.optimization.** { *; }

-keep class androidx.tracing.** { *; }
-keep class kotlin.Lazy** { *; }
-keep class kotlin.text.** { *; }
-keep class kotlin.io.** { *; }
-keep class kotlinx.coroutines.Dispatchers { *; }
-keep class kotlinx.coroutines.CoroutineScopeKt { *; }
-keep class org.leanbitlab.files2.data.** { *; }
-keep class org.leanbitlab.files2.ui.state.TrashController { *; }
-keep class org.leanbitlab.files2.ui.state.UndoTrashState { *; }
-keep class org.leanbitlab.files2.ui.state.ConflictResolution { *; }
-keep class org.leanbitlab.files2.vfs.TrashSidecar** { *; }
-keep class org.leanbitlab.files2.host.BridgeClient { *; }
-dontwarn com.google.errorprone.annotations.**
