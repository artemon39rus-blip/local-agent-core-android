package com.lac.core

/**
 * Capabilities a plugin may request.
 *
 * dangerous = true  -> owner confirmation on every use + one-shot consumption.
 * dangerous = false -> persistent (granted once), but the host proxy still
 *                      enforces per-capability policies (e.g. cloud session
 *                      limit, network toggle).
 */
enum class Capability(val key: String, val dangerous: Boolean) {
    FILE_READ("file.read", false),
    FILE_WRITE("file.write", true),
    NET_HTTP("net.http", true),
    SMS_SEND("sms.send", true),
    CONTACTS_READ("contacts.read", true),
    /**
     * Outbound request to OpenAI API.
     * dangerous = false: consent is the "Облачный мост: ВКЛ" toggle,
     * session limit is enforced by HostProxy.
     */
    CLOUD_LLM("cloud.llm", false),
    /**
     * Execute a command in Termux inside ~/projects/chartlens.
     * dangerous = true: owner confirms each command, one-shot consumption.
     */
    TERMUX_EXEC("termux.exec", true);

    companion object {
        fun fromKey(key: String): Capability? = values().firstOrNull { it.key == key }
    }
}
