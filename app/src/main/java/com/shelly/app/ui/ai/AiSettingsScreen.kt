package com.shelly.app.ui.ai

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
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
    val storedKey = vm.hasKey && key == null && draft.endpoint == saved.endpoint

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
        if (busy || !saved.enabled) return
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

    ScreenScaffold(
        "AI Assistant", compact = true, navigationIcon = { WorkspaceBack(::back) },
        actions = {
            if (saved.enabled) TextButton({
                try {
                    vm.save(draft, key)
                    key = null
                    draft = vm.config
                    onBack()
                } catch (e: AiError) { failure = e.message }
            }, enabled = !busy) { Text("Save") }
        },
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = PageGutter).padding(top = 16.dp, bottom = LocalDockInset.current + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SurfaceCard {
                SwitchRow("Enable AI Assistant", "Ask questions in Library or a terminal tab.", saved.enabled, {
                    stop()
                    try {
                        vm.enable(it)
                        draft = vm.config
                        key = null
                        fetched = null
                    } catch (e: AiError) { failure = e.message }
                }, icon = Icons.Rounded.AutoAwesome)
            }
            if (!saved.enabled) {
                WorkspaceEmpty(Icons.Rounded.PrivacyTip, "AI is off",
                    "No requests will be sent. Your provider settings stay on this device.")
                if (vm.hasKey) OutlinedButton({
                    try { vm.save(saved, "") } catch (e: AiError) { failure = e.message }
                }) { Text("Remove saved key") }
                return@Column
            }
            Text("Your provider receives your messages and any output you attach. Review attachments for secrets before sending.",
                style = MaterialTheme.typography.bodyMedium, color = ShellColors.TextLo)
            Profiles(vm){v,k->draft=v;key=k;fetched=null}
            SectionLabel("Provider", topPadding = 4.dp, bottomPadding = 0.dp)
            ShellTextField(draft.endpoint, {
                if (it != draft.endpoint) {
                    key = null
                    draft = draft.copy(endpoint = it, model = "")
                    notice = null
                }
            }, "API base URL", enabled = !busy, leadingIcon = Icons.Rounded.Link,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                supportingText = "HTTPS or localhost. The /v1 suffix is optional.")
            ShellTextField(key.orEmpty(), { key = it; notice = null },
                if (storedKey) "API key saved · type to replace" else "API key (optional)",
                enabled = !busy, leadingIcon = Icons.Rounded.Key,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
                trailingIcon = {
                    if (storedKey || !key.isNullOrEmpty()) IconButton({ key = ""; notice = null }, enabled = !busy) {
                        Icon(Icons.Rounded.DeleteOutline, "Remove API key")
                    }
                },
                supportingText = when {
                    vm.hasKey && !storedKey && key.isNullOrEmpty() -> "Saving will remove the previous key."
                    else -> "Encrypted on this device. Changing the URL clears the key."
                })
            ShellTextField(draft.model, { draft = draft.copy(model = it); notice = null }, "Model ID",
                enabled = !busy, leadingIcon = Icons.Rounded.Memory,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii))
            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearProgressIndicator(Modifier.weight(1f))
                    TextButton(::stop) { Text("Cancel") }
                }
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton({ probe(false) }) {
                        Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Fetch models")
                    }
                    OutlinedButton({ probe(true) }, enabled = draft.model.isNotBlank()) { Text("Test connection") }
                }
            }
            notice?.let { StatusBanner(it, failed = false) }
            Text("Testing sends a short request to the selected model. Provider charges may apply.",
                style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
            SectionLabel("Chat", topPadding = 6.dp, bottomPadding = 0.dp)
            SurfaceCard {
                SwitchRow("Stream responses", "Show the reply as it arrives.", draft.stream,
                    { draft = draft.copy(stream = it); notice = null }, enabled = !busy)
                HorizontalDivider(color = CardBorder)
                SwitchRow("Show Run button",
                    "Run sends a single line and presses Enter immediately. Check the command and active prompt first.",
                    draft.showRun, { draft = draft.copy(showRun = it) }, enabled = !busy,
                    icon = Icons.Rounded.PlayArrow)
            }
            OutlinedTextField(
                draft.instructions, { draft = draft.copy(instructions = it.take(4000)) },
                Modifier.fillMaxWidth(), label = { Text("Custom instructions") }, minLines = 3,
                placeholder = { Text("For example, prefer POSIX shell commands.") }, shape = ControlShape,
            )
            Text("Conversations stay in memory. Closing a terminal clears its chat. Disabling AI or changing providers clears all chats.",
                color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
            OutlinedButton({ clear = true }) { Text("Clear conversations") }
        }
    }
    fetched?.let { models ->
        ModalBottomSheet(onDismissRequest = { fetched = null }, sheetState = rememberModalBottomSheetState(true),
            containerColor = ShellColors.Surface) {
            var query by remember { mutableStateOf("") }
            Column(Modifier.fillMaxWidth().fillMaxHeight(.8f).imePadding().padding(horizontal = PageGutter)) {
                Text("Choose a model", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(14.dp))
                SearchField(query, { query = it }, "Search models")
                val matches = models.filter { it.contains(query.trim(), true) }
                LazyColumn {
                    if (matches.isEmpty()) item {
                        Text("No matching models", Modifier.padding(16.dp), color = ShellColors.TextLo)
                    }
                    items(matches, key = { it }) { model ->
                        DropdownMenuItem(
                            text = { Text(model, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            onClick = { draft = draft.copy(model = model); fetched = null; notice = null },
                            trailingIcon = { if (model == draft.model) Icon(Icons.Rounded.Check, "Selected") },
                        )
                    }
                }
            }
        }
    }
    failure?.let {
        AlertDialog(onDismissRequest = { failure = null }, title = { Text("AI Assistant") },
            text = { Text(it) }, confirmButton = { TextButton({ failure = null }) { Text("OK") } })
    }
    if (clear || discard) {
        val dismiss = { clear = false; discard = false }
        AlertDialog(onDismissRequest = dismiss,
            title = { Text(if (clear) "Clear all conversations?" else "Discard settings changes?") },
            text = { Text(if (clear) "This stops replies and clears Library and terminal chats on this device."
                else "The enable switch takes effect immediately. Other edits will be lost.") },
            confirmButton = {
                TextButton({ if (clear) vm.clearAll() else onBack(); dismiss() }) {
                    Text(if (clear) "Clear" else "Discard", color = ShellColors.Danger)
                }
            },
            dismissButton = { TextButton(dismiss) { Text("Cancel") } })
    }
}
