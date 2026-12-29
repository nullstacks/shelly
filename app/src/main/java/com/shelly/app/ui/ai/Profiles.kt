package com.shelly.app.ui.ai

import com.shelly.app.ui.design.*

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.shelly.app.data.*
import com.shelly.app.ui.navigation.*
import com.shelly.app.ui.sftp.*
import kotlinx.coroutines.*
import org.json.*

internal data class Provider(val name: String, val config: AiConfig)

internal fun providers(store: LocalShellStore): List<Provider> {
    val raw = store.note("profiles")
    if (raw.isEmpty()) return emptyList()
    val list = JSONArray(raw)
    return List(list.length()) {
        val p = list.getJSONObject(it)
        Provider(
            p.getString("name"),
            AiConfig(
                enabled = true,
                endpoint = p.getString("url"),
                model = p.getString("model"),
                instructions = p.optString("prompt"),
                stream = p.optBoolean("stream", true),
            ),
        )
    }
}

internal fun profileList(list: List<Provider>) =
    JSONArray(
            list.map { p ->
                JSONObject()
                    .put("name", p.name)
                    .put("url", p.config.endpoint)
                    .put("model", p.config.model)
                    .put("prompt", p.config.instructions)
                    .put("stream", p.config.stream)
            }
        )
        .toString()

internal fun token(s: LocalShellStore, p: Provider): String {
    val raw = s.note("token." + p.name)
    if (raw.isEmpty()) return ""
    val item = JSONObject(raw)
    return if (item.optString("url") == p.config.endpoint) item.optString("key") else ""
}

internal fun aiPolicy(host: String) = runCatching { storage.note("policy.$host") }.getOrDefault("")

/** Saved provider profiles: load one into the form, or store the current provider under a name. */
@Composable
internal fun ProvidersSheet(vm: AssistantViewModel, load: (AiConfig, String) -> Unit, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(runCatching { providers(storage) }.getOrDefault(emptyList())) }
    AiSheet("Saved providers", "Switch between providers and models without retyping keys.", close) {
        if (saved.isEmpty()) Text("No saved providers yet.", color = ShellColors.TextLo,
            style = MaterialTheme.typography.bodyMedium)
        else ShellySection {
            saved.forEachIndexed { index, p ->
                if (index > 0) GroupDivider(startInset = 16.dp)
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        Text(p.config.model + " · " + p.config.endpoint.substringAfter("://").substringBefore('/'),
                            color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    ShellyTextButton({ load(p.config.copy(showRun = vm.config.showRun, agent = vm.config.agent), token(storage, p)); close() }) {
                        Text("Use")
                    }
                    ShellyIconButton({
                        saved = saved - p
                        storage.note("profiles", profileList(saved))
                        storage.note("token." + p.name, "")
                        vm.clearAll()
                    }) { ShellIcon(ShellIcons.DeleteOutline, "Delete ${p.name}", tint = ShellColors.TextLo) }
                }
            }
        }
        SectionLabel("Save the current provider")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShellTextField(name, { name = it.take(32) }, "Profile name", Modifier.weight(1f))
            ShellySecondaryButton({
                // Its note would share a name with the saved Tailscale key.
                if ("token." + name.trim() == TailscaleKeyNote) error = "Choose a different name."
                else runCatching {
                    val p = Provider(name.trim(), vm.config)
                    val list = saved.filterNot { it.name == p.name } + p
                    val key = storage.aiKey(p.config.endpoint)
                    storage.note("token.${p.name}", if (key.isBlank()) "" else
                        JSONObject().put("url", p.config.endpoint).put("key", key).toString())
                    storage.note("profiles", profileList(list))
                    saved = list
                    name = ""
                    vm.clearAll()
                }.onFailure { error = "Unable to store this profile" }
            }, enabled = vm.config.enabled && vm.config.model.isNotBlank() && name.isNotBlank()) { Text("Save") }
        }
        Text(if (vm.config.model.isBlank()) "Save the provider settings first." else "Saves ${vm.config.model} with its key.",
            color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
        if (error.isNotEmpty()) Text(error, color = ShellColors.Danger)
    }
}

/** Which provider each host uses, and whether AI may see that host's output at all. */
@Composable
internal fun HostAccessSheet(vm: AssistantViewModel, close: () -> Unit) {
    val names = remember { listOf("Default") + runCatching { providers(storage) }.getOrDefault(emptyList()).map { it.name } }
    val hosts by com.shelly.app.di.ServiceLocator.repo.hosts.collectAsState()
    AiSheet("Per-host access", "Pick a provider for each host, or keep AI away from production machines.", close) {
        if (hosts.isEmpty()) Text("Add a host to set its access.", color = ShellColors.TextLo)
        else ShellySection {
            hosts.forEachIndexed { index, h ->
                if (index > 0) GroupDivider(startInset = 16.dp)
                var provider by remember(h.id) { mutableStateOf(storage.note("provider." + h.id).ifEmpty { "Default" }) }
                var policy by remember(h.id) { mutableStateOf(aiPolicy(h.id).ifEmpty { "Allow" }) }
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                        OsAvatar(h.displayOs, RowIcon)
                        Text(h.label, style = MaterialTheme.typography.titleMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceMenu(provider, names, ShellIcons.Route, "Provider") {
                            provider = it
                            storage.note("provider." + h.id, if (it == "Default") "" else it)
                            vm.clearAll()
                        }
                        ChoiceMenu(policy, listOf("Allow", "Review only", "Off"), ShellIcons.GppGood, "AI access") {
                            policy = it
                            storage.note("policy." + h.id, if (it == "Allow") "" else it)
                            vm.clearAll()
                        }
                    }
                }
            }
        }
    }
}

/** How much earlier chat goes with each request, and when idle chats are cleared. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MemorySheet(vm: AssistantViewModel, close: () -> Unit) {
    var n by remember { mutableStateOf(storage.note("context").toIntOrNull() ?: 6) }
    var ttl by remember { mutableStateOf(storage.note("expiry")) }
    var dropSaved by remember { mutableStateOf(false) }
    AiSheet("Memory", "Choose what Shelly keeps and how much goes with each request.", close) {
        ShellySection {
            SwitchRow("Save chat history", "Keeps your last ${com.shelly.app.data.ChatLimit} chats, encrypted on this device", vm.keepsHistory, {
                vm.keepHistory(it)
                if (!it) dropSaved = true
            }, icon = ShellIcons.History)
        }
        SurfaceCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Earlier exchanges sent", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text(if (n == 0) "None" else "$n", color = ShellColors.Accent, style = MaterialTheme.typography.titleMedium)
                }
                ShellySlider(n.toFloat(), { n = it.toInt() }, valueRange = 0f..6f, steps = 5,
                    onValueChangeFinished = { storage.note("context", n.toString()); vm.clearAll() })
            }
        }
        SurfaceCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Clear idle chats", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (v in listOf("", "15", "60")) ShellyFilter(ttl == v, {
                        ttl = v
                        storage.note("expiry", v)
                        vm.clearAll()
                    }, { Text(if (v == "") "Never" else "After $v min") })
                }
            }
        }
        Text("Changing the last two closes current chats. Idle chats are also deleted from history. History isn’t included in backups.",
            color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
    }
    if (dropSaved) ShellyAlert(presentation = Presentation.Destructive, onDismissRequest = { dropSaved = false },
        title = { Text("Delete saved chats too?") }, text = { Text("New chats won’t be saved. This also closes the chats that are open now.") },
        confirmButton = { ShellyTextButton({ dropSaved = false; vm.deleteHistory() }) { Text("Delete") } },
        dismissButton = { ShellyTextButton({ dropSaved = false }) { Text("Keep") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiSheet(title: String, description: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ShellySheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = ShellColors.Ink) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
            .padding(start = PageGutter, end = PageGutter, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.headlineMedium)
                Text(description, color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
            }
            content()
        }
    }
}

internal data class Hunk(val index: Int, val before: String?, val after: String?)

internal fun patches(old: String, new: String): List<Hunk> {
    val left = old.lines()
    val right = new.lines()
    return (0 until maxOf(left.size, right.size)).mapNotNull { i ->
        if (left.getOrNull(i) == right.getOrNull(i)) null
        else Hunk(i, left.getOrNull(i), right.getOrNull(i))
    }
}

internal fun mergeEdits(old: String, edits: List<Hunk>): String {
    val lines = old.lines().toMutableList()
    for (h in edits.sortedByDescending { it.index }) {
        if (h.before == null) continue
        check(lines[h.index] == h.before)
        if (h.after == null) lines.removeAt(h.index) else lines[h.index] = h.after
    }
    return (lines +
            edits.sortedBy { it.index }.filter { it.before == null }.mapNotNull { it.after })
        .joinToString("\n")
}

@Composable
internal fun AiEdit(preview: FilePreviewState, vm: AssistantViewModel, close: () -> Unit) {
    val host = preview.location.hostId
    val original = remember(preview.position) { preview.position.draft } ?: return
    val range = original.selection
    val a = if (range.collapsed) 0 else range.min
    val b = if (range.collapsed) original.text.length else range.max
    val selected = original.text.substring(a, b)
    var reviewed by remember { mutableStateOf(masked(selected.take(12000))) }
    var prompt by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val take = remember { mutableStateListOf<Hunk>() }
    val scope = rememberCoroutineScope()
    val config = vm.forHost(host)
    val edits =
        remember(answer) { if (answer.isEmpty()) emptyList() else patches(selected, answer) }
    ShellyAlert(presentation = Presentation.Form, ownsScroll = true,
        onDismissRequest = close,
        title = { Text("Review file edit") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(ItemGap)) {
                Text(config.endpoint + " · " + config.model)
                if (selected.length > 12000) Text("Select 12,000 characters or fewer.")
                if (edits.isEmpty()) {
                    ShellyField(
                        reviewed,
                        { reviewed = it },
                        maxLines = 8,
                        label = { Text("Outgoing selection") },
                    )
                    ShellyField(prompt, { prompt = it }, label = { Text("Requested change") })
                    Text("Review secrets before sending. Only selected edits go into your draft.")
                    if (busy) ShellyProgress()
                    if (message.isNotEmpty()) Text(message)
                } else {
                    Text("Choose line changes. Check redactions before applying.")
                    for (h in edits.take(200)) {
                        ShellyCheckRow(h in take, { if (it) take.add(h) else take.remove(h) }) {
                            Text(
                                "${h.index+1}  − ${h.before.orEmpty()}\n    + ${h.after.orEmpty()}"
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (edits.isEmpty())
                ShellyButton(
                    {
                        busy = true
                        scope.launch {
                            try {
                                answer =
                                    vm.rewrite(host, reviewed, masked(prompt))
                                        .trim()
                                        .removePrefix("```\n")
                                        .removeSuffix("```")
                                        .trimEnd()
                                if (answer.isEmpty() || answer == selected) message = "No changes"
                                if (patches(selected, answer).size > 200) {
                                    answer = ""
                                    message = "Too many changes. Select a smaller range."
                                }
                            } catch (e: Exception) {
                                message = aiErrorMessage(e)
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled =
                        !busy &&
                            prompt.isNotBlank() &&
                            selected.length <= 12000 &&
                            reviewed.isNotBlank(),
                ) {
                    Text("Send")
                }
            else
                ShellyButton(
                    {
                        if (original == preview.position.draft) {
                            preview.position.undo.push(original)
                            preview.position.draft =
                                TextFieldValue(
                                    original.text.replaceRange(a, b, mergeEdits(selected, take)),
                                    TextRange(a),
                                )
                        }
                        close()
                    },
                    enabled = take.isNotEmpty(),
                ) {
                    Text("Apply to draft")
                }
        },
        dismissButton = { ShellyTextButton(close) { Text("Cancel") } },
    )
}
