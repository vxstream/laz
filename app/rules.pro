-dontobfuscate
-allowaccessmodification
-repackageclasses
-keepattributes *Annotation*,InnerClasses,EnclosingMethod,Signature,SourceFile,LineNumberTable
# JNI: имена должны совпасть с экспортами liblaz.so
-keep class app.laz.core.Native { native <methods>; }
-keepclasseswithmembernames class * { native <methods>; }
# Dispatchers.Main — без сервиса падает на Android 16
-keep class kotlinx.coroutines.internal.MainDispatcherFactory { *; }
-keep class kotlinx.coroutines.internal.MainDispatcherLoader { *; }
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }
# kotlinx.serialization
-if @kotlinx.serialization.Serializable class ** -keepclassmembers class <1> { static <1>$Companion Companion; }
-if @kotlinx.serialization.Serializable class ** { static **$* *; } -keepclassmembers class <2>$<3> { kotlinx.serialization.KSerializer serializer(...); }
-dontwarn **
-ignorewarnings
