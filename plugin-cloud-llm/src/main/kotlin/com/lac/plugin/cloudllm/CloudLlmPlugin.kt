package com.lac.plugin.cloudllm

import com.lac.core.*

/**
 * Minimal cloud LLM plugin.
 * Requested capability: CLOUD_LLM (persistent, granted by owner).
 * The plugin never sees the API key — it goes through HostProxy
 * (OpenAiClient) which enforces toggle, limit, and encrypted key.
 */
class CloudLlmPlugin : Plugin {
    override val id: String = "com.lac.plugin.cloudllm"

    override suspend fun execute(req: PluginRequest, ctx: PluginContext): PluginResult =
        when (req.op) {
            "chat" -> chat(req, ctx)
            else -> PluginResult.Error("OP", "unknown op ${req.op}")
        }

    private suspend fun chat(req: PluginRequest, ctx: PluginContext): PluginResult {
        val prompt = req.args["prompt"] ?: return PluginResult.Error("ARG", "prompt")
        val model = req.args["model"] ?: ""
        return when (val r = ctx.cloudLlm(prompt, model)) {
            is CloudLlmResult.Ok -> PluginResult.Ok(r.text)
            CloudLlmResult.Disabled -> PluginResult.Error("DISABLED", "cloud off")
            CloudLlmResult.SessionLimitReached -> PluginResult.Error("LIMIT", "session limit")
            CloudLlmResult.PermissionDenied -> PluginResult.PermissionDenied
            CloudLlmResult.UserDenied -> PluginResult.UserDenied
            CloudLlmResult.SecurityViolation -> PluginResult.Error("SEC", "sec")
            is CloudLlmResult.Error -> PluginResult.Error("CLOUD", r.msg)
        }
    }
}
