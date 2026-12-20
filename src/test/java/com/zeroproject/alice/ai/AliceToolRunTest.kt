package com.zeroproject.alice.ai

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class AliceToolRunTest {
    private val calls = mutableListOf<AliceAgentAction>()
    private val registry = AliceToolRegistry().apply {
        register(AliceToolDescriptor("read", "Read", AliceToolPermission.READ_ONLY, setOf(AliceCapability.GENERAL)))
        register(AliceToolDescriptor("write", "Write", AliceToolPermission.USER_APPROVAL, setOf(AliceCapability.GENERAL)))
    }

    private fun api(vararg grants: String, handler: (String) -> AliceToolResult = { AliceToolResult.Success(it) }): AliceCoreApi =
        AliceCoreApi(registry, grants.toSet()).apply {
            for (toolId in listOf("read", "write")) {
                registerHandler(object : AliceToolHandler {
                    override val id = toolId
                    override fun execute(input: String): AliceToolResult {
                        calls.add(AliceAgentAction(toolId, input))
                        return handler(input)
                    }
                })
            }
        }

    private fun read(input: String) = AliceAgentAction("read", input)
    private fun write(input: String) = AliceAgentAction("write", input)

    @Test fun allStepsExecuteAndVerifyInOrder() {
        val actions = listOf(read("a"), write("b"), read("c"))
        val verified = mutableListOf<AliceAgentAction>()
        val approvals = mutableListOf<AliceAgentAction>()
        val run = api("read", "write").createToolRun(actions)
        val result = run.run(
            verify = { action, output -> verified.add(action); action.input == output },
            approve = { approvals.add(it); true }
        )
        assertEquals(AliceRunStatus.COMPLETED, result.status)
        assertEquals(actions, calls)
        assertEquals(actions, verified)
        assertEquals(listOf(write("b")), approvals)
        assertEquals(listOf("a", "b", "c"), result.receipts.map { it.output })
        assertEquals(3, result.verifiedSteps)
    }

    @Test fun missingApprovalStopsWithoutExecutingSideEffect() {
        val result = api("read", "write").createToolRun(listOf(read("a"), write("b"), read("c")))
            .run(verify = { _, _ -> true })
        assertEquals(AliceRunStatus.STOPPED, result.status)
        assertEquals(listOf(read("a")), calls)
        assertEquals(listOf(AliceActionStatus.VERIFIED, AliceActionStatus.REJECTED), result.receipts.map { it.status })
    }

    @Test fun grantCannotBeBypassedAndDeniedToolDoesNotPrompt() {
        val result = api("read").createToolRun(listOf(write("b"), read("a")))
            .run(verify = { _, _ -> true }, approve = { fail("Unexpected approval"); true })
        assertEquals(AliceRunStatus.STOPPED, result.status)
        assertEquals(AliceActionStatus.REJECTED, result.receipts.single().status)
        assertTrue(calls.isEmpty())
    }

    @Test fun disconnectedAndUnknownToolsAreRejected() {
        val api = AliceCoreApi(registry, setOf("read"))
        for (action in listOf(read("a"), AliceAgentAction("unknown", "b"))) {
            val result = api.createToolRun(listOf(action)).run(verify = { _, _ -> true })
            assertEquals(AliceActionStatus.REJECTED, result.receipts.single().status)
        }
    }

    @Test fun failureStopsWithoutInvokingVerifierOrNextStep() {
        val result = api("read", handler = { AliceToolResult.Failure("private") })
            .createToolRun(listOf(read("a"), read("b")))
            .run(verify = { _, _ -> fail("Unexpected verification"); true })
        assertEquals(AliceRunStatus.STOPPED, result.status)
        assertEquals(listOf(read("a")), calls)
        assertEquals(AliceActionStatus.FAILED, result.receipts.single().status)
        assertNull(result.receipts.single().output)
    }

    @Test fun unverifiableSuccessIsNotCompletionAndIsNotReplayed() {
        val run = api("read").createToolRun(listOf(read("a"), read("b")))
        val result = run.run(verify = { _, _ -> false })
        assertEquals(AliceRunStatus.STOPPED, result.status)
        assertEquals(AliceActionStatus.UNVERIFIED, result.receipts.single().status)
        assertEquals(0, result.verifiedSteps)
        assertEquals(AliceRunStatus.ALREADY_STARTED, run.run(verify = { _, _ -> true }).status)
        assertEquals(listOf(read("a")), calls)
    }

    @Test fun cancellationBetweenStepsPreventsFurtherCalls() {
        var cancelled = false
        val result = api("read").createToolRun(listOf(read("a"), read("b")))
            .run(verify = { _, _ -> cancelled = true; true }, isCancelled = { cancelled })
        assertEquals(AliceRunStatus.CANCELLED, result.status)
        assertEquals(1, result.verifiedSteps)
        assertEquals(AliceActionStatus.CANCELLED, result.receipts.last().status)
        assertEquals(listOf(read("a")), calls)
    }

    @Test fun handlerCancellationProducesCancelledReceipt() {
        val result = api("read", handler = { throw CancellationException() })
            .createToolRun(listOf(read("a"), read("b")))
            .run(verify = { _, _ -> true })
        assertEquals(AliceRunStatus.CANCELLED, result.status)
        assertEquals(AliceActionStatus.CANCELLED, result.receipts.single().status)
        assertEquals(listOf(read("a")), calls)
    }

    @Test fun cancellationAfterApprovalDoesNotPerformAction() {
        var cancelled = false
        val result = api("write").createToolRun(listOf(write("a")))
            .run(verify = { _, _ -> true }, approve = { cancelled = true; true }, isCancelled = { cancelled })
        assertEquals(AliceRunStatus.CANCELLED, result.status)
        assertTrue(calls.isEmpty())
    }

    @Test fun actionListIsSnapshottedAndOutputNeverBecomesCommand() {
        val actions = mutableListOf(read("initial"))
        val run = api("read", "write", handler = { AliceToolResult.Success("write secret") }).createToolRun(actions)
        actions[0] = write("changed")
        actions.add(write("extra"))
        val result = run.run(verify = { _, output -> output == "write secret" })
        assertEquals(AliceRunStatus.COMPLETED, result.status)
        assertEquals(listOf(read("initial")), calls)
    }

    @Test fun verificationExceptionStopsAndDoesNotLeakInput() {
        val result = api("write").createToolRun(listOf(write("secret")))
            .run(verify = { _, _ -> error("secret") }, approve = { true })
        assertEquals(AliceRunStatus.STOPPED, result.status)
        assertEquals(AliceActionStatus.FAILED, result.receipts.single().status)
        assertFalse(result.toString().contains("secret"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun runawayPlanRejected() {
        api("read").createToolRun(List(33) { read("a") })
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyPlanRejected() {
        api("read").createToolRun(emptyList())
    }
}
