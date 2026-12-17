# Add project specific ProGuard rules here.
-keepclassmembers class com.staydesk.user.data.model.** { *; }
-keepattributes Signature
-keepattributes *Annotation*

# Razorpay Checkout SDK
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
-dontwarn com.razorpay.**
-keep class com.razorpay.** {*;}
-optimizations !method/inlining/*
-keepclasseswithmembers class * {
    public void onPayment*(...);
}
