package com.lac.core

import java.security.MessageDigest
import java.util.regex.Pattern

/**
 * Structural validators, aligned with LAC v0.5 conventions.
 * These validate shape only — they never authorize actions.
 */
object Validation {
    private val SHA256_RE: Pattern = Pattern.compile("^[0-9a-f]{64}$")
    private val ID_RE: Pattern = Pattern.compile("^[A-Za-z0-9_.:-]{1,128}$")

    fun isValidSha256(s: String?): Boolean = s != null && SHA256_RE.matcher(s).matches()

    fun requireSha256(s: String?, field: String) {
        require(isValidSha256(s)) { "$field must be 64 lowercase hexadecimal characters" }
    }

    fun isValidId(s: String?): Boolean = s != null && ID_RE.matcher(s).matches()

    fun requireId(s: String?, field: String) {
        require(isValidId(s)) { "$field must match ${ID_RE.pattern()}" }
    }

    fun requirePositive(v: Long, field: String) {
        require(v > 0) { "$field must be positive" }
    }

    fun sha256Hex(text: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }
    }
}
