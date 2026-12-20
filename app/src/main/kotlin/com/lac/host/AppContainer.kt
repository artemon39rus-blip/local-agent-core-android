package com.lac.host

import android.content.Context
import com.lac.core.PluginManager
import com.lac.host.audit.AuditDatabase
import com.lac.host.audit.RoomAuditLogger
import com.lac.host.cloud.CloudConfig
import com.lac.host.cloud.OpenAiClient
import com.lac.host.proxy.AndroidHostProxy
import com.lac.host.ui.UiConfirmationProvider

/**
 * Manual DI. Single wiring point for the plugin layer.
 * No reflection, no dynamic loading — only compile-time dependencies.
 */
class AppContainer(context: Context) {
    private val appCtx: Context = context.applicationContext

    private val db: AuditDatabase = AuditDatabase.create(appCtx)
    val auditLogger: RoomAuditLogger = RoomAuditLogger(db.dao())

    // Cloud bridge: encrypted config + HTTPS client (gated by toggle).
    val cloudConfig: CloudConfig = CloudConfig(appCtx)
    private val openAiClient: OpenAiClient = OpenAiClient(cloudConfig)

    val hostProxy: AndroidHostProxy = AndroidHostProxy(
        context = appCtx,
        openAiClient = openAiClient,
    )
    val confirm: UiConfirmationProvider = UiConfirmationProvider()

    val pluginManager: PluginManager = PluginManager(
        audit = auditLogger,
        proxy = hostProxy,
        confirm = confirm,
    )
}
