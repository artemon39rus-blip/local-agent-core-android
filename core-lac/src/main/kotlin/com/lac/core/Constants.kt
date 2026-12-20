package com.lac.core

/** Mirror of LAC v0.5 vocabulary, scoped to the plugin layer. */
const val TRUST_MODE: String = "local_trust_mode"
const val SCHEMA_VERSION: Int = 1

enum class OperationOutcome(val value: String) {
    NOT_STARTED("NOT_STARTED"),
    IN_PROGRESS("IN_PROGRESS"),
    SUCCESS("SUCCESS"),
    FAILURE("FAILURE"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromValue(v: String): OperationOutcome? = values().firstOrNull { it.value == v }
    }
}

enum class PermissionState(val value: String) {
    ISSUED("ISSUED"),
    CONSUMED("CONSUMED"),
    EXPIRED("EXPIRED"),
    REVOKED("REVOKED"),
    INVALID("INVALID");

    companion object {
        fun fromValue(v: String): PermissionState? = values().firstOrNull { it.value == v }
    }
}
