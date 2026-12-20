package com.lac.host

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lac.core.*
import com.lac.plugin.notes.NotesPlugin
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as LacApplication).container
        setContent { MaterialTheme { LacScreen(container) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LacScreen(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val manager = container.pluginManager
    val confirm = container.confirm

    var plugins by remember { mutableStateOf(manager.all()) }
    var logs by remember { mutableStateOf<List<AuditEntry>>(emptyList()) }
    val pending by confirm.pending.collectAsState()

    fun refresh() { plugins = manager.all() }

    suspend fun reloadLogs() { logs = container.auditLogger.latest(100) }

    LaunchedEffect(Unit) {
        val notes = NotesPlugin()
        val manifest = PluginManifest.withSignature(
            id = notes.id,
            version = "1.0",
            requested = setOf(Capability.FILE_READ, Capability.FILE_WRITE),
        )
        if (manager.get(notes.id) == null) {
            manager.register(notes, manifest)
        }
        refresh()
        reloadLogs()
    }

    Scaffold(topBar = { TopAppBar(title = { Text("LAC Host") }) }) { padding ->
        Column(Modifier.padding(padding).padding(16.dp).fillMaxSize()) {
            Text("Plugins", style = MaterialTheme.typography.titleMedium)
            LazyColumn(Modifier.weight(1f)) {
                items(plugins, key = { it.manifest.id }) { rp ->
                    PluginRow(
                        rp = rp,
                        onGrant = { cap ->
                            scope.launch {
                                manager.grant(rp.manifest.id, cap)
                                refresh()
                                reloadLogs()
                            }
                        },
                        onActivate = {
                            scope.launch {
                                manager.activate(rp.manifest.id)
                                refresh()
                                reloadLogs()
                            }
                        },
                        onRevoke = {
                            scope.launch {
                                manager.revokeAll(rp.manifest.id)
                                refresh()
                                reloadLogs()
                            }
                        },
                        onTest = {
                            scope.launch {
                                manager.execute(
                                    rp.manifest.id,
                                    PluginRequest(
                                        op = "append",
                                        args = mapOf("file" to "a.txt", "text" to "hello\n"),
                                        taskId = "task_1",
                                        stageId = "stage_1",
                                        runId = "run_1",
                                    ),
                                )
                                refresh()
                                reloadLogs()
                            }
                        },
                    )
                    HorizontalDivider()
                }
            }
            Text("Audit (latest)", style = MaterialTheme.typography.titleMedium)
            LazyColumn(Modifier.weight(1f)) {
                items(logs) { e ->
                    Text(
                        "${e.pluginId} | ${e.action} | ${e.result} | approved=${e.approved}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }

    pending?.let { p ->
        AlertDialog(
            onDismissRequest = { confirm.resolve(false) },
            title = { Text("Confirm action") },
            text = {
                Text(
                    "Plugin: ${p.pluginId}\n" +
                    "Capability: ${p.capability.key}\n" +
                    "Detail: ${p.detail}"
                )
            },
            confirmButton = { TextButton(onClick = { confirm.resolve(true) }) { Text("Allow") } },
            dismissButton = { TextButton(onClick = { confirm.resolve(false) }) { Text("Deny") } },
        )
    }
}

@Composable
fun PluginRow(
    rp: RegisteredPlugin,
    onGrant: (Capability) -> Unit,
    onActivate: () -> Unit,
    onRevoke: () -> Unit,
    onTest: () -> Unit,
) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text("${rp.manifest.id} [${rp.pluginState}]", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.padding(top = 4.dp)) {
            rp.manifest.requested.forEach { cap ->
                val state = rp.states[cap]
                val label = when (state) {
                    PermissionState.ISSUED -> "${cap.key} ✓"
                    PermissionState.CONSUMED -> "${cap.key} (used)"
                    PermissionState.REVOKED -> "${cap.key} ✗"
                    else -> cap.key
                }
                AssistChip(
                    onClick = { if (state != PermissionState.ISSUED) onGrant(cap) },
                    label = { Text(label) },
                )
                Spacer(Modifier.width(6.dp))
            }
        }
        Row(Modifier.padding(top = 4.dp)) {
            Button(onClick = onActivate) { Text("Activate") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onTest) { Text("Test append") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onRevoke) { Text("Revoke all") }
        }
    }
}
