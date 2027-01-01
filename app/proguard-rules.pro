# Preserve annotations & line numbers for readable crash reports
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep WebView JavaScript bridge methods (PustakBridge in EpubWebView.kt)
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep Room entities, DAOs, and query projection classes
-keep class com.pustak.reader.data.local.** { *; }

# Keep PdfBox-Android classes used dynamically via reflection / font loaders
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
-dontwarn com.tom_roush.**
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.xml.**
-dontwarn org.apache.**
