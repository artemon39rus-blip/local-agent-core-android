package com.lac.core

/**
 * Request from LAC core to a plugin.
 * taskId/stageId/runId are optional for standalone plugin tests;
 * when present, they are echoed into the audit log.
 */
data class PluginRequest(
    val op: String,
    val args: Map<String, String> = emptyMap(),
    val taskId: String? = null,
    val stageId: String? = null,
    val runId: String? = null,
) {
    init {
        require(op.isNotBlank()) { "op must not be blank" }
        taskId?.let { Validation.requireId(it, "taskId") }
        stageId?.let { Validation.requireId(it, "stageId") }
        runId?.let { Validation.requireId(it, "runId") }
    }
}

sealed interface PluginResult {
    data class Ok(val data: String) : PluginResult
    data class Error(val code: String, val msg: String) : PluginResult
    object PermissionDenied : PluginResult
    object UserDenied : PluginResult
    object Revoked : PluginResult
    /** Ambiguous outcome — must be recorded as UNKNOWN, never coerced to success. */
    data class Unknown(val reason: String) : PluginResult
}

interface Plugin {
    val id: String
    suspend fun onActivate(ctx: PluginContext) {}
    suspend fun onRevoked() {}
    suspend fun execute(req: PluginRequest, ctx: PluginContext): PluginResult
}
