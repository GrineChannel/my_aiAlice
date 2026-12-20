package com.zeroproject.alice.ai

import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dispatches text generation to the explicitly selected trusted model.
 * Never silently falls back to cloud or sends a locally generated response
 * to another provider. No Android threading assumptions.
 */
class AliceInferenceEngine(
    private val localModel: AliceTextModel? = null,
    private val cloudModel: AliceTextModel? = null
) {
    fun generate(request: AliceInferenceRequest, onComplete: (AliceInferenceResult) -> Unit) {
        val completed = AtomicBoolean(false)
        fun finish(result: AliceInferenceResult) {
            if (completed.compareAndSet(false, true)) onComplete(result)
        }
        fun fail(error: AliceInferenceError) = finish(AliceInferenceResult.Failure(error))

        if (request.prompt.isBlank()) {
            fail(AliceInferenceError.EMPTY_PROMPT)
            return
        }

        // Check before touching even the readiness method of a cloud adapter.
        if (request.target == AliceModelTarget.CLOUD &&
            (!request.online || !request.privacy.maySendText(request.explicitCloudConsent))
        ) {
            fail(AliceInferenceError.CLOUD_NOT_ALLOWED)
            return
        }

        val model = when (request.target) {
            AliceModelTarget.LOCAL -> localModel
            AliceModelTarget.CLOUD -> cloudModel
        }
        if (model == null) {
            fail(AliceInferenceError.MODEL_UNAVAILABLE)
            return
        }

        val ready = try {
            model.isReady()
        } catch (error: CancellationException) {
            throw error
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            throw error
        } catch (_: Exception) {
            fail(AliceInferenceError.MODEL_FAILED)
            return
        }
        if (!ready) {
            fail(AliceInferenceError.MODEL_UNAVAILABLE)
            return
        }

        try {
            model.generate(
                prompt = request.prompt,
                onResult = { response ->
                    if (response.isBlank()) fail(AliceInferenceError.EMPTY_RESPONSE)
                    else finish(AliceInferenceResult.Success(response, request.target))
                },
                onError = { fail(AliceInferenceError.MODEL_FAILED) }
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            throw error
        } catch (error: Exception) {
            // Do not swallow exceptions thrown by the host completion callback.
            if (completed.get()) throw error
            fail(AliceInferenceError.MODEL_FAILED)
        }
    }
}
