package com.zeroproject.alice.ai

import com.zeroproject.alice.ai.security.ToolPermissionPolicy
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class AliceToolExecutorTest {
    private val registry = AliceToolRegistry().apply {
        register(AliceToolDescriptor("read", "Read", AliceToolPermission.READ_ONLY, setOf(AliceCapability.GENERAL)))
        register(AliceToolDescriptor("write", "Write", AliceToolPermission.USER_APPROVAL, setOf(AliceCapability.GENERAL)))
    }
    private var calls = 0

    private fun handler(toolId: String) = object : AliceToolHandler {
        override val id = toolId
        override fun execute(input: String): AliceToolResult {
            calls++
            return AliceToolResult.Success(input)
        }
    }

    private fun executor(vararg grants: String) =
        AliceToolExecutor(registry, ToolPermissionPolicy(setOf("read", "write"), grants.toSet()))

    @Test fun approvalRequiredBeforeSideEffect() {
        val executor = executor("write")
        executor.register(handler("write"))
        assertTrue(executor.execute("write", "data") is AliceToolResult.Rejected)
        assertEquals(0, calls)
        assertEquals(AliceToolResult.Success("data"), executor.execute("write", "data", true))
        assertEquals(1, calls)
        assertTrue(executor.execute("write", "data") is AliceToolResult.Rejected)
        assertEquals(1, calls)
    }

    @Test fun unknownToolRejectedEvenWithApproval() {
        assertTrue(executor("read").execute("unknown", "", true) is AliceToolResult.Rejected)
    }

    @Test fun defaultPolicyDeniesBothKindsEvenWithApproval() {
        val executor = AliceToolExecutor(registry)
        executor.register(handler("read"))
        executor.register(handler("write"))
        assertTrue(executor.execute("read", "", true) is AliceToolResult.Rejected)
        assertTrue(executor.execute("write", "", true) is AliceToolResult.Rejected)
        assertEquals(0, calls)
    }

    @Test fun grantForOneToolCannotAuthorizeAnother() {
        val executor = executor("read")
        executor.register(handler("read"))
        executor.register(handler("write"))
        assertEquals(AliceToolResult.Success("data"), executor.execute("read", "data"))
        assertTrue(executor.execute("write", "", true) is AliceToolResult.Rejected)
        assertTrue(executor.execute("READ", "", true) is AliceToolResult.Rejected)
        assertEquals(1, calls)
    }

    @Test fun grantedButDisconnectedToolRejected() {
        assertTrue(executor("read").execute("read", "") is AliceToolResult.Rejected)
    }

    @Test(expected = IllegalArgumentException::class)
    fun duplicateHandlerRejected() {
        val executor = executor("write")
        executor.register(handler("write"))
        executor.register(handler("write"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun undeclaredHandlerRejected() {
        executor("read").register(handler("unknown"))
    }

    @Test fun handlerFailureDoesNotExposeExceptionMessage() {
        val executor = executor("read")
        executor.register(object : AliceToolHandler {
            override val id = "read"
            override fun execute(input: String): AliceToolResult =
                throw IllegalStateException("private-input")
        })
        assertEquals(AliceToolResult.Failure("Tool execution failed"), executor.execute("read", ""))
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsNotConvertedToFailure() {
        val executor = executor("read")
        executor.register(object : AliceToolHandler {
            override val id = "read"
            override fun execute(input: String): AliceToolResult = throw CancellationException()
        })
        executor.execute("read", "")
    }
}
