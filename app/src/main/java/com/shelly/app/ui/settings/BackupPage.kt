package com.shelly.app.ui.settings

import com.shelly.app.ui.design.*

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.shelly.app.data.*
import com.shelly.app.ui.navigation.*
import kotlinx.coroutines.*
import org.json.JSONArray

@Composable
internal fun BackupPage(blockers: List<String>, back: () -> Unit) {
    val busy = blockers.isNotEmpty()
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var restorePassword by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf(false) }
    var keys by remember { mutableStateOf(false) }
    var api by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Map<String, Any>?>(null) }
    var message by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    fun task(block: () -> Map<String, Any>?) {
        running = true
        scope.launch {
            try {
                pending = withContext(Dispatchers.IO) { block() }
                message = if (pending == null) "Backup saved" else "Archive verified"
                password = ""
                restorePassword = ""
            } catch (e: Exception) {
                message = "Check the passphrase, archive and file permissions."
            } finally {
                running = false
            }
        }
    }
    val create =
        rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { uri ->
            if (uri != null)
                task {
                    val bytes = Archive.seal(storage.export(pass, keys, api), password)
                    checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                    null
                }
        }
    val read =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null)
                task {
                    val data = java.io.ByteArrayOutputStream()
                    checkNotNull(resolver.openInputStream(uri)).use { input ->
                        val buf = ByteArray(8192)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            require(data.size() + n <= 16777216)
                            data.write(buf, 0, n)
                        }
                    }
                    storage.prepareBackup(Archive.open(data.toByteArray(), restorePassword))
                }
        }
    Page("Backup & restore", back) {
        Panel(
            "Encrypted archive",
            "Hosts, settings, workspaces and snippets. A lost passphrase cannot be recovered.",
        ) {
            ShellyField(
                password,
                { password = it },
                modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                label = { Text("Passphrase · 12+ characters") },
                singleLine = true,
                enabled = !running,
                visualTransformation = PasswordVisualTransformation(),
            )
            ShellyCheckRow(pass, { pass = it }, enabled = !running) { Text("Include passwords") }
            ShellyCheckRow(keys, { keys = it }, enabled = !running) { Text("Include SSH keys and passphrases") }
            ShellyCheckRow(api, { api = it }, enabled = !running) { Text("Include AI keys") }
            ShellyButton(
                { create.launch("Shelly.shellybackup") },
                enabled = !running && password.length >= 12,
            ) {
                Text("Export")
            }
        }
        Panel(
            "Restore from a file",
            "Enter the passphrase the backup was made with. You'll see what it contains before anything is replaced.",
        ) {
            ShellyField(
                restorePassword,
                { restorePassword = it },
                modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                label = { Text("Backup passphrase") },
                singleLine = true,
                enabled = !running,
                visualTransformation = PasswordVisualTransformation(),
            )
            val hint = when {
                busy -> "Close " + blockers.joinToString(", ") + " first. Restoring replaces the hosts they use."
                restorePassword.isEmpty() -> null
                restorePassword.length < 12 -> "Backup passphrases have at least 12 characters."
                else -> null
            }
            if (hint != null) Text(hint, color = com.shelly.app.ui.theme.ShellColors.Amber,
                style = MaterialTheme.typography.bodySmall)
            ShellySecondaryButton(
                { read.launch(arrayOf("*/*")) },
                enabled = !busy && !running && restorePassword.length >= 12,
            ) {
                Text("Open backup")
            }
        }
        if (running) ShellyProgress()
        if (message.isNotBlank()) Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    pending?.let { data ->
        val count = JSONArray(data["hosts"] as? String ?: "[]").length()
        ShellyConfirmation(
            "Replace local profiles?",
            "$count hosts, ${data.keys.count{it.startsWith("key:")}} keys, ${data.keys.count{it.startsWith("password:")}} passwords. Existing settings, hosts, keys, AI profiles and snippets will be replaced, including credentials omitted from this backup. Re-enter missing credentials. Shelly will reopen on Home.",
            { pending = null },
        ) {
            if (!running && !busy) {
                pending = null
                running = true
                scope.launch {
                    try {
                        withContext(NonCancellable) {
                            withContext(Dispatchers.IO) {
                                storage.applyBackup(data)
                                com.shelly.app.di.ServiceLocator.reload(context)
                            }
                            com.shelly.app.ui.sftp.Transfers.items.clear()
                            val restart =
                                android.content.Intent.makeRestartActivityTask(
                                    android.content.ComponentName(
                                        context,
                                        com.shelly.app.MainActivity::class.java,
                                    )
                                )
                            context.startActivity(restart)
                        }
                    } catch (e: Exception) {
                        message = "Restore failed. Check your archive."
                    } finally {
                        running = false
                    }
                }
            }
        }
    }
}
