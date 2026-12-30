package com.shelly.app.ui.agents

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shelly.app.data.agents.*
import com.shelly.app.ui.ai.agent.Effect
import com.shelly.app.ui.ai.agent.judgeCommand
import com.shelly.app.ui.ai.Answer
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import org.json.JSONArray
import org.json.JSONObject

private fun decision(fill: JSONObject.() -> Unit) = JSONObject().put("hookSpecificOutput", JSONObject()
    .put("hookEventName", "PermissionRequest").put("decision", JSONObject().apply(fill))).toString()

/** Codex accepts only allow, or deny with a message. */
internal fun allow(input: JSONObject? = null, permissions: JSONArray? = null) = decision {
    put("behavior", "allow")
    if (input != null) put("updatedInput", input)
    if (permissions != null) put("updatedPermissions", permissions)
}

/** Without a note the agent stops and waits, as it does when you say no in the terminal. */
internal fun decline(kind: AgentKind, note: String) = if (kind.plugin) choose("deny", note) else decision {
    put("behavior", "deny")
    put("message", note.trim().ifEmpty { "The user declined this. Stop and wait for them." })
    if (note.isBlank() && kind == AgentKind.Claude) put("interrupt", true)
}

/** What Shelly's own plugins take, for the agents that have them. */
internal fun choose(choice: String, note: String = "") = JSONObject().put("choice", choice).put("note", note.trim()).toString()

internal fun allowOnce(kind: AgentKind) = if (kind.plugin) choose("once") else allow()

/** The options picked in one question, by number, and text of the person's own. */
internal data class Reply(val picked: List<Int>, val text: String)

internal fun replies(all: List<Reply>) = JSONObject().put("answers", JSONArray(all.map { JSONObject().put("picked", JSONArray(it.picked)).put("text", it.text) })).toString()

/** The agent expects its own questions back, with answers by question text. */
internal fun answers(input: JSONObject, chosen: Map<String, String>) =
    allow(JSONObject(input.toString()).put("answers", JSONObject(chosen)))

internal data class AgentQuestion(val text: String, val header: String, val options: List<Pair<String, String>>, val multiple: Boolean,
    /** Whether it takes an answer in one's own words. */
    val custom: Boolean = true, val placeholder: String = "")

/** Null when any part is missing. A half-understood question is answered in the terminal. */
internal fun questions(input: JSONObject): List<AgentQuestion>? = runCatching {
    val list = input.getJSONArray("questions")
    (0 until list.length()).map { index ->
        val item = list.getJSONObject(index)
        val options = item.getJSONArray("options")
        AgentQuestion(item.getString("question"), item.optString("header"),
            (0 until options.length()).map { options.getJSONObject(it).let { o -> o.getString("label") to o.optString("description") } }, item.optBoolean("multiSelect"),
            item.optBoolean("custom", true), item.optString("placeholder")).also { require(it.text.isNotBlank() && (it.options.isNotEmpty() || it.custom && item.has("custom"))) }
    }.also { require(it.isNotEmpty()) }
}.getOrNull()

/** What "always allow" would mean, in words. Null for anything Shelly doesn't know, or that removes all limits. */
internal fun ruleText(rule: JSONObject): String? {
    val scope = when (rule.optString("destination")) {
        "session" -> "for this session"; "localSettings", "projectSettings" -> "in this project"; "userSettings" -> "everywhere"; else -> return null
    }
    return when (rule.optString("type")) {
        "addRules" -> {
            val rules = rule.optJSONArray("rules") ?: return null
            if (rule.optString("behavior") != "allow" || rules.length() == 0) return null
            (0 until rules.length()).joinToString(", ") { i ->
                val one = rules.getJSONObject(i)
                one.optString("ruleContent").ifEmpty { "every use of " + one.optString("toolName") }
            } + " " + scope
        }
        "addDirectories" -> rule.optJSONArray("directories")?.let { all -> "Access to " + (0 until all.length()).joinToString(", ") { all.getString(it) } + " " + scope }
        "setMode" -> if (rule.optString("mode") == "acceptEdits") "All file edits $scope" else null
        else -> null
    }
}

/** Takes the type bar's place, so the choice is always in reach. */
@Composable
internal fun RequestCard(session: AgentSession, ask: AgentAsk, maxHeight: Dp, stop: () -> Unit, terminal: () -> Unit, decide: (String) -> Unit) {
    val input = ask.payload.optJSONObject("tool_input") ?: JSONObject()
    val tool = ask.payload.optString("tool_name")
    val handoff = {
        if (session.kind == AgentKind.Codex) decide("")
        terminal()
    }
    val asked = remember(ask.id) { if (tool == "AskUserQuestion") questions(input) else null }
    when {
        tool == "AskUserQuestion" -> if (asked != null) QuestionCard(ask.id, asked, maxHeight, stop, terminal) { all ->
            decide(if (session.kind.plugin) replies(all) else answers(input, asked.indices.associate { asked[it].text to spoken(asked[it], all[it]) }))
        } else TerminalAnswer(session, handoff)
        tool.isEmpty() -> TerminalAnswer(session, handoff)
        tool == "Confirm" -> ConfirmCard(ask.id, input, maxHeight, stop, terminal, decide)
        tool == "ExitPlanMode" -> PlanCard(ask.id, input, maxHeight, stop, session.kind, decide)
        else -> PermissionCard(session, ask, tool, input, maxHeight, stop, terminal, decide)
    }
}

@Composable
private fun CardFrame(id: String, title: String, icon: ImageVector, danger: Boolean, maxHeight: Dp, stop: () -> Unit,
    actions: @Composable RowScope.() -> Unit, body: @Composable ColumnScope.() -> Unit) {
    val tint = if (danger) ShellColors.Danger else ShellColors.Amber
    Surface(Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(bottom = 10.dp).heightIn(max = maxHeight).semantics { liveRegion = LiveRegionMode.Polite },
        color = ShellColors.Surface, shape = RoundedTop, shadowElevation = 4.dp, border = BorderStroke(1.dp, if (danger) ShellColors.Danger else CardBorder)) {
        Column(Modifier.padding(bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = CardInset, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                ShellIcon(icon, null, Modifier.size(20.dp), tint)
                Text(title, Modifier.weight(1f).padding(start = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                ShellyIconButton(stop) { ShellIcon(ShellIcons.Stop, "Stop agent", tint = ShellColors.TextLo) }
            }
            key(id) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = CardInset),
                    verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
            }
            // With large text one label may wrap. Both buttons stay the same height.
            ProvideTextStyle(LocalTextStyle.current.copy(textAlign = TextAlign.Center)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max).padding(horizontal = CardInset).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(ItemGap), content = actions)
            }
        }
    }
}

private val RoundedTop = androidx.compose.foundation.shape.RoundedCornerShape(26.dp)

/** A yes or no question from an extension, in its own words. */
@Composable
private fun ConfirmCard(id: String, input: JSONObject, maxHeight: Dp, stop: () -> Unit, terminal: () -> Unit, decide: (String) -> Unit) {
    CardFrame(id, input.optString("title").ifBlank { "Continue?" }, ShellIcons.Assistant, false, maxHeight, stop, {
        ShellySecondaryButton({ decide(choose("deny")) }, Modifier.weight(1f).fillMaxHeight()) { Text("No") }
        ShellyButton({ decide(choose("once")) }, Modifier.weight(1f).fillMaxHeight()) { Text("Yes") }
    }) {
        input.optString("message").takeIf(String::isNotBlank)?.let { SelectionContainer { Text(it, style = MaterialTheme.typography.bodyMedium) } }
        ShellyTextButton(terminal) { Text("Show in terminal") }
    }
}

@Composable
private fun PermissionCard(session: AgentSession, ask: AgentAsk, tool: String, input: JSONObject, maxHeight: Dp, stop: () -> Unit, terminal: () -> Unit, decide: (String) -> Unit) {
    val command = input.optString("command")
    val step = remember(ask.id) { when {
        session.kind == AgentKind.Codex -> codexStep(ask.id, tool, input.toString())
        session.kind.plugin -> toolStep(ask.id, tool, input).let { it.copy(diff = patchDiff(ask.payload.optString("patch")).ifEmpty { it.diff }) }
        else -> claudeStep(ask.id, tool, input)
    } }
    val verdict = remember(ask.id) { if (step.kind == StepKind.Command) judgeCommand(command) else null }
    val danger = verdict?.effect == Effect.Danger
    var noting by remember(ask.id) { mutableStateOf(false) }
    var note by remember(ask.id) { mutableStateOf("") }
    val rules = remember(ask.id) {
        val all = ask.payload.optJSONArray("permission_suggestions")
        if (session.kind != AgentKind.Claude || all == null) emptyList()
        else (0 until all.length()).mapNotNull { all.optJSONObject(it) }.mapNotNull { rule -> ruleText(rule)?.let { it to rule } }
    }
    val choices = remember(ask.id) { ask.payload.optJSONArray("choices").let { list -> if (list == null) emptyList() else (0 until list.length()).map { list.optString(it) } } }
    val production = remember(session.hostId) { runCatching { com.shelly.app.ui.library.production(session.hostId) }.getOrDefault(false) }
    CardFrame(ask.id, when (step.kind) {
        StepKind.Command -> "Run this command?"
        StepKind.Edit -> "Save this edit?"
        StepKind.Read, StepKind.Search -> "Read this?"
        StepKind.Web -> "Go online?"
        else -> "Use ${step.verb}?"
    }, if (danger) ShellIcons.Warning else ShellIcons.GppGood, danger, maxHeight, stop, {
        ShellySecondaryButton({ decide(decline(session.kind, note)) }, Modifier.weight(1f).fillMaxHeight()) { Text("Decline") }
        ShellyButton({ decide(allowOnce(session.kind)) }, Modifier.weight(1f).fillMaxHeight(), enabled = !noting || note.isBlank()) { Text("Allow once") }
    }) {
        if (production) Text("PRODUCTION · ${session.host}", color = ShellColors.Danger, style = MaterialTheme.typography.labelLarge)
        val folder = ask.payload.optString("cwd").ifEmpty { session.pane.folder }
        Text(inOrder(folder), color = ShellColors.TextLo, fontFamily = Mono, style = MaterialTheme.typography.bodySmall)
        if (danger) Text(verdict?.reason?.ifEmpty { null } ?: "This could cause damage that can’t be undone.", color = ShellColors.Danger, style = MaterialTheme.typography.bodyMedium)
        else ask.payload.optString("message").ifEmpty { input.optString("description") }.takeIf(String::isNotBlank)?.let { Text(it, color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium) }
        val full = step.input.ifEmpty { step.target }
        val shown = if (step.kind != StepKind.Command && ".." !in full) full.removePrefix("$folder/") else full
        if (shown.isNotBlank()) SelectionContainer {
            Text(shown, Modifier.fillMaxWidth().clip(ControlShape).background(ShellColors.Ink).padding(10.dp), fontFamily = Mono, style = MaterialTheme.typography.bodySmall.leftToRight())
        }
        if (step.diff.isNotEmpty()) ShellyDiffBox(step.diff, step.input)
        if (session.kind == AgentKind.Codex) {
            // An empty hook response hands the question to Codex without granting permission.
            ShellyTextButton({ decide(""); terminal() }) { Text("Answer in terminal") }
        }
        if (noting) ShellyField(note, { note = it.take(2_000) }, Modifier.fillMaxWidth(), label = { Text("What should it do instead?") }, maxLines = 4)
        else ShellyTextButton({ noting = true }) { Text("Decline with a note") }
        if (!danger && !production && !noting) for ((text, rule) in rules) ShellyListRow("Always allow", inOrder(text),
            Modifier.clip(ControlShape).background(ShellColors.Raised.copy(alpha = .5f)), padding = PaddingValues(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            monospaceDetail = true, lineLimit = 6) { ShellyTextButton({ decide(allow(permissions = JSONArray().put(rule))) }) { Text("Allow") } }
        val always = ask.payload.optString("always").let { if (it.trim() == "*") "" else inOrder(it) }
        if (!danger && !production && !noting) for ((choice, title, detail) in listOf(Triple("session", "Allow for this session", null),
            Triple("always", "Always allow", always.ifEmpty { if (step.kind == StepKind.Edit) "Edits to any file won’t ask again" else if (ask.payload.optString("always").isEmpty()) "Similar commands won’t ask again" else "Nothing of this kind will ask again" }))) if (choice in choices)
            ShellyListRow(title, detail, Modifier.clip(ControlShape).background(ShellColors.Raised.copy(alpha = .5f)), padding = PaddingValues(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                monospaceDetail = always.isNotEmpty() && choice == "always", lineLimit = 6) { ShellyTextButton({ decide(choose(choice)) }) { Text("Allow") } }
    }
}

/** The answer as text, the way Claude Code expects it. */
internal fun spoken(question: AgentQuestion, reply: Reply): String {
    val chosen = reply.picked.mapNotNull { question.options.getOrNull(it)?.first }
    return (if (question.multiple) chosen + reply.text else listOf(reply.text.ifEmpty { chosen.firstOrNull().orEmpty() })).filter(String::isNotEmpty).joinToString(", ")
}

@Composable
private fun QuestionCard(id: String, asked: List<AgentQuestion>, maxHeight: Dp, stop: () -> Unit, terminal: () -> Unit, send: (List<Reply>) -> Unit) {
    val picked = remember(id) { mutableStateMapOf<Int, Set<Int>>() }
    val written = remember(id) { mutableStateMapOf<Int, String>() }
    fun answer(index: Int) = Reply(picked[index].orEmpty().sorted(), written[index]?.trim().orEmpty())
    fun answered(index: Int) = answer(index).let { it.picked.isNotEmpty() || it.text.isNotEmpty() }
    CardFrame(id, if (asked.size == 1) "Question" else "${asked.size} questions", ShellIcons.Assistant, false, maxHeight, stop, {
        ShellySecondaryButton(terminal, Modifier.weight(1f).fillMaxHeight()) { Text("Terminal") }
        ShellyButton({ send(asked.indices.map(::answer)) }, Modifier.weight(1f).fillMaxHeight(), enabled = asked.indices.all(::answered)) { Text("Answer") }
    }) {
        asked.forEachIndexed { index, question ->
            Text(question.text, Modifier.padding(top = if (index > 0) 8.dp else 0.dp), style = MaterialTheme.typography.bodyLarge)
            if (question.multiple) Text("Choose any that apply", color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
            if (question.options.isNotEmpty()) SurfaceCard {
                question.options.forEachIndexed { row, (label, detail) ->
                    if (row > 0) GroupDivider(CardInset)
                    val on = row in picked[index].orEmpty()
                    ShellyListRow(label, detail.ifBlank { null }, Modifier.background(if (on) ShellColors.AccentSurface else androidx.compose.ui.graphics.Color.Transparent)
                        .selectable(on, role = if (question.multiple) Role.Checkbox else Role.RadioButton) {
                            picked[index] = if (!question.multiple) setOf(row) else picked[index].orEmpty().let { if (on) it - row else it + row }
                            if (!question.multiple) written[index] = ""
                        }, lineLimit = 6) { if (on) ShellIcon(ShellIcons.Check, null, Modifier.size(22.dp), ShellColors.Accent) }
                }
            }
            if (question.custom) ShellyField(written[index].orEmpty(), { written[index] = it.take(4_000); if (!question.multiple && it.isNotBlank()) picked[index] = emptySet() },
                placeholder = { Text(question.placeholder.ifEmpty { if (question.options.isEmpty()) "Your answer" else "Or write your own" }) }, maxLines = 4)
        }
    }
}

@Composable
private fun PlanCard(id: String, input: JSONObject, maxHeight: Dp, stop: () -> Unit, kind: AgentKind, decide: (String) -> Unit) {
    var noting by remember(id) { mutableStateOf(false) }
    var note by remember(id) { mutableStateOf("") }
    fun approve(mode: String) = decide(allow(input, JSONArray().put(JSONObject().put("type", "setMode").put("mode", mode).put("destination", "session"))))
    CardFrame(id, "Review the plan", ShellIcons.Description, false, maxHeight, stop, {
        if (noting) {
            ShellySecondaryButton({ noting = false }, Modifier.weight(1f).fillMaxHeight()) { Text("Back") }
            ShellyButton({ decide(decline(kind, note)) }, Modifier.weight(1f).fillMaxHeight(), enabled = note.isNotBlank()) { Text("Send") }
        } else {
            ShellySecondaryButton({ noting = true }, Modifier.weight(1f).fillMaxHeight()) { Text("Keep planning") }
            ShellyButton({ approve("default") }, Modifier.weight(1f).fillMaxHeight()) { Text("Approve plan") }
        }
    }) {
        if (noting) ShellyField(note, { note = it.take(4_000) }, label = { Text("What should change?") }, minLines = 3, maxLines = 8)
        else {
            Answer(input.optString("plan").ifBlank { "The plan is empty." }, false, {}, null, null) {}
            Text("Approving lets it start. It still asks before each edit.", color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
            ShellyTextButton({ approve("acceptEdits") }) { Text("Approve, and accept all edits") }
        }
    }
}

/** For anything Shelly can't answer safely, or that stopped waiting for the phone. */
@Composable
internal fun TerminalAnswer(session: AgentSession, terminal: () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(bottom = 10.dp), color = ShellColors.Surface, shape = RoundedTop,
        shadowElevation = 4.dp, border = BorderStroke(1.dp, CardBorder)) {
        Row(Modifier.padding(start = CardInset, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
            ShellIcon(ShellIcons.Warning, null, Modifier.size(20.dp), ShellColors.Amber)
            Column(Modifier.weight(1f)) {
                Text("${session.kind.label} needs an answer", style = MaterialTheme.typography.titleMedium)
                Text(session.activity.ifBlank { "Open the terminal to see what it asks." }, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall, maxLines = 3)
            }
            ShellyButton(terminal) { Text("Terminal") }
        }
    }
}
