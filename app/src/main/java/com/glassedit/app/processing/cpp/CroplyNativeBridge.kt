package com.glassedit.app.processing.cpp

import android.graphics.Bitmap

/**
 * JNI bridge to Croply's native C++17 pixel engine (libcroply_native.so).
 * Gracefully falls back to Kotlin implementations if the native library is unavailable
 * (e.g. offline builds compiled without NDK/CMake).
 */
object CroplyNativeBridge {

    val isAvailable: Boolean = try {
        System.loadLibrary("croply_native")
        true
    } catch (_: Throwable) {
        false
    }

    external fun nativeRetouchInPlace(
        bitmap: Bitmap,
        smoothSkin: Float,
        whitenTeeth: Float,
        reduceRedEye: Boolean,
        portraitBoost: Float,
        removeBlemishes: Float,
    ): Boolean

    external fun nativeExtractTransparentStampInPlace(
        bitmap: Bitmap,
        paperR: Float,
        paperG: Float,
        paperB: Float,
        adaptiveBase: Float,
        feather: Float,
    ): Boolean

    external fun nativeBoxBlurRectInPlace(
        bitmap: Bitmap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        radius: Int,
    ): Boolean

    external fun nativeVignetteInPlace(
        bitmap: Bitmap,
        strength: Float,
    ): Boolean
}
