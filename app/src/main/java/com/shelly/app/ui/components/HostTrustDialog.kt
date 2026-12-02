package com.shelly.app.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.HostTrust
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class HostTrustPrompts {
    data class Pending(val host: HostTrust, val decision: CompletableDeferred<Boolean>)

    private val pending = MutableStateFlow<List<Pending>>(emptyList())
    val requests = pending.asStateFlow()

    suspend fun confirm(host: HostTrust): Boolean {
        val request = Pending(host, CompletableDeferred())
        pending.update { it + request }
        return try { request.decision.await() } finally { pending.update { it - request } }
    }
}

@Composable
fun HostTrustDialog(prompts: HostTrustPrompts) {
    val requests by prompts.requests.collectAsStateWithLifecycle()
    val request = requests.firstOrNull() ?: return
    val host = request.host
    val changed = host.previousFingerprint != null
    AlertDialog(
        onDismissRequest = { request.decision.complete(false) },
        title = { Text(if (changed) "Server fingerprint changed" else "Verify server fingerprint") },
        text = {
            val previous = host.previousFingerprint?.let { "\n\nPreviously trusted\n$it" }.orEmpty()
            Text("${host.endpoint} · ${host.algorithm}\n${host.fingerprint}$previous\n\nCompare the fingerprint with one from your server administrator before trusting it.")
        },
        confirmButton = { TextButton({ request.decision.complete(true) }) { Text(if (changed) "Replace trusted key" else "Trust and connect") } },
        dismissButton = { TextButton({ request.decision.complete(false) }) { Text("Cancel") } },
    )
}

