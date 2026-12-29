# ProGuard rules for Cloud Video Player

# Keep Retrofit service interfaces and annotations
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepattributes AnnotationDefault

-if interface * { @retrofit2.http.* <methods>; }
-keep,allowobfuscation interface <1>

# Keep kotlinx.serialization models
-keepattributes *Annotation*
-keepclassmembers class me.kumaravel.cloudvideoplayer.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class me.kumaravel.cloudvideoplayer.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
