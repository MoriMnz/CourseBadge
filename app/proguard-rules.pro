# ============================================================
# HW6 Requirement 3 - R8 shrinking and obfuscation rules
# ============================================================
#
# R8 renames classes, methods and fields in a release build. That is fine for
# code that is only called from other Kotlin code, because R8 rewrites both
# sides. It breaks anything that is looked up by NAME at runtime, because the
# name in the string no longer matches the renamed class.
#
# Three things in this app are looked up by name:
#   - Gson matches JSON keys to DTO field names using reflection
#   - Room generates SQL that refers to entity field names as columns
#   - Retrofit reads the annotations on the service interface at runtime
#
# Without the rules below, a debug build works and the signed release crashes
# or quietly returns empty data, which is the hardest kind of bug to find.

# ---------- Retrofit DTOs and Gson ----------

# The DTO fields are only ever written by Gson, so R8 sees nothing assigning
# them and would strip them as unused. Keeping the class alone is not enough -
# the fields have to survive with their original names, because those names are
# what Gson matches against the JSON keys.
-keep class com.example.coursebadge.network.** { *; }

# @SerializedName is what maps snake_case JSON onto camelCase Kotlin. If the
# annotation is dropped, Gson falls back to matching on field name and every
# renamed field comes back null.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Gson uses the generic type of a TypeToken to know what to build. Erasing it
# makes every response deserialize to LinkedTreeMap instead of the DTO.
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# ---------- Retrofit ----------

-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations

# Any interface whose methods carry Retrofit HTTP annotations (ours is
# CourseApiService) is implemented by a runtime proxy, so the interface has to
# stay. <1> refers back to the class matched by the -if line above it.
-if interface * { @retrofit2.http.* <methods>; }
-keep,allowobfuscation interface <1>

# R8 full mode erases generic signatures, and Retrofit needs the type argument
# of the return type to know what to deserialize into
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response

# Retrofit's own optional pieces that R8 warns about but the app never uses
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**

# ---------- Room ----------

# Entity field names are the column names in the generated SQL. Renaming a
# field makes the query reference a column that does not exist, and the app
# crashes on the first query in release.
-keep class com.example.coursebadge.data.local.CourseEntity { *; }

# The generated AppDatabase_Impl and CourseDao_Impl are instantiated by name
# through Class.forName, so R8 cannot see the reference
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep class androidx.room.** { *; }
-dontwarn androidx.room.paging.**

# TypeConverters are resolved by Room's generated code
-keep @androidx.room.TypeConverters class *
-keep class com.example.coursebadge.data.local.Converters { *; }

# ---------- DataStore ----------

# The preference keys are built from string literals, which R8 keeps, but the
# generated Preferences protobuf classes are reached reflectively.
-keep class androidx.datastore.*.** { *; }
# our own prefs repo, where the key names live
-keep class com.example.coursebadge.data.preferences.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.protobuf.**

# ---------- Kotlin / coroutines ----------

-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
-dontwarn kotlinx.coroutines.**

# Kotlin's metadata is what lets reflection see nullability and default values
-keep class kotlin.Metadata { *; }

# ---------- Play Services location ----------

-dontwarn com.google.android.gms.**

# ---------- Crash reports ----------

# Without this, every line number in a release stack trace is gone and a crash
# report is unreadable. SourceFile is renamed rather than kept so the mapping
# still needs mapping.txt to decode, which is the point.
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
