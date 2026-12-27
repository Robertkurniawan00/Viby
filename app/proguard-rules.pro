-keepattributes *Annotation*, InnerClasses
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-dontnote kotlinx.serialization.AnnotationsKt
-dontnote okhttp3.**
-dontwarn org.slf4j.**
