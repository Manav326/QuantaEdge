# R8 / ProGuard keep rules for QuantaEdge Android release builds.

# Keep WebView JavaScript interfaces (used by Razorpay Checkout SDK and rich UI bridges)
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Razorpay Checkout SDK
-keepclassmembers class * {
    @com.razorpay.PaymentResultListener <methods>;
    @com.razorpay.PaymentResultWithDataListener <methods>;
}
-keep class com.razorpay.** { *; }
-dontwarn com.razorpay.**

# Google Credential Manager & Google Identity
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Media3 ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**

# Keep QuantaEdge Activity payment callbacks
-keep class com.quantaedge.android.MainActivity { *; }
-keep class com.quantaedge.android.CourseCheckoutResult { *; }
