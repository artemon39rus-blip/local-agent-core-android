package com.lac.core

/**
 * The only channel through which a plugin can touch system resources.
 * All methods go through PermissionGuard -> HostProxy -> ResultValidator.
 */
interface PluginContext {
    suspend fun readFile(relPath: String): FileResult
    suspend fun writeFile(relPath: String, content: String): FileResult
    suspend fun httpGet(url: String): HttpResult
    suspend fun sendSms(to: String, body: String): SmsResult
    suspend fun readContacts(limit: Int): ContactsResult
    suspend fun cloudLlm(prompt: String, model: String): CloudLlmResult
    suspend fun termuxExec(cmd: String): TermuxExecResult
}

sealed interface FileResult {
    data class Ok(val content: String) : FileResult
    object NotFound : FileResult
    object PermissionDenied : FileResult
    object UserDenied : FileResult
    object SecurityViolation : FileResult
    data class Error(val msg: String) : FileResult
}

sealed interface HttpResult {
    data class Ok(val status: Int, val body: String) : HttpResult
    object PermissionDenied : HttpResult
    object UserDenied : HttpResult
    object SecurityViolation : HttpResult
    data class Error(val msg: String) : HttpResult
}

sealed interface SmsResult {
    object Ok : SmsResult
    object PermissionDenied : SmsResult
    object UserDenied : SmsResult
    data class Error(val msg: String) : SmsResult
}

data class Contact(val name: String, val phone: String)

sealed interface ContactsResult {
    data class Ok(val contacts: List<Contact>) : ContactsResult
    object PermissionDenied : ContactsResult
    object UserDenied : ContactsResult
    data class Error(val msg: String) : ContactsResult
}

sealed interface CloudLlmResult {
    data class Ok(val text: String, val model: String) : CloudLlmResult
    /** Облачный мост выключен переключателем. */
    object Disabled : CloudLlmResult
    /** Закончился лимит запросов в сессии. */
    object SessionLimitReached : CloudLlmResult
    object PermissionDenied : CloudLlmResult
    object UserDenied : CloudLlmResult
    object SecurityViolation : CloudLlmResult
    data class Error(val msg: String) : CloudLlmResult
}

sealed interface TermuxExecResult {
    data class Ok(val exitCode: Int, val stdout: String, val stderr: String) : TermuxExecResult
    /** Команда не в белом списке. */
    object NotAllowed : TermuxExecResult
    object PermissionDenied : TermuxExecResult
    object UserDenied : TermuxExecResult
    object SecurityViolation : TermuxExecResult
    data class Error(val msg: String) : TermuxExecResult
}
