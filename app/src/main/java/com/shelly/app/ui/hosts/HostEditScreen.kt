package com.shelly.app.ui.hosts

import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.graphics.Color
import com.shelly.app.data.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HostEditScreen(hostId: String?, onBack: () -> Unit) {
    val repo = ServiceLocator.repo
    val keys by repo.keys.collectAsState()
    val allHosts by repo.hosts.collectAsState()
    var h by remember { mutableStateOf(hostId?.let(repo::host) ?: Host(UUID.randomUUID().toString(), "", "", group = "Ungrouped")) }
    var tags by remember { mutableStateOf(h.tags.joinToString(", ")) }
    var password by remember { mutableStateOf("") }
    var port by remember { mutableStateOf(h.port.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val original = hostId?.let(repo::host)
    val hasSavedPassword = original != null && original.address == h.address && original.port == port.toIntOrNull() &&
        original.username == h.username && repo.hasPassword(original.id)
    val valid = h.label.isNotBlank() && h.address.isNotBlank() && h.username.isNotBlank() &&
        port.toIntOrNull()?.let { it in 1..65535 } == true &&
        (if (h.authType == AuthType.PASSWORD) password.isNotEmpty() || hasSavedPassword else keys.any { it.id == h.keyId })

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (hostId == null) "New host" else "Edit host") },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    Button(modifier = Modifier.padding(end = PageGutter), shape = ControlShape, enabled = valid && !saving, onClick = {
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
                                onBack()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                error = failure.message ?: "Could not save this host."
                            } finally {
                                saving = false
                            }
                        }
                    }) { Text(if (saving) "Saving…" else "Save") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
            HorizontalDivider(color = CardBorder)
        },
    ) { pad ->
        Column(Modifier.padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = PageGutter)) {
            error?.let { Text(it, color = ShellColors.Danger, modifier = Modifier.padding(top = 12.dp)) }
            SectionLabel("CONNECTION")
            Field("Label", h.label, icon = Icons.AutoMirrored.Rounded.Label) { h = h.copy(label = it) }
            Field("Address (IP or hostname)", h.address, icon = Icons.Rounded.Language) { h = h.copy(address = it.trim()) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Port", port, Modifier.weight(.35f), KeyboardType.Number) { port = it.filter(Char::isDigit).take(5) }
                Field("Username", h.username, Modifier.weight(.65f), icon = Icons.Rounded.Person) { h = h.copy(username = it.trim()) }
            }

            SectionLabel("AUTHENTICATION")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AuthType.entries.forEach {
                    FilterChip(h.authType == it, { h = h.copy(authType = it) }, { Text(if (it == AuthType.KEY) "SSH key" else "Password") })
                }
            }
            Spacer(Modifier.height(10.dp))
            if (h.authType == AuthType.PASSWORD) {
                Field(if (hasSavedPassword) "Password saved · enter to replace" else "Password", password, keyboard = KeyboardType.Password, password = true, icon = Icons.Rounded.Lock) { password = it }
            } else if (keys.isEmpty()) {
                SurfaceCard {
                    Text("Generate or import an SSH key on the Keys tab.", Modifier.padding(12.dp),
                        color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
                }
            } else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                keys.forEach { k -> FilterChip(h.keyId == k.id, { h = h.copy(keyId = k.id) }, { Text(k.name) }) }
            }

            SectionLabel("ORGANIZE")
            Field("Group", h.group) { h = h.copy(group = it) }
            Field("Tags (comma separated)", tags) { tags = it }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OsType.entries.forEach { FilterChip(h.os == it, { h = h.copy(os = it) }, { Text(when (it) {
                    OsType.MACOS -> "macOS"
                    OsType.RASPI -> "Raspberry Pi"
                    else -> it.name.lowercase().replaceFirstChar(Char::uppercase)
                }) }) }
            }

            SectionLabel("ADVANCED")
            Text("Jump host", color = ShellColors.TextLo, style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(h.jumpHostId == null, { h = h.copy(jumpHostId = null) }, { Text("None") })
                allHosts.filter { it.id != h.id }.forEach { o -> FilterChip(h.jumpHostId == o.id, { h = h.copy(jumpHostId = o.id) }, { Text(o.label) }) }
            }
            Spacer(Modifier.height(10.dp))
            Field("Startup command (optional)", h.startupCommand) { h = h.copy(startupCommand = it) }
            Text("Keep-alive: ${h.keepAliveSec}s", color = ShellColors.TextLo, style = MaterialTheme.typography.labelMedium)
            Slider(h.keepAliveSec.toFloat(), { h = h.copy(keepAliveSec = it.toInt()) }, valueRange = 0f..120f)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Forward SSH agent", Modifier.weight(1f))
                Switch(h.agentForwarding && h.authType == AuthType.KEY, { h = h.copy(agentForwarding = it) },
                    enabled = h.authType == AuthType.KEY)
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun Field(
    label: String, value: String, modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text, password: Boolean = false, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onChange: (String) -> Unit,
) = OutlinedTextField(
    value, onChange, modifier.fillMaxWidth().padding(vertical = 5.dp), label = { Text(label) }, singleLine = true, leadingIcon = icon?.let { i -> { Icon(i, null) } },
    keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    shape = ControlShape,
    colors = OutlinedTextFieldDefaults.colors(
        unfocusedContainerColor = ShellColors.Surface, focusedContainerColor = ShellColors.Surface,
        unfocusedBorderColor = CardBorder,
    ),
)
