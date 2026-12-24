# Gawaya R8 rules
-keepattributes *Annotation*,Signature,Exception,InnerClasses
-keepnames class com.example.gawaya.data.** { *; }

# --- On-device AI (whisper.cpp JNI + LiteRT-LM) ---
# JNI looks these classes up by name at runtime, so they must not be renamed or removed.
-keep class com.whispercpp.whisper.** { *; }
-keepclasseswithmembernames class com.whispercpp.whisper.** { native <methods>; }
-keep class com.google.ai.edge.litertlm.** { *; }
-keepclassmembers class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
