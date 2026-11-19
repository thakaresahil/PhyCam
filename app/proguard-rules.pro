# WorkManager (pulled in by a library) creates its Room database by reflection.
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# MediaPipe and LiteRT reach into their Java classes from native code and read protobuf fields by name.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }
-dontwarn com.google.mediapipe.**
# Flogger (MediaPipe's logger) finds its caller by class name on the stack.
-keep class com.google.common.flogger.** { *; }
-dontwarn com.google.common.flogger.**
