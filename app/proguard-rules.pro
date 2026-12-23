# ProGuard / R8 keep rules for ZRust release builds.

# Keep JNI bridge class and all native method signatures intact for libzrust_engine.so.
-keep class com.example.nativebridge.NativeEngine {
    public static ** INSTANCE;
    native <methods>;
    public <methods>;
}
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep Shizuku AIDL stubs, UserService implementations, and reflection constructors.
-keep class com.example.shizuku.** { *; }
-keepclassmembers class com.example.shizuku.ZRustUserService {
    public <init>();
    public <init>(android.content.Context);
    public *;
}

# Keep Rikka Shizuku runtime API / Binder classes.
-keep class rikka.shizuku.** { *; }
-keep interface rikka.shizuku.** { *; }

# Honor AndroidX @Keep annotations.
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep <methods>;
    @androidx.annotation.Keep <init>(...);
    @androidx.annotation.Keep <fields>;
}

# Preserve optional line numbers for crash triage.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Suppress harmless warnings from optional JVM fallback codec references in commons-compress.
-dontwarn org.apache.commons.compress.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
