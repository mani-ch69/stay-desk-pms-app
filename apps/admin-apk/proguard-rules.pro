# Preserve source file and line numbers for readable Crashlytics / stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Firebase Realtime Database & Gson / Model Deserialization
-keepattributes Signature
-keepattributes *Annotation*
-keepclassmembers class * {
    @com.google.firebase.database.PropertyName <fields>;
    @com.google.firebase.database.PropertyName <methods>;
}
-keep class com.example.staydesk.data.model.** { *; }
-keepclassmembers class com.example.staydesk.data.model.** {
    public <init>(...);
    <fields>;
    <methods>;
}

# Kotlin metadata & coroutines
-keep class kotlin.Metadata { *; }
-dontwarn kotlinx.coroutines.**

# Google Play Services & Firebase Auth / Sign-In
-keep class com.google.firebase.** { *; }
-dontwarn com.google.firebase.**
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.android.gms.**

# ML Kit Barcode & Text Recognition
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# CameraX
-keep class androidx.camera.** { *; }

# ZXing QR Code
-keep class com.google.zxing.** { *; }
