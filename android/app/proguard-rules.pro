# The QR code scanner (ML Kit) creates parts of itself by reflection; without these rules the
# release build crashes as soon as the scanner is started.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }

# Glance creates widget click handlers by class name; without the constructor the refresh button does nothing.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }

# Glance tells widgets apart by their class name. Without this R8 merges them into one class, and an update
# draws one widget's layout into another.
-keep class * extends androidx.glance.appwidget.GlanceAppWidget
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver
