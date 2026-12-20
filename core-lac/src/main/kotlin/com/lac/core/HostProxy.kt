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

    /**
     * Outbound call to OpenAI API.
     * HostProxy implementation is responsible for:
     *  - checking the "Облачный мост" toggle (return Disabled if OFF);
     *  - session request limit (return SessionLimitReached);
     *  - using the stored API key (never exposed to plugins);
     *  - calling the API over HTTPS.
     */
    suspend fun cloudLlm(prompt: String, model: String): CloudLlmResult

    /**
     * Execute a command in Termux inside ~/projects/chartlens.
     * HostProxy implementation is responsible for:
     *  - whitelist check (return NotAllowed);
     *  - path sandbox enforcement (return SecurityViolation);
     *  - bridging to Termux (am broadcast or SSH);
     *  - timeout and output size limits.
     */
    suspend fun termuxExec(cmd: String): TermuxExecResult
}
