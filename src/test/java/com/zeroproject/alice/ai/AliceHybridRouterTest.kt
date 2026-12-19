package com.zeroproject.alice.ai

import org.junit.Assert.*
import org.junit.Test

class AliceHybridRouterTest {
    @Test fun offlineAlwaysUsesLocal() {
        val core = AliceIntelligenceCore()
        for (capability in AliceCapability.values()) {
            assertEquals(AliceExecutionMode.LOCAL, core.selectMode(capability, false, true))
        }
    }

    @Test fun missingConsentAlwaysUsesLocal() {
        val core = AliceIntelligenceCore()
        for (capability in AliceCapability.values()) {
            assertEquals(AliceExecutionMode.LOCAL, core.selectMode(capability, true, false))
        }
    }

    @Test fun permittedProgrammingUsesHybrid() {
        val task = AliceIntelligenceCore().createTask("  code review  ", true, true)
        assertEquals("code review", task.request)
        assertEquals(AliceCapability.PROGRAMMING, task.capability)
        assertEquals(AliceExecutionMode.HYBRID, task.mode)
        assertEquals(AliceTaskStatus.CREATED, task.status)
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankRequestRejected() {
        AliceIntelligenceCore().createTask("   ")
    }
}
