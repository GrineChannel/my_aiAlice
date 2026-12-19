package com.zeroproject.alice.ai

import org.junit.Assert.*
import org.junit.Test

class AliceToolExecutorTest {
    @Test fun approvalRequiredBeforeSideEffect() {
        val registry = AliceToolRegistry()
        registry.register(AliceToolDescriptor("write", "Write", AliceToolPermission.USER_APPROVAL, setOf(AliceCapability.GENERAL)))
        val executor = AliceToolExecutor(registry)
        var calls = 0
        executor.register(object : AliceToolHandler {
            override val id = "write"
            override fun execute(input: String): AliceToolResult {
                calls++
                return AliceToolResult.Success(input)
            }
        })
        assertTrue(executor.execute("write", "data") is AliceToolResult.Rejected)
        assertEquals(0, calls)
        assertEquals(AliceToolResult.Success("data"), executor.execute("write", "data", true))
        assertEquals(1, calls)
    }

    @Test fun unknownToolRejectedEvenWithApproval() {
        assertTrue(AliceToolExecutor(AliceToolRegistry()).execute("unknown", "", true) is AliceToolResult.Rejected)
    }
}
