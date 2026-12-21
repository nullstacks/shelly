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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

private val AssistantMode.icon: ImageVector get() = when (this) {
    AssistantMode.Ask -> ShellIcons.AutoAwesome
    AssistantMode.Diagnose -> ShellIcons.Activity
    AssistantMode.Explain -> ShellIcons.School
    AssistantMode.Review -> ShellIcons.GppGood
}

@Composable
private fun AssistantMode.tint(): Color = when (this) {
    AssistantMode.Ask -> ShellColors.Accent
    AssistantMode.Diagnose -> ShellColors.Sky
    AssistantMode.Explain -> ShellColors.Lilac
    AssistantMode.Review -> ShellColors.Online
}

private val AssistantMode.starter get() = when (this) {
    AssistantMode.Ask -> ""
    AssistantMode.Diagnose -> "What does this error tell us, and what should I check first?"
    AssistantMode.Explain -> "Explain this line by line, including the flags and side effects."
    AssistantMode.Review -> "What could change if I run this? Show me how to verify safely."
}

@Composable
internal fun Welcome(chat: Conversation, sample: () -> Unit) {
    val colors = ShellColors
    val active = chat.mode
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            IconTile(ShellIcons.AutoAwesome, colors.Lilac, 52.dp)
            Spacer(Modifier.height(4.dp))
            Text("How can I help?", style = MaterialTheme.typography.headlineSmall,
                color = colors.TextHi, modifier = Modifier.semantics { heading() })
            Text("Ask anything, or pick a mode for a focused answer.", style = MaterialTheme.typography.bodyMedium,
                color = colors.TextLo, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }

        SurfaceCard {
            AssistantMode.entries.drop(1).forEachIndexed { index, mode ->
                val color = mode.tint()
                val picked = mode == active
                if (index > 0) HorizontalDivider(Modifier.padding(start = 66.dp), color = CardBorder)
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (picked) color.copy(alpha = .09f) else Color.Transparent)
                        .semantics { selected = picked }
                        .clickable {
                            // Picking a mode writes its starter question straight into the composer.
                            val starters = AssistantMode.entries.map { it.starter }
                            if (picked) {
                                chat.mode = AssistantMode.Ask
                                if (chat.draft == mode.starter) chat.draft = ""
                            } else {
                                chat.mode = mode
                                if (chat.draft.isBlank() || chat.draft in starters) chat.draft = mode.starter
                            }
                            chat.touched()
                        }
                        .padding(horizontal = 14.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconTile(mode.icon, color, 38.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(mode.title, style = MaterialTheme.typography.titleMedium, color = colors.TextHi)
                        Text(mode.hint, style = MaterialTheme.typography.bodySmall, color = colors.TextLo)
                    }
                    ShellIcon(if (picked) ShellIcons.CheckCircle else ShellIcons.Add, null, Modifier.size(19.dp),
                        tint = if (picked) color else colors.TextLo)
                }
            }
        }

        run {
            if (active == AssistantMode.Ask && chat.draft.isBlank() && chat.attachment.isBlank()) {
                Surface(onClick = sample, color = colors.AccentSurface, shape = ControlShape,
                    modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        ShellIcon(ShellIcons.Logs, null, Modifier.size(21.dp), tint = colors.Accent)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Try a sample log", style = MaterialTheme.typography.titleSmall, color = colors.Accent)
                            Text("Explore a backup error on this device.", color = colors.TextLo,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        ShellIcon(ShellIcons.compact(ShellIcons.FileOpen), null, Modifier.size(18.dp), tint = colors.Accent)
                    }
                }
            }
            Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                ShellIcon(ShellIcons.compact(ShellIcons.Lock), null, Modifier.size(16.dp), tint = colors.TextLo)
                Text("Only the text in Context goes to your model. No commands run automatically.",
                    style = MaterialTheme.typography.bodySmall, color = colors.TextLo)
            }
        }
    }
}

@Composable
internal fun Composer(
    chat: Conversation,
    attach: (() -> Unit)?,
    reviewAttachment: () -> Unit,
    inspect: () -> Unit,
    send: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val mode = chat.mode
    val color = mode.tint()
    val likelySecret = remember(chat.draft) { masked(chat.draft) != chat.draft }
    val attached = chat.attachment.isNotEmpty()
    val privateDraft = likelySecret || chat.attachment.contains("[redacted]")
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 10.dp),
        color = ShellColors.Surface, shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, if (privateDraft) ShellColors.Amber else CardBorder),
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.weight(1f, fill = false)) {
                    ShellyTextButton({ menu = true }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                        ShellIcon(mode.icon, null, Modifier.size(18.dp), tint = color)
                        Spacer(Modifier.width(7.dp))
                        Text(mode.title, maxLines = 1, color = color, overflow = TextOverflow.Ellipsis)
                        ShellIcon(ShellIcons.compact(ShellIcons.ExpandMore), null, Modifier.size(16.dp), tint = color)
                    }
                    ShellyMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        for (item in AssistantMode.entries) {
                            ShellyMenuItem(
                                text = { Text(item.title) },
                                leadingIcon = { ShellIcon(item.icon, null, tint = item.tint()) },
                                trailingIcon = { if (item == mode) ShellIcon(ShellIcons.Check, null) },
                                onClick = {
                                    menu = false
                                    chat.mode = item
                                    // Swap in the new mode's question unless the person wrote their own.
                                    if (chat.draft.isBlank() || chat.draft in AssistantMode.entries.map { it.starter })
                                        chat.draft = item.starter
                                    chat.touched()
                                },
                            )
                        }
                    }
                }
                ShellyTextButton(inspect, enabled = !chat.busy,
                    contentPadding = PaddingValues(horizontal = 10.dp)) {
                    ShellIcon(if (privateDraft) ShellIcons.GppGood else ShellIcons.Layers, null,
                        Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Context",
                        style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
            if (attached) {
                Row(Modifier.fillMaxWidth().clip(ControlShape).background(ShellColors.AccentSurface),
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable(onClick = reviewAttachment).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShellIcon(ShellIcons.compact(ShellIcons.AttachFile), null, Modifier.size(17.dp), tint = ShellColors.Accent)
                        Text("Review attached output", color = ShellColors.Accent,
                            style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    ShellyIconButton({ chat.attachment = "" }) { ShellIcon(ShellIcons.Close, "Remove attachment", Modifier.size(19.dp)) }
                }
            }
            if (likelySecret) Text("Possible secrets hidden. Review before sending.",
                style = MaterialTheme.typography.bodySmall, color = ShellColors.Amber,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
            ShellyField(
                value = chat.draft, onValueChange = { chat.touched(); chat.draft = it.bounded(16_000) },
                modifier = Modifier.fillMaxWidth(), maxLines = 4,
                placeholder = { Text(mode.placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                leadingIcon = if (attach == null) null else ({
                    ShellyIconButton(attach) { ShellIcon(ShellIcons.Add, "Attach terminal output") }
                }),
                trailingIcon = {
                    if (chat.busy) ShellyFilledIconButton(chat::stop) {
                        ShellIcon(ShellIcons.Stop, "Stop response")
                    } else ShellyFilledIconButton(send, enabled = chat.draft.isNotBlank()) {
                        ShellIcon(ShellIcons.ArrowUpward, "Send question")
                    }
                },
            )
        }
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
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            ShellyIconButton(close) { ShellIcon(ShellIcons.Close, "Close context") }
            Text("Request preview", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${data.characters} chars", style = MaterialTheme.typography.labelMedium, color = ShellColors.TextLo)
        }
        HorizontalDivider(color = CardBorder)
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(PageGutter),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                SurfaceCard {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShellIcon(ShellIcons.Route, null, Modifier.size(19.dp), tint = ShellColors.Accent)
                            Text(data.model.ifBlank { "No model selected" }, color = ShellColors.TextHi,
                                style = MaterialTheme.typography.titleMedium)
                        }
                        Text(data.endpoint, color = ShellColors.TextLo,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono))
                        Text(data.turn.mode.title + if (data.streaming) "  ·  Streaming" else "  ·  Full reply",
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

@Composable
internal fun ReplyHeading(turn: Exchange, notify: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val mode = turn.mode
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ShellIcon(mode.icon, null, Modifier.size(19.dp), tint = mode.tint())
        Text(if (mode == AssistantMode.Ask) "Shelly" else "Shelly  ·  ${mode.title}",
            Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = mode.tint())
        if (turn.complete) ShellyIconButton({
            clipboard.setText(AnnotatedString(turn.answer))
            notify("Reply copied")
        }) { ShellIcon(ShellIcons.compact(ShellIcons.ContentCopy), "Copy reply", Modifier.size(18.dp), tint = ShellColors.TextLo) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FollowUps(chat: Conversation, mode: AssistantMode) {
    if (chat.historyLimit == 0 || chat.draft.isNotBlank() || chat.attachment.isNotBlank()) return
    val suggestions = when (mode) {
        AssistantMode.Diagnose -> listOf(
            "Rule it out" to "What evidence would rule out the leading cause?",
            "Next check" to "Give me a single read-only check and explain how to interpret the result.",
        )
        AssistantMode.Explain -> listOf(
            "Show an example" to "Show a small example with sample input and output.",
            "Simplify" to "Explain this again in everyday language without jargon.",
        )
        AssistantMode.Review -> listOf(
            "Safer option" to "What is the least disruptive way to verify this?",
            "Rollback" to "Which effects are reversible and what should I preserve before changing anything?",
        )
        AssistantMode.Ask -> listOf(
            "Break it down" to "Walk me through your answer one step at a time.",
            "Verify it" to "How can I check that safely without making changes?",
        )
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        suggestions.forEach { (label, text) ->
            SuggestionChip(onClick = { chat.mode = mode; chat.draft = text; chat.touched() }, label = { Text(label) })
        }
    }
}
