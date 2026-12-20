package com.lac.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PluginManagerTest {

    private fun manifest(id: String, requested: Set<Capability>, version: String = "1.0") =
        PluginManifest.withSignature(id, version, requested)

    private fun newManager(
        audit: FakeAuditLogger = FakeAuditLogger(),
        proxy: FakeHostProxy = FakeHostProxy(),
        confirm: FakeConfirm = FakeConfirm(),
    ) = Triple(PluginManager(audit, proxy, confirm), audit, confirm)

    // 1. Manifest integrity
    @Test fun `register rejects tampered manifest`() {
        val (mgr, _, _) = newManager()
        val good = manifest("p", setOf(Capability.FILE_READ))
        val bad = good.copy(signature = "0".repeat(64))
        try {
            runBlocking { mgr.register(EchoPlugin("p"), bad) }
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("integrity"))
        }
    }

    // 2. Self-elevation forbidden
    @Test fun `grant fails if capability not in manifest`() = runBlocking {
        val (mgr, audit, _) = newManager()
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.FILE_READ)))
        val ok = mgr.grant("p", Capability.SMS_SEND)
        assertFalse(ok)
        assertTrue(audit.entries.any { it.result == "NOT_IN_MANIFEST" && !it.approved })
    }

    // 3. Deny by default (no grant -> denied)
    @Test fun `plugin without grant cannot read`() = runBlocking {
        val (mgr, _, _) = newManager()
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.FILE_READ)))
        mgr.activate("p")
        assertEquals(PluginResult.PermissionDenied, mgr.execute("p", PluginRequest("read")))
    }

    // 4. Persistent capability: FILE_READ works repeatedly
    @Test fun `granted FILE_READ persists across calls`() = runBlocking {
        val proxy = FakeHostProxy(readResult = FileResult.Ok("hi"))
        val (mgr, _, _) = newManager(proxy = proxy)
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.FILE_READ)))
        mgr.grant("p", Capability.FILE_READ)
        mgr.activate("p")
        val r1 = mgr.execute("p", PluginRequest("read"))
        val r2 = mgr.execute("p", PluginRequest("read"))
        assertEquals(PluginResult.Ok("hi"), r1)
        assertEquals(PluginResult.Ok("hi"), r2)
    }

    // 5. Dangerous capability: requires confirmation
    @Test fun `dangerous FILE_WRITE requires confirmation`() = runBlocking {
        val confirm = FakeConfirm(answer = false)
        val (mgr, _, _) = newManager(confirm = confirm)
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.FILE_WRITE)))
        mgr.grant("p", Capability.FILE_WRITE)
        mgr.activate("p")
        val r = mgr.execute("p", PluginRequest("write"))
        assertEquals(PluginResult.UserDenied, r)
        assertEquals(1, confirm.calls)
    }

    // 6. Dangerous capability: one-shot (consumed after first success)
    @Test fun `dangerous FILE_WRITE is consumed after first use`() = runBlocking {
        val confirm = FakeConfirm(answer = true)
        val (mgr, _, _) = newManager(confirm = confirm)
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.FILE_WRITE)))
        mgr.grant("p", Capability.FILE_WRITE)
        mgr.activate("p")
        val r1 = mgr.execute("p", PluginRequest("write"))
        assertEquals(PluginResult.Ok("wrote"), r1)
        assertEquals(PermissionState.CONSUMED, mgr.get("p")!!.states[Capability.FILE_WRITE])
        // Second use must fail (permission consumed)
        val r2 = mgr.execute("p", PluginRequest("write"))
        assertEquals(PluginResult.PermissionDenied, r2)
    }

    // 7. Dangerous capability denied by user does NOT consume permission
    @Test fun `user deny does not consume permission`() = runBlocking {
        val confirm = FakeConfirm(answer = false)
        val (mgr, _, _) = newManager(confirm = confirm)
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.FILE_WRITE)))
        mgr.grant("p", Capability.FILE_WRITE)
        mgr.activate("p")
        mgr.execute("p", PluginRequest("write"))
        // Permission stays ISSUED, owner may retry
        assertEquals(PermissionState.ISSUED, mgr.get("p")!!.states[Capability.FILE_WRITE])
        confirm.answer = true
        val r2 = mgr.execute("p", PluginRequest("write"))
        assertEquals(PluginResult.Ok("wrote"), r2)
    }

    // 8. Kill switch: revokeAll blocks subsequent calls
    @Test fun `revokeAll blocks subsequent calls`() = runBlocking {
        val (mgr, _, _) = newManager()
        val p = EchoPlugin("p")
        mgr.register(p, manifest("p", setOf(Capability.FILE_READ)))
        mgr.grant("p", Capability.FILE_READ)
        mgr.activate("p")
        mgr.revokeAll("p")
        assertTrue(p.revoked)
        assertEquals(PluginState.REVOKED, mgr.get("p")!!.pluginState)
        assertTrue(mgr.get("p")!!.states.values.all { it == PermissionState.REVOKED })
        assertEquals(PluginResult.Revoked, mgr.execute("p", PluginRequest("read")))
    }

    // 9. Cannot execute before activate
    @Test fun `execute before activate returns Revoked`() = runBlocking {
        val (mgr, _, _) = newManager()
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.FILE_READ)))
        mgr.grant("p", Capability.FILE_READ)
        val r = mgr.execute("p", PluginRequest("read"))
        assertEquals(PluginResult.Revoked, r)
    }

    // 10. Unknown plugin returns NOT_FOUND
    @Test fun `unknown plugin returns NOT_FOUND`() = runBlocking {
        val (mgr, _, _) = newManager()
        val r = mgr.execute("nope", PluginRequest("read"))
        assertTrue(r is PluginResult.Error && (r as PluginResult.Error).code == "NOT_FOUND")
    }

    // 11. Task/stage/run echoed into audit
    @Test fun `taskId stageId runId are echoed into audit`() = runBlocking {
        val audit = FakeAuditLogger()
        val proxy = FakeHostProxy(readResult = FileResult.Ok("hi"))
        val (mgr, _, _) = newManager(audit = audit, proxy = proxy)
        mgr.register(EchoPlugin("p"), manifest("p", setOf(Capability.FILE_READ)))
        mgr.grant("p", Capability.FILE_READ)
        mgr.activate("p")
        mgr.execute("p", PluginRequest(
            op = "read",
            taskId = "task_1", stageId = "stage_1", runId = "run_1",
        ))
        assertTrue(audit.entries.any {
            it.taskId == "task_1" && it.stageId == "stage_1" && it.runId == "run_1"
        })
    }

    // 12. Exception in plugin is caught and audited, not propagated
    @Test fun `exception in plugin is caught and audited`() = runBlocking {
        val audit = FakeAuditLogger()
        val (mgr, _, _) = newManager(audit = audit)
        val boom = object : Plugin {
            override val id = "p"
            override suspend fun execute(req: PluginRequest, ctx: PluginContext): PluginResult =
                throw RuntimeException("boom")
        }
        mgr.register(boom, manifest("p", setOf(Capability.FILE_READ)))
        mgr.activate("p")
        val r = mgr.execute("p", PluginRequest("read"))
        assertTrue(r is PluginResult.Error && (r as PluginResult.Error).code == "EXCEPTION")
        assertTrue(audit.entries.any { it.result.startsWith("EXCEPTION:") && !it.approved })
    }
}
