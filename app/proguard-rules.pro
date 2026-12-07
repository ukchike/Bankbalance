# SQLCipher: native code calls back into these classes by name.
-keep class net.zetetic.database.** { *; }
-keep class net.zetetic.database.sqlcipher.** { *; }
-dontwarn net.zetetic.database.**
# Room-generated implementations are found reflectively.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
# Glance widget receivers and callbacks are instantiated by name.
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
-keep class * extends androidx.work.ListenableWorker { <init>(...); }
# Tink (used by security-crypto) references annotations not on the classpath.
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
