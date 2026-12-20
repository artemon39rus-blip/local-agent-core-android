package com.lac.host.ui

import com.lac.core.Capability
import com.lac.core.ConfirmationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class PendingConfirmation(
    val pluginId: String,
    val capability: Capability,
    val detail: String,
    val deferred: CompletableDeferred<Boolean>,
)

/**
 * Bridges core's ConfirmationProvider to a Compose AlertDialog.
 *
 *  - core calls ask(...) -> suspends until UI resolves.
 *  - UI collects `pending` and calls resolve(true|false).
 *  - At most one confirmation is active at a time.
 */
class UiConfirmationProvider : ConfirmationProvider {
    private val _pending = MutableStateFlow<PendingConfirmation?>(null)
    val pending: StateFlow<PendingConfirmation?> = _pending

    override suspend fun ask(pluginId: String, capability: Capability, detail: String): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        _pending.value = PendingConfirmation(pluginId, capability, detail, deferred)
        return try {
            deferred.await()
        } finally {
            _pending.value = null
        }
    }

    fun resolve(answer: Boolean) {
        _pending.value?.deferred?.complete(answer)
    }
}
