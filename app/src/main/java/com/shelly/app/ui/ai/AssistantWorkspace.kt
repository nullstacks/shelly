package com.shelly.app.ui.ai

import com.shelly.app.ui.design.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

private class Starter(val label: String, val icon: ImageVector, val text: String, val agent: Boolean = false)

private val chatStarters = listOf(
    Starter("Why did this fail?", ShellIcons.Activity, "What does this error tell us, and what should I check first?"),
    Starter("Explain a command or log", ShellIcons.School, "Explain this line by line, including the flags and side effects."),
    Starter("Is this safe to run?", ShellIcons.GppGood, "What could change if I run this? Show me how to verify safely."),
)
private val agentStarters = listOf(
    Starter("Check this server’s health", ShellIcons.MonitorHeart,
        "Check this server’s health: load, memory, disk space and failed services. Don’t change anything.", agent = true),
    Starter("Find out why a service failed", ShellIcons.Activity, "Find the services that failed and explain why. Suggest a fix before changing anything.", agent = true),
    Starter("Fix something in a file", ShellIcons.Edit, "In this file, fix the following problem: ", agent = true),
)

/** Starters only fill the composer. Nothing is sent. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Welcome(chat: Conversation, sample: () -> Unit) {
    val agent = chat.agentOn
    val starters = if (agent) agentStarters else if (chat.agent != null) chatStarters.take(2) + agentStarters.first() else chatStarters
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = CardInset), verticalAlignment = Alignment.CenterVertically) {
            Text(if (agent) "What should I do?" else "How can I help?", Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall)
            // Decoration gives way when the keyboard or a short window needs the room.
            if (!WindowInsets.isImeVisible && androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp >= 480)
                ShellBuddy(Modifier.size(76.dp, 72.dp), Pose.Chat)
        }
        SurfaceCard {
            starters.forEachIndexed { index, item ->
                if (index > 0) GroupDivider(CardInset + 20.dp + ItemGap)
                StarterRow(item.label, item.icon) {
                    if (item.agent) chat.agentOn = true
                    chat.draft = item.text
                    chat.touched()
                }
            }
            if (!agent && chat.draft.isBlank() && chat.attachment.isBlank()) {
                GroupDivider(CardInset + 20.dp + ItemGap)
                StarterRow("Try a sample log", ShellIcons.Logs, sample)
            }
        }
        Text(if (agent) "The agent works on ${chat.agent?.host?.label ?: "this host"}. What it reads goes to your model, with likely secrets hidden."
            else "Only the text in Context goes to your model. Ask never runs commands.",
            Modifier.padding(horizontal = CardInset), style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
    }
}

@Composable
private fun StarterRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 52.dp).padding(horizontal = CardInset, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
        ShellIcon(icon, null, Modifier.size(20.dp), ShellColors.Accent)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
internal fun Composer(
    chat: Conversation,
    attach: (() -> Unit)?,
    reviewAttachment: () -> Unit,
    inspect: () -> Unit,
    send: () -> Unit,
    pickHost: (() -> Unit)? = null,
    switchMode: (Boolean) -> Unit = { chat.agentOn = it; chat.touched() },
) {
    var menu by remember { mutableStateOf(false) }
    val agent = chat.agent?.takeIf { chat.agentOn }
    val busy = chat.busy || agent?.busy == true
    val color = ShellColors.Accent
    val likelySecret = remember(chat.draft) { masked(chat.draft) != chat.draft }
    val attached = chat.attachment.isNotEmpty()
    val redactedAttachment = remember(chat.attachment) { chat.attachment.contains("[redacted]") }
    val privateDraft = likelySecret || redactedAttachment
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(bottom = 10.dp),
        color = ShellColors.Surface, shape = MaterialTheme.shapes.extraLarge,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, if (privateDraft) ShellColors.Amber else CardBorder),
    ) {
        BoxWithConstraints(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            val roomy = maxWidth >= 310.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
            Column {
                if (attached) Row(Modifier.padding(start = 8.dp, top = 6.dp).clip(CircleShape).background(ShellColors.AccentSurface),
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f, fill = false).clickable(onClickLabel = "Review attached output", onClick = reviewAttachment).heightIn(min = 48.dp).padding(start = 14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ShellIcon(ShellIcons.compact(ShellIcons.AttachFile), null, Modifier.size(16.dp), tint = ShellColors.Accent)
                        Text("Attached output", color = ShellColors.Accent, style = MaterialTheme.typography.labelLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    ShellyIconButton({ chat.attachment = "" }) { ShellIcon(ShellIcons.Close, "Remove attachment", Modifier.size(16.dp)) }
                }
                if (likelySecret) Text(if (agent != null) "Possible secrets will be hidden." else "Possible secrets hidden. Review before sending.",
                    style = MaterialTheme.typography.bodySmall, color = ShellColors.Amber,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
                ShellyField(
                    value = chat.draft, onValueChange = { chat.touched(); chat.draft = it.bounded(16_000) },
                    modifier = Modifier.fillMaxWidth(), maxLines = 4,
                    placeholder = { Text(if (agent != null) "Give the agent a task…" else "Ask Shelly…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (attach != null) ShellyIconButton(attach) { ShellIcon(ShellIcons.Add, "Attach terminal output") }
                    if (chat.agent != null || pickHost != null) Box {
                        ShellyTextButton({ menu = true }, enabled = !busy) {
                            if (roomy) {
                                ShellIcon(if (agent != null) ShellIcons.Terminal else ShellIcons.Assistant, null, Modifier.size(18.dp), tint = color)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(if (agent != null) "Agent" else "Ask", maxLines = 1, color = color)
                            ShellIcon(ShellIcons.compact(ShellIcons.ExpandMore), null, Modifier.size(16.dp), tint = color)
                        }
                        ShellyMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            ShellyMenuItem(
                                text = { ModeText("Ask", "Answers questions", !chat.empty && agent != null) },
                                leadingIcon = { ShellIcon(ShellIcons.Assistant, null, tint = ShellColors.Accent) },
                                trailingIcon = { if (agent == null) ShellIcon(ShellIcons.Check, null) },
                                onClick = { menu = false; switchMode(false) },
                            )
                            ShellyMenuItem(
                                text = { ModeText(if (chat.agent == null) "Agent on a host…" else "Agent", "Runs commands and edits files", !chat.empty && agent == null) },
                                leadingIcon = { ShellIcon(ShellIcons.Terminal, null, tint = ShellColors.Accent) },
                                trailingIcon = { if (agent != null) ShellIcon(ShellIcons.Check, null) },
                                onClick = {
                                    menu = false
                                    if (chat.agent == null) pickHost?.invoke() else switchMode(true)
                                },
                            )
                        }
                    }
                    if (agent != null) com.shelly.app.ui.ai.agent.LevelPicker(agent)
                    else if (roomy) ShellyTextButton(inspect, enabled = !busy) {
                        ShellIcon(if (privateDraft) ShellIcons.GppGood else ShellIcons.Layers, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Context", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    } else ShellyIconButton(inspect, enabled = !busy) {
                        ShellIcon(if (privateDraft) ShellIcons.GppGood else ShellIcons.Layers, "Context", Modifier.size(18.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    if (busy) ShellyFilledIconButton({ if (agent != null) agent.stop() else chat.stop() }) {
                        ShellIcon(ShellIcons.Stop, if (agent != null) "Stop agent" else "Stop response")
                    } else ShellyFilledIconButton(send, enabled = chat.draft.isNotBlank()) {
                        ShellIcon(ShellIcons.ArrowUpward, if (agent != null) "Start agent" else "Send question")
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeText(title: String, hint: String, fresh: Boolean) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(title)
        Text(if (fresh) "$hint. Starts a new chat" else hint, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OutputReview(
    initial: String,
    existing: Boolean,
    onDismiss: () -> Unit,
    onAttach: (String) -> Unit,
    onRemove: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val original = remember(initial) { reviewedOutput(initial) }
    var text by remember(initial) { mutableStateOf(original) }
    var undo by remember(initial) { mutableStateOf<String?>(null) }
    val excerpt = remember(text) { focusLog(text) }
    val safe = remember(text) { reviewedOutput(text) }
    val hidden = safe.contains("[redacted]") || safe != text
    val clue = remember(safe) { localClue(safe) }
    Column(
        Modifier.fillMaxSize().padding(horizontal = PageGutter, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Review output", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (existing) ShellyIconButton(onRemove) {
                ShellIcon(ShellIcons.DeleteOutline, "Remove attachment", tint = ShellColors.Danger)
            }
        }
        Text(
            when {
                hidden -> "Possible secrets hidden. Check the remaining text. Attach does not send it."
                else -> "Edit what your provider will see. Attach does not send anything."
            }, color = if (hidden) ShellColors.Amber else ShellColors.TextLo,
            style = MaterialTheme.typography.bodySmall,
        )
        if (clue != null && !WindowInsets.isImeVisible) {
            Column(Modifier.fillMaxWidth().clip(ControlShape).background(ShellColors.AccentSurface)
                .padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("On-device clue", style = MaterialTheme.typography.labelLarge, color = ShellColors.Accent)
                Text(clue, style = MaterialTheme.typography.bodyMedium, color = ShellColors.TextHi)
            }
        }
        if (excerpt != null || undo != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (undo != null) {
                    ShellyTextButton({ text = undo.orEmpty(); undo = null }) { Text("Restore lines") }
                    Text("Matching lines and nearby context.", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
                } else if (excerpt != null) {
                    ShellySecondaryButton({ undo = text; text = excerpt.text }) { Text("Focus errors") }
                    Text("Keep ${excerpt.kept} of ${excerpt.total} lines", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
                }
            }
        }
        ShellyField(
            text, { text = it.bounded(12_000); undo = null }, Modifier.fillMaxWidth().weight(1f),
            shape = ControlShape, textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            ShellyTextButton(onDismiss) { Text("Cancel") }
            Text("${safe.length} chars", style = MaterialTheme.typography.labelMedium, color = ShellColors.TextLo)
            ShellyButton({ onAttach(safe) }, enabled = safe.isNotBlank()) { Text("Attach") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ContextInspector(chat: Conversation, retry: Boolean, close: () -> Unit) {
    BackHandler(onBack = close)
    val focus = LocalFocusManager.current
    val data = chat.preview(retry)
    val limit = chat.historyLimit
    val canSend = !chat.busy && data.turn.question.isNotBlank()
    var expanded by remember { mutableStateOf(false) }
    val prior = if (retry) chat.turns.dropLast(1) else chat.turns.toList()
    val maximum = if (retry) minOf(chat.maxHistory, chat.turns.lastOrNull()?.historyCount ?: 0) else chat.maxHistory
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = PageGutter), verticalAlignment = Alignment.CenterVertically) {
            ShellyIconButton(close) { ShellIcon(ShellIcons.Close, "Close context") }
            Text("Request preview", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${data.characters} chars", style = MaterialTheme.typography.labelMedium, color = ShellColors.TextLo)
        }
        HorizontalDivider(color = CardBorder)
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(PageGutter),
            verticalArrangement = Arrangement.spacedBy(ItemGap)) {
            item {
                SurfaceCard {
                    Column(Modifier.padding(CardInset), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShellIcon(ShellIcons.Route, null, Modifier.size(19.dp), tint = ShellColors.Accent)
                            Text(data.model.ifBlank { "No model selected" }, color = ShellColors.TextHi,
                                style = MaterialTheme.typography.titleMedium)
                        }
                        Text(data.endpoint, color = ShellColors.TextLo,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono))
                        Text(if (data.streaming) "Streaming" else "Full reply",
                            color = ShellColors.Accent, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            item {
                Text("Previous exchanges", style = MaterialTheme.typography.titleSmall)
                if (maximum > 0) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (n in listOf(0, 1, maximum).distinct()) ShellyFilter(
                            selected = minOf(limit, maximum) == n,
                            onClick = { chat.useHistory(n) },
                            label = { Text(when (n) { 0 -> "None"; 1 -> "Last only"; else -> "Up to $n" }) },
                        )
                    }
                }
                val settings = when {
                    maximum == 0 -> "Previous exchanges excluded."
                    prior.none { it.complete } -> "No earlier replies yet."
                    data.historyCount == 0 -> "No earlier messages included."
                    else -> "Including ${data.historyCount} of ${prior.count { it.complete }} earlier exchanges."
                }
                Text("$settings Past attachments are excluded. This choice stays in this chat.",
                    color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
            }
            if (data.maskedContent || data.turn.attachment.contains("[redacted]") || data.shortened) item {
                val message = buildList {
                    if (data.maskedContent || data.turn.attachment.contains("[redacted]")) add("Possible secrets masked. Check for any missed details.")
                    if (data.shortened) add("Longer content was shortened to fit the context limit.")
                }.joinToString(" ")
                Text(message, color = ShellColors.Amber, style = MaterialTheme.typography.bodySmall)
            }
            items(data.messages.size) { i ->
                val m = data.messages[i]
                val system = m.role == "system"
                val last = i == data.messages.lastIndex
                val label = when {
                    system -> "System instructions"
                    last -> if (retry) "Question to retry" else "Your question"
                    m.role == "user" -> "Earlier question"
                    else -> "Earlier reply"
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (system) {
                        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f), color = ShellColors.Accent, style = MaterialTheme.typography.labelLarge)
                            ShellIcon(if (expanded) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null, tint = ShellColors.Accent)
                        }
                    } else Text(label, style = MaterialTheme.typography.labelLarge, color = ShellColors.Accent)
                    if (!system || expanded) SelectionContainer {
                        Text(m.text.ifEmpty { "Write a question to send this request." },
                            style = MaterialTheme.typography.bodyMedium, color = ShellColors.TextHi)
                    }
                    HorizontalDivider(color = CardBorder)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            ShellyTextButton(close) { Text(if (retry) "Cancel" else "Edit") }
            ShellyButton({
                if (chat.submit(data, retry)) { focus.clearFocus(); close() }
            }, enabled = canSend) { Text(if (retry) "Send again" else "Send") }
        }
    }
}

/** Quiet actions under the latest reply. */
@Composable
internal fun ReplyActions(turn: Exchange, retry: (() -> Unit)?, notify: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    // Line the glyphs up with the text above.
    Row(Modifier.offset(x = (-14).dp)) {
        if (turn.complete) ShellyIconButton({
            clipboard.setText(AnnotatedString(turn.answer))
            notify("Reply copied")
        }) { ShellIcon(ShellIcons.compact(ShellIcons.ContentCopy), "Copy reply", Modifier.size(18.dp), tint = ShellColors.TextLo) }
        if (retry != null) ShellyIconButton(retry) {
            ShellIcon(ShellIcons.compact(ShellIcons.Refresh), if (turn.complete) "Regenerate" else "Retry", Modifier.size(18.dp), tint = ShellColors.TextLo)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FollowUps(chat: Conversation) {
    if (chat.historyLimit == 0 || chat.draft.isNotBlank() || chat.attachment.isNotBlank()) return
    val suggestions = listOf(
        "Break it down" to "Walk me through your answer one step at a time.",
        "Verify it" to "How can I check that safely without making changes?",
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        suggestions.forEach { (label, text) ->
            ShellyFilter(false, { chat.draft = text; chat.touched() }, { Text(label) })
        }
    }
}
