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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.shelly.app.data.SshKey
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeysScreen(onBack: () -> Unit) {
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
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var installing by remember { mutableStateOf<SshKey?>(null) }
    var installBusy by remember { mutableStateOf<String?>(null) }
    val hosts by repo.hosts.collectAsState()
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var byName by rememberSaveable { mutableStateOf(true) }
    var sortMenu by remember { mutableStateOf(false) }
    val shownKeys = remember(keys, query, byName) {
        val matches = keys.filter { it.name.contains(query.trim(), true) || it.type.contains(query.trim(), true) }
        if (byName) matches.sortedBy { it.name.lowercase() } else matches.asReversed()
    }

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

    val listState = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    ScreenScaffold(
        title = "SSH keys",
        compact = true,
        navigationIcon = { WorkspaceBack(onBack) },
        actions = {
            IconButton({ searching = !searching; if (!searching) query = "" }) {
                Icon(if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                    if (searching) "Close search" else "Search keys")
            }
            Box {
                IconButton({ sortMenu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort keys") }
                DropdownMenu(sortMenu, { sortMenu = false }) {
                    DropdownMenuItem({ Text("Name") }, { byName = true; sortMenu = false })
                    DropdownMenuItem({ Text("Newest first") }, { byName = false; sortMenu = false })
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (keys.isNotEmpty()) ShellFab("Add key", Icons.Rounded.Add, { sheet = true }, expanded = fabExpanded)
        },
    ) {
        LazyColumn(
            state = listState, contentPadding = PaddingValues(top = DetailTopInset, bottom = LocalDockInset.current + 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            installBusy?.let { label ->
                item {
                    SurfaceCard(Modifier.padding(horizontal = PageGutter)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Installing key on $label…", style = MaterialTheme.typography.bodyMedium)
                            LinearProgressIndicator(Modifier.fillMaxWidth(), trackColor = ShellColors.Raised)
                        }
                    }
                }
            }
            if (keys.isEmpty()) item {
                EmptyState(Icons.Rounded.VpnKey, "Add an SSH key", "Generate a new key or import an existing private key.",
                    Modifier.padding(top = 32.dp)) {
                    Spacer(Modifier.height(24.dp))
                    PrimaryAction("Add key", Icons.Rounded.Add, { sheet = true })
                }
            }
            if (searching && keys.isNotEmpty()) item {
                SearchField(query, { query = it }, "Search keys", Modifier.padding(horizontal = PageGutter, vertical = 6.dp))
            }
            if (keys.isNotEmpty() && shownKeys.isEmpty()) item {
                WorkspaceEmpty(Icons.Rounded.SearchOff, "No matching keys", "Try a different key name or type.")
            }
            items(shownKeys, key = SshKey::id) { key ->
                WorkspaceRow(
                    key.name, "${key.type} · ${key.bits} bit", Icons.Rounded.VpnKey,
                    Modifier.padding(horizontal = PageGutter), tint = ShellColors.Lilac,
                ) { selectedId = key.id }
            }
        }
    }

    keys.firstOrNull { it.id == selectedId }?.let { key ->
        AlertDialog(
            onDismissRequest = { selectedId = null },
            title = { Text(key.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                    Text("${key.type} · ${key.bits} bit · Added ${key.createdAt}", color = ShellColors.TextLo)
                    TagChip(if (key.hasPassphrase) "Passphrase protected" else "No passphrase")
                    Text("Fingerprint", style = MaterialTheme.typography.labelLarge)
                    SelectionContainer {
                        Text(key.fingerprint, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono))
                    }
                    val usedBy = hosts.filter { it.keyId == key.id }
                    if (usedBy.isNotEmpty()) {
                        Text("Used by ${usedBy.joinToString { it.label }}", color = ShellColors.TextLo,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({
                            context.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText(key.name, key.publicKey))
                            selectedId = null
                            scope.launch { snackbar.showSnackbar("Public key copied.") }
                        }, Modifier.weight(1f), shape = ControlShape, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy", maxLines = 1)
                        }
                        OutlinedButton({ selectedId = null; installing = key }, Modifier.weight(1f), shape = ControlShape,
                            enabled = hosts.isNotEmpty() && installBusy == null, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Icon(Icons.Rounded.CloudUpload, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Install", maxLines = 1)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ selectedId = null }) { Text("Done") } },
            dismissButton = {
                TextButton({ selectedId = null; deleting = key }) { Text("Delete", color = ShellColors.Danger) }
            },
        )
    }

    installing?.let { key ->
        com.shelly.app.ui.terminal.TerminalPicker(
            "Install ${key.name} on…", "Search hosts", hosts, { it.id }, { it.label }, { it.endpoint },
            onDismiss = { installing = null },
            onSelect = { host ->
                installing = null
                installBusy = host.label
                scope.launch {
                    try {
                        repo.installPublicKey(host.id, key.id, ServiceLocator.hostTrust::confirm)
                        val result = if (host.keyId == key.id) {
                            snackbar.showSnackbar("${key.name} is installed on ${host.label}.")
                            null
                        } else {
                            snackbar.showSnackbar("Installed on ${host.label}.", actionLabel = "Use this key",
                                duration = SnackbarDuration.Long)
                        }
                        if (result == SnackbarResult.ActionPerformed) {
                            withContext(Dispatchers.IO) {
                                val current = checkNotNull(repo.host(host.id)) { "This host has been removed." }
                                repo.upsertHost(current.copy(authType = com.shelly.app.data.AuthType.KEY, keyId = key.id), null)
                            }
                            snackbar.showSnackbar("${host.label} now signs in with ${key.name}.")
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        snackbar.showSnackbar(failure.message ?: "Could not install the key.")
                    } finally {
                        installBusy = null
                    }
                }
            },
        )
    }

    if (sheet) ModalBottomSheet({ sheet = false }, containerColor = ShellColors.Surface) {
        Column(Modifier.padding(start = PageGutter, end = PageGutter, bottom = 24.dp)) {
            Text("Add an SSH key", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
            ListItem({ Text("Generate new key") }, supportingContent = { Text("Ed25519, RSA or ECDSA") },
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
        var algorithm by remember{mutableStateOf("Ed25519")}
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
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if(uri==null)com.shelly.app.ui.navigation.Actions{
                        for(v in listOf("Ed25519","RSA","ECDSA"))FilterChip(algorithm==v,{algorithm=v},{Text(v)})
                    }
                    ShellTextField(name, { name = it }, "Key name", enabled = !busy)
                    ShellTextField(passphrase, { passphrase = it }, "Passphrase (optional)", enabled = !busy,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done))
                    error?.let { StatusBanner(it, failed = true) }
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
                            if (uri == null) com.shelly.app.data.device.generate(keyName,secret,algorithm)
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
            }) { Text("Delete", color = ShellColors.Danger) } },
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
