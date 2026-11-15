-include proguard-rules-generated.pro

-keepclasseswithmembers,includedescriptorclasses class * {
    native <methods>;
}
-keepattributes *Annotation*,RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,Signature,InnerClasses,EnclosingMethod
-keep @interface dalvik.annotation.optimization.CriticalNative
-keep @interface dalvik.annotation.optimization.FastNative
-keep class dalvik.annotation.optimization.** { *; }

-keep class androidx.tracing.** { *; }
-keep class kotlin.LazyKt { *; }
-keep class kotlinx.coroutines.Dispatchers { *; }
-keep class kotlinx.coroutines.CoroutineScopeKt { *; }

-keep class org.leanbitlab.files2.host.BridgeClient {
    public <init>(...);
    public java.lang.Object trashEntry(byte[], int, byte[], kotlin.coroutines.Continuation);
    public java.lang.Object restoreEntry(long, byte[], int, kotlin.coroutines.Continuation);
    public void close();
}
-keep class org.leanbitlab.files2.data.db.LeanDatabaseHelper {
    public <init>(...);
    public void close();
}
-keep class org.leanbitlab.files2.data.repo.MetadataRepository {
    public <init>(...);
    public java.util.List getTrashEntries();
}
-keep class org.leanbitlab.files2.data.model.TrashProjectionEntry {
    public long getId();
    public java.lang.String getOrigPath();
}
-keep class org.leanbitlab.files2.ui.state.TrashController {
    public <init>(...);
    public kotlinx.coroutines.flow.StateFlow getUndoState();
    public void trashItem(byte[], byte[], kotlin.jvm.functions.Function1);
    public void restoreItem(long, java.io.File, java.lang.String, kotlin.jvm.functions.Function2, kotlin.jvm.functions.Function0);
}
-keep class org.leanbitlab.files2.ui.state.UndoTrashState {
    public long getId();
}
-keep class org.leanbitlab.files2.ui.state.ConflictResolution {
    public static final org.leanbitlab.files2.ui.state.ConflictResolution REPLACE;
}
-keep class org.leanbitlab.files2.vfs.TrashSidecar {
    public long getId();
    public long getSize();
    public int getCrc32c();
    public java.lang.String getOrigPath();
}
-keep class org.leanbitlab.files2.vfs.TrashSidecarReader {
    public static final org.leanbitlab.files2.vfs.TrashSidecarReader INSTANCE;
    public java.util.List scanTrashDir(java.io.File);
    public int crc32c(byte[], int);
}
