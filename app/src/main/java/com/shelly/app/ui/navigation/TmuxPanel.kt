package com.shelly.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.*
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

// Exec channels skip the login profile, so add the usual package manager locations.
private fun tmuxCommand(script: String) = "sh -c " + quote(
    "PATH=\"\$PATH:/usr/local/bin:/opt/homebrew/bin:/opt/local/bin:/home/linuxbrew/.linuxbrew/bin:" +
        "\$HOME/.local/bin\"; export PATH; " + script)

// tmux replaces tabs with underscores for non-UTF-8 clients. Session names cannot contain colons.
private val ListSessions = tmuxCommand("command -v tmux >/dev/null || exit 127; " +
    "LC_ALL=C tmux list-sessions -F '#{session_windows}:#{session_attached}:#{session_name}'")

private data class SessionInfo(val name: String, val windows: Int, val attached: Boolean)

private fun parseSession(line: String): SessionInfo? {
    val fields = line.trim().split(':', limit = 3)
    if (fields.size != 3) return null
    val windows = fields[0].toIntOrNull() ?: return null
    val clients = fields[1].toIntOrNull() ?: return null
    return SessionInfo(fields[2], windows, clients > 0)
}

@Composable
internal fun ShellActions(
    host: Host,
    allowTmux: Boolean,
    execute: suspend (String) -> ResultText,
    open: (String?) -> Unit,
) {
    var expanded by remember(host.endpoint, allowTmux) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ShellySecondaryButton({ open(null) }, if (allowTmux) Modifier.weight(1f) else Modifier) {
            ShellIcon(ShellIcons.compact(ShellIcons.Add), null, Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("New shell")
        }
        if (allowTmux) {
            ShellySecondaryButton(
                { expanded = !expanded },
                Modifier.weight(1f).semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            ) {
                ShellIcon(ShellIcons.Layers, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("tmux")
                Spacer(Modifier.width(4.dp))
                ShellIcon(if (expanded) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null, Modifier.size(18.dp))
            }
        }
    }
    // Keep an open panel alive while it is scrolled away, so returning does not reconnect.
    val pinnable = LocalPinnableContainer.current
    DisposableEffect(expanded, pinnable) {
        val pin = if (expanded) pinnable?.pin() else null
        onDispose { pin?.release() }
    }
    if (expanded) key(host.endpoint) { TmuxPanel(host, execute, open) }
}

@Composable
private fun TmuxPanel(host: Host, execute: suspend (String) -> ResultText, open: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var sessions by remember { mutableStateOf(emptyList<SessionInfo>()) }
    var loading by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf<String?>(null) }
    var unavailable by remember { mutableStateOf(false) }
    var ending by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var limit by remember { mutableIntStateOf(5) }

    suspend fun refresh() {
        loading = true
        problem = null
        try {
            val result = execute(ListSessions)
            unavailable = result.exit == 127
            sessions = when {
                unavailable -> emptyList()
                // Shell startup files may print extra lines around the session list.
                result.exit == 0 -> result.output.lineSequence().mapNotNull(::parseSession).toList()
                    .also { check(it.isNotEmpty() || result.output.isBlank()) { "Unexpected tmux response" } }
                result.output.contains("no server running") || result.output.contains("no sessions") ||
                    result.output.contains("No such file or directory") -> emptyList()
                else -> error("Could not list sessions")
            }
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            problem = "Couldn’t load sessions. Refresh to try again."
        } finally {
            loading = false
        }
    }
    LaunchedEffect(Unit) { refresh() }
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = CardBorder)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("tmux sessions", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (loading) ShellyProgress(Modifier.size(48.dp))
            else ShellyIconButton({ scope.launch { refresh() } }) {
                ShellIcon(ShellIcons.Refresh, "Refresh tmux sessions", Modifier.size(19.dp))
            }
        }
        val message = problem ?: when {
            loading -> "Checking sessions…"
            unavailable -> "tmux is not installed on this host."
            sessions.isEmpty() -> "No sessions yet. Start one to keep your shell running between connections."
            else -> null
        }
        if (message != null) {
            Text(message, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium,
                color = if (problem != null) ShellColors.Danger else ShellColors.TextLo)
        }
        if (sessions.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().background(ShellColors.Raised.copy(alpha = .52f), ControlShape)) {
                sessions.take(limit).forEachIndexed { index, session ->
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 30.dp), color = CardBorder)
                    key(session.name) {
                        SessionRow(session, !loading, { open(session.name) }, { ending = session.name })
                    }
                }
                if (sessions.size > limit) ShellyTextButton({ limit += 10 }, Modifier.fillMaxWidth()) {
                    Text("Show more (${sessions.size - limit})")
                }
            }
        }
        if (!unavailable && (!loading || creating)) {
            Spacer(Modifier.height(10.dp))
            if (!creating) {
                ShellySecondaryButton({ creating = true }, Modifier.fillMaxWidth()) {
                    ShellIcon(ShellIcons.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("New session")
                }
            } else {
                val valid = muxName.matches(name)
                ShellyField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Session name") }, isError = name.isNotEmpty() && !valid,
                    supportingText = if (name.isNotEmpty() && !valid) {
                        { Text("Use 1–64 letters, numbers, underscores or hyphens.") }
                    } else null)
                Actions {
                    ShellyButton({ open(name) }, enabled = valid && !loading) {
                        Text(if (sessions.any { it.name == name }) "Attach" else "Create or attach")
                    }
                    ShellyTextButton({ creating = false; name = "" }) { Text("Cancel") }
                }
            }
            Text("Detach with Ctrl+B, then D. Reconnect to resume.", Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
        }
    }
    ending?.let { target ->
        ShellyConfirmation("End tmux session?", "This stops all processes in “$target” on ${host.label}.",
            { ending = null }, label = "Terminate", presentation = Presentation.Destructive) {
            scope.launch {
                loading = true
                try {
                    check(execute(tmuxCommand("tmux kill-session -t " + quote("=" + target))).exit == 0)
                    sessions = sessions.filterNot { it.name == target }
                    refresh()
                } catch (_: Exception) {
                    currentCoroutineContext().ensureActive()
                    problem = "Couldn’t end the session. Refresh to check its status."
                } finally { loading = false }
            }
        }
    }
}

@Composable
private fun SessionRow(session: SessionInfo, enabled: Boolean, attach: () -> Unit, end: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val supported = muxName.matches(session.name)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(enabled = enabled && supported, onClickLabel = "Attach", onClick = attach)
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(if (session.attached) ShellColors.Online else ShellColors.Offline, CircleShape))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(session.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val windows = if (session.windows == 1) "1 window" else "${session.windows} windows"
                val state = if (session.attached) "Attached" else "Detached"
                Text(if (supported) "$windows · $state" else "Unsupported session name",
                    style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
            }
            if (supported) Text("Attach", style = MaterialTheme.typography.labelLarge, color = ShellColors.Accent)
        }
        if (supported) Box {
            ShellyIconButton({ menu = true }, enabled = enabled) {
                ShellIcon(ShellIcons.MoreHoriz, "Actions for ${session.name}", Modifier.size(21.dp), tint = ShellColors.TextLo)
            }
            ShellyMenu(menu, { menu = false }) {
                ShellyMenuItem(text = { Text("Terminate", color = ShellColors.Danger) },
                    leadingIcon = { ShellIcon(ShellIcons.DeleteOutline, null, tint = ShellColors.Danger) },
                    onClick = { menu = false; end() })
            }
        }
    }
}
