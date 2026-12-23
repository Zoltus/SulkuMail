# Release build shrinking (ProGuard). Keep what is loaded by reflection or generated code.

# Coroutines / Ktor engines found through ServiceLoader.
-keep class io.ktor.client.engine.** { *; }
-keep class kotlinx.coroutines.swing.** { *; }
-dontwarn io.ktor.**
-dontwarn kotlinx.coroutines.debug.**

# kotlinx.serialization: generated serializers.
-keepclassmembers class **$$serializer { *; }
-keepclasseswithmembers class ** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class fi.sulku.sulkumail.**$$serializer { *; }
-keepclassmembers class fi.sulku.sulkumail.** { *** Companion; }

# Room: the generated database implementation is created by reflection.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class androidx.sqlite.** { *; }

# Koin annotations: generated modules.
-keep class org.koin.ksp.generated.** { *; }

# Comes with the JetBrains JDK and isn't used.
-dontwarn com.jogamp.**

-dontwarn org.slf4j.**
-dontwarn javax.annotation.**

# Ktor content negotiation finds serialization providers via ServiceLoader (META-INF/services).
-keep class io.ktor.serialization.** { *; }
-keep class * implements io.ktor.serialization.kotlinx.KotlinxSerializationExtensionProvider { *; }
-keep class kotlinx.serialization.** { *; }
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod

# FileKit opens the native save dialog through JNA (and D-Bus on Linux), which look classes up by name.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class org.freedesktop.dbus.** { *; }
-keep class io.github.vinceglb.filekit.dialogs.platform.** { *; }
-dontwarn com.sun.jna.**
-dontwarn org.freedesktop.dbus.**

# The encrypted database: its native code looks these classes up by name.
-keep class org.sqlite.** { *; }

# JavaFX (the HTML mail view) and its native code look classes up by name.
-keep class javafx.** { *; }
-keep class com.sun.javafx.** { *; }
-keep class com.sun.glass.** { *; }
-keep class com.sun.prism.** { *; }
-keep class com.sun.scenario.** { *; }
-keep class com.sun.webkit.** { *; }
