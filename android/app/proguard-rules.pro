# Keep the JNI bridge entry points.
-keepclasseswithmembers class ai.dika.dai.bridge.NativeCore { native <methods>; }
-keep class ai.dika.dai.bridge.** { *; }
