# The QR code scanner (ML Kit) creates parts of itself by reflection; without these rules the
# release build crashes as soon as the scanner is started.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
