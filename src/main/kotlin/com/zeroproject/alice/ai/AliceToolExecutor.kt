package com.zeroproject.alice.ai

import com.zeroproject.alice.ai.security.ToolPermissionPolicy
import java.util.concurrent.CancellationException

sealed class AliceToolResult {
    data class Success(val output: String) : AliceToolResult()
    data class Rejected(val reason: String) : AliceToolResult()
    data class Failure(val error: String) : AliceToolResult()
}

interface AliceToolHandler {
    val id: String
    fun execute(input: String): AliceToolResult
}

/**
 * The trusted host supplies an explicit grant policy and per-call approval.
 * Registration is not authorization. All tools, including read-only tools,
 * require a grant; side effects additionally require per-call approval.
 */
class AliceToolExecutor(
    private val registry: AliceToolRegistry,
    private val policy: ToolPermissionPolicy = ToolPermissionPolicy(emptySet())
) {
    private val handlers = mutableMapOf<String, AliceToolHandler>()

    @Synchronized
    fun register(handler: AliceToolHandler) {
        val id = handler.id
        require(registry.find(id) != null) { "Tool must be declared first" }
        require(id !in handlers) { "Tool handler already connected" }
        handlers[id] = handler
    }

    /** Availability check before prompting the user; execute still checks every grant. */
    @Synchronized
    internal fun invocablePermission(id: String): AliceToolPermission? {
        if (!policy.isAllowed(id) || id !in handlers) return null
        return registry.find(id)?.permission
    }

    @Synchronized
    fun execute(id: String, input: String, approved: Boolean = false): AliceToolResult {
        val descriptor = registry.find(id)
            ?: return AliceToolResult.Rejected("Unknown tool")
        if (!policy.isAllowed(id)) {
            return AliceToolResult.Rejected("Tool not granted")
        }
        if (descriptor.permission == AliceToolPermission.USER_APPROVAL && !approved) {
            return AliceToolResult.Rejected("User approval required")
        }
        val handler = handlers[id] ?: return AliceToolResult.Rejected("Tool not connected")
        return try {
            handler.execute(input)
        } catch (e: CancellationException) {
            throw e
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw e
        } catch (_: Exception) {
            // Exception messages may contain paths, credentials or other sensitive input.
            AliceToolResult.Failure("Tool execution failed")
        }
    }
}
