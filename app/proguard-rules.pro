# DoWidget release (R8, full mode). Libraries ship their own consumer rules (Compose, Glance, WorkManager,
# coroutines, kotlinx-serialization, OkHttp, Coil, DataStore); this file only adds what our own code needs plus
# belt-and-braces keeps for anything the platform or a library instantiates by class name.

# Readable stack traces in CI logs and crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# ---------------------------------------------------------------------------------------------
# kotlinx-serialization: every @Serializable class in app.dowidget.** (snapshot cache, stores, DTOs).
# All call sites use explicit Foo.serializer(), but keep the generated serializers and companions anyway so a
# future reified/typeOf lookup (Ktor body<T>(), serializer<T>()) cannot break in release only.
# (Official kotlinx-serialization R8 rules, generic on purpose: they only fire for @Serializable classes.)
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
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keep,includedescriptorclasses class app.dowidget.**$$serializer { *; }
-keepclassmembers class app.dowidget.** {
    *** Companion;
}
-keepclasseswithmembers class app.dowidget.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# Enum names are persisted as JSON strings (ThemeMode, CardType, TripSource).
-keepclassmembers enum app.dowidget.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    **[] $VALUES;
    public *;
}

# ---------------------------------------------------------------------------------------------
# Glance: receivers and widgets are found by class (manifest, GlanceAppWidgetManager keeps a persisted map of
# receiver -> widget class NAMES, requestPinGlanceAppWidget). Keep names stable across builds so an update
# does not orphan widgets already on the Home screen.
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver { <init>(); }
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { <init>(...); }
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
-keep class * extends android.content.BroadcastReceiver { <init>(); }

# WorkManager instantiates workers reflectively with (Context, WorkerParameters).
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class app.dowidget.data.DoSyncWorker { *; }

# Activities / services / providers from the manifest are kept by AAPT rules; NFC reader classes are called
# directly from code. Keep the app's entry points anyway (tiny).
-keep class app.dowidget.MainActivity { <init>(); }
-keep class app.dowidget.DoApp { <init>(); }

# ---------------------------------------------------------------------------------------------
# Ktor 3 (OkHttp engine, kotlinx-json content negotiation).
-keepclassmembers class io.ktor.** { volatile <fields>; }
-keep class io.ktor.client.engine.okhttp.OkHttpEngineContainer { *; }
-keep class * implements io.ktor.client.HttpClientEngineContainer { *; }
-keep class io.ktor.serialization.kotlinx.json.KotlinxSerializationJsonExtensionProvider { *; }
-keep class * implements io.ktor.serialization.kotlinx.KotlinxSerializationExtensionProvider { *; }
-dontwarn java.lang.management.**
-dontwarn org.slf4j.**
-dontwarn io.ktor.util.debug.**
-dontwarn io.netty.**
-dontwarn javax.annotation.**
-dontwarn kotlin.reflect.jvm.internal.**

# OkHttp optional TLS providers (ships its own rules; repeated so a missing-class error can't fail the build).
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Coroutines debug agent / BlockHound are JVM-only.
-dontwarn kotlinx.coroutines.debug.**
-dontwarn reactor.blockhound.**

# Kyant backdrop (liquid glass): no reflection in 2.0.2 (checked its sources); keep quiet about shaders' optional APIs.
-dontwarn com.kyant.backdrop.**

# Coil 3 ships rules; its optional network/video decoders may be absent.
-dontwarn coil3.**
