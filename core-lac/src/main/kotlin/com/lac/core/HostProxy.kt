package com.lac.core

/**
 * The ONLY place where real system access happens.
 * Implementations live in :app (Android) or test fakes.
 * Plugins never see this interface directly — they go through PluginContext.
 */
interface HostProxy {
    suspend fun readFile(relPath: String): FileResult
    suspend fun writeFile(relPath: String, content: String): FileResult
    suspend fun httpGet(url: String): HttpResult
    suspend fun sendSms(to: String, body: String): SmsResult
    suspend fun readContacts(limit: Int): ContactsResult
}
