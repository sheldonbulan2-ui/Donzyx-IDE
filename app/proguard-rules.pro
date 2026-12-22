-keepattributes *Annotation*
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keep class com.donzyx.ide.core.data.manifests.** { *; }
-keep class io.github.rosemoe.sora.** { *; }
