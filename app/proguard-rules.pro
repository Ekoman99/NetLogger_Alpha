# Add project specific ProGuard rules here.

# Keep data classes for JSON serialization
-keepclassmembers class com.netlogger.alpha.data.** {
    *;
}

# Gson
-keepattributes Signature
-keepattributes *Annotation*
-dontwarn sun.misc.**
-keep class com.google.gson.** { *; }
-keep class * extends com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# NetMonster Core
-keep class cz.mroczis.netmonster.core.** { *; }
