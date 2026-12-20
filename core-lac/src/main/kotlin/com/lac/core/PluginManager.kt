package com.lac.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

enum class PluginState { REGISTERED, ACTIVE, REVOKED }

data class RegisteredPlugin(
    val plugin: Plugin,
    val manifest: PluginManifest,
    val states: Map<Capability, PermissionState>,
    val pluginState: PluginState,
)

class PluginManager(
    private val audit: AuditLogger,
    private val proxy: HostProxy,
    private val confirm: ConfirmationProvider,
) {
    private val map = ConcurrentHashMap<String, RegisteredPlugin>()
    private val mutex = Mutex()

    val guard: PermissionGuard = object : PermissionGuard {
        override suspend fun check(pluginId: String, cap: Capability): Boolean {
            val rp = map[pluginId] ?: return false
            if (rp.pluginState != PluginState.ACTIVE) return false
            return rp.states[cap] == PermissionState.ISSUED
        }

        override suspend fun consume(pluginId: String, cap: Capability): Boolean {
            if (!cap.dangerous) {
                val rp = map[pluginId] ?: return false
                if (rp.pluginState != PluginState.ACTIVE) return false
                return rp.states[cap] == PermissionState.ISSUED
            }
            var ok = false
            mutex.withLock {
                val rp = map[pluginId] ?: return@withLock
                if (rp.pluginState != PluginState.ACTIVE) return@withLock
                if (rp.states[cap] != PermissionState.ISSUED) return@withLock
                val updated = rp.states.toMutableMap().apply {
                    put(cap, PermissionState.CONSUMED)
                }
                map[pluginId] = rp.copy(states = updated)
                ok = true
            }
            return ok
        }
    }

    suspend fun register(plugin: Plugin, manifest: PluginManifest) {
        require(plugin.id == manifest.id) { "plugin.id != manifest.id" }
        val expected = PluginManifest.withSignature(manifest.id, manifest.version, manifest.requested)
        require(expected.signature == manifest.signature) {
            "Manifest integrity check failed for ${manifest.id}"
        }
        mutex.withLock {
            map[plugin.id] = RegisteredPlugin(
                plugin = plugin,
                manifest = manifest,
                states = manifest.requested.associateWith { PermissionState.INVALID },
                pluginState = PluginState.REGISTERED,
            )
        }
        audit.log(AuditEntry(
            pluginId = plugin.id,
            action = "register",
            argsHash = manifest.signature,
            result = "OK",
            approved = true,
        ))
    }

    suspend fun grant(pluginId: String, cap: Capability): Boolean {
        val rp = map[pluginId] ?: return false
        if (cap !in rp.manifest.requested) {
            audit.log(AuditEntry(
                pluginId = pluginId,
                action = "grant:${cap.key}",
                argsHash = Validation.sha256Hex(cap.key),
                result = "NOT_IN_MANIFEST",
                approved = false,
            ))
            return false
        }
        mutex.withLock {
            val cur = map[pluginId] ?: return@withLock
            val updated = cur.states.toMutableMap().apply { put(cap, PermissionState.ISSUED) }
            map[pluginId] = cur.copy(states = updated)
        }
        audit.log(AuditEntry(
            pluginId = pluginId,
            action = "grant:${cap.key}",
            argsHash = Validation.sha256Hex(cap.key),
            result = "OK",
            approved = true,
        ))
        return true
    }

    suspend fun activate(pluginId: String) {
        val rp = map[pluginId] ?: return
        mutex.withLock {
            val cur = map[pluginId] ?: return@withLock
            map[pluginId] = cur.copy(pluginState = PluginState.ACTIVE)
        }
        rp.plugin.onActivate(contextFor(pluginId, null, null, null))
        audit.log(AuditEntry(
            pluginId = pluginId,
            action = "activate",
            argsHash = Validation.sha256Hex("activate"),
            result = "OK",
            approved = true,
        ))
    }

    suspend fun execute(pluginId: String, req: PluginRequest): PluginResult {
        val rp = map[pluginId] ?: return PluginResult.Error("NOT_FOUND", pluginId)
        if (rp.pluginState != PluginState.ACTIVE) return PluginResult.Revoked

        val argsHash = Validation.sha256Hex(
            req.args.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${it.value}" }
        )
        val result = try {
            rp.plugin.execute(req, contextFor(pluginId, req.taskId, req.stageId, req.runId))
        } catch (e: Exception) {
            audit.log(AuditEntry(
                pluginId = pluginId,
                action = "execute:${req.op}",
                argsHash = argsHash,
                result = "EXCEPTION:${e.message ?: e::class.simpleName}",
                approved = false,
                taskId = req.taskId, stageId = req.stageId, runId = req.runId,
            ))
            return PluginResult.Error("EXCEPTION", e.message ?: "")
        }
        audit.log(AuditEntry(
            pluginId = pluginId,
            action = "execute:${req.op}",
            argsHash = argsHash,
            result = result::class.simpleName ?: result.toString(),
            approved = result is PluginResult.Ok,
            taskId = req.taskId, stageId = req.stageId, runId = req.runId,
        ))
        return result
    }

    suspend fun revokeAll(pluginId: String) {
        val rp = map[pluginId] ?: return
        mutex.withLock {
            val cur = map[pluginId] ?: return@withLock
            val updated = cur.states.toMutableMap().apply {
                for (k in keys) put(k, PermissionState.REVOKED)
            }
            map[pluginId] = cur.copy(states = updated, pluginState = PluginState.REVOKED)
        }
        rp.plugin.onRevoked()
        audit.log(AuditEntry(
            pluginId = pluginId,
            action = "revokeAll",
            argsHash = Validation.sha256Hex("revokeAll"),
            result = "OK",
            approved = true,
        ))
    }

    /**
     * Owner-initiated re-approval after a revoke.
     * Returns the plugin to REGISTERED with NO permissions granted.
     * The owner must explicitly re-grant each capability.
     */
    suspend fun resetRevoked(pluginId: String): Boolean {
        var ok = false
        mutex.withLock {
            val cur = map[pluginId] ?: return@withLock
            if (cur.pluginState != PluginState.REVOKED) return@withLock
            val updated = cur.states.toMutableMap().apply {
                for (k in keys) put(k, PermissionState.INVALID)
            }
            map[pluginId] = cur.copy(states = updated, pluginState = PluginState.REGISTERED)
            ok = true
        }
        if (ok) {
            audit.log(AuditEntry(
                pluginId = pluginId,
                action = "resetRevoked",
                argsHash = Validation.sha256Hex("resetRevoked"),
                result = "OK",
                approved = true,
            ))
        }
        return ok
    }

    fun get(pluginId: String): RegisteredPlugin? = map[pluginId]
    fun all(): List<RegisteredPlugin> = map.values.toList()

    private fun contextFor(
        pluginId: String, taskId: String?, stageId: String?, runId: String?,
    ): PluginContext = DefaultPluginContext(
        pluginId = pluginId,
        guard = guard,
        proxy = proxy,
        audit = audit,
        confirm = confirm,
        taskId = taskId,
        stageId = stageId,
        runId = runId,
    )
}
