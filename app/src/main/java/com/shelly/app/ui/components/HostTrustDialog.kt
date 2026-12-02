package com.shelly.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.HostTrust
import com.shelly.app.ui.theme.Mono
import com.shelly.app.ui.theme.ShellColors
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
        icon = {
            Icon(
                if (changed) Icons.Rounded.Warning else Icons.Rounded.GppGood, null,
                tint = if (changed) ShellColors.Danger else ShellColors.Accent,
            )
        },
        title = { Text(if (changed) "Server fingerprint changed" else "Verify server fingerprint") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (changed) {
                    Text(
                        "This server presented a different key than the one you trusted before. Only continue if you expect the change.",
                        color = ShellColors.Danger, style = MaterialTheme.typography.bodyMedium,
                    )
                }
                FingerprintField("Server", "${host.endpoint} · ${host.algorithm}")
                FingerprintField("Fingerprint", host.fingerprint)
                host.previousFingerprint?.let { FingerprintField("Previously trusted", it) }
                Text(
                    "Compare the fingerprint with one from your server administrator before trusting it.",
                    color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            TextButton(
                { request.decision.complete(true) },
                colors = if (changed) ButtonDefaults.textButtonColors(contentColor = ShellColors.Danger) else ButtonDefaults.textButtonColors(),
            ) { Text(if (changed) "Replace trusted key" else "Trust and connect") }
        },
        dismissButton = { TextButton({ request.decision.complete(false) }) { Text("Cancel") } },
    )
}

@Composable
private fun FingerprintField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = ShellColors.TextLo, style = MaterialTheme.typography.labelMedium)
        SelectionContainer {
            Text(value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono))
        }
    }
}
