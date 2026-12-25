# Add any project specific ProGuard rules here.
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class androidx.media3.** { *; }
-keep class com.lowkey.music.model.** { *; }
-dontwarn org.json.**
