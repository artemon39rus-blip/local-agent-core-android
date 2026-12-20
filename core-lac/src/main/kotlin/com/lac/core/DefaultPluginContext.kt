package com.lac.core

/**
 * Per-call PluginContext. Created fresh for every execute() so that
 * taskId/stageId/runId are attached to all audit entries of that call.
 *
 * Flow for every operation:
 *   1. guard.check       (non-consuming)
 *   2. confirm.ask       (only if capability.dangerous)
 *   3. guard.consume     (dangerous: ISSUED -> CONSUMED; persistent: no-op)
 *   4. proxy.<op>
 *   5. ResultValidator
 *   6. audit.log
 *
 * On denial at any step, an audit entry is written and the call fails closed.
 */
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

    /** Returns null on success, or the denial result to propagate. */
    private suspend fun gate(
        cap: Capability, action: String, argsHash: String, detail: String,
    ): Boolean {
        if (!guard.check(pluginId, cap)) {
            log(action, argsHash, "DENIED_NOT_GRANTED", approved = false)
            return false
        }
        if (cap.dangerous) {
            val ok = confirm.ask(pluginId, cap, detail)
            if (!ok) {
                log(action, argsHash, "DENIED_USER", approved = false)
                return false
            }
        }
        if (!guard.consume(pluginId, cap)) {
            log(action, argsHash, "DENIED_CONSUMED_OR_REVOKED", approved = false)
            return false
        }
        return true
    }

    override suspend fun readFile(relPath: String): FileResult {
        val h = Validation.sha256Hex(relPath)
        if (!gate(Capability.FILE_READ, "file.read", h, "read $relPath")) {
            return FileResult.PermissionDenied
        }
        val r = ResultValidator.checkFile(proxy.readFile(relPath))
        log("file.read", h, r::class.simpleName ?: "?", approved = r is FileResult.Ok)
        return r
    }

    override suspend fun writeFile(relPath: String, content: String): FileResult {
        val h = Validation.sha256Hex(relPath)
        if (!gate(Capability.FILE_WRITE, "file.write", h, "write $relPath (${content.length} chars)")) {
            return FileResult.PermissionDenied
        }
        val r = proxy.writeFile(relPath, content)
        log("file.write", h, r::class.simpleName ?: "?", approved = r is FileResult.Ok)
        return r
    }

    override suspend fun httpGet(url: String): HttpResult {
        val h = Validation.sha256Hex(url)
        if (!gate(Capability.NET_HTTP, "net.http", h, "GET $url")) {
            return HttpResult.PermissionDenied
        }
        val r = ResultValidator.checkHttp(proxy.httpGet(url))
        log("net.http", h, r::class.simpleName ?: "?", approved = r is HttpResult.Ok)
        return r
    }

    override suspend fun sendSms(to: String, body: String): SmsResult {
        val h = Validation.sha256Hex(to)
        if (!gate(Capability.SMS_SEND, "sms.send", h, "SMS to $to")) {
            return SmsResult.PermissionDenied
        }
        val r = proxy.sendSms(to, body)
        log("sms.send", h, r::class.simpleName ?: "?", approved = r is SmsResult.Ok)
        return r
    }

    override suspend fun readContacts(limit: Int): ContactsResult {
        val h = Validation.sha256Hex("limit=$limit")
        if (!gate(Capability.CONTACTS_READ, "contacts.read", h, "read $limit contacts")) {
            return ContactsResult.PermissionDenied
        }
        val r = proxy.readContacts(limit)
        log("contacts.read", h, r::class.simpleName ?: "?", approved = r is ContactsResult.Ok)
        return r
    }
}
