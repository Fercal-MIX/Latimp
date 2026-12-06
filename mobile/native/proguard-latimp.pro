# latimp-keep: Capacitor găsește pluginurile și metodele lor prin reflexie, iar WebView-ul cheamă puntea JavaScript;
# pe acestea R8 nu le redenumește și nu le șterge. Restul (AndroidX, Kotlin, Firebase) se micșorează și se obscurizează.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-keep class com.getcapacitor.** { *; }
-keep class com.capacitorjs.** { *; }
-keep class ee.forgr.** { *; }
-keep class ro.latimp.app.** { *; }
-keep @com.getcapacitor.annotation.CapacitorPlugin class * { *; }
-keepclassmembers class * { @com.getcapacitor.PluginMethod public <methods>; }
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
