# Contract Driver Ledger release build rules.
#
# The app has no reflection of its own and no network layer, so very little
# needs keeping. These rules exist for the two libraries that do use
# reflection or generated code.

# Room generates implementations that are looked up by name.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# Compose is already configured by its own consumer rules; this only silences
# warnings about optional desktop-only classes that are never on the device.
-dontwarn org.jetbrains.annotations.**

# Keep the calculation core's public value classes intact. They are tiny, and
# obfuscating them makes a crash report from a driver impossible to read.
-keep class com.driverledger.core.money.** { *; }
-keep class com.driverledger.core.calc.** { *; }

# Line numbers make a bug report from a real phone usable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
