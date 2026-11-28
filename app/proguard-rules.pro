-keepattributes *Annotation*
-keepattributes Signature
-keep class com.dcode9.openoffice.nativecore.RustCoreBridge { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-dontwarn org.xmlpull.v1.**
