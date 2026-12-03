# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.cloudpulse.music.data.api.**$$serializer { *; }
-keepclassmembers class com.cloudpulse.music.data.api.** {
    *** Companion;
}
-keepclasseswithmembers class com.cloudpulse.music.data.api.** {
    kotlinx.serialization.KSerializer serializer(...);
}
