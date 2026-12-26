# Nava (نوا) R8 / ProGuard Keep Rules

# Vosk & JNA native bindings
-keep class org.vosk.** { *; }
-keep interface org.vosk.** { *; }
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { *; }
-keep class * implements com.sun.jna.Structure$ByReference { *; }
-keep class * implements com.sun.jna.Structure$ByValue { *; }
-dontwarn com.sun.jna.**
-dontwarn java.awt.**

# Sherpa-ONNX JNI bindings
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keepclassmembers class com.k2fsa.sherpa.onnx.** {
    native <methods>;
    <fields>;
    <init>(...);
}

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.nava.lifeos.**$$serializer { *; }

# Room
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }

# Hilt / Dagger
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }

# Android components & Accessibility / Notification services
-keep class com.nova.lifeos.NovaAccessibilityService { *; }
-keep class com.nova.lifeos.NovaNotificationListener { *; }
-keep class com.nova.lifeos.sms.NovaSmsReceiver { *; }
-keep class com.nova.lifeos.mcp.PackageChangeReceiver { *; }
-keep class com.nava.lifeos.MainActivity { *; }
-keep class com.nava.lifeos.AssistOverlayActivity { *; }
-keep class com.nava.lifeos.NavaApplication { *; }
