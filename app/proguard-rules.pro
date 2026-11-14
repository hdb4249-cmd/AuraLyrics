# ==============================================================================
# Ultra-High Security Anti-Decompilation & Binary Hardening Configuration
# ==============================================================================

# Obfuscate and repackage all internal application classes into single root namespace 'a'
-repackageclasses 'a'

# Overload method and field names aggressively with conflicting types.
# This produces valid DEX bytecode that violates Java source grammar, causing
# decompilers (JADX, CFR, Fernflower, Bytecode Viewer) to throw AST parse errors,
# emit "Decompilation failed", or generate uncompilable/corrupted source files.
-overloadaggressively

# Allow access modification to flatten and merge internal scopes
-allowaccessmodification

# Completely eradicate original source file names, line numbers, local variables,
# and parameter metadata so decompiled classes have no symbols or traceback info.
-renamesourcefileattribute ""
-keepattributes !SourceFile,!LineNumberTable,!LocalVariableTable,!LocalVariableTypeTable,!MethodParameters,!Deprecated

# Enable multi-pass optimization
-optimizationpasses 5

# Strip all logging and debug strings in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}

# ------------------------------------------------------------------------------
# Framework & Runtime Keep Rules (ensures 100% stable execution)
# ------------------------------------------------------------------------------

# Android Manifest components
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.service.dreams.DreamService
-keep public class * extends android.app.Application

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
    public java.lang.String getAdScriptUrl(...);
    public java.lang.String resolveLegalDisplaySource(...);
}

# Keep Data Models for JSON deserialization
-keepclassmembers class com.example.data.** { *; }
-keepclassmembers class com.example.api.** { *; }

# OkHttp & Okio keep rules
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }
