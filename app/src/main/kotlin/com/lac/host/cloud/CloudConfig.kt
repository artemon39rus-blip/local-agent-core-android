package com.lac.host.cloud

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Encrypted storage for cloud bridge settings.
 *
 * Stored in EncryptedSharedPreferences (Android Keystore-backed).
 * The API key is NEVER written to the audit log, NEVER logged, and
 * NEVER returned to plugins.
 *
 * Toggle default: OFF.
 */
class CloudConfig(context: Context) {

    private val prefs: SharedPreferences = createPrefs(context.applicationContext)

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))
    val enabled: StateFlow<Boolean> = _enabled

    private val _model = MutableStateFlow(prefs.getString(KEY_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL)
    val model: StateFlow<String> = _model

    private val _limit = MutableStateFlow(prefs.getInt(KEY_LIMIT, DEFAULT_LIMIT))
    val limit: StateFlow<Int> = _limit

    private val _used = MutableStateFlow(prefs.getInt(KEY_USED, 0))
    val used: StateFlow<Int> = _used

    /** Returns true if a non-blank API key is stored. */
    fun hasKey(): Boolean = !prefs.getString(KEY_API, null).isNullOrBlank()

    /** Returns the stored API key or null. Caller must never log/print this. */
    internal fun getKey(): String? = prefs.getString(KEY_API, null)

    fun setKey(key: String) {
        // Trim whitespace on paste.
        prefs.edit().putString(KEY_API, key.trim()).apply()
    }

    fun clearKey() {
        prefs.edit().remove(KEY_API).apply()
    }

    fun setEnabled(v: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, v).apply()
        _enabled.value = v
    }

    fun setModel(m: String) {
        val norm = m.trim().ifEmpty { DEFAULT_MODEL }
        prefs.edit().putString(KEY_MODEL, norm).apply()
        _model.value = norm
    }

    fun setLimit(n: Int) {
        val norm = n.coerceIn(1, 1000)
        prefs.edit().putInt(KEY_LIMIT, norm).apply()
        _limit.value = norm
    }

    /** Increases usage counter. Returns true if within limit, false if limit exceeded. */
    fun tryConsume(): Boolean {
        val cur = _used.value
        if (cur >= _limit.value) return false
        val next = cur + 1
        prefs.edit().putInt(KEY_USED, next).apply()
        _used.value = next
        return true
    }

    /** Reset session counter (e.g. on app start / by owner action). */
    fun resetUsage() {
        prefs.edit().putInt(KEY_USED, 0).apply()
        _used.value = 0
    }

    /** Emergency stop: disable bridge and reset usage. Does NOT clear the key. */
    fun emergencyStop() {
        prefs.edit().putBoolean(KEY_ENABLED, false).putInt(KEY_USED, 0).apply()
        _enabled.value = false
        _used.value = 0
    }

    private fun createPrefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            "lac_cloud_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    companion object {
        const val DEFAULT_MODEL = "gpt-4o-mini"
        const val DEFAULT_LIMIT = 10

        private const val KEY_API = "api_key"
        private const val KEY_ENABLED = "cloud_enabled"
        private const val KEY_MODEL = "cloud_model"
        private const val KEY_LIMIT = "cloud_limit"
        private const val KEY_USED = "cloud_used"

        val SUGGESTED_MODELS = listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini")
    }
}
