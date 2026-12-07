# D.A.I Release R8 / ProGuard Rules

# Preserve Kotlin metadata and runtime annotations required by Moshi & Room
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keep class kotlin.Metadata { *; }

# Keep Moshi generated adapters and models used with KotlinJsonAdapterFactory
-keepclassmembers class * {
    @com.squareup.moshi.FromJson *;
    @com.squareup.moshi.ToJson *;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class * extends com.squareup.moshi.JsonAdapter {
    public <init>(...);
}
-keep class com.example.bridge.** { *; }
-keep class com.example.data.local.** { *; }
-keep class com.example.translation.TranslationSegment { *; }

# Keep Enums used across Room, Moshi, and Bridge serialization
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Room & SQLite
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# OkHttp & Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**

# ML Kit Text Recognition
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.android.gms.**

# Android Services & Application entrypoints
-keep public class com.example.MainActivity
-keep public class com.example.app.DaiApplication
-keep public class com.example.accessibility.DaiAccessibilityService
-keep public class com.example.overlay.FloatingOverlayService
-keep public class com.example.service.DaiForegroundService
