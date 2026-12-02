# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class filehub.android.**$$serializer { *; }
-keepclassmembers class filehub.android.** {
    *** Companion;
}
-keepclasseswithmembers class filehub.android.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Markwon's image artifact references optional SVG/GIF decoders. The app only
# ships the default bitmap decoder, so R8 only needs the references silenced.
-dontwarn com.caverock.androidsvg.**
-dontwarn pl.droidsonroids.gif.**
