package com.lac.core

internal class DefaultPluginContext(
    private val pluginId: String,
    private val guard: PermissionGuard,
    private val proxy: HostProxy,
    private val audit: AuditLogger,
    private val confirm: ConfirmationProvider,
    private val taskId: String? = null,
    private val stageId: String? = null,
    private val runId: String? = null,
) : PluginContext {

    private enum class GateOutcome { ALLOWED, NOT_GRANTED, USER_DENIED, CONSUMED_OR_REVOKED }

    private suspend fun log(
        action: String, argsHash: String, result: String, approved: Boolean,
    ) {
        audit.log(AuditEntry(
            pluginId = pluginId,
            action = action,
            argsHash = argsHash,
            result = result,
            approved = approved,
            taskId = taskId,
            stageId = stageId,
            runId = runId,
        ))
    }

    private suspend fun gate(
        cap: Capability, action: String, argsHash: String, detail: String,
    ): GateOutcome {
        if (!guard.check(pluginId, cap)) {
            log(action, argsHash, "DENIED_NOT_GRANTED", approved = false)
            return GateOutcome.NOT_GRANTED
        }
        if (cap.dangerous) {
            val ok = confirm.ask(pluginId, cap, detail)
            if (!ok) {
                log(action, argsHash, "DENIED_USER", approved = false)
                return GateOutcome.USER_DENIED
            }
        }
        if (!guard.consume(pluginId, cap)) {
            log(action, argsHash, "DENIED_CONSUMED_OR_REVOKED", approved = false)
            return GateOutcome.CONSUMED_OR_REVOKED
        }
        return GateOutcome.ALLOWED
    }

    override suspend fun readFile(relPath: String): FileResult {
        val h = Validation.sha256Hex(relPath)
        return when (gate(Capability.FILE_READ, "file.read", h, "read $relPath")) {
            GateOutcome.ALLOWED -> {
                val r = ResultValidator.checkFile(proxy.readFile(relPath))
                log("file.read", h, r::class.simpleName ?: "?", approved = r is FileResult.Ok)
                r
            }
            GateOutcome.USER_DENIED -> FileResult.UserDenied
            else -> FileResult.PermissionDenied
        }
    }

    override suspend fun writeFile(relPath: String, content: String): FileResult {
        val h = Validation.sha256Hex(relPath)
        return when (gate(Capability.FILE_WRITE, "file.write", h, "write $relPath (${content.length} chars)")) {
            GateOutcome.ALLOWED -> {
                val r = proxy.writeFile(relPath, content)
                log("file.write", h, r::class.simpleName ?: "?", approved = r is FileResult.Ok)
                r
            }
            GateOutcome.USER_DENIED -> FileResult.UserDenied
            else -> FileResult.PermissionDenied
        }
    }

    override suspend fun httpGet(url: String): HttpResult {
        val h = Validation.sha256Hex(url)
        return when (gate(Capability.NET_HTTP, "net.http", h, "GET $url")) {
            GateOutcome.ALLOWED -> {
                val r = ResultValidator.checkHttp(proxy.httpGet(url))
                log("net.http", h, r::class.simpleName ?: "?", approved = r is HttpResult.Ok)
                r
            }
            GateOutcome.USER_DENIED -> HttpResult.UserDenied
            else -> HttpResult.PermissionDenied
        }
    }

    override suspend fun sendSms(to: String, body: String): SmsResult {
        val h = Validation.sha256Hex(to)
        return when (gate(Capability.SMS_SEND, "sms.send", h, "SMS to $to")) {
            GateOutcome.ALLOWED -> {
                val r = proxy.sendSms(to, body)
                log("sms.send", h, r::class.simpleName ?: "?", approved = r is SmsResult.Ok)
                r
            }
            GateOutcome.USER_DENIED -> SmsResult.UserDenied
            else -> SmsResult.PermissionDenied
        }
    }

    override suspend fun readContacts(limit: Int): ContactsResult {
        val h = Validation.sha256Hex("limit=$limit")
        return when (gate(Capability.CONTACTS_READ, "contacts.read", h, "read $limit contacts")) {
            GateOutcome.ALLOWED -> {
                val r = proxy.readContacts(limit)
                log("contacts.read", h, r::class.simpleName ?: "?", approved = r is ContactsResult.Ok)
                r
            }
            GateOutcome.USER_DENIED -> ContactsResult.UserDenied
            else -> ContactsResult.PermissionDenied
        }
    }

    override suspend fun cloudLlm(prompt: String, model: String): CloudLlmResult {
        val h = Validation.sha256Hex(prompt)
        return when (gate(Capability.CLOUD_LLM, "cloud.llm", h, "model=$model")) {
            GateOutcome.ALLOWED -> {
                val r = proxy.cloudLlm(prompt, model)
                log("cloud.llm", h, r::class.simpleName ?: "?", approved = r is CloudLlmResult.Ok)
                r
            }
            GateOutcome.USER_DENIED -> CloudLlmResult.UserDenied
            else -> CloudLlmResult.PermissionDenied
        }
    }

    override suspend fun termuxExec(cmd: String): TermuxExecResult {
        val h = Validation.sha256Hex(cmd)
        val detail = "cmd: ${cmd.take(64)}"
        return when (gate(Capability.TERMUX_EXEC, "termux.exec", h, detail)) {
            GateOutcome.ALLOWED -> {
                val r = proxy.termuxExec(cmd)
                log("termux.exec", h, r::class.simpleName ?: "?", approved = r is TermuxExecResult.Ok)
                r
            }
            GateOutcome.USER_DENIED -> TermuxExecResult.UserDenied
            else -> TermuxExecResult.PermissionDenied
        }
    }
}
