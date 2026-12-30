package com.shelly.app.ui.agents

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shelly.app.data.agents.AgentKind
import com.shelly.app.data.agents.AgentState
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.ShellyProgress
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.delay

/** The disc behind an agent's white mark in alerts. */
internal fun agentTint(kind: AgentKind) = if (kind.id == "claude") androidx.compose.ui.graphics.Color(0xFFD97757) else androidx.compose.ui.graphics.Color(0xFF3A3A3E)

internal fun agentIcon(kind: AgentKind) = when (kind.id) {
    "claude" -> BrandIcons.anthropic
    "codex" -> BrandIcons.openai
    "opencode" -> BrandIcons.opencode
    "pi" -> BrandIcons.pi
    "hermes" -> BrandIcons.nousresearch
    "gemini" -> BrandIcons.gemini
    "cursor-agent" -> BrandIcons.cursor
    "copilot" -> BrandIcons.githubcopilot
    "qwen" -> BrandIcons.qwen
    "kimi" -> BrandIcons.kimi
    "kilo" -> BrandIcons.kilocode
    "cline" -> BrandIcons.cline
    "amp" -> BrandIcons.amp
    "goose" -> BrandIcons.goose
    "grok" -> BrandIcons.grok
    "junie" -> BrandIcons.junie
    "kiro" -> BrandIcons.kiro
    "vibe" -> BrandIcons.mistral
    "openhands" -> BrandIcons.openhands
    "agy" -> BrandIcons.antigravity
    "qoder" -> BrandIcons.qoder
    "codebuddy" -> BrandIcons.codebuddy
    "command-code" -> BrandIcons.commandcode
    else -> ShellIcons.Prompt
}

/** The agent's own color where it has a known one. */
@Composable
internal fun logoTint(kind: AgentKind) = when (kind.id) {
    "claude" -> agentTint(kind)
    "codex" -> if (ShellColors.dark) androidx.compose.ui.graphics.Color(0xFF19B38A) else androidx.compose.ui.graphics.Color(0xFF0B7A5E)
    else -> ShellColors.TextHi
}

/** The bare logo, for rows and cards that name the agent's work instead of the agent. */
@Composable
internal fun AgentLogo(kind: AgentKind, size: Dp) = ShellIcon(agentIcon(kind), kind.label, Modifier.size(size), logoTint(kind))

@Composable
internal fun AgentMark(kind: AgentKind, size: Dp = RowIcon) {
    Box(Modifier.size(size).background(ShellColors.Raised, RoundedCornerShape(size * .28f)), contentAlignment = Alignment.Center) {
        ShellIcon(agentIcon(kind), null, Modifier.size(size * .56f), ShellColors.TextHi)
    }
}

@Composable
internal fun stateTint(state: AgentState) = when (state) {
    AgentState.NeedsYou -> ShellColors.Amber
    AgentState.Working -> ShellColors.Accent
    AgentState.Done -> ShellColors.Online
    else -> ShellColors.Offline
}

/** Color is never the only sign: the label is read aloud, and shown next to it where there is room. */
@Composable
internal fun StateMark(state: AgentState, labelled: Boolean = false) {
    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = state.label },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (state == AgentState.Working) ShellyProgress(Modifier.size(14.dp))
        else Box(Modifier.size(8.dp).background(stateTint(state), CircleShape))
        if (labelled) Text(state.label, color = stateTint(state), style = MaterialTheme.typography.labelMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal, maxLines = 1)
    }
}

/** "now", "9m", "3h", "2d". Empty when the time is unknown. */
internal fun ago(epochSeconds: Long, now: Long = System.currentTimeMillis() / 1000): String {
    if (epochSeconds <= 0) return ""
    val seconds = (now - epochSeconds).coerceAtLeast(0)
    return when {
        seconds < 60 -> "now"
        seconds < 3_600 -> "${seconds / 60}m"
        seconds < 86_400 -> "${seconds / 3_600}h"
        else -> "${seconds / 86_400}d"
    }
}

@Composable
internal fun elapsed(sinceEpochSeconds: Long): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(sinceEpochSeconds) { while (true) { now = System.currentTimeMillis() / 1000; delay(1_000) } }
    val seconds = (now - sinceEpochSeconds).coerceAtLeast(0)
    return when {
        sinceEpochSeconds <= 0 || seconds < 2 -> ""
        seconds < 60 -> "${seconds}s"
        seconds < 3_600 -> "${seconds / 60}m ${seconds % 60}s"
        else -> "${seconds / 3_600}h ${seconds % 3_600 / 60}m"
    }
}
