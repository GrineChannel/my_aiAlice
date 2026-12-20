package com.zeroproject.alice.ai

import org.junit.Assert.*
import org.junit.Test

class AliceInferenceEngineTest {
    private class RecordingModel(
        var ready: Boolean = true,
        var answer: String = "answer",
        var failure: Boolean = false
    ) : AliceTextModel {
        var readinessChecks = 0
        val prompts = mutableListOf<String>()
        override fun isReady(): Boolean {
            readinessChecks++
            return ready
        }
        override fun generate(prompt: String, onResult: (String) -> Unit, onError: () -> Unit) {
            prompts.add(prompt)
            if (failure) onError() else onResult(answer)
        }
    }

    private fun result(api: AliceCoreApi, request: AliceInferenceRequest): AliceInferenceResult {
        val results = mutableListOf<AliceInferenceResult>()
        api.generateText(request) { results.add(it) }
        assertEquals(1, results.size)
        return results.single()
    }

    @Test fun localIsDefaultAndPreservesPromptExactly() {
        val local = RecordingModel()
        val cloud = RecordingModel()
        val api = AliceCoreApi(localModel = local, cloudModel = cloud)
        assertEquals(
            AliceInferenceResult.Success("answer", AliceModelTarget.LOCAL),
            result(api, AliceInferenceRequest("  context\nmessage  ", online = true))
        )
        assertEquals(listOf("  context\nmessage  "), local.prompts)
        assertTrue(cloud.prompts.isEmpty())
        assertEquals(0, cloud.readinessChecks)
    }

    @Test fun cloudConsentRequiresEveryConditionBeforeReadinessCheck() {
        val cloud = RecordingModel()
        val api = AliceCoreApi(cloudModel = cloud)
        for (online in listOf(false, true))
            for (enabled in listOf(false, true))
                for (allowText in listOf(false, true))
                    for (consent in listOf(false, true)) {
                        val request = AliceInferenceRequest(
                            "private text", AliceModelTarget.CLOUD, online,
                            AlicePrivacyPolicy(enabled, allowText), consent
                        )
                        val allowed = online && enabled && allowText && consent
                        val expected = if (allowed)
                            AliceInferenceResult.Success("answer", AliceModelTarget.CLOUD)
                        else AliceInferenceResult.Failure(AliceInferenceError.CLOUD_NOT_ALLOWED)
                        assertEquals(expected, result(api, request))
                    }
        assertEquals(listOf("private text"), cloud.prompts)
        assertEquals(1, cloud.readinessChecks)
    }

    @Test fun missingOrUnreadyLocalNeverFallsBackToCloud() {
        val cloud = RecordingModel()
        for (local in listOf(null, RecordingModel(ready = false))) {
            val api = AliceCoreApi(localModel = local, cloudModel = cloud)
            assertEquals(
                AliceInferenceResult.Failure(AliceInferenceError.MODEL_UNAVAILABLE),
                result(api, AliceInferenceRequest("hello", online = true,
                    privacy = AlicePrivacyPolicy(true, true), explicitCloudConsent = true))
            )
        }
        assertEquals(0, cloud.readinessChecks)
    }

    @Test fun localFailureNeverFallsBackToCloud() {
        val local = RecordingModel(failure = true)
        val cloud = RecordingModel()
        val api = AliceCoreApi(localModel = local, cloudModel = cloud)
        assertEquals(
            AliceInferenceResult.Failure(AliceInferenceError.MODEL_FAILED),
            result(api, AliceInferenceRequest("hello", online = true,
                privacy = AlicePrivacyPolicy(true, true), explicitCloudConsent = true))
        )
        assertEquals(0, cloud.readinessChecks)
    }

    @Test fun blankInputNeverTouchesProviders() {
        val local = RecordingModel()
        assertEquals(
            AliceInferenceResult.Failure(AliceInferenceError.EMPTY_PROMPT),
            result(AliceCoreApi(localModel = local), AliceInferenceRequest(" \n"))
        )
        assertEquals(0, local.readinessChecks)
    }

    @Test fun blankProviderResponseIsNotSuccessful() {
        assertEquals(
            AliceInferenceResult.Failure(AliceInferenceError.EMPTY_RESPONSE),
            result(AliceCoreApi(localModel = RecordingModel(answer = " ")), AliceInferenceRequest("hi"))
        )
    }

    @Test fun callbackCompletesOnlyOnceEvenIfProviderCallsBoth() {
        val provider = object : AliceTextModel {
            override fun isReady() = true
            override fun generate(prompt: String, onResult: (String) -> Unit, onError: () -> Unit) {
                onResult("first")
                onError()
                onResult("second")
            }
        }
        assertEquals(
            AliceInferenceResult.Success("first", AliceModelTarget.LOCAL),
            result(AliceCoreApi(localModel = provider), AliceInferenceRequest("hi"))
        )
    }

    @Test fun asynchronousResultRemainsPendingUntilProviderCompletes() {
        lateinit var complete: (String) -> Unit
        val provider = object : AliceTextModel {
            override fun isReady() = true
            override fun generate(prompt: String, onResult: (String) -> Unit, onError: () -> Unit) {
                complete = onResult
            }
        }
        val results = mutableListOf<AliceInferenceResult>()
        AliceCoreApi(localModel = provider).generateText(AliceInferenceRequest("hi")) { results.add(it) }
        assertTrue(results.isEmpty())
        complete("later")
        complete("duplicate")
        assertEquals(listOf(AliceInferenceResult.Success("later", AliceModelTarget.LOCAL)), results)
    }

    @Test fun synchronousProviderExceptionIsSanitized() {
        val provider = object : AliceTextModel {
            override fun isReady() = true
            override fun generate(prompt: String, onResult: (String) -> Unit, onError: () -> Unit) {
                error("secret provider error")
            }
        }
        assertEquals(
            AliceInferenceResult.Failure(AliceInferenceError.MODEL_FAILED),
            result(AliceCoreApi(localModel = provider), AliceInferenceRequest("hi"))
        )
    }

    @Test fun missingCloudProviderIsUnavailableEvenWithConsent() {
        assertEquals(
            AliceInferenceResult.Failure(AliceInferenceError.MODEL_UNAVAILABLE),
            result(AliceCoreApi(), AliceInferenceRequest("hi", AliceModelTarget.CLOUD,
                true, AlicePrivacyPolicy(true, true), true))
        )
    }
}
