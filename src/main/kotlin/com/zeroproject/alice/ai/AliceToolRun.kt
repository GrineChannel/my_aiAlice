package com.zeroproject.alice.ai

import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean

/** Untrusted action proposal. It contains no permission or approval flag. */
data class AliceAgentAction(val toolId: String, val input: String)

enum class AliceActionStatus { VERIFIED, REJECTED, FAILED, UNVERIFIED, CANCELLED }
enum class AliceRunStatus { COMPLETED, STOPPED, CANCELLED, ALREADY_STARTED }

data class AliceActionReceipt(
    val step: Int,
    val toolId: String,
    val status: AliceActionStatus,
    val output: String? = null
)

data class AliceRunResult(
    val status: AliceRunStatus,
    val receipts: List<AliceActionReceipt>
) {
    val verifiedSteps: Int get() = receipts.count { it.status == AliceActionStatus.VERIFIED }
}

/**
 * A single-use ordered tool run. The trusted host supplies verification and
 * obtains consent for each exact side-effectful action. Tool output is data,
 * never an instruction for another action. No automatic replay or retry.
 *
 * Call on a worker thread. Cancellation is cooperative between operations;
 * an already-started handler may have changed state before cancellation.
 * Receipts are returned to the caller, never logged or persisted by the run.
 */
class AliceToolRun internal constructor(
    private val executor: AliceToolExecutor,
    actions: List<AliceAgentAction>
) {
    private val actions = actions.toList().also { snapshot ->
        require(snapshot.size in 1..32) { "A run must contain 1 to 32 actions" }
        require(snapshot.none { it.toolId.isBlank() }) { "Tool ID cannot be blank" }
    }
    private val started = AtomicBoolean(false)

    fun run(
        verify: (AliceAgentAction, String) -> Boolean,
        approve: (AliceAgentAction) -> Boolean = { false },
        isCancelled: () -> Boolean = { false }
    ): AliceRunResult {
        if (!started.compareAndSet(false, true)) {
            return AliceRunResult(AliceRunStatus.ALREADY_STARTED, emptyList())
        }
        val receipts = mutableListOf<AliceActionReceipt>()
        for ((index, action) in actions.withIndex()) {
            val receipt = executeStep(index + 1, action, verify, approve, isCancelled)
            receipts.add(receipt)
            when (receipt.status) {
                AliceActionStatus.VERIFIED -> Unit
                AliceActionStatus.CANCELLED ->
                    return AliceRunResult(AliceRunStatus.CANCELLED, receipts.toList())
                else -> return AliceRunResult(AliceRunStatus.STOPPED, receipts.toList())
            }
        }
        return AliceRunResult(AliceRunStatus.COMPLETED, receipts.toList())
    }

    private fun executeStep(
        step: Int,
        action: AliceAgentAction,
        verify: (AliceAgentAction, String) -> Boolean,
        approve: (AliceAgentAction) -> Boolean,
        isCancelled: () -> Boolean
    ): AliceActionReceipt {
        fun receipt(status: AliceActionStatus, output: String? = null) =
            AliceActionReceipt(step, action.toolId, status, output)
        fun cancelled() = Thread.currentThread().isInterrupted || isCancelled()
        return try {
            if (cancelled()) return receipt(AliceActionStatus.CANCELLED)
            val permission = executor.invocablePermission(action.toolId)
                ?: return receipt(AliceActionStatus.REJECTED)
            val approved = if (permission == AliceToolPermission.USER_APPROVAL) {
                if (!approve(action)) return receipt(AliceActionStatus.REJECTED)
                true
            } else false
            if (cancelled()) return receipt(AliceActionStatus.CANCELLED)

            when (val result = executor.execute(action.toolId, action.input, approved)) {
                is AliceToolResult.Rejected -> receipt(AliceActionStatus.REJECTED)
                is AliceToolResult.Failure -> receipt(AliceActionStatus.FAILED)
                is AliceToolResult.Success -> {
                    if (cancelled()) receipt(AliceActionStatus.CANCELLED)
                    else if (verify(action, result.output)) receipt(AliceActionStatus.VERIFIED, result.output)
                    else receipt(AliceActionStatus.UNVERIFIED)
                }
            }
        } catch (_: CancellationException) {
            receipt(AliceActionStatus.CANCELLED)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            receipt(AliceActionStatus.CANCELLED)
        } catch (_: Exception) {
            // Callback exceptions can contain private text. Do not copy it into receipts.
            receipt(AliceActionStatus.FAILED)
        }
    }
}
