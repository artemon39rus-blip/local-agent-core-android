package com.lac.core

/**
 * Shape/size checks on results coming back from HostProxy.
 * Rejects oversized or malformed values before they reach the plugin.
 */
object ResultValidator {
    const val MAX_FILE_BYTES: Int = 2 * 1024 * 1024
    const val MAX_HTTP_BYTES: Int = 1_000_000

    fun checkFile(r: FileResult): FileResult {
        if (r is FileResult.Ok && r.content.toByteArray(Charsets.UTF_8).size > MAX_FILE_BYTES) {
            return FileResult.Error("too_large")
        }
        return r
    }

    fun checkHttp(r: HttpResult): HttpResult {
        if (r is HttpResult.Ok && r.body.toByteArray(Charsets.UTF_8).size > MAX_HTTP_BYTES) {
            return HttpResult.Error("body_too_large")
        }
        return r
    }
}
