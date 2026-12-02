# keep kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keep,includedescriptorclasses class com.trailhead.core.**$$serializer { *; }
-keepclassmembers class com.trailhead.core.** { *** Companion; }
-keepclasseswithmembers class com.trailhead.core.** { kotlinx.serialization.KSerializer serializer(...); }
