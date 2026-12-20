package com.lac.core

/**
 * Two-phase guard:
 *  - check(): non-consuming state query (ISSUED?).
 *  - consume(): for dangerous capabilities, atomically ISSUED -> CONSUMED;
 *               for persistent capabilities, no-op returning true.
 *
 * A CONSUMED dangerous capability must be re-granted by the owner.
 */
interface PermissionGuard {
    suspend fun check(pluginId: String, cap: Capability): Boolean
    suspend fun consume(pluginId: String, cap: Capability): Boolean
}
