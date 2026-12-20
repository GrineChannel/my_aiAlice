package com.zeroproject.alice.ai

import org.junit.Assert.*
import org.junit.Test

class AliceCoreApiTest {
    @Test fun planningIsLocalByDefaultEvenWhenOnline() {
        val prepared = AliceCoreApi().prepare("code review", online = true)
        assertEquals(AliceExecutionMode.LOCAL, prepared.task.mode)
        assertEquals(AliceTaskStatus.CREATED, prepared.task.status)
        assertEquals(prepared.task.id, prepared.plan.taskId)
        assertTrue(prepared.plan.steps.isNotEmpty())
    }

    @Test fun hybridPlanningRequiresAllPrivacyConditions() {
        val api = AliceCoreApi()
        for (online in listOf(false, true)) {
            for (enabled in listOf(false, true)) {
                for (allowText in listOf(false, true)) {
                    for (consent in listOf(false, true)) {
                        val task = api.prepare(
                            "code review", online,
                            AlicePrivacyPolicy(cloudEnabled = enabled, allowSendingConversation = allowText),
                            consent
                        ).task
                        val expected = if (online && enabled && allowText && consent)
                            AliceExecutionMode.HYBRID else AliceExecutionMode.LOCAL
                        assertEquals(expected, task.mode)
                    }
                }
            }
        }
    }

    @Test fun grantsAreSnapshottedAndApprovalIsNotReused() {
        val registry = AliceToolRegistry().apply {
            register(AliceToolDescriptor("read", "Read", AliceToolPermission.READ_ONLY, setOf(AliceCapability.GENERAL)))
            register(AliceToolDescriptor("write", "Write", AliceToolPermission.USER_APPROVAL, setOf(AliceCapability.GENERAL)))
        }
        val grants = mutableSetOf("write")
        val api = AliceCoreApi(registry, grants)
        var calls = 0
        for (toolId in listOf("read", "write")) {
            api.registerHandler(object : AliceToolHandler {
                override val id = toolId
                override fun execute(input: String): AliceToolResult {
                    calls++
                    return AliceToolResult.Success(input)
                }
            })
        }
        grants.add("read")
        assertTrue(api.executeTool("read", "", true) is AliceToolResult.Rejected)
        assertTrue(api.executeTool("write", "") is AliceToolResult.Rejected)
        assertEquals(0, calls)
        assertEquals(AliceToolResult.Success("data"), api.executeTool("write", "data", true))
        assertTrue(api.executeTool("write", "") is AliceToolResult.Rejected)
        assertEquals(1, calls)
    }

    @Test(expected = IllegalArgumentException::class)
    fun unknownGrantRejectedAtConstruction() {
        AliceCoreApi(grantedToolIds = setOf("unknown"))
    }
}
