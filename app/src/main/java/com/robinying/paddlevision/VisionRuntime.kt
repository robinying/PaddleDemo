package com.robinying.paddlevision

import android.content.Context

/**
 * Process-scoped owners of the Paddle Lite runtime.
 *
 * These objects cannot be owned by a ViewModel. `onCleared()` cancels the coroutine but cannot
 * interrupt a native call already inside JNI, so a replacement Activity that built its own
 * [InferenceGate] and [PaddleLiteEngine] would start a second inference on top of the first —
 * exactly the double model and bitmap peak [InferenceGate] exists to prevent. Sharing one gate,
 * one engine and one [ModelStore] for the whole process makes the serialization claim hold across
 * ViewModel lifetimes and parses each model at most once.
 *
 * [PaddleLiteEngine] is not thread safe; every caller reaches it through [inferenceGate], as the
 * engine's own documentation requires.
 */
internal object VisionRuntime {

    /** Serializes native inference for the whole process. */
    val inferenceGate: InferenceGate = InferenceGate()

    /** Holds every parsed predictor for the whole process; guarded by [inferenceGate]. */
    val paddleLiteEngine: PaddleLiteEngine by lazy { PaddleLiteEngine() }

    @Volatile
    private var sharedModelStore: ModelStore? = null

    /** Returns the one store whose verification cache covers the whole process. */
    fun modelStore(context: Context): ModelStore =
        sharedModelStore ?: synchronized(this) {
            sharedModelStore
                ?: ModelStore(context.applicationContext).also { created -> sharedModelStore = created }
        }

    /**
     * Builds the use case on top of the process-scoped runtime. This is the only production
     * composition root; tests may still construct [LocalVisionInferenceUseCase] with their own
     * dependencies to keep isolation.
     */
    fun inferenceUseCase(context: Context): VisionInferenceUseCase = LocalVisionInferenceUseCase(
        context = context.applicationContext,
        modelStore = modelStore(context),
        paddleLiteEngine = paddleLiteEngine,
        inferenceGate = inferenceGate,
    )
}
