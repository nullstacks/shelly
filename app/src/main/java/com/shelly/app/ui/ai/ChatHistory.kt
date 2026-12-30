package com.shelly.app.ui.ai

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.shelly.app.data.ChatLimit
import com.shelly.app.data.ChatSummary
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.terminal.TerminalTab
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.launch

/** Header buttons shared by Library and the terminal sheet. A null [tab] means Library. */
@Composable
internal fun ChatActions(vm: AssistantViewModel, tab: TerminalTab?, onHistory: () -> Unit, onSettings: (() -> Unit)? = null, expand: (@Composable () -> Unit)? = null) {
    val chat = vm.chatIn(tab)
    var open by remember { mutableStateOf(false) }
    var delete by remember(chat) { mutableStateOf(false) }
    var replace by remember(chat) { mutableStateOf(false) }
    ShellyIconButton({ if (vm.wouldStop(tab)) replace = true else vm.newChat(tab) }, enabled = !chat.empty || chat.locked != null) {
        ShellIcon(ShellIcons.NewChat, "New chat")
    }
    if (tab == null) ShellyIconButton(onHistory) { ShellIcon(ShellIcons.History, "Chat history") }
    expand?.invoke()
    Box {
        ShellyIconButton({ open = true }) { ShellIcon(ShellIcons.MoreVert, "Chat options") }
        ShellyMenu(open, { open = false }) {
            if (tab != null) ShellyMenuItem({ Text("Chat history") }, { open = false; onHistory() },
                leadingIcon = { ShellIcon(ShellIcons.History, null) })
            if (onSettings != null) ShellyMenuItem({ Text("Assistant settings") }, { open = false; onSettings() },
                leadingIcon = { ShellIcon(ShellIcons.Tune, null) })
            ShellyMenuItem({ Text("Delete chat") }, { open = false; delete = true }, enabled = !chat.empty,
                leadingIcon = { ShellIcon(ShellIcons.DeleteOutline, null) })
        }
    }
    if (delete) DeleteChat(!chat.agent?.items.isNullOrEmpty(), { delete = false }) { vm.delete(chat.id) }
    if (replace) StopWork({ replace = false }) { vm.newChat(tab) }
}

@Composable
private fun DeleteChat(agent: Boolean, close: () -> Unit, confirm: () -> Unit) {
    ShellyAlert(presentation = Presentation.Destructive, onDismissRequest = close, title = { Text("Delete this chat?") },
        text = { Text(if (agent) "This stops the agent if it’s running. Edits it made stay on the host and can no longer be reverted here."
            else "It will also be removed from chat history.") },
        confirmButton = { ShellyTextButton({ close(); confirm() }) { Text("Delete") } },
        dismissButton = { ShellyTextButton(close) { Text("Cancel") } })
}

@Composable
private fun StopWork(close: () -> Unit, confirm: () -> Unit) {
    ShellyAlert(onDismissRequest = close, title = { Text("Stop the current chat?") },
        text = { Text("It’s still working. Shelly will stop it before switching. A command that has started may keep running on the host.") },
        confirmButton = { ShellyTextButton({ close(); confirm() }) { Text("Stop and switch") } },
        dismissButton = { ShellyTextButton(close) { Text("Keep going") } })
}

/** Saved chats, newest first. A terminal lists only its own host, so a chat can't end up on the wrong one. */
@Composable
internal fun ChatHistory(vm: AssistantViewModel, tab: TerminalTab?, close: () -> Unit) {
    BackHandler(onBack = close)
    val scope = rememberCoroutineScope()
    val banner = LocalBanner.current
    var chats by remember { mutableStateOf<List<ChatSummary>?>(null) }
    var deleting by remember { mutableStateOf<ChatSummary?>(null) }
    var replacing by remember { mutableStateOf<ChatSummary?>(null) }
    var clearing by remember { mutableStateOf(false) }
    val changes = vm.savedChanges?.collectAsState()?.value
    val failed = vm.saveFailed?.collectAsState()?.value == true
    LaunchedEffect(changes) { chats = vm.history(tab?.hostId) }
    val current = vm.chatIn(tab).id
    fun show(chat: ChatSummary) { scope.launch { if (vm.open(chat.id, tab)) close() else banner("Could not open this chat.") } }
    Column(Modifier.fillMaxSize()) {
        // With a [tab] this is inside the terminal's panel.
        val panel = tab != null
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = if (panel) 4.dp else PageGutter - 2.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (panel) 0.dp else 8.dp)) {
            CompositionLocalProvider(LocalOnGlass provides panel) { WorkspaceBack(close) }
            Text("Chat history", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            if (tab == null && !chats.isNullOrEmpty()) ShellyFloatingBar { ShellyIconButton({ clearing = true }) { ShellIcon(ShellIcons.DeleteSweep, "Delete all chats") } }
        }
        ConstrainedContent {
            val list = chats ?: return@ConstrainedContent
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = PageGutter, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (failed) item { StatusBanner("The latest change to chat history could not be saved.", failed = true) }
                if (list.isEmpty()) item {
                    WorkspaceEmpty(Pose.History, if (vm.keepsHistory) "No saved chats yet" else "Chat history is off",
                        if (vm.keepsHistory) "Your last $ChatLimit chats will be kept here, encrypted on this device." else "Turn it on under AI settings, Memory.")
                } else {
                    item {
                        SurfaceCard {
                            list.forEachIndexed { index, chat ->
                                if (index > 0) GroupDivider(CardInset)
                                val now = System.currentTimeMillis()
                                val time = if (now - chat.updated < DateUtils.MINUTE_IN_MILLIS) "Just now" else DateUtils.getRelativeTimeSpanString(chat.updated, now, DateUtils.MINUTE_IN_MILLIS)
                                Box(Modifier.clickable { if (vm.wouldStop(tab, chat)) replacing = chat else show(chat) }) {
                                    ShellyListRow(chat.title,
                                        listOf(chat.hostLabel.ifEmpty { "General" }, if (chat.agent) "Agent" else "Ask",
                                            if (chat.id == current) "Current" else time.toString()).joinToString(" · "),
                                        padding = PaddingValues(start = CardInset, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
                                        ShellyIconButton({ deleting = chat }) {
                                            ShellIcon(ShellIcons.compact(ShellIcons.DeleteOutline), "Delete ${chat.title}", Modifier.size(18.dp), tint = ShellColors.TextLo)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text("The last $ChatLimit chats are kept, encrypted on this device. Attached output isn’t saved.",
                            Modifier.padding(horizontal = CardInset), color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    deleting?.let { chat -> DeleteChat(chat.agent, { deleting = null }) { vm.delete(chat.id) } }
    replacing?.let { chat -> StopWork({ replacing = null }) { show(chat) } }
    if (clearing) ShellyAlert(presentation = Presentation.Destructive, onDismissRequest = { clearing = false }, title = { Text("Delete all chats?") },
        text = { Text("This stops replies and agents, and deletes every open and saved chat on this device.") },
        confirmButton = { ShellyTextButton({ clearing = false; vm.deleteHistory() }) { Text("Delete all") } },
        dismissButton = { ShellyTextButton({ clearing = false }) { Text("Cancel") } })
}
