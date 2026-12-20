package com.lac.core

/**
 * Owner confirmation for potentially dangerous actions.
 * Called by DefaultPluginContext BEFORE any dangerous capability executes.
 * Returning false must not consume the permission — owner may retry.
 */
interface ConfirmationProvider {
    suspend fun ask(pluginId: String, capability: Capability, detail: String): Boolean
}
