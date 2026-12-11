package com.robinying.paddlevision

import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Pins the runtime holders to one instance per process.
 *
 * A lookup that built a fresh gate or engine would reintroduce the bug this runtime exists to
 * prevent: after `onCleared()` a native call keeps running inside JNI, and a replacement Activity
 * must queue behind it instead of starting a second inference on its own gate. [VisionRuntime.modelStore]
 * needs a `Context`, so its sharing is covered by `ModelStoreInstrumentedTest` instead.
 */
class VisionRuntimeTest {
    @Test
    fun theRuntimeHandsOutOneGateAndOneEnginePerProcess() {
        val firstGate = VisionRuntime.inferenceGate
        val secondGate = VisionRuntime.inferenceGate
        val firstEngine = VisionRuntime.paddleLiteEngine
        val secondEngine = VisionRuntime.paddleLiteEngine

        assertSame("Every ViewModel must serialize on the same gate", firstGate, secondGate)
        assertSame("Every ViewModel must reuse the parsed predictors", firstEngine, secondEngine)
    }
}
