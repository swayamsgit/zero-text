# Zero-Text keeps the MediaPipe task classes and OkHttp reflection-free paths intact.
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**
-keepclassmembers class com.zerotext.app.scene.** { *; }
