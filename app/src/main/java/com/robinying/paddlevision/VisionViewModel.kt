package com.robinying.paddlevision

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Owns Vision screen state and applies the UDF intent-to-state transition. */
class VisionViewModel(
    private val inferenceUseCase: VisionInferenceUseCase,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(VisionUiState())
    private val effectChannel = Channel<VisionEffect>(Channel.BUFFERED)
    private var inferenceJob: Job? = null
    private var activeRequestId = 0L

    val uiState: StateFlow<VisionUiState> = mutableUiState.asStateFlow()
    val effects = effectChannel.receiveAsFlow()

    fun onIntent(intent: VisionIntent) {
        when (intent) {
            VisionIntent.PickImageClicked -> {
                invalidateActiveInference()
                mutableUiState.value = mutableUiState.value.copy(
                    isRunning = false,
                    result = null,
                    message = UiText(R.string.message_pick_image),
                )
                effectChannel.trySend(VisionEffect.OpenPhotoPicker)
            }
            VisionIntent.RunRequested -> runInference()
            else -> {
                invalidateActiveInference()
                mutableUiState.value = VisionUiReducer.reduce(mutableUiState.value, intent)
            }
        }
    }

    private fun runInference() {
        val request = mutableUiState.value
        val imageUri = request.imageUri ?: return
        if (request.isRunning) {
            return
        }
        val requestId = ++activeRequestId
        mutableUiState.value = VisionUiReducer.startRun(request)
        inferenceJob = viewModelScope.launch {
            try {
                val result = inferenceUseCase.run(
                    task = request.selectedTask,
                    ocrLanguage = request.ocrLanguage,
                    imageUri = imageUri,
                )
                if (isActiveRequest(requestId)) {
                    mutableUiState.value = VisionUiReducer.runSucceeded(mutableUiState.value, result)
                }
            } catch (exception: VisionInferenceException) {
                Log.w(TAG, "inference failed: ${exception.code}", exception)
                if (isActiveRequest(requestId)) {
                    mutableUiState.value = VisionUiReducer.runFailed(mutableUiState.value, exception.text)
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (error: OutOfMemoryError) {
                // Decoding plus the NCHW/scratch arrays is the only large allocation in the app.
                // OOM is an Error, so without this branch it would kill the process instead of
                // reporting a localized failure; the failed allocation itself retained nothing.
                Log.e(TAG, "inference ran out of memory", error)
                if (isActiveRequest(requestId)) {
                    mutableUiState.value = VisionUiReducer.runFailed(
                        mutableUiState.value,
                        UiText(R.string.error_out_of_memory),
                    )
                }
            } catch (exception: Exception) {
                Log.w(TAG, "inference failed", exception)
                if (isActiveRequest(requestId)) {
                    mutableUiState.value = VisionUiReducer.runFailed(
                        mutableUiState.value,
                        UiText(VisionErrorCode.INFERENCE_FAILED.messageRes),
                    )
                }
            }
        }
    }

    /**
     * Invalidates the running request so its result can no longer be written back. The job is
     * cancelled too, but a JNI inference already in flight cannot be interrupted; it finishes
     * in the background and [InferenceGate] keeps the next run queued behind it, so the two
     * never share the model and bitmap memory at the same time.
     */
    private fun invalidateActiveInference() {
        activeRequestId++
        inferenceJob?.cancel()
        inferenceJob = null
    }

    private fun isActiveRequest(requestId: Long): Boolean = requestId == activeRequestId

    override fun onCleared() {
        invalidateActiveInference()
        super.onCleared()
    }

    companion object {
        private const val TAG = "VisionViewModel"

        /**
         * Wires the ViewModel onto the process-scoped runtime, so a replacement Activity queues
         * behind an inference this one could not cancel instead of racing it with its own gate.
         */
        fun factory(context: Context): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(VisionViewModel::class.java))
                return VisionViewModel(
                    inferenceUseCase = VisionRuntime.inferenceUseCase(context),
                ) as T
            }
        }
    }
}
