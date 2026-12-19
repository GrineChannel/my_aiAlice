package com.zeroproject.alice.ai.security

import org.junit.Assert.*
import org.junit.Test

class ToolPermissionPolicyTest {
    @Test fun deniesByDefault() {
        assertFalse(ToolPermissionPolicy(setOf("read")).isAllowed("read"))
    }

    @Test fun grantsOnlyExactRegisteredTool() {
        val policy = ToolPermissionPolicy(setOf("read", "write"), setOf("read"))
        assertTrue(policy.isAllowed("read"))
        assertFalse(policy.isAllowed("write"))
        assertFalse(policy.isAllowed("READ"))
        assertFalse(policy.isAllowed("unknown"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownGrant() {
        ToolPermissionPolicy(setOf("read"), setOf("write"))
    }

    @Test fun snapshotsCallerSets() {
        val grants = mutableSetOf("read")
        val policy = ToolPermissionPolicy(setOf("read", "write"), grants)
        grants.add("write")
        assertFalse(policy.isAllowed("write"))
    }
}
