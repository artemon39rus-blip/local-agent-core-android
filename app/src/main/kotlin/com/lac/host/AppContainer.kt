package com.lac.host

import android.content.Context
import com.lac.core.PluginManager
import com.lac.host.audit.AuditDatabase
import com.lac.host.audit.RoomAuditLogger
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
    val hostProxy: AndroidHostProxy = AndroidHostProxy(appCtx)
    val confirm: UiConfirmationProvider = UiConfirmationProvider()

    val pluginManager: PluginManager = PluginManager(
        audit = auditLogger,
        proxy = hostProxy,
        confirm = confirm,
    )
}
