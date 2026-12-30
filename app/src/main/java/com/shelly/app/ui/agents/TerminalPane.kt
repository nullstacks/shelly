package com.shelly.app.ui.agents

import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shelly.app.data.*
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.shelly.app.data.agents.AgentKind
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.shelly.app.ui.design.*
import com.shelly.app.ui.terminal.*

/** Stands in front of the terminal until there is something of the agent's to see. [waiting] says that it is still starting. */
internal class TerminalCover(val kind: AgentKind, val text: String, val waiting: Boolean)

/** What an agent adds to the terminal's keys. [end] gets the keyboard button and what presses Enter. [instead] takes the place of all of it. While [busy], something else has the focus. */
internal class TerminalExtras(val start: @Composable () -> Unit, val end: @Composable (@Composable () -> Unit, () -> Unit) -> Unit, val instead: (@Composable () -> Unit)?, val busy: Boolean = false)

/**
 * One shell and its keys, for use inside another page. [bar] sits between the two. [queue] is typed as soon as [ready], in one piece with [block]. [typing] opens the keyboard.
 * [attached] runs when tmux has taken over the terminal. The [cover] stays until it is done. [keyboard] runs when the keyboard opens, [typed] when something is typed.
 */
@Composable
internal fun TerminalPane(vm: TerminalViewModel, tab: TerminalTab, settings: AppSettings, snippets: List<Snippet>,
    modifier: Modifier = Modifier, queue: MutableList<String>, ready: Boolean, block: Boolean, extras: TerminalExtras?, typing: Boolean = false, cover: TerminalCover? = null, attached: suspend () -> Unit = {}, keyboard: suspend () -> Unit = {}, typed: () -> Unit = {}, bar: @Composable () -> Unit) {
    var generation by remember(tab) { mutableIntStateOf(0) }
    val bridge = remember(tab, generation) { TerminalBridge(tab) }
    val status by tab.status.collectAsState()
    var shortcuts by remember { mutableStateOf(runCatching { storage.agentShortcuts() }.getOrElse { ShortcutLayout.defaults().forAgents() }) }
    var editKeys by rememberSaveable { mutableStateOf(false) }
    if (editKeys) Dialog({ editKeys = false }, DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Surface(Modifier.fillMaxSize(), color = ShellColors.Ink) { ShortcutEditor({ shortcuts = it }, agents = true) { editKeys = false } }
    }
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val imeVisible by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val context = LocalContext.current
    val banner = LocalBanner.current
    val haptic = LocalHapticFeedback.current
    val background = terminalPalette(settings.scheme).background
    // Someone chose to type here.
    LaunchedEffect(bridge, typing) { if (typing) bridge.keyboard() }
    // Afterwards an open keyboard belongs to the terminal again. Without this, what is typed goes nowhere.
    val busy = extras?.busy == true
    var wasBusy by remember(bridge) { mutableStateOf(false) }
    LaunchedEffect(bridge, busy) {
        if (wasBusy && !busy && imeVisible) bridge.keyboard()
        wasBusy = busy
    }
    var settled by remember(bridge) { mutableStateOf(false) }
    // tmux let go of this phone, for example because a computer attached with -d. A closed session is reported soon after, so wait for that.
    var detached by remember(bridge) { mutableStateOf(false) }
    LaunchedEffect(bridge, bridge.alternate) {
        val before = settled
        settled = false
        detached = false
        if (bridge.alternate) { withTimeoutOrNull(4_000) { attached() }; settled = true } else if (before) { delay(1_000); detached = true }
    }
    LaunchedEffect(bridge, imeVisible) { if (imeVisible && bridge.alternate) keyboard() }
    var uncovered by remember(bridge, cover?.waiting) { mutableStateOf(false) }
    val away = detached && status.connected && !cover?.text.isNullOrEmpty()
    val covered = cover != null && !bridge.failed && (away || !uncovered && !typing && (cover.waiting || !settled))
    fun tick() { if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    fun paste() {
        val text = runCatching { context.getSystemService(ClipboardManager::class.java)?.primaryClip?.getItemAt(0)?.text?.toString() }.getOrNull()
        when {
            text.isNullOrEmpty() -> banner("No text on the clipboard.")
            else -> bridge.type(text, block)
        }
    }
    val leave by rememberUpdatedState(keyboard)
    val typedNow by rememberUpdatedState(typed)
    val scope = rememberCoroutineScope()
    DisposableEffect(bridge) {
        bridge.beforeTyping = { go -> scope.launch { try { withTimeoutOrNull(3_000) { leave() } } finally { go() } } }
        bridge.onTyping = { typedNow() }
        onDispose { bridge.beforeTyping = null; bridge.onTyping = null }
    }
    val takes = ready && !covered && status.connected
    LaunchedEffect(bridge, takes, block) {
        if (takes) snapshotFlow { queue.firstOrNull() }.collect { text -> if (text != null && bridge.type(text, block)) queue.removeAt(0) }
    }
    Column(modifier.background(background)) {
        // The cover says the same while it is there.
        // It has the app's colors, so it doesn't sit on the terminal's.
        if (!covered || !status.connecting) Box(Modifier.background(ShellColors.Ink)) {
            ConnectionBanner(status) { if (status.connecting) vm.cancel(tab) else vm.reconnect(tab.id) }
        }
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
            if (bridge.failed) Column(Modifier.align(Alignment.Center).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Terminal display stopped", style = MaterialTheme.typography.titleMedium)
                ShellyButton({ generation++ }) { Text("Reload terminal") }
            } else key(bridge) { TerminalSurface(bridge, settings, true, Modifier.fillMaxSize()) }
            androidx.compose.animation.AnimatedVisibility(covered, enter = EnterTransition.None, exit = fadeOut(ShellyMotion.tabOut)) {
                cover?.let { Cover(if (status.connecting && it.text.isNotEmpty()) TerminalCover(it.kind, status.message, it.waiting) else it, terminalPalette(settings.scheme), status.connecting || status.connected, if (away) ({ vm.reconnect(tab.id) }) else null) { uncovered = true } }
            }
            if (covered) Unit else if (bridge.hasSelection) Row(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                ShellyFilledIconButton(bridge::copySelection) { ShellIcon(ShellIcons.ContentCopy, "Copy") }
                ShellyIconButton(bridge::clearSelection) { ShellIcon(ShellIcons.Close, "Clear selection") }
            } else if (bridge.awayFromBottom) ShellyFilledIconButton(bridge::latestOutput, Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp)) {
                ShellIcon(ShellIcons.VerticalAlignBottom, "Jump to latest output")
            }
        }
        bar()
        extras?.instead?.let { it(); return@Column }
        TerminalKeyBar(bridge.modifier, imeVisible, { action ->
            tick()
            if (action == KeyAction.Paste) paste() else if (imeVisible) bridge.hideKeyboard() else bridge.keyboard()
        }, shortcuts, { editKeys = true }, { it.action != null || status.connected }, shown = { it in agentActions }, terminalBackground = background,
            leading = extras?.start, trailing = extras?.let { { keys -> it.end(keys) { tick(); bridge.key("\r") } } }) { key ->
            if (!status.connected) return@TerminalKeyBar
            tick()
            when (key.kind) {
                KeyKind.BuiltIn, KeyKind.Special -> bridge.key(key.value)
                KeyKind.Combo -> bridge.chord(key.value)
                KeyKind.Insert -> bridge.paste(key.value)
                KeyKind.Snippet -> snippets.find { it.id == key.value }?.let { bridge.type(it.command, block) }
                KeyKind.Action -> Unit
            }
        }
    }
}

/** [uncover] is null while there is no terminal yet. [reopen] is there once tmux has let go of this phone. */
@Composable
internal fun Cover(cover: TerminalCover, palette: TerminalPalette, busy: Boolean, reopen: (() -> Unit)? = null, uncover: (() -> Unit)?) {
    var slow by remember(cover.waiting) { mutableStateOf(false) }
    LaunchedEffect(cover.waiting) { delay(4_000); slow = true }
    // Takes the touches meant for the terminal behind it.
    Column(Modifier.fillMaxSize().background(palette.background).pointerInput(Unit) { detectTapGestures { } }.padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        ShellIcon(agentIcon(cover.kind), null, Modifier.size(40.dp), palette.foreground)
        if (reopen != null) {
            Text("This session is no longer open here", color = palette.foreground, textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            ShellyButton(reopen) { Text("Open again") }
        } else if (busy && cover.text.isNotEmpty()) {
            Text(cover.text, color = palette.foreground, textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            // Something may have gone wrong, and only the terminal can say what.
            Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                if (slow && uncover != null) ShellyButton(uncover) { Text("Show terminal") }
                else com.shelly.app.ui.design.ShellyAfterDelay {
                    com.shelly.app.ui.terminal.ShellyGlyphRain(palette.cursor, palette.foreground, Modifier.size(140.dp, 96.dp), "{}/<>[]01")
                }
            }
        }
    }
}
