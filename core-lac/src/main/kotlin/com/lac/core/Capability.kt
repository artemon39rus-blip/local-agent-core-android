package com.lac.core

/**
 * Capabilities a plugin may request.
 * `dangerous = true` requires one-shot permission + explicit owner confirmation.
 */
enum class Capability(val key: String, val dangerous: Boolean) {
    FILE_READ("file.read", false),
    FILE_WRITE("file.write", true),
    NET_HTTP("net.http", true),
    SMS_SEND("sms.send", true),
    CONTACTS_READ("contacts.read", true);

    companion object {
        fun fromKey(key: String): Capability? = values().firstOrNull { it.key == key }
    }
}
