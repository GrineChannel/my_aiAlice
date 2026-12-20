package com.zeroproject.alice.ai

/** A trusted adapter around a real model runtime. No Android or SDK dependency. */
interface AliceTextModel {
    /** Readiness must not transmit prompt data or start network requests. */
    fun isReady(): Boolean

    /**
     * May complete synchronously or asynchronously. The adapter owns threading
     * and lifecycle; it must eventually invoke one of the two callbacks.
     * Raw provider errors are intentionally not part of this interface.
     */
    fun generate(prompt: String, onResult: (String) -> Unit, onError: () -> Unit)
}

enum class AliceModelTarget { LOCAL, CLOUD }

data class AliceInferenceRequest(
    val prompt: String,
    val target: AliceModelTarget = AliceModelTarget.LOCAL,
    val online: Boolean = false,
    val privacy: AlicePrivacyPolicy = AlicePrivacyPolicy(),
    val explicitCloudConsent: Boolean = false
)

enum class AliceInferenceError {
    EMPTY_PROMPT,
    CLOUD_NOT_ALLOWED,
    MODEL_UNAVAILABLE,
    MODEL_FAILED,
    EMPTY_RESPONSE
}

sealed class AliceInferenceResult {
    data class Success(val text: String, val source: AliceModelTarget) : AliceInferenceResult()
    data class Failure(val error: AliceInferenceError) : AliceInferenceResult()
}
