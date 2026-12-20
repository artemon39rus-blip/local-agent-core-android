package com.lac.core

/**
 * Audit record aligned with LAC v0.5 conventions.
 * `trustMode` is informational: it does NOT authenticate the plugin.
 * `taskId/stageId/runId` are nullable for plugin-level operations
 * that are not attached to a full task contract.
 */
data class AuditEntry(
    val id: Long = 0,
    val ts: Long = System.currentTimeMillis(),
    val trustMode: String = TRUST_MODE,
    val pluginId: String,
    val action: String,
    val argsHash: String,
    val result: String,
    val approved: Boolean,
    val taskId: String? = null,
    val stageId: String? = null,
    val runId: String? = null,
    val evidenceHash: String? = null,
) {
    init {
        Validation.requireId(pluginId, "pluginId")
        require(action.isNotBlank()) { "action must not be blank" }
        Validation.requireSha256(argsHash, "argsHash")
        evidenceHash?.let { Validation.requireSha256(it, "evidenceHash") }
        taskId?.let { Validation.requireId(it, "taskId") }
        stageId?.let { Validation.requireId(it, "stageId") }
        runId?.let { Validation.requireId(it, "runId") }
    }
}

interface AuditLogger {
    suspend fun log(entry: AuditEntry)
    suspend fun latest(limit: Int): List<AuditEntry>
}
