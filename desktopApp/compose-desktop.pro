# ProGuard rules of the release desktop build (createReleaseDistributable and the packageRelease* tasks of every
# system), on top of Compose's own default rules. Unused code is removed, the rest is optimized and renamed. What must
# keep its name is listed here; everything else, the app's own code included, may be renamed.

# Stack traces in the logs stay readable with the mapping (relative paths are read from this file's folder).
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
-printmapping build/proguard/mapping.txt

-keep class app.skipi.desktop.MainKt {
    public static void main(java.lang.String[]);
}

# Enum names are stored (settings, backups) and read back with valueOf.
-keepclassmembers enum * {
    <fields>;
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# kotlinx.serialization: the serializers are found through the companion objects and the generated $serializer classes.
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault, InnerClasses, Signature, EnclosingMethod
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontnote kotlinx.serialization.**

# BouncyCastle loads its algorithms by class name.
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

# dbus-java (Linux tray and notifications) matches D-Bus members to Java ones by name and reads them by reflection: the
# library itself and the app's D-Bus interfaces, signals and structures keep their names.
-keep class org.freedesktop.** { *; }
-keep interface * extends org.freedesktop.dbus.interfaces.DBusInterface { *; }
-keep class * implements org.freedesktop.dbus.interfaces.DBusInterface { *; }
-keep class * extends org.freedesktop.dbus.messages.DBusSignal { *; }
-keep class * extends org.freedesktop.dbus.Struct { *; }
-keep class * extends org.freedesktop.dbus.Tuple { *; }
-keep class * implements org.freedesktop.dbus.interfaces.DBusSigHandler { *; }
-dontwarn org.freedesktop.**
-dontwarn jnr.**
-dontwarn com.github.hypfvieh.**

# Optional dependencies of libraries that are never on the class path here.
-dontwarn org.slf4j.**
-dontwarn org.snakeyaml.engine.**
-dontwarn io.ktor.**
-dontwarn kotlinx.coroutines.debug.**
-dontwarn org.jetbrains.annotations.**
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.tukaani.xz.**
