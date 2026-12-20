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

private fun pluginStateRu(state: PluginState): String = when (state) {
    PluginState.REGISTERED -> "ЗАРЕГИСТРИРОВАН"
    PluginState.ACTIVE -> "АКТИВЕН"
    PluginState.REVOKED -> "ОТОЗВАН"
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

    Scaffold(topBar = { TopAppBar(title = { Text("LAC Хост") }) }) { padding ->
        Column(Modifier.padding(padding).padding(16.dp).fillMaxSize()) {
            Text("Плагины", style = MaterialTheme.typography.titleMedium)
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
                        onReset = {
                            scope.launch {
                                manager.resetRevoked(rp.manifest.id)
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
            Text("Журнал (последние)", style = MaterialTheme.typography.titleMedium)
            LazyColumn(Modifier.weight(1f)) {
                items(logs) { e ->
                    Text(
                        "${e.pluginId} | ${e.action} | ${e.result} | одобрено=${e.approved}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }

    pending?.let { p ->
        AlertDialog(
            onDismissRequest = { confirm.resolve(false) },
            title = { Text("Подтвердите действие") },
            text = {
                Text(
                    "Плагин: ${p.pluginId}\n" +
                    "Право: ${p.capability.key}\n" +
                    "Описание: ${p.detail}"
                )
            },
            confirmButton = { TextButton(onClick = { confirm.resolve(true) }) { Text("Разрешить") } },
            dismissButton = { TextButton(onClick = { confirm.resolve(false) }) { Text("Запретить") } },
        )
    }
}

@Composable
fun PluginRow(
    rp: RegisteredPlugin,
    onGrant: (Capability) -> Unit,
    onActivate: () -> Unit,
    onRevoke: () -> Unit,
    onReset: () -> Unit,
    onTest: () -> Unit,
) {
    Column(Modifier.padding(vertical = 8.dp).fillMaxWidth()) {
        Text("${rp.manifest.id} [${pluginStateRu(rp.pluginState)}]",
            style = MaterialTheme.typography.titleSmall)

        Row(Modifier.padding(top = 4.dp)) {
            rp.manifest.requested.forEach { cap ->
                val state = rp.states[cap]
                val label = when (state) {
                    PermissionState.ISSUED -> "${cap.key} ✓"
                    PermissionState.CONSUMED -> "${cap.key} (израсх.)"
                    PermissionState.REVOKED -> "${cap.key} ✗"
                    else -> "${cap.key} +"
                }
                AssistChip(
                    onClick = { if (state != PermissionState.ISSUED) onGrant(cap) },
                    label = { Text(label) },
                )
                Spacer(Modifier.width(6.dp))
            }
        }

        // Первая строка действий
        Row(Modifier.padding(top = 6.dp)) {
            Button(onClick = onActivate) { Text("Активировать") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onTest) { Text("Тест записи") }
        }

        // Вторая строка действий — сюда вынесено «Отозвать всё» / «Переодобрить»
        Row(Modifier.padding(top = 6.dp)) {
            if (rp.pluginState == PluginState.REVOKED) {
                Button(onClick = onReset) { Text("Переодобрить") }
            } else {
                OutlinedButton(onClick = onRevoke) { Text("Отозвать всё") }
            }
        }
    }
}
