# ==============================================================================
# Release R8 / ProGuard Configuration (Play Store Production Safe)
# ==============================================================================

# Preserve stack trace readability via Play Console mapping files while scrubbing paths
-renamesourcefileattribute SourceFile
-keepattributes SourceFile,LineNumberTable

# Strip verbose/debug logging in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}

# ------------------------------------------------------------------------------
# Framework & Runtime Keep Rules (ensures 100% stable execution under R8)
# ------------------------------------------------------------------------------

# Android Manifest components
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.service.dreams.DreamService
-keep public class * extends android.app.Application

# Kotlin metadata & reflection essentials
-keep class kotlin.Metadata { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault,Exceptions

# Room Persistence Library rules
-keep class * extends androidx.room.RoomDatabase
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <init>(...);
}
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keep class * extends androidx.room.migration.Migration
-dontwarn androidx.room.paging.**

# Jetpack Compose runtime essentials
-keep class androidx.compose.material.icons.** { *; }
-dontwarn androidx.compose.**

# Security and Endpoint Vault
-keep class com.example.security.AesGcmEndpointVault {
    public static final com.example.security.AesGcmEndpointVault INSTANCE;
    public java.lang.String unseal(...);
    public java.lang.String getDemoCover(...);
    public java.lang.String resolveLegalDisplaySource(...);
}

# Keep Data Models, Annotations & Firestore/Moshi entities for runtime deserialization
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
-keep class com.example.firebase.UserAccount { *; }
-keep class com.example.data.** { *; }
-keep class com.example.api.** { *; }
-keep class com.example.firebase.** { *; }

# Firebase Firestore, Auth & App Check
-keep class com.google.firebase.appcheck.** { *; }
-dontwarn com.google.firebase.appcheck.debug.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**

# Android Credential Manager & Google Identity Services
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn androidx.credentials.**

# Moshi, Retrofit & Coroutines serialization support
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class *JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
    public <init>(com.squareup.moshi.Moshi, java.lang.reflect.Type[]);
}
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn retrofit2.**
-dontwarn org.codehaus.mojo.animal_snuff.IgnoreJRERequirement

# OkHttp & Okio keep rules
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
