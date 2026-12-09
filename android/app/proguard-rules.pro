# Reglas de R8 para la APK release de Armario IA.

# kotlinx.serialization: la librería trae sus reglas; estas cubren los serializadores generados de la app
# (modelos de Supabase y las llaves de navegación de Navigation 3, que se guardan serializadas).
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class com.vbecerra.armarioia.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.vbecerra.armarioia.**$$serializer { *; }
-keepclasseswithmembers class com.vbecerra.armarioia.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Ktor (lo usan supabase-kt y el cliente de IA): clases opcionales que no existen en Android
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn io.ktor.utils.io.jvm.nio.**

# supabase-kt
-dontwarn io.github.jan.supabase.**
