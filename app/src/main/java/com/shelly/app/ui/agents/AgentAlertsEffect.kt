package com.shelly.app.ui.agents

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shelly.app.data.AppSettings
import com.shelly.app.data.agents.AgentAsk
import com.shelly.app.data.agents.AgentState
import com.shelly.app.session.AgentAlert
import com.shelly.app.session.AgentAlerts
import com.shelly.app.session.SessionKeeper
import com.shelly.app.ui.ai.agent.Effect
import com.shelly.app.ui.ai.agent.judgeCommand

/** Turns session changes into alerts, and tapped alerts into navigation. Draws nothing. */
@Composable
internal fun AgentAlertsEffect(vm: AgentsViewModel, settings: AppSettings, viewing: String?, open: (String, String) -> Unit) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val locked by rememberUpdatedState(settings.biometric)
    val go by rememberUpdatedState(open)
    // Not composition state: drawing stops in the background, which is exactly when this changes.
    DisposableEffect(vm, lifecycle) {
        val watch = LifecycleEventObserver { owner, _ -> vm.foreground = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        lifecycle.addObserver(watch)
        onDispose { lifecycle.removeObserver(watch) }
    }
    LaunchedEffect(vm) { AgentAlerts.opened.collect { target -> if (target != null) { AgentAlerts.opened.value = null; AgentAlerts.dismiss(context, target.first, target.second); go(target.first, target.second) } } }
    LaunchedEffect(vm) { SessionKeeper.disconnectRequests.collect { vm.chooseAlerts(false); vm.stopAll() } }
    // These run while Shelly is in the background, so they belong to the view model rather than this screen.
    // On screen, Shelly has been unlocked already.
    LaunchedEffect(vm) { vm.listenForAlerts({ if (vm.foreground) vm.showCard(it) else AgentAlerts.show(context, it) }) { locked && !vm.foreground } }
    LaunchedEffect(vm, viewing) { vm.viewing = viewing }
}

/** What may be decided from a card or notification: plain requests only. Anything risky is reviewed in full first. */
internal fun plainRequest(ask: AgentAsk?, production: Boolean): Boolean {
    val tool = ask?.payload?.optString("tool_name").orEmpty()
    val command = ask?.payload?.optJSONObject("tool_input")?.optString("command").orEmpty()
    return ask != null && !production && tool !in setOf("", "Confirm", "AskUserQuestion", "ExitPlanMode") &&
        (command.isEmpty() || command.length <= 200 && '\n' !in command && judgeCommand(command).let { it.effect != Effect.Danger && !it.secret })
}

internal fun alertFor(session: AgentSession, locked: Boolean, production: Boolean, model: String? = null): AgentAlert {
    val ask = session.ask
    val tool = ask?.payload?.optString("tool_name").orEmpty()
    val plain = !locked && plainRequest(ask, production)
    val done = session.state == AgentState.Done
    val question = session.activity.takeIf { tool == "AskUserQuestion" && !done && it.isNotBlank() }
    return AgentAlert(session.hostId, session.pane.key, session.kind, "${session.kind.label} " + if (done) "finished" else "needs you",
        if (question != null) "${session.kind.label} has a question" else session.activity, session.pane.project, session.host,
        ask?.id?.takeIf { plain && !done }, !done, ask?.id, question, model)
}
