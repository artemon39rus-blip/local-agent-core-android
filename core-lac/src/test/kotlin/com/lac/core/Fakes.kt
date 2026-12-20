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
) : HostProxy {
    override suspend fun readFile(relPath: String) = readResult
    override suspend fun writeFile(relPath: String, content: String) = writeResult
    override suspend fun httpGet(url: String) = httpResult
    override suspend fun sendSms(to: String, body: String) = SmsResult.Ok
    override suspend fun readContacts(limit: Int) = ContactsResult.Ok(emptyList())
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
            else -> PluginResult.Error("OP", req.op)
        }
}
