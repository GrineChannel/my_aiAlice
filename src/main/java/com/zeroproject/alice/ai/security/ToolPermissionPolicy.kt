package com.zeroproject.alice.ai.security

/** Explicit per-tool authorization. Unknown tools and missing approvals are denied. */
class ToolPermissionPolicy(
    registeredTools: Set<String>,
    grantedTools: Set<String> = emptySet()
) {
    private val registered = registeredTools.toSet()
    private val granted = grantedTools.toSet()

    init {
        require(registered.none { it.isBlank() })
        require(granted.all { it in registered })
    }

    fun isAllowed(toolId: String): Boolean =
        toolId in registered && toolId in granted
}
