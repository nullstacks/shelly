package com.shelly.app.ui.hosts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.shelly.app.data.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HostEditScreen(hostId: String?, target: SshTarget?, onSaved: (String) -> Unit, onBack: () -> Unit) {
    val repo = ServiceLocator.repo
    val keys by repo.keys.collectAsState()
    val allHosts by repo.hosts.collectAsState()
    var h by remember { mutableStateOf(hostId?.let(repo::host) ?: Host(
        UUID.randomUUID().toString(), target?.address.orEmpty(), target?.address.orEmpty(),
        port = target?.port ?: 22, username = target?.username ?: "root",
    )) }
    var tags by remember { mutableStateOf(h.tags.joinToString(", ")) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var port by remember { mutableStateOf(h.port.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val original = hostId?.let(repo::host)
    val hasSavedPassword = original != null && original.address == h.address && original.port == port.toIntOrNull() &&
        original.username == h.username && repo.hasPassword(original.id)
    val portInRange = port.toIntOrNull()?.let { it in 1..65535 } == true
    val valid = h.label.isNotBlank() && h.address.isNotBlank() && h.username.isNotBlank() && portInRange &&
        (if (h.authType == AuthType.PASSWORD) password.isNotEmpty() || hasSavedPassword else keys.any { it.id == h.keyId })
    val identifier = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)

    Scaffold(
        containerColor = ShellColors.Ink,
        topBar = {
            // The divider has to share a Column with the bar: Scaffold places every topBar child at the same origin.
            Column {
                TopAppBar(
                    title = { Text(if (hostId == null) "New host" else "Edit host") },
                    navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                    actions = {
                        Button(modifier = Modifier.padding(end = 8.dp), shape = ControlShape, enabled = valid && !saving, onClick = {
                            val edited = h.copy(
                                label = h.label.trim(), port = port.toInt(), group = h.group.trim().ifEmpty { "Ungrouped" },
                                tags = tags.split(",").map(String::trim).filter(String::isNotEmpty).distinct(),
                                address = h.address.removeSurrounding("[", "]"),
                            )
                            val newPassword = password.takeIf { edited.authType == AuthType.PASSWORD && it.isNotEmpty() }
                            saving = true
                            error = null
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { repo.upsertHost(edited, newPassword) }
                                    onSaved(edited.id)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    error = failure.message ?: "Could not save this host."
                                } finally {
                                    saving = false
                                }
                            }
                        }) { Text(if (saving) "Saving…" else if (target != null) "Save & connect" else "Save") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = ShellColors.Ink),
                )
                HorizontalDivider(color = CardBorder)
            }
        },
    ) { pad ->
        ConstrainedContent(Modifier.padding(pad).consumeWindowInsets(pad)) {
            Column(
                Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = PageGutter),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                error?.let { StatusBanner(it, failed = true, modifier = Modifier.padding(top = 12.dp)) }

                SectionLabel("Connection", topPadding = 12.dp, bottomPadding = 0.dp)
                ShellTextField(
                    h.label, { h = h.copy(label = it) }, "Label", leadingIcon = Icons.AutoMirrored.Rounded.Label,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                )
                ShellTextField(
                    h.address, { h = h.copy(address = it.trim()) }, "Address (IP or hostname)",
                    leadingIcon = Icons.Rounded.Language, keyboardOptions = identifier,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    ShellTextField(
                        port, { port = it.filter(Char::isDigit).take(5) }, "Port", Modifier.weight(.38f),
                        isError = port.isNotEmpty() && !portInRange, supportingText = if (port.isNotEmpty() && !portInRange) "1–65535" else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    )
                    ShellTextField(
                        h.username, { h = h.copy(username = it.trim()) }, "Username", Modifier.weight(.62f),
                        leadingIcon = Icons.Rounded.Person,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                    )
                }

                SectionLabel("Authentication", topPadding = 12.dp, bottomPadding = 0.dp)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    AuthType.entries.forEachIndexed { index, type ->
                        SegmentedButton(
                            selected = h.authType == type,
                            onClick = { h = h.copy(authType = type) },
                            shape = SegmentedButtonDefaults.itemShape(index, AuthType.entries.size),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = ShellColors.AccentSurface, activeContentColor = ShellColors.Accent,
                                activeBorderColor = ShellColors.Online,
                                inactiveContainerColor = ShellColors.Ink, inactiveContentColor = ShellColors.TextLo,
                                inactiveBorderColor = ShellColors.FieldOutline,
                            ),
                        ) { Text(if (type == AuthType.KEY) "SSH key" else "Password") }
                    }
                }
                if (h.authType == AuthType.PASSWORD) {
                    ShellTextField(
                        password, { password = it }, if (hasSavedPassword) "Password saved · enter to replace" else "Password",
                        leadingIcon = Icons.Rounded.Lock,
                        trailingIcon = {
                            IconButton({ showPassword = !showPassword }) {
                                Icon(if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    if (showPassword) "Hide password" else "Show password")
                            }
                        },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                    )
                } else if (keys.isEmpty()) {
                    SurfaceCard {
                        Text("Generate or import an SSH key on the Keys tab.", Modifier.padding(16.dp),
                            color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    FieldLabel("Key")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        keys.forEach { k -> FilterChip(h.keyId == k.id, { h = h.copy(keyId = k.id) }, { Text(k.name) }) }
                    }
                }

                SectionLabel("Organize", topPadding = 12.dp, bottomPadding = 0.dp)
                ShellTextField(
                    h.group, { h = h.copy(group = it) }, "Group",
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                )
                ShellTextField(
                    tags, { tags = it }, "Tags (comma separated)",
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                )
                FieldLabel("System")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OsType.entries.forEach { FilterChip(h.os == it, { h = h.copy(os = it) }, { Text(when (it) {
                        OsType.MACOS -> "macOS"
                        OsType.RASPI -> "Raspberry Pi"
                        else -> it.name.lowercase().replaceFirstChar(Char::uppercase)
                    }) }) }
                }

                SectionLabel("Advanced", topPadding = 12.dp, bottomPadding = 0.dp)
                FieldLabel("Jump host")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(h.jumpHostId == null, { h = h.copy(jumpHostId = null) }, { Text("None") })
                    allHosts.filter { it.id != h.id }.forEach { o -> FilterChip(h.jumpHostId == o.id, { h = h.copy(jumpHostId = o.id) }, { Text(o.label) }) }
                }
                ShellTextField(
                    h.startupCommand, { h = h.copy(startupCommand = it) }, "Startup command (optional)", monospace = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                )
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FieldLabel("Keep-alive", Modifier.weight(1f))
                        Text(
                            if (h.keepAliveSec == 0) "Off" else "${h.keepAliveSec} s", color = ShellColors.Accent,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono),
                        )
                    }
                    Slider(h.keepAliveSec.toFloat(), { h = h.copy(keepAliveSec = it.toInt()) }, valueRange = 0f..120f)
                }
                val keyAuth = h.authType == AuthType.KEY
                SwitchRow(
                    "Forward SSH agent", if (keyAuth) null else "Available with SSH key authentication",
                    checked = h.agentForwarding && keyAuth, onCheckedChange = { h = h.copy(agentForwarding = it) },
                    enabled = keyAuth, contentPadding = PaddingValues(vertical = 8.dp),
                )
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = ShellColors.TextLo, style = MaterialTheme.typography.labelLarge)
}
