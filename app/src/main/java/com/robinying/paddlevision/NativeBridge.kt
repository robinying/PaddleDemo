package com.robinying.paddlevision

/**
 * Loads the project-native bridge (`app/src/main/cpp/native_bridge.cpp`).
 *
 * Production code never calls [bridgeInfo]. The instrumentation smoke test uses it to prove the
 * NDK, CMake and JNI wiring still work on a device; Paddle Lite itself is verified separately by
 * the predictor smoke test.
 */
object NativeBridge {
    init {
        System.loadLibrary("paddle_vision")
    }

    external fun bridgeInfo(): String
}
