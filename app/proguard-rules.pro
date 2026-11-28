-keepattributes *Annotation*
-keepattributes Signature
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-dontwarn org.xmlpull.v1.**
