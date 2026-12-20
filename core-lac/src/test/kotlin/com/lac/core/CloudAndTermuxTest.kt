package com.lac.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CloudAndTermuxTest {

    private fun manifest(id: String, requested: Set<Capability>, version: String = "1.0") =
        PluginManifest.withSignature(id, version, requested)

    private fun newManager(
        audit: FakeAuditLogger = FakeAuditLogger(),
        proxy: FakeHostProxy = FakeHostProxy(),
        confirm: FakeConfirm = FakeConfirm(),
    ) = Triple(PluginManager(audit, proxy, confirm), audit, confirm)

    // 1. cloud.llm: deny without grant
    @Test fun `cloud without grant is denied`() = runBlocking {
        val (mgr, _, _) = newManager()
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.CLOUD_LLM)))
        mgr.activate("p")
        assertEquals(PluginResult.PermissionDenied, mgr.execute("p", PluginRequest("cloud")))
    }

    // 2. cloud.llm: persistent (granted once, works repeatedly)
    @Test fun `granted cloud llm works repeatedly`() = runBlocking {
        val (mgr, _, _) = newManager()
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.CLOUD_LLM)))
        mgr.grant("p", Capability.CLOUD_LLM)
        mgr.activate("p")
        val r1 = mgr.execute("p", PluginRequest("cloud"))
        val r2 = mgr.execute("p", PluginRequest("cloud"))
        assertEquals(PluginResult.Ok("ok-text"), r1)
        assertEquals(PluginResult.Ok("ok-text"), r2)
    }

    // 3. cloud.llm: Disabled from HostProxy -> error surfaced to plugin
    @Test fun `cloud disabled from proxy yields DISABLED`() = runBlocking {
        val proxy = FakeHostProxy(cloudResult = CloudLlmResult.Disabled)
        val (mgr, _, _) = newManager(proxy = proxy)
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.CLOUD_LLM)))
        mgr.grant("p", Capability.CLOUD_LLM)
        mgr.activate("p")
        val r = mgr.execute("p", PluginRequest("cloud"))
        assertTrue(r is PluginResult.Error && (r as PluginResult.Error).code == "DISABLED")
    }

    // 4. cloud.llm: session limit reached from proxy -> LIMIT
    @Test fun `cloud session limit reached yields LIMIT`() = runBlocking {
        val proxy = FakeHostProxy(cloudResult = CloudLlmResult.SessionLimitReached)
        val (mgr, _, _) = newManager(proxy = proxy)
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.CLOUD_LLM)))
        mgr.grant("p", Capability.CLOUD_LLM)
        mgr.activate("p")
        val r = mgr.execute("p", PluginRequest("cloud"))
        assertTrue(r is PluginResult.Error && (r as PluginResult.Error).code == "LIMIT")
    }

    // 5. termux.exec: dangerous, requires confirmation
    @Test fun `termux exec requires confirmation`() = runBlocking {
        val confirm = FakeConfirm(answer = false)
        val (mgr, _, _) = newManager(confirm = confirm)
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.TERMUX_EXEC)))
        mgr.grant("p", Capability.TERMUX_EXEC)
        mgr.activate("p")
        val r = mgr.execute("p", PluginRequest("termux"))
        assertEquals(PluginResult.UserDenied, r)
        assertEquals(1, confirm.calls)
    }

    // 6. termux.exec: one-shot (consumed after first successful use)
    @Test fun `termux exec is consumed after first use`() = runBlocking {
        val confirm = FakeConfirm(answer = true)
        val (mgr, _, _) = newManager(confirm = confirm)
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.TERMUX_EXEC)))
        mgr.grant("p", Capability.TERMUX_EXEC)
        mgr.activate("p")
        val r1 = mgr.execute("p", PluginRequest("termux"))
        assertEquals(PluginResult.Ok("ok"), r1)
        assertEquals(PermissionState.CONSUMED, mgr.get("p")!!.states[Capability.TERMUX_EXEC])
        val r2 = mgr.execute("p", PluginRequest("termux"))
        assertEquals(PluginResult.PermissionDenied, r2)
    }

    // 7. termux.exec: NotAllowed from proxy surfaced to plugin
    @Test fun `termux not allowed from proxy`() = runBlocking {
        val proxy = FakeHostProxy(termuxResult = TermuxExecResult.NotAllowed)
        val (mgr, _, _) = newManager(proxy = proxy)
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.TERMUX_EXEC)))
        mgr.grant("p", Capability.TERMUX_EXEC)
        mgr.activate("p")
        val r = mgr.execute("p", PluginRequest("termux"))
        assertTrue(r is PluginResult.Error && (r as PluginResult.Error).code == "NOT_ALLOWED")
    }

    // 8. manifest integrity still enforced for new capability
    @Test fun `register rejects tampered manifest with new capability`() {
        val (mgr, _, _) = newManager()
        val good = manifest("p", setOf(Capability.CLOUD_LLM, Capability.TERMUX_EXEC))
        val bad = good.copy(signature = "0".repeat(64))
        try {
            runBlocking { mgr.register(EchoPlugin("p"), bad) }
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("integrity"))
        }
    }

    // 9. grant fails for undeclared new capability
    @Test fun `grant fails if new capability not in manifest`() = runBlocking {
        val (mgr, audit, _) = newManager()
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.FILE_READ)))
        val ok = mgr.grant("p", Capability.CLOUD_LLM)
        assertFalse(ok)
        assertTrue(audit.entries.any { it.result == "NOT_IN_MANIFEST" && !it.approved })
    }
}
