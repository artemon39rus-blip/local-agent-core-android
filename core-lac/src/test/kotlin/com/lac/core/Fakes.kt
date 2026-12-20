package com.lac.core

class FakeAuditLogger : AuditLogger {
    val entries = mutableListOf<AuditEntry>()
    override suspend fun log(entry: AuditEntry) { entries.add(entry) }
    override suspend fun latest(limit: Int) = entries.takeLast(limit)
}

class FakeHostProxy(
    var readResult: FileResult = FileResult.NotFound,
    var writeResult: FileResult = FileResult.Ok("written"),
    var httpResult: HttpResult = HttpResult.Ok(200, "ok"),
    var cloudResult: CloudLlmResult = CloudLlmResult.Ok("ok-text", "gpt-4o-mini"),
    var termuxResult: TermuxExecResult = TermuxExecResult.Ok(0, "ok", ""),
) : HostProxy {
    override suspend fun readFile(relPath: String) = readResult
    override suspend fun writeFile(relPath: String, content: String) = writeResult
    override suspend fun httpGet(url: String) = httpResult
    override suspend fun sendSms(to: String, body: String) = SmsResult.Ok
    override suspend fun readContacts(limit: Int) = ContactsResult.Ok(emptyList())
    override suspend fun cloudLlm(prompt: String, model: String) = cloudResult
    override suspend fun termuxExec(cmd: String) = termuxResult
}

class FakeConfirm(var answer: Boolean = true) : ConfirmationProvider {
    var calls: Int = 0
    override suspend fun ask(pluginId: String, capability: Capability, detail: String): Boolean {
        calls++
        return answer
    }
}

class EchoPlugin(override val id: String = "com.lac.test.echo") : Plugin {
    var revoked = false
    var activated = false

    override suspend fun onActivate(ctx: PluginContext) { activated = true }
    override suspend fun onRevoked() { revoked = true }

    override suspend fun execute(req: PluginRequest, ctx: PluginContext): PluginResult =
        when (req.op) {
            "read" -> when (val r = ctx.readFile("x")) {
                is FileResult.Ok -> PluginResult.Ok(r.content)
                FileResult.PermissionDenied -> PluginResult.PermissionDenied
                FileResult.UserDenied -> PluginResult.UserDenied
                else -> PluginResult.Error("e", "read")
            }
            "write" -> when (ctx.writeFile("x", "abc")) {
                is FileResult.Ok -> PluginResult.Ok("wrote")
                FileResult.PermissionDenied -> PluginResult.PermissionDenied
                FileResult.UserDenied -> PluginResult.UserDenied
                else -> PluginResult.Error("e", "write")
            }
            "http" -> when (ctx.httpGet("https://example.com")) {
                is HttpResult.Ok -> PluginResult.Ok("http")
                HttpResult.PermissionDenied -> PluginResult.PermissionDenied
                HttpResult.UserDenied -> PluginResult.UserDenied
                else -> PluginResult.Error("e", "http")
            }
            "cloud" -> when (val r = ctx.cloudLlm("hi", "gpt-4o-mini")) {
                is CloudLlmResult.Ok -> PluginResult.Ok(r.text)
                CloudLlmResult.PermissionDenied -> PluginResult.PermissionDenied
                CloudLlmResult.UserDenied -> PluginResult.UserDenied
                CloudLlmResult.Disabled -> PluginResult.Error("DISABLED", "cloud off")
                CloudLlmResult.SessionLimitReached -> PluginResult.Error("LIMIT", "session limit")
                else -> PluginResult.Error("e", "cloud")
            }
            "termux" -> when (val r = ctx.termuxExec("ls")) {
                is TermuxExecResult.Ok -> PluginResult.Ok(r.stdout)
                TermuxExecResult.PermissionDenied -> PluginResult.PermissionDenied
                TermuxExecResult.UserDenied -> PluginResult.UserDenied
                TermuxExecResult.NotAllowed -> PluginResult.Error("NOT_ALLOWED", "cmd")
                else -> PluginResult.Error("e", "termux")
            }
            else -> PluginResult.Error("OP", req.op)
        }
}
