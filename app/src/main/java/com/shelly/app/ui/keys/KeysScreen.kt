package com.shelly.app.ui.keys

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.shelly.app.data.SshKey
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeysScreen() {
    val repo = ServiceLocator.repo
    val keys by repo.keys.collectAsState()
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var sheet by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var source by rememberSaveable { mutableStateOf<Uri?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<SshKey?>(null) }

    val import = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val suggestedName = withContext(Dispatchers.IO) {
                runCatching {
                    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }
                }.getOrNull()
            }
            source = uri
            name = suggestedName.orEmpty()
            passphrase = ""
            error = null
            editing = true
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                ScreenHeader("Keys", "Manage your SSH identities") {
                    if (keys.isNotEmpty()) PrimaryAction("Add key", Icons.Rounded.Add, { sheet = true })
                }
            }
            if (keys.isEmpty()) item {
                EmptyPanel(Icons.Rounded.VpnKey, "Add an SSH key", "Generate a new key or import an existing private key.",
                    Modifier.padding(horizontal = PageGutter)) {
                    Spacer(Modifier.height(18.dp))
                    PrimaryAction("Add key", Icons.Rounded.Add, { sheet = true })
                }
            }
            items(keys, key = { it.id }) { key ->
                KeyCard(key, onDelete = { deleting = key }, onCopy = {
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText(key.name, key.publicKey))
                    scope.launch { snackbar.showSnackbar("Public key copied.") }
                })
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    if (sheet) ModalBottomSheet({ sheet = false }, containerColor = ShellColors.Surface) {
        Column(Modifier.padding(start = PageGutter, end = PageGutter, bottom = 28.dp)) {
            Text("Add an SSH key", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 10.dp))
            ListItem({ Text("Generate new key") }, supportingContent = { Text("Ed25519") },
                leadingContent = { IconTile(Icons.Default.AutoAwesome, ShellColors.Accent) },
                colors = ListItemDefaults.colors(containerColor = ShellColors.Surface),
                modifier = Modifier.clickable {
                    sheet = false
                    source = null
                    name = "id_ed25519"
                    passphrase = ""
                    error = null
                    editing = true
                })
            ListItem({ Text("Import from file") }, supportingContent = { Text("PEM / OpenSSH private key") },
                leadingContent = { IconTile(Icons.Default.FileOpen, ShellColors.Accent) },
                colors = ListItemDefaults.colors(containerColor = ShellColors.Surface),
                modifier = Modifier.clickable {
                    sheet = false
                    try {
                        import.launch("*/*")
                    } catch (_: ActivityNotFoundException) {
                        scope.launch { snackbar.showSnackbar("Android could not open a file picker.") }
                    }
                })
        }
    }

    if (editing) {
        val uri = source
        fun close() {
            editing = false
            source = null
            passphrase = ""
            error = null
        }
        AlertDialog(
            onDismissRequest = { if (!busy) close() },
            title = { Text(if (uri == null) "Generate SSH key" else "Import SSH key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, enabled = !busy, singleLine = true, label = { Text("Key name") })
                    OutlinedTextField(passphrase, { passphrase = it }, enabled = !busy, singleLine = true,
                        label = { Text("Passphrase (optional)") }, visualTransformation = PasswordVisualTransformation())
                    error?.let { Text(it, color = ShellColors.Danger) }
                }
            },
            confirmButton = {
                TextButton({
                    busy = true
                    error = null
                    val keyName = name
                    val secret = passphrase
                    scope.launch {
                        try {
                            if (uri == null) repo.generateKey(keyName, secret)
                            else {
                                val material = withContext(Dispatchers.IO) {
                                    checkNotNull(resolver.openInputStream(uri)) { "Could not open the private key." }
                                        .use(InputStream::readPrivateKey)
                                }
                                try { repo.importKey(keyName, material, secret) } finally { material.fill(0) }
                            }
                            close()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = failure.message ?: "Could not save the key."
                        } finally {
                            busy = false
                        }
                    }
                }, enabled = name.isNotBlank() && !busy) {
                    Text(if (busy) "Saving…" else if (uri == null) "Generate" else "Import")
                }
            },
            dismissButton = { TextButton(::close, enabled = !busy) { Text("Cancel") } },
        )
    }

    deleting?.let { key ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete ${key.name}?") },
            text = { Text("This removes the private key stored in Shelly.") },
            confirmButton = { TextButton({
                deleting = null
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { repo.deleteKey(key.id) } }
                        .onFailure { if (it !is CancellationException) snackbar.showSnackbar(it.message ?: "Could not delete the key.") }
                }
            }) { Text("Delete") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}

private fun InputStream.readPrivateKey(): ByteArray {
    val limit = 1024 * 1024
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    try {
        while (true) {
            val size = read(buffer)
            if (size < 0) break
            require(output.size() + size <= limit) { "The private key file exceeds 1 MB." }
            output.write(buffer, 0, size)
        }
        return output.toByteArray()
    } finally {
        buffer.fill(0)
        output.reset()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyCard(key: SshKey, onDelete: () -> Unit, onCopy: () -> Unit) {
    SurfaceCard(Modifier.padding(horizontal = PageGutter)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                IconTile(Icons.Rounded.VpnKey, ShellColors.Accent, 42.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(key.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${key.type} · ${key.bits} bit", style = MaterialTheme.typography.labelMedium, color = ShellColors.TextLo)
                }
                IconButton(onDelete) { Icon(Icons.Rounded.DeleteOutline, "Delete ${key.name}", tint = ShellColors.TextLo) }
            }
            Surface(shape = ControlShape, color = ShellColors.Ink) {
                Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Fingerprint", color = ShellColors.TextLo, style = MaterialTheme.typography.labelMedium)
                    Text(key.fingerprint, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), color = ShellColors.TextHi)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                TagChip(if (key.hasPassphrase) "Passphrase protected" else "No passphrase")
                TagChip("Added ${key.createdAt}")
            }
            HorizontalDivider(color = CardBorder)
            TextButton(onCopy) {
                Icon(Icons.Rounded.ContentCopy, null, Modifier.size(17.dp))
                Spacer(Modifier.width(7.dp))
                Text("Copy public key")
            }
        }
    }
}
