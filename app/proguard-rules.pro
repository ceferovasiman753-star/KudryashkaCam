# KudryashkaCam keeps its release build unminified for predictable ML runtime behavior.
# The rules below are kept for builds that enable minification manually.
-keep class org.tensorflow.lite.** { *; }
-keep class ai.onnxruntime.** { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.asiman.kudryashkacam.** { *; }
