package com.lac.host

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.lac.core.*
import com.lac.host.cloud.CloudConfig
import com.lac.plugin.cloudllm.CloudLlmPlugin
import com.lac.plugin.notes.NotesPlugin
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as LacApplication).container
        setContent { MaterialTheme { LacScreen(container) } }
    }
}

private const val CLOUD_LLM_PLUGIN_ID = "com.lac.plugin.cloudllm"
private const val NOTES_PLUGIN_ID = "com.lac.plugin.notes"

private fun pluginStateRu(state: PluginState): String = when (state) {
    PluginState.REGISTERED -> "ЗАРЕГИСТРИРОВАН"
    PluginState.ACTIVE -> "АКТИВЕН"
    PluginState.REVOKED -> "ОТОЗВАН"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LacScreen(container: AppContainer) {
    var selectedTab by remember { mutableStateOf(0) }
    val confirm = container.confirm
    val pending by confirm.pending.collectAsState()

    Scaffold(topBar = { TopAppBar(title = { Text("LAC Хост") }) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Плагины") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Облачный мост") })
            }
            when (selectedTab) {
                0 -> PluginsTab(container)
                1 -> CloudBridgeTab(container)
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

private suspend fun registerBuiltInPlugins(manager: PluginManager) {
    val notes = NotesPlugin()
    if (manager.get(notes.id) == null) {
        manager.register(notes, PluginManifest.withSignature(
            id = notes.id, version = "1.0",
            requested = setOf(Capability.FILE_READ, Capability.FILE_WRITE),
        ))
    }
    val cloud = CloudLlmPlugin()
    if (manager.get(cloud.id) == null) {
        manager.register(cloud, PluginManifest.withSignature(
            id = cloud.id, version = "1.0",
            requested = setOf(Capability.CLOUD_LLM),
        ))
    }
}

@Composable
fun PluginsTab(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val manager = container.pluginManager

    var plugins by remember { mutableStateOf(manager.all()) }
    var logs by remember { mutableStateOf<List<AuditEntry>>(emptyList()) }

    fun refresh() { plugins = manager.all() }
    suspend fun reloadLogs() { logs = container.auditLogger.latest(100) }

    LaunchedEffect(Unit) {
        registerBuiltInPlugins(manager)
        refresh()
        reloadLogs()
    }

    Column(Modifier.padding(16.dp).fillMaxSize()) {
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
                                NOTES_PLUGIN_ID,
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

        Row(Modifier.padding(top = 6.dp)) {
            Button(onClick = onActivate) { Text("Активировать") }
            if (rp.manifest.id == NOTES_PLUGIN_ID) {
                Spacer(Modifier.width(8.dp))
                Button(onClick = onTest) { Text("Тест записи") }
            }
        }

        Row(Modifier.padding(top = 6.dp)) {
            if (rp.pluginState == PluginState.REVOKED) {
                Button(onClick = onReset) { Text("Переодобрить") }
            } else {
                OutlinedButton(onClick = onRevoke) { Text("Отозвать всё") }
            }
        }
    }
}

@Composable
fun CloudBridgeTab(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val config = container.cloudConfig
    val manager = container.pluginManager

    val enabled by config.enabled.collectAsState()
    val model by config.model.collectAsState()
    val used by config.used.collectAsState()
    val limit by config.limit.collectAsState()

    var keyInput by remember { mutableStateOf("") }
    var modelInput by remember { mutableStateOf(model) }
    var keyVisible by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showStopDialog by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }

    LaunchedEffect(model) { modelInput = model }

    Column(
        Modifier.padding(16.dp).fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        Text("Облачный мост", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Использовать облако", Modifier.weight(1f))
            Switch(
                checked = enabled,
                onCheckedChange = { newValue ->
                    if (newValue && !config.hasKey()) {
                        message = "Сначала сохраните API-ключ"
                        messageIsError = true
                    } else {
                        config.setEnabled(newValue)
                        message = if (newValue) "Облачный мост включён" else "Облачный мост выключен"
                        messageIsError = false
                    }
                },
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "Ключ API: ${if (config.hasKey()) "сохранён (зашифрован)" else "не задан"}",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Запросов в сессии: $used / $limit",
            style = MaterialTheme.typography.bodyMedium,
        )

        message?.let {
            Spacer(Modifier.height(4.dp))
            Text(
                it,
                color = if (messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Spacer(Modifier.height(16.dp))
        Text("API-ключ", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = keyInput,
            onValueChange = { keyInput = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("API-ключ") },
            placeholder = { Text("sk-...") },
            visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { keyVisible = !keyVisible }) {
                    Text(if (keyVisible) "Скрыть" else "Показать")
                }
            },
            singleLine = true,
        )

        Spacer(Modifier.height(16.dp))
        Text("Модель", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = modelInput,
            onValueChange = { modelInput = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Модель") },
            placeholder = { Text(CloudConfig.DEFAULT_MODEL) },
            singleLine = true,
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            CloudConfig.SUGGESTED_MODELS.forEach { m ->
                AssistChip(
                    onClick = { modelInput = m },
                    label = { Text(m) },
                )
                Spacer(Modifier.width(6.dp))
            }
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { showSaveDialog = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Сохранить и подтвердить")
        }

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                scope.launch {
                    val r = manager.execute(
                        CLOUD_LLM_PLUGIN_ID,
                        PluginRequest(
                            op = "chat",
                            args = mapOf("prompt" to "Привет, ответь одним словом."),
                        ),
                    )
                    message = when (r) {
                        is PluginResult.Ok -> "Ответ: ${r.data.take(200)}"
                        is PluginResult.Error -> "Ошибка: ${r.code} (${r.msg})"
                        PluginResult.PermissionDenied -> "Нужно разрешение cloud.llm — вкладка Плагины"
                        PluginResult.UserDenied -> "Отменено"
                        PluginResult.Revoked -> "Плагин не активен — активируйте во вкладке Плагины"
                        is PluginResult.Unknown -> "Неизвестный результат"
                    }
                    messageIsError = r !is PluginResult.Ok
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Тест облака (через плагин)")
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { showStopDialog = true },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Аварийный стоп")
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Сохранить настройки?") },
            text = {
                Text(
                    "Ключ: ${if (keyInput.isNotBlank()) "новый (будет зашифрован)" else "не менять"}\n" +
                    "Модель: ${modelInput.ifBlank { CloudConfig.DEFAULT_MODEL }}"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (keyInput.isNotBlank()) config.setKey(keyInput)
                    config.setModel(modelInput)
                    keyInput = ""
                    showSaveDialog = false
                    message = "Настройки сохранены"
                    messageIsError = false
                }) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Отмена") }
            },
        )
    }

    if (showStopDialog) {
        AlertDialog(
            onDismissRequest = { showStopDialog = false },
            title = { Text("Аварийный стоп") },
            text = { Text("Облачный мост будет выключен, счётчик запросов сброшен. API-ключ сохраняется.") },
            confirmButton = {
                TextButton(onClick = {
                    config.emergencyStop()
                    showStopDialog = false
                    message = "Облачный мост остановлен"
                    messageIsError = false
                }) { Text("Стоп") }
            },
            dismissButton = {
                TextButton(onClick = { showStopDialog = false }) { Text("Отмена") }
            },
        )
    }
}
