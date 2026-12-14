package com.shelly.app.ui.ai

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.shelly.app.data.*
import com.shelly.app.ui.navigation.*
import com.shelly.app.ui.sftp.*
import kotlinx.coroutines.*
import org.json.*

private val sensitive =
    Regex(
        """(?is)-----BEGIN [^\n]*PRIVATE KEY-----.*?(?:-----END [^\n]*PRIVATE KEY-----|\z)|(?:bearer\s+|(?:token|api[_-]?key|password|secret)\s*[:=]\s*)[^\s,;]+|sk-[\w-]{10,}|[a-z][a-z0-9+.-]*://[^/\s:]+:[^/\s]+@"""
    )

internal fun masked(text: String) = sensitive.replace(text, "[redacted]")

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

@Composable
internal fun Profiles(vm: AssistantViewModel, load: (AiConfig, String) -> Unit) {
    var expand by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var saved by remember {
        mutableStateOf(runCatching { providers(storage) }.getOrDefault(emptyList()))
    }
    TextButton({ expand = !expand }) { Text("Providers & privacy") }
    if (expand)
        Panel(
            "Provider profiles",
            "Save current settings first. Load a profile, then tap Save to use it as the default.",
        ) {
            OutlinedTextField(
                name,
                { name = it.take(32) },
                singleLine = true,
                label = { Text("Profile name") },
            )
            TextButton(
                {
                    runCatching {
                            val p = Provider(name, vm.config)
                            val list = saved.filterNot { it.name == name } + p
                            val key = storage.aiKey(p.config.endpoint)
                            storage.note(
                                "token.$name",
                                if (key.isBlank()) ""
                                else
                                    JSONObject()
                                        .put("url", p.config.endpoint)
                                        .put("key", key)
                                        .toString(),
                            )
                            storage.note("profiles", profileList(list))
                            saved = list
                            name = ""
                            vm.clearAll()
                        }
                        .onFailure { error = "Unable to store this profile" }
                },
                enabled = vm.config.enabled && vm.config.model.isNotBlank() && name.isNotBlank(),
            ) {
                Text("Store current provider")
            }
            for (p in saved) Actions {
                TextButton({
                    load(p.config.copy(showRun = vm.config.showRun), token(storage, p))
                }) {
                    Text("Load " + p.name)
                }
                TextButton({
                    saved = saved - p
                    storage.note("profiles", profileList(saved))
                    storage.note("token." + p.name, "")
                    vm.clearAll()
                }) {
                    Text("Delete")
                }
            }
            if (error.isNotEmpty()) Text(error)
            val hosts by com.shelly.app.di.ServiceLocator.repo.hosts.collectAsState()
            for (h in hosts) {
                Text(h.label)
                var selected by remember(h.id) { mutableStateOf(storage.note("provider." + h.id)) }
                Actions {
                    for (id in listOf("") + saved.map { it.name }) FilterChip(
                        selected == id,
                        {
                            selected = id
                            storage.note("provider." + h.id, id)
                            vm.clearAll()
                        },
                        { Text(id.ifEmpty { "Default" }) },
                    )
                }
                var policy by remember(h.id) { mutableStateOf(aiPolicy(h.id)) }
                Actions {
                    for (id in listOf("", "Review only", "Off")) FilterChip(
                        policy == id,
                        {
                            policy = id
                            storage.note("policy." + h.id, id)
                            vm.clearAll()
                        },
                        { Text(id.ifEmpty { "Allow" }) },
                    )
                }
            }
            var n by remember { mutableStateOf(storage.note("context").toIntOrNull() ?: 6) }
            Text("Earlier exchanges · $n")
            Slider(
                n.toFloat(),
                { n = it.toInt() },
                valueRange = 0f..6f,
                steps = 5,
                onValueChangeFinished = {
                    storage.note("context", n.toString())
                    vm.clearAll()
                },
            )
            var ttl by remember { mutableStateOf(storage.note("expiry")) }
            Text("Clear idle conversations")
            Actions {
                for (v in listOf("", "15", "60")) FilterChip(
                    ttl == v,
                    {
                        ttl = v
                        storage.note("expiry", v)
                        vm.clearAll()
                    },
                    { Text(if (v == "") "On close" else "$v min") },
                )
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
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Review file edit") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(config.endpoint + " · " + config.model)
                if (selected.length > 12000) Text("Select 12,000 characters or fewer.")
                if (edits.isEmpty()) {
                    OutlinedTextField(
                        reviewed,
                        { reviewed = it },
                        maxLines = 8,
                        label = { Text("Outgoing selection") },
                    )
                    OutlinedTextField(prompt, { prompt = it }, label = { Text("Requested change") })
                    Text("Review secrets before sending. Only selected edits go into your draft.")
                    if (busy) LinearProgressIndicator()
                    Text(message)
                } else {
                    Text("Choose line changes. Check redactions before applying.")
                    for (h in edits.take(200)) {
                        Row {
                            Checkbox(h in take, { if (it) take.add(h) else take.remove(h) })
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
                Button(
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
                Button(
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
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}
