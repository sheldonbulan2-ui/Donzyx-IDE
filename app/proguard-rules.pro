-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keep class com.donzyx.ide.core.data.manifests.** { *; }
-keep class com.donzyx.ide.core.data.database.** { *; }
-keep class com.donzyx.ide.engine.ai.pipeline.** { *; }
-keep class com.donzyx.ide.engine.phonecontrol.** { *; }
-keep class com.donzyx.ide.core.storage.** { *; }
-keep class io.github.rosemoe.sora.** { *; }
-keep class rikka.shizuku.** { *; }
-keep interface rikka.shizuku.** { *; }
-keep class com.google.gson.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn rikka.shizuku.**
-dontwarn com.google.android.material.**
-dontwarn javax.annotation.**
