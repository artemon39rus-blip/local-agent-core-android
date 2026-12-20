package com.lac.host.proxy

import android.content.Context
import com.lac.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URI

/**
 * Android implementation of HostProxy.
 *
 * File access is confined to filesDir/plugins_sandbox.
 * Path traversal is rejected (SecurityViolation).
 *
 * On stage 1:
 *  - network is disabled by default (empty allowlist);
 *  - SMS and Contacts are not implemented yet (return Error).
 *
 * The AndroidManifest does NOT request INTERNET / READ_CONTACTS / SEND_SMS.
 */
class AndroidHostProxy(
    private val context: Context,
    private val httpAllowlist: Set<String> = emptySet(),
) : HostProxy {

    private val root: File by lazy {
        File(context.filesDir, "plugins_sandbox").also { it.mkdirs() }
    }

    override suspend fun readFile(relPath: String): FileResult = withContext(Dispatchers.IO) {
        try {
            val f = resolve(relPath) ?: return@withContext FileResult.SecurityViolation
            if (!f.exists()) FileResult.NotFound else FileResult.Ok(f.readText())
        } catch (e: SecurityException) {
            FileResult.SecurityViolation
        } catch (e: Exception) {
            FileResult.Error(e.message ?: "io")
        }
    }

    override suspend fun writeFile(relPath: String, content: String): FileResult = withContext(Dispatchers.IO) {
        try {
            val f = resolve(relPath) ?: return@withContext FileResult.SecurityViolation
            f.parentFile?.mkdirs()
            f.writeText(content)
            FileResult.Ok(content)
        } catch (e: SecurityException) {
            FileResult.SecurityViolation
        } catch (e: Exception) {
            FileResult.Error(e.message ?: "io")
        }
    }

    override suspend fun httpGet(url: String): HttpResult = withContext(Dispatchers.IO) {
        // Network disabled by default: empty allowlist -> SecurityViolation.
        try {
            val u = URI(url).toURL()
            val host = u.host ?: return@withContext HttpResult.SecurityViolation
            if (host !in httpAllowlist) return@withContext HttpResult.SecurityViolation
            val conn = (u.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                requestMethod = "GET"
            }
            try {
                val code = conn.responseCode
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                HttpResult.Ok(code, body)
            } finally {
                conn.disconnect()
            }
        } catch (e: SecurityException) {
            HttpResult.SecurityViolation
        } catch (e: Exception) {
            HttpResult.Error(e.message ?: "io")
        }
    }

    override suspend fun sendSms(to: String, body: String): SmsResult =
        SmsResult.Error("not_implemented_stage1")

    override suspend fun readContacts(limit: Int): ContactsResult =
        ContactsResult.Error("not_implemented_stage1")

    /**
     * Resolves relPath inside the plugin sandbox.
     * Returns null if the canonical path escapes the sandbox (path traversal).
     */
    private fun resolve(rel: String): File? {
        val rootPath = root.canonicalPath
        val f = File(root, rel).canonicalFile
        val p = f.canonicalPath
        if (p != rootPath && !p.startsWith("$rootPath${File.separator}")) return null
        return f
    }
}
