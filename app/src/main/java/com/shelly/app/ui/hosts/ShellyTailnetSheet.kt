package com.shelly.app.ui.hosts

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.*
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val KeyPage = "https://login.tailscale.com/admin/settings/keys"
private const val SshGuide = "https://tailscale.com/kb/1193/tailscale-ssh"

/** Opens a page in the browser. False when no app can show it. */
@Composable
private fun rememberBrowser(): (String) -> Boolean {
    val context = LocalContext.current
    return remember(context) {
        { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.isSuccess }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ShellyTailnetSheet(tailnet: Tailnet, close: () -> Unit) {
    val state by tailnet.state.collectAsStateWithLifecycle()
    val saved = remember { runCatching { tailnet.config() }.getOrDefault(TailnetConfig()) }
    // The key is never put in saved instance state.
    var key by remember { mutableStateOf("") }
    var username by remember { mutableStateOf(saved.username) }
    var name by remember { mutableStateOf(saved.tailnet) }
    var advanced by remember { mutableStateOf(saved.tailnet.isNotEmpty()) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val browse = rememberBrowser()
    fun open(url: String) { if (!browse(url)) error = "No browser is available." }

    ShellySheet(close) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                .padding(start = PageGutter, end = PageGutter, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(ItemGap),
        ) {
            IconTile(BrandIcons.tailscale, ShellColors.TextHi, 48.dp)
            Text(if (state.connected) "Your tailnet" else "Connect your tailnet", Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium)
            Text("Find your Tailscale devices and sign in without a key or password. Keep the Tailscale app connected on this phone.",
                color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
            ShellyTextButton({ open(SshGuide) }) { Text("How Tailscale SSH works") }
            error?.let { StatusBanner(it, failed = true) }
            ShellTextField(key, { key = it.trim(); error = null }, if (state.connected) "API key saved · enter to replace" else "API key (tskey-api-…)",
                leadingIcon = ShellIcons.VpnKey, enabled = !working, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Password, imeAction = ImeAction.Next))
            Text("Encrypted on this phone and sent only to Tailscale. Keys expire after 90 days at most.",
                color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
            ShellyTextButton({ open(KeyPage) }) { Text("Create an API key") }
            ShellTextField(username, { username = it.trim() }, "SSH username", leadingIcon = ShellIcons.Person, enabled = !working,
                supportingText = "Used for devices you add. You can change it for each host.",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done))
            ShellyTextButton({ advanced = !advanced }) {
                Text(if (advanced) "Hide advanced settings" else "Advanced settings")
                ShellIcon(if (advanced) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null)
            }
            if (advanced) ShellTextField(name, { name = it.trim() }, "Tailnet", enabled = !working,
                supportingText = "Leave blank to use the key's own tailnet.",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ListGap), verticalAlignment = Alignment.CenterVertically) {
                ShellySecondaryButton(close, Modifier.weight(1f)) { Text("Cancel") }
                ShellyButton({
                    working = true
                    error = null
                    scope.launch {
                        try {
                            tailnet.connect(key, TailnetConfig(username, name))
                            close()
                        } catch (canceled: CancellationException) {
                            throw canceled
                        } catch (failure: Exception) {
                            error = tailscaleMessage(failure)
                        } finally { working = false }
                    }
                }, Modifier.weight(1f), enabled = !working && username.isNotBlank() && (key.isNotBlank() || state.connected)) {
                    Text(if (working) "Checking…" else if (state.connected) "Save" else "Connect")
                }
            }
            if (state.connected) ShellyTextButton({
                runCatching { tailnet.disconnect() }.onSuccess { close() }.onFailure { error = "Could not remove the key. Try again." }
            }, enabled = !working) { Text("Disconnect tailnet", color = ShellColors.Danger) }
        }
    }
}

/** Shown while Tailscale waits for someone to approve a login. */
@Composable
internal fun TailscaleApprovalDialog() {
    val waiting by TailscaleApprovals.active.collectAsStateWithLifecycle()
    val approval = waiting.firstOrNull() ?: return
    val browse = rememberBrowser()
    var opened by remember(approval) { mutableStateOf(false) }
    var failed by remember(approval) { mutableStateOf(false) }
    ShellyAlert(
        onDismissRequest = approval.cancel,
        title = { Text("Approve sign-in") },
        text = {
            Text(when {
                failed -> "No browser is available. Open this link on another device:\n${approval.url}"
                opened -> "Waiting for approval. Come back here when you finish, and ${approval.host} will connect."
                else -> "${approval.host} wants you to confirm this login at ${approval.domain}."
            })
        },
        confirmButton = {
            ShellyTextButton({ if (browse(approval.url)) opened = true else failed = true }) {
                Text(if (opened) "Open again" else "Open browser")
            }
        },
        dismissButton = { ShellyTextButton(approval.cancel) { Text("Cancel") } },
    )
}
