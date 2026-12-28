# Keep ML Kit bundled text recognition & selfie segmentation classes
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# Keep LiteRT runtime classes
-keep class com.google.ai.edge.litert.** { *; }
-dontwarn com.google.ai.edge.litert.**

# Keep Kyant Backdrop render layer APIs
-keep class com.kyant.backdrop.** { *; }

# Keep JNI bridge methods for Croply native C++ pixel engine
-keep class com.glassedit.app.processing.cpp.CroplyNativeBridge {
    native <methods>;
}
