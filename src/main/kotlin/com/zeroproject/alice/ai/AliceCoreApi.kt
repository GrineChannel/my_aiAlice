package com.zeroproject.alice.ai

import com.zeroproject.alice.ai.security.ToolPermissionPolicy

/**
 * Pre-1.0 host-facing entry point. Contains no Android dependency.
 *
 * The trusted host declares tools and supplies grants after user consent.
 * Grants are snapshotted for the API instance; build a new instance to
 * change them. Per-invocation approval must come from the trusted UI,
 * never from generated text or a tool response.
 */
class AliceCoreApi(
    registry: AliceToolRegistry = AliceToolRegistry(),
    grantedToolIds: Set<String> = emptySet()
) {
    private val router = AliceHybridRouter()
    private val planner = AliceTaskPlanner()
    private val executor = AliceToolExecutor(
        registry,
        ToolPermissionPolicy(registry.all().map { it.id }.toSet(), grantedToolIds)
    )

    /**
     * Classifies and plans a request. No model invocation, network traffic,
     * persistence or tool execution takes place here.
     */
    fun prepare(
        request: String,
        online: Boolean = false,
        privacy: AlicePrivacyPolicy = AlicePrivacyPolicy(),
        explicitCloudConsent: Boolean = false
    ): AliceAgentManager.PreparedTask {
        val task = router.route(request, online, privacy, explicitCloudConsent)
        return AliceAgentManager.PreparedTask(task, planner.plan(task))
    }

    fun registerHandler(handler: AliceToolHandler) = executor.register(handler)

    fun executeTool(
        id: String,
        input: String,
        approved: Boolean = false
    ): AliceToolResult = executor.execute(id, input, approved)
}
