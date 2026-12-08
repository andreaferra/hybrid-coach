# Regole R8 per la build release.
# kotlinx.serialization e Room portano le loro regole; qui solo quanto serve in più.

# Classi @Serializable dell'app: tieni i serializer generati
-keepclassmembers @kotlinx.serialization.Serializable class it.andreaferra.hybridcoach.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class it.andreaferra.hybridcoach.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Widget e worker vengono istanziati per nome dal sistema
-keep class it.andreaferra.hybridcoach.widget.** { *; }
-keep class it.andreaferra.hybridcoach.work.** { *; }

# OkHttp: avvisi su classi opzionali non presenti su Android
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
