package com.shelly.app.ui.ai

import com.shelly.app.ui.design.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.*
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AiSettingsScreen(vm: AssistantViewModel, onBack: () -> Unit) {
    val saved = vm.config
    var draft by remember { mutableStateOf(saved) }
    // Never put credentials in a saved-state bundle. Null means leave the stored key alone.
    var key by remember { mutableStateOf<String?>(null) }
    var fetched by remember { mutableStateOf<List<String>?>(null) }
    var loading by remember { mutableStateOf<Job?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var clear by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val busy = loading != null
    val dirty = draft != saved || key != null
    val address = remember(draft.endpoint) { runCatching { aiBaseUrl(draft.endpoint) }.getOrNull() }
    val storedKey = vm.hasKey && key == null && address?.toString() == saved.endpoint
    val valid = address != null && draft.model.isNotBlank()

    fun back() {
        if (dirty) discard = true else onBack()
    }
    BackHandler { back() }
    fun stop() {
        loading?.cancel()
        loading = null
        notice = null
    }
    fun probe(test: Boolean) {
        if (busy || !saved.enabled || address == null || (test && !valid)) return
        notice = null
        val task = scope.launch(start = CoroutineStart.LAZY) {
            try {
                if (test) {
                    vm.test(draft, key)
                    notice = "Connected to " + draft.model.trim()
                } else fetched = vm.models(draft, key)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failure = aiErrorMessage(error)
            } finally {
                if (loading === coroutineContext.job) loading = null
            }
        }
        loading = task
        task.start()
    }

    var sheet by remember { mutableStateOf<String?>(null) }
    ScreenScaffold(
        "AI Assistant", compact = true, navigationIcon = { WorkspaceBack(::back) },
        actions = {
            if (saved.enabled) ShellyTextButton({
                try {
                    vm.save(draft, key)
                    key = null
                    draft = vm.config
                    onBack()
                } catch (e: AiError) { failure = e.message }
            }, enabled = !busy && valid) { Text("Save") }
        },
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = PageGutter).padding(top = 16.dp, bottom = LocalDockInset.current + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ShellySection {
                SwitchRow("Enable AI Assistant",
                    if (saved.enabled) "Available in Library and terminal tabs" else "Off. Nothing is sent anywhere.",
                    saved.enabled, {
                        stop()
                        try {
                            vm.enable(it)
                            draft = vm.config
                            key = null
                            fetched = null
                        } catch (e: AiError) { failure = e.message }
                    }, icon = ShellIcons.Assistant)
            }
            if (!saved.enabled) {
                Intro()
                if (vm.hasKey) ShellySecondaryButton({
                    try { vm.save(saved, "") } catch (e: AiError) { failure = e.message }
                }, Modifier.fillMaxWidth()) { Text("Remove saved key") }
                return@Column
            }

            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Provider", Modifier.weight(1f), topPadding = 0.dp, bottomPadding = 0.dp)
                val (status, tint) = when {
                    busy -> "Connecting…" to ShellColors.Amber
                    notice != null -> "Connected" to ShellColors.Online
                    address == null -> "Check URL" to ShellColors.Danger
                    draft.model.isBlank() -> "Choose a model" to ShellColors.Amber
                    dirty -> "Unsaved" to ShellColors.Accent
                    else -> "Ready" to ShellColors.Online
                }
                Row(Modifier.background(tint.copy(alpha = .12f), CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(7.dp).background(tint, CircleShape))
                    Text(status, color = tint, style = MaterialTheme.typography.labelMedium)
                }
            }
            val preset = AiPresets.firstOrNull { address?.host == it.host }?.name ?: "Custom"
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiPresets.forEach { p ->
                    ShellyFilter(preset == p.name, {
                        if (!busy && preset != p.name) {
                            key = null
                            draft = draft.copy(endpoint = p.url, model = "")
                            notice = null
                        }
                    }, { Text(p.name) }, leadingIcon = {
                        val icon = when (p.name) {
                            "OpenAI" -> BrandIcons.openai
                            "Anthropic" -> BrandIcons.anthropic
                            "Ollama" -> BrandIcons.ollama
                            "OpenRouter" -> ShellIcons.Route
                            else -> ShellIcons.Bolt
                        }
                        ShellIcon(ShellIcons.compact(icon), null, Modifier.size(18.dp))
                    }, shape = CircleShape)
                }
                ShellyFilter(preset == "Custom", {
                    if (!busy && preset != "Custom") {
                        key = null
                        draft = draft.copy(endpoint = "https://", model = "")
                        notice = null
                    }
                }, { Text("Custom") }, shape = CircleShape)
            }
            SurfaceCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShellTextField(draft.endpoint, {
                        if (it != draft.endpoint) {
                            key = null
                            draft = draft.copy(endpoint = it, model = "")
                            notice = null
                        }
                    }, "API base URL", enabled = !busy, leadingIcon = ShellIcons.Link, isError = address == null,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                        supportingText = if (address == null) "Use HTTPS, or HTTP on localhost." else null)
                    ShellTextField(key.orEmpty(), { key = it; notice = null },
                        if (storedKey) "API key saved · type to replace" else "API key",
                        enabled = !busy, leadingIcon = ShellIcons.Key,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                        trailingIcon = {
                            if (storedKey || !key.isNullOrEmpty()) ShellyIconButton({ key = ""; notice = null }, enabled = !busy) {
                                ShellIcon(ShellIcons.DeleteOutline, "Remove API key")
                            }
                        },
                        supportingText = if (vm.hasKey && !storedKey && key.isNullOrEmpty()) "Saving will remove the previous key."
                            else "Encrypted on this device.")
                    ShellTextField(draft.model, { draft = draft.copy(model = it); notice = null }, "Model ID",
                        enabled = !busy, leadingIcon = ShellIcons.Memory,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii))
                    if (busy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ShellyProgress(Modifier.weight(1f))
                            ShellyTextButton(::stop) { Text("Cancel") }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShellySecondaryButton({ probe(false) }, Modifier.weight(1f), enabled = address != null,
                                contentPadding = PaddingValues(horizontal = 12.dp)) {
                                ShellIcon(ShellIcons.compact(ShellIcons.Search), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Fetch models", maxLines = 1)
                            }
                            ShellySecondaryButton({ probe(true) }, Modifier.weight(1f), enabled = valid,
                                contentPadding = PaddingValues(horizontal = 12.dp)) {
                                ShellIcon(ShellIcons.compact(ShellIcons.Bolt), null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Test connection", maxLines = 1)
                            }
                        }
                    }
                    notice?.let { StatusBanner(it, failed = false, successPose = Pose.Assistant) }
                }
            }

            ShellySection(title = "Chat") {
                SwitchRow("Stream responses", "Show replies as they're written", draft.stream,
                    { draft = draft.copy(stream = it); notice = null }, enabled = !busy, icon = ShellIcons.Bolt)
                GroupDivider()
                SwitchRow("Show Run button", "Adds Run next to commands. It sends one line and presses Enter.",
                    draft.showRun, { draft = draft.copy(showRun = it) }, enabled = !busy, icon = ShellIcons.PlayArrow)
                GroupDivider()
                SwitchRow("Attach visible output", "Opening the assistant in a terminal attaches the current screen. You can review or remove it before sending.",
                    draft.autoAttach, { draft = draft.copy(autoAttach = it) }, enabled = !busy, icon = ShellIcons.AttachFile)
            }
            ShellySection(title = "Agent") {
                SwitchRow("Agent mode", "Lets the assistant run commands and edit files on a host you choose.",
                    draft.agent, { draft = draft.copy(agent = it) }, enabled = !busy, icon = ShellIcons.Terminal)
            }
            Text("The agent starts by asking before each change. Shelly’s checks catch many risky commands, but they are not a sandbox. " +
                "Command output and files it reads go to your provider, and tasks use more tokens than chat. " +
                "Changing this setting clears open chats.",
                Modifier.padding(horizontal = CardInset), style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
            ShellyField(
                draft.instructions, { draft = draft.copy(instructions = it.take(4000)) },
                Modifier.fillMaxWidth(), label = { Text("Custom instructions") }, minLines = 3,
                placeholder = { Text("For example: prefer POSIX shell and explain flags.") }, shape = ControlShape,
            )

            ShellySection(title = "Advanced") {
                val count = remember(sheet) { runCatching { providers(storage).size }.getOrDefault(0) }
                GroupRow("Saved providers", if (count == 0) "Switch models in one tap" else "$count saved",
                    ShellIcons.Layers, tint = ShellColors.Sky) { sheet = "providers" }
                GroupDivider()
                GroupRow("Per-host access", "Provider and privacy for each host", ShellIcons.GppGood,
                    tint = ShellColors.Online) { sheet = "hosts" }
                GroupDivider()
                GroupRow("Memory", "Chat history, idle clearing and context", ShellIcons.History,
                    tint = ShellColors.Lilac) { sheet = "memory" }
            }
            Row(Modifier.padding(horizontal = CardInset), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShellIcon(ShellIcons.compact(ShellIcons.Lock), null, Modifier.size(16.dp), tint = ShellColors.TextLo)
                Text("Saved chats are encrypted on this device. Tap Context in a chat to see exactly what will be sent.",
                    style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
            }
            ShellySecondaryButton({ clear = true }, Modifier.fillMaxWidth()) {
                Text("Clear conversations", color = ShellColors.Danger)
            }
        }
    }
    when (sheet) {
        "providers" -> ProvidersSheet(vm, { v, k -> draft = v; key = k; fetched = null; notice = null }) { sheet = null }
        "hosts" -> HostAccessSheet(vm) { sheet = null }
        "memory" -> MemorySheet(vm) { sheet = null }
    }
    fetched?.let { models ->
        ShellySheet(onDismissRequest = { fetched = null }, sheetState = rememberModalBottomSheetState(true),
            containerColor = ShellColors.Surface) {
            var query by remember { mutableStateOf("") }
            Column(Modifier.fillMaxWidth().fillMaxHeight(.8f).imePadding().padding(horizontal = PageGutter)) {
                Text("Choose a model", style = MaterialTheme.typography.headlineSmall)
                Text("${models.size} available  ·  ${address?.host.orEmpty()}", color = ShellColors.TextLo,
                    style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(14.dp))
                ShellySearchBar(query, { query = it }, "Search models")
                val matches = models.filter { it.contains(query.trim(), true) }
                LazyColumn {
                    if (matches.isEmpty()) item {
                        Text("No matching models", Modifier.padding(16.dp), color = ShellColors.TextLo)
                    }
                    items(matches, key = { it }) { model ->
                        ShellyMenuItem(
                            text = { Text(model, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            onClick = { draft = draft.copy(model = model); fetched = null; notice = null },
                            trailingIcon = { if (model == draft.model) ShellIcon(ShellIcons.Check, "Selected") },
                        )
                    }
                }
            }
        }
    }
    failure?.let {
        ShellyAlert(onDismissRequest = { failure = null }, title = { Text("AI Assistant") },
            text = { Text(it) }, confirmButton = { ShellyTextButton({ failure = null }) { Text("OK") } })
    }
    if (clear || discard) {
        val dismiss = { clear = false; discard = false }
        ShellyAlert(presentation = Presentation.Destructive, onDismissRequest = dismiss,
            title = { Text(if (clear) "Clear all conversations?" else "Discard settings changes?") },
            text = { Text(if (clear) "This stops replies and agents, and deletes every open and saved chat on this device."
                else "The enable switch takes effect immediately. Other edits will be lost.") },
            confirmButton = {
                ShellyTextButton({ if (clear) vm.deleteHistory() else onBack(); dismiss() }) {
                    Text(if (clear) "Clear" else "Discard")
                }
            },
            dismissButton = { ShellyTextButton(dismiss) { Text("Cancel") } })
    }
}

internal class AiPreset(val name: String, val url: String) {
    val host: String? = runCatching { aiBaseUrl(url).host }.getOrNull()
}

/** Common OpenAI-compatible endpoints. Anything else is Custom. */
internal val AiPresets = listOf(
    AiPreset("OpenAI", "https://api.openai.com/v1"),
    AiPreset("Anthropic", "https://api.anthropic.com/v1"),
    AiPreset("OpenRouter", "https://openrouter.ai/api/v1"),
    AiPreset("Groq", "https://api.groq.com/openai/v1"),
    AiPreset("Ollama", "http://localhost:11434/v1"),
)

@Composable
private fun Intro() {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ShellBuddy(Modifier.size(112.dp, 104.dp), Pose.Chip)
            Spacer(Modifier.height(4.dp))
            Text("Bring your own AI", style = MaterialTheme.typography.titleLarge)
            Text("Explain errors, review commands and get help in any terminal.", color = ShellColors.TextLo,
                style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        ShellySection {
            IntroRow(ShellIcons.Route, "Your provider, your key", "OpenAI, Anthropic, OpenRouter, Groq, Ollama or any compatible API.")
            GroupDivider()
            IntroRow(ShellIcons.Visibility, "You see what's sent", "Chat sends only what you choose, and likely secrets are masked.")
            GroupDivider()
            IntroRow(ShellIcons.Terminal, "You stay in control", "Chat never runs commands by itself. Agent mode is separate, and off until you turn it on.")
        }
    }
}

@Composable
private fun IntroRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconTile(icon, ShellColors.Accent, 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
        }
    }
}
