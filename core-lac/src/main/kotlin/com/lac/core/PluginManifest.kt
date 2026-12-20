package com.lac.core

/**
 * Immutable plugin manifest. The signature is computed by the host over
 * a canonical representation; plugins cannot self-grant capabilities.
 */
data class PluginManifest(
    val id: String,
    val version: String,
    val requested: Set<Capability>,
    val signature: String,
) {
    init {
        Validation.requireId(id, "id")
        require(version.isNotBlank()) { "version must not be blank" }
        Validation.requireSha256(signature, "signature")
        require(requested.isNotEmpty()) { "requested capabilities must not be empty" }
    }

    fun canonical(): String =
        "$id|$version|${requested.map { it.key }.sorted().joinToString(",")}"

    companion object {
        fun withSignature(id: String, version: String, requested: Set<Capability>): PluginManifest {
            require(requested.isNotEmpty()) { "requested capabilities must not be empty" }
            val canonical = "$id|$version|${requested.map { it.key }.sorted().joinToString(",")}"
            val sig = Validation.sha256Hex(canonical)
            return PluginManifest(id, version, requested, sig)
        }
    }
}
