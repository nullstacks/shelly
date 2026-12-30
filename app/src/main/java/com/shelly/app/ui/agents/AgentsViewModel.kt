package com.shelly.app.ui.agents

import androidx.compose.runtime.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shelly.app.data.*
import com.shelly.app.data.agents.*
import com.shelly.app.session.AgentAlert
import com.shelly.app.session.AlertAnswer
import com.shelly.app.di.ServiceLocator
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

internal data class AgentSession(
    val kind: AgentKind, val hostId: String, val host: String, val pane: AgentPane, val state: AgentState, val title: String,
    val activity: String, val at: Long, val report: AgentReport?, val ask: AgentAsk?, val online: Boolean, val model: String? = null,
) {
    val id get() = "$hostId/${pane.key}"
}

/** What the agent screens need from a host. Tests replace it. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class AgentsViewModel(
    loadScript: () -> String,
    private val connect: suspend (String) -> ConnectionChain,
    private val asset: (String) -> String = { "" },
    private val readNote: (String) -> String = { runCatching { storage.note(it) }.getOrDefault("") },
    private val writeNote: (String, String) -> Unit = { name, value -> runCatching { storage.note(name, value) } },
) : ViewModel() {
    private val script by lazy(loadScript)

    /** Agents someone added themselves, for every host. */
    var own by mutableStateOf(readOwn(readNote("agents.own")))
        private set
    /** Every agent that can be started. */
    val kinds: List<AgentKind> get() = AgentKind.entries + own
    private val links = mutableStateMapOf<String, AgentLink>()
    private val desks = mutableMapOf<String, AgentDesk>()
    private var hosts by mutableStateOf(emptyList<Host>())
    private val watched = mutableStateListOf<String>()
    val watching: List<String> get() = watched
    private var visible = false
    /** The host that the New agent sheet is about. */
    private var openHost: String? = null
    /** The hosts of the workspaces on screen. One that is leaving overlaps with the next. */
    private val workspaces = mutableListOf<String>()
    /** Keep listening after Shelly leaves the screen. */
    var alerts by mutableStateOf(readNote("agents.alerts") == "yes")
        private set
    var foreground = true
    /** How many sessions need someone. Kept apart so that only a change in the number redraws the dock. */
    var waiting by mutableIntStateOf(0)
        private set
    /** The state and request last seen for each session. Two requests in a row are two pieces of news. */
    private val known = mutableMapOf<String, Pair<AgentState, String?>>()
    /** Sessions that just began to need someone, or finished, whether Shelly is on screen or not. */
    val news = MutableSharedFlow<AgentSession>(extraBufferCapacity = 16)

    /** Alerts for while Shelly is on screen. The newest comes last. */
    val cards = mutableStateListOf<AgentAlert>()
    /** The session whose workspace is open. It needs no alert. */
    var viewing: String? = null
        set(value) { field = value; cards.removeAll { it.id == value } }
    fun showCard(alert: AgentAlert) {
        cards.removeAll { it.id == alert.id }
        if (!visible && alert.id != viewing) cards += alert
    }

    /** Sessions kept at the top of their group. */
    private val pins = mutableStateListOf<String>()
    fun pinned(session: AgentSession) = session.id in pins
    fun pin(session: AgentSession) {
        if (!pins.remove(session.id)) pins += session.id
        // Sessions end without a word, so only the latest pins are kept.
        while (pins.size > 50) pins.removeAt(0)
        writeNote("agents.pins", JSONArray(pins.toList()).toString())
    }

    /** Projects folded away in the sidebar, until the app closes. */
    val folded = mutableStateListOf<String>()
    private val briefs = mutableStateMapOf<String, Map<String, ProjectBrief>>()
    fun brief(hostId: String, folder: String) = briefs[hostId]?.get(folder)
    fun showBriefs(hostId: String, found: Map<String, ProjectBrief>) { briefs[hostId] = found }

    /** Reads the branch of every project with an agent, with one command per host. */
    suspend fun refreshBriefs() = coroutineScope {
        for ((hostId, all) in current().filter { it.online }.groupBy { it.hostId }) launch {
            val folders = all.map { it.pane.folder }.filter { it.startsWith("/") }.distinct().take(30)
            if (folders.isEmpty()) return@launch
            try { showBriefs(hostId, parseBriefs(folders, link(hostId).run(briefCommand(folders), 25).output)) }
            catch (_: Exception) { currentCoroutineContext().ensureActive() }
        }
    }

    init {
        runCatching { JSONArray(readNote("agents.pins")) }.getOrNull()?.let { list -> repeat(list.length()) { pins += list.getString(it) } }
        runCatching { JSONArray(readNote("agents.hosts")) }.getOrNull()?.let { list -> repeat(list.length()) { watched += list.getString(it) } }
        viewModelScope.launch {
            snapshotFlow { links.values.toList() }.flatMapLatest { all -> all.map { it.snapshot }.merge() }.collect { notice() }
        }
    }

    fun useHosts(list: List<Host>) {
        val usable = list.filter { !it.local }
        if (usable == hosts) return
        hosts.forEach { old -> if (usable.none { it.id == old.id && it.endpoint == old.endpoint }) links.remove(old.id)?.stop() }
        hosts = usable
        if (usable.isNotEmpty() && watched.removeAll { id -> usable.none { it.id == id } }) save()
        update()
    }

    fun host(id: String) = hosts.firstOrNull { it.id == id }
    fun link(id: String): AgentLink = links.getOrPut(id) { AgentLink(id, viewModelScope, script, { own }) { connect(id) } }

    fun watch(id: String) { if (id !in watched) { watched += id; save() }; update() }
    fun unwatch(id: String) { watched -= id; save(); links.remove(id)?.stop(); desks.keys.removeAll { it.startsWith("$id/") } }
    /** Adds an agent, or replaces the one with its id. */
    fun keep(kind: AgentKind) {
        own = if (own.any { it.id == kind.id }) own.map { if (it.id == kind.id) kind else it } else own + kind
        saveOwn()
    }
    fun forget(kind: AgentKind) { own = own.filterNot { it.id == kind.id }; saveOwn() }
    private fun saveOwn() = writeNote("agents.own", JSONArray(own.map { JSONObject().put("id", it.id).put("name", it.label).put("command", it.command) }).toString())

    private fun save() = writeNote("agents.hosts", JSONArray(watched.toList()).toString())

    fun showInbox(show: Boolean) { visible = show; if (show) cards.clear(); update() }
    fun openWorkspace(host: String?) { openHost = host; update() }
    fun enter(host: String) { workspaces += host; update() }
    fun leave(host: String) { workspaces -= host; if (workspaces.isEmpty()) openHost = null; update() }
    fun chooseAlerts(on: Boolean) { alerts = on; if (!on) cards.clear(); writeNote("agents.alerts", if (on) "yes" else "no"); update() }

    /** Hosts to keep connected in the background, by name. */
    val background: List<String> get() = if (alerts) watched.mapNotNull { id -> host(id)?.label } else emptyList()

    fun update() {
        for (host in hosts) {
            val wanted = host.id in watched && (visible || alerts) || host.id == openHost || host.id in workspaces
            if (wanted) link(host.id).start() else links[host.id]?.stopSoon()
        }
    }

    fun stopAll() { links.values.forEach { it.stop() } }

    val sessions: List<AgentSession> @Composable get() {
        val now by produceState(System.currentTimeMillis() / 1000) { while (true) { delay(20_000); value = System.currentTimeMillis() / 1000 } }
        return now.let { hosts.flatMap { host ->
            val link = links[host.id] ?: return@flatMap emptyList()
            key(host.id) { sessionsOf(host, link.snapshot.collectAsState().value, link.state.collectAsState().value == LinkState.Online) }
        } }
    }

    fun current(): List<AgentSession> = hosts.flatMap { host ->
        links[host.id]?.let { sessionsOf(host, it.snapshot.value, it.state.value == LinkState.Online) }.orEmpty()
    }

    private fun sessionsOf(host: Host, snapshot: HostSnapshot?, online: Boolean): List<AgentSession> =
        snapshot?.panes.orEmpty().mapNotNull { found ->
            val desk = desks["${host.id}/${found.key}"]
            val pane = found.assuming(desk?.lastKind?.takeIf { !desk.left })
            // An agent that has exited stays only while its workspace is open.
            if (pane.kind == null && desk?.lastKind == null) return@mapNotNull null
            describe(host, pane, snapshot!!, online, desk)
        }

    private fun notice() {
        for (link in links.values) link.snapshot.value?.panes?.forEach { desks["${link.hostId}/${it.key}"]?.see(it) }
        val sessions = current()
        waiting = sessions.count { it.state == AgentState.NeedsYou }
        // Answered here or somewhere else.
        cards.removeAll { card -> card.needs && sessions.none { it.id == card.id && it.state == AgentState.NeedsYou && it.ask?.id == card.request } }
        for (session in sessions) {
            val before = known.put(session.id, session.state to session.ask?.id) ?: continue
            if (before.first == session.state && (session.ask == null || before.second == session.ask.id)) continue
            desks[session.id]?.changed(session)
            // Herdr calls an agent idle instead of done when its pane is the one in front there, even if nobody looks.
            val tell = alerts || !foreground
            if (tell && session.report == null && before.first == AgentState.Working && session.state == AgentState.Ready) { news.tryEmit(session.copy(state = AgentState.Done)); continue }
            if (tell && (session.state == AgentState.NeedsYou || session.state == AgentState.Done)) news.tryEmit(session)
        }
    }

    fun desk(hostId: String, key: String): AgentDesk = desks.getOrPut("$hostId/$key") { AgentDesk(hostId, key, link(hostId), viewModelScope) }

    /** Starts [kind] in a new session in [runtime] and returns what its [AgentPane.mux] will be. */
    suspend fun launch(hostId: String, folder: String, kind: AgentKind, runtime: AgentRuntime = TmuxRuntime): String {
        watch(hostId)
        openWorkspace(hostId)
        val link = link(hostId)
        val command = link.startCommand(kind)
        val made = when (runtime) {
            TmuxRuntime -> launchInTmux(link, folder, kind, command)
            HerdrRuntime -> launchInHerdr(link, folder, kind, command)
        }
        rememberFolder(hostId, folder)
        return made
    }

    private suspend fun launchInTmux(link: AgentLink, folder: String, kind: AgentKind, command: String): String {
        val stem = (folder.trimEnd('/').substringAfterLast('/').ifEmpty { "home" } + "-" + if (kind.custom) kind.label.lowercase() else kind.id).replace(Regex("[^a-zA-Z0-9_-]"), "-").take(48)
        val result = link.run("cd -- ${quote(folder)} || exit 90; n=${quote(stem)}; i=2; while tmux has-session -t \"=\$n\" 2>/dev/null; do n=${quote(stem)}-\$i; i=\$((i+1)); done; " +
            // The agent is typed into a normal shell, so its own profile applies and the shell remains when it exits.
            "tmux new-session -d -s \"\$n\" -c ${quote(folder)} && ${mark("\"=\$n:\"", kind)}tmux send-keys -t \"=\$n:\" ${quote("clear; $command")} Enter && printf %s \"\$n\"", 30)
        check(result.exit != 90) { "Couldn’t open $folder on this host." }
        check(result.exit == 0) { "Couldn’t start a tmux session. ${result.output.take(160)}".trim() }
        return result.output.lines().last().trim()
    }

    private suspend fun launchInHerdr(link: AgentLink, folder: String, kind: AgentKind, command: String): String {
        val (session, running) = checkNotNull(herdrSession(link.run("herdr session list --json", 20).output)) { "Update Herdr on this host to start agents in it." }
        val herdr = HerdrRuntime.herdr(session)
        // Its server goes on after this connection, as it does when someone closes Herdr's window.
        val start = if (running) "" else "nohup $herdr server >/dev/null 2>&1 </dev/null & i=0; until $herdr pane list >/dev/null 2>&1; do i=\$((i+1)); [ \$i -lt 40 ] || exit 93; sleep 0.25 2>/dev/null || sleep 1; done; "
        val found = link.run("cd -- ${quote(folder)} || exit 90; $start$herdr pane list", 40)
        check(found.exit != 90) { "Couldn’t open $folder on this host." }
        check(found.exit == 0) { "Couldn’t start Herdr on this host. Run herdr there once, then try again." }
        // The folder's own workspace, if there is one.
        val panes = runCatching { JSONObject(found.output.lines().last { it.startsWith("{") }).getJSONObject("result").getJSONArray("panes") }.getOrNull() ?: JSONArray()
        val path = folder.trimEnd('/').ifEmpty { "/" }
        val workspace = (0 until panes.length()).mapNotNull { panes.optJSONObject(it) }.firstOrNull { it.optString("cwd") == path || it.optString("foreground_cwd") == path }?.optString("workspace_id")
        val made = link.run("$herdr " + (if (workspace.isNullOrEmpty()) "workspace create --label ${quote(path.substringAfterLast('/').ifEmpty { "/" })}" else "tab create --workspace ${quote(workspace)} --label ${quote(kind.label)}") +
            " --cwd ${quote(folder)} --no-focus", 20)
        val pane = runCatching { JSONObject(made.output.lines().last { it.startsWith("{") }).getJSONObject("result").getJSONObject("root_pane") }.getOrNull()
        checkNotNull(pane) { "Couldn’t open a pane in Herdr. ${made.output.take(160)}".trim() }
        val result = link.run(HerdrRuntime.run(session, pane.getString("pane_id"), kind, command), 20)
        check(result.exit == 0) { "Couldn’t start ${kind.label} in Herdr. ${result.output.take(160)}".trim() }
        return herdrMux(session, pane.getString("terminal_id"))
    }

    /** Where someone last chose to run agents on a host that has both. */
    fun runtime(hostId: String): AgentRuntime = if (readNote("agents.runtime.$hostId") == HerdrRuntime.name) HerdrRuntime else TmuxRuntime
    fun chooseRuntime(hostId: String, runtime: AgentRuntime) = writeNote("agents.runtime.$hostId", runtime.name)

    fun recentFolders(hostId: String): List<String> = readNote("agents.folders.$hostId").lines().filter { it.startsWith("/") }
    private fun rememberFolder(hostId: String, folder: String) =
        writeNote("agents.folders.$hostId", (listOf(folder) + recentFolders(hostId)).distinct().take(8).joinToString("\n"))

    suspend fun end(session: AgentSession): String? {
        val result = link(session.hostId).run(session.pane.runtime.end(session.pane), 20)
        return if (result.exit == 0) null else "Couldn’t end the session."
    }

    suspend fun rename(session: AgentSession, name: String): String? {
        require(nameFits(session.pane, name))
        val result = link(session.hostId).run(session.pane.runtime.rename(session.pane, name.trim()), 20)
        return if (result.exit == 0) null else "Couldn’t rename the session. Another one may use that name."
    }

    private var listening = false
    fun listenForAlerts(show: (com.shelly.app.session.AgentAlert) -> Unit, locked: () -> Boolean) {
        if (listening) return
        listening = true
        viewModelScope.launch {
            news.collect { show(alertFor(it, locked(), runCatching { com.shelly.app.ui.library.production(it.hostId) }.getOrDefault(true), desks[it.id]?.reader?.model)) }
        }
        viewModelScope.launch {
            com.shelly.app.session.AgentAlerts.answers.collect(::answer)
        }
    }

    fun answer(reply: AlertAnswer) {
        cards.removeAll { it.hostId == reply.hostId && it.key == reply.key }
        val session = current().firstOrNull { it.hostId == reply.hostId && it.pane.key == reply.key } ?: return
        // Only the request the alert was about.
        val ask = session.ask?.takeIf { it.id == reply.askId } ?: return
        desk(reply.hostId, reply.key).answer(ask, if (reply.allow) allowOnce(session.kind) else decline(session.kind, ""))
    }

    fun installer(hostId: String) = HelperInstaller(hostId, link(hostId), script, asset)
    override fun onCleared() = stopAll()
}

internal fun readOwn(text: String): List<AgentKind> = runCatching {
    val list = JSONArray(text)
    (0 until list.length()).map { list.getJSONObject(it) }.map { AgentKind.own(it.getString("id"), it.getString("name"), it.getString("command")) }
        .filter { it.id.startsWith("own-") && AgentKind.problem(it.label, it.command) == null }
}.getOrDefault(emptyList())

internal fun mark(target: String, kind: AgentKind): String = TmuxRuntime.mark(target, kind)

/** tmux's own commands treat some characters in a session's name in their own way. */
internal fun nameFits(pane: AgentPane, name: String) = if (pane.runtime == TmuxRuntime) muxName.matches(name) else name.isNotBlank() && name.length <= 64 && !name.startsWith("-") && name.none(Char::isISOControl)

private val emphasis = Regex("\\*\\*|`|^#+ ")
private val leadingMark = Regex("^[^\\p{L}\\p{N}/~]*(Action Required \\| |π - |OC \\| )?")

internal fun describe(host: Host, pane: AgentPane, snapshot: HostSnapshot, online: Boolean, desk: AgentDesk?): AgentSession {
    val report = snapshot.reports[pane.key]?.takeIf { pane.kind == null || pane.kind.chat && it.agent == pane.kind.id }
    val asks = snapshot.asks(pane)
    // An agent may ask several things at once. The next one shows as soon as this one is answered.
    val ask = asks.firstOrNull { desk?.answered?.contains(it.id) != true }
    var state = snapshot.state(pane)
    if (state == AgentState.NeedsYou && ask == null && desk != null && asks.isNotEmpty()) state = AgentState.Working
    val kind = pane.kind ?: desk?.lastKind ?: AgentKind.Claude
    if (state == AgentState.Ended && !pane.dead && desk?.starting == true) state = AgentState.Open
    val name = pane.title.replace(leadingMark, "").removeSuffix(" | " + pane.project).trim().let {
        // Hermes adds the folder, after the task or, before there is one, after the model.
        if (kind == AgentKind.Hermes && " · " in it) it.substringBeforeLast(" · ").takeIf { task -> ' ' in task }.orEmpty() else it
    }.let {
        // Others show their own name or state with the folder, such as "Ready (web app)", which says nothing new.
        if (!kind.chat && it.contains(pane.project)) "" else it
    }
    val question = (ask?.payload ?: report?.payload?.takeIf { state == AgentState.NeedsYou })?.let(::askSummary)
    val title = pane.label.ifEmpty { null } ?: desk?.reader?.title ?: name.takeIf {
        it.isNotBlank() && !it.equals(kind.label, true) && !it.equals(kind.command, true) && !it.equals(kind.program.substringAfterLast('/'), true) && !it.equals(host.label, true) && !it.equals(pane.machine, true) && !it.equals(pane.machine.substringBefore('.'), true) &&
            !it.equals("localhost", true) && '@' !in it && !it.startsWith("/") && !it.startsWith("~")
    } ?: pane.project
    val activity = question ?: when (report?.event) {
        "UserPromptSubmit" -> report.payload.optString("prompt")
        "Stop" -> report.payload.optString("last_assistant_message")
        else -> ""
    }.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim().replace(emphasis, "").take(160)
    return AgentSession(kind, host.id, host.label, pane, state, title, activity, maxOf(report?.at ?: 0, snapshot.tools[pane.key] ?: 0), report, ask, online,
        // Some agents name their model in each report. The conversation knows it for the others, once it was open.
        desk?.reader?.model ?: report?.payload?.optString("model")?.takeIf { it.isNotBlank() && !it.startsWith("{") })
}

internal fun askSummary(payload: JSONObject): String {
    val input = payload.optJSONObject("tool_input") ?: JSONObject()
    return when (val tool = payload.optString("tool_name")) {
        "" -> payload.optString("title").replace('\n', ' ').trim()
        "Confirm" -> input.optString("title")
        "AskUserQuestion" -> input.optJSONArray("questions")?.optJSONObject(0)?.optString("question").orEmpty()
        "ExitPlanMode" -> "Review the plan"
        else -> (if (payload.has("choices")) toolStep("", tool, input) else claudeStep("", tool, input)).let { (it.verb + " " + it.target).trim() }
    }
}

/** [typed] files belong to the terminal: their path is typed there once they are on the host. */
internal class Upload(val name: String, val typed: Boolean = false) {
    var path by mutableStateOf<String?>(null)
    var failed by mutableStateOf(false)
}

/** Main-thread confined. A brief trip to the inbox should not download the same transcript again. */
internal class TranscriptSubscription(private val scope: CoroutineScope, private val graceMs: Long = 5_000) {
    private var source: Pair<AgentKind, String>? = null
    private var stream: Job? = null
    private var expiry: Job? = null
    private var viewers = 0

    suspend fun watch(kind: AgentKind, path: String, read: suspend (different: Boolean) -> Unit) {
        expiry?.cancel()
        val different = source != (kind to path)
        if (different || stream?.isActive != true) {
            stream?.cancel()
            source = kind to path
            viewers = 0
            stream = scope.launch(start = CoroutineStart.UNDISPATCHED) { read(different) }
        }
        val active = checkNotNull(stream)
        viewers++
        try {
            active.join()
        } finally {
            if (stream === active && --viewers == 0 && active.isActive) {
                expiry = scope.launch {
                    delay(graceMs)
                    active.cancel()
                }
            }
        }
    }
}

/** One open workspace: its draft, its conversation and its project. Lives in memory only. */
internal class AgentDesk(val hostId: String, val key: String, val link: AgentLink, private val scope: CoroutineScope) {
    var draft by mutableStateOf(TextFieldValue())
    /** Quoted code and mentioned output, sent above the message. */
    val quotes = mutableStateListOf<Quote>()
    val uploads = mutableStateListOf<Upload>()
    var terminal by mutableStateOf<Boolean?>(null)
    /** Terminal is in front, so what is inserted is typed there instead of added to the draft. */
    var direct = false
    /** Waits until the terminal can take it. */
    val typing = mutableStateListOf<String>()
    /** Whether this host reports to Shelly. Null until checked. */
    var chatInstalled by mutableStateOf<Boolean?>(null)
    var setupDismissed by mutableStateOf(false)
    /** The shell the workspace opened to show the terminal. It closes with the workspace; tmux or Herdr keeps running. */
    var tab: String? = null
    var sending by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
    val answered = mutableStateListOf<String>()
    var lastKind by mutableStateOf<AgentKind?>(null)
    /** Set for a moment after Shelly started the agent, before the host lists it. */
    var starting by mutableStateOf(false)
        private set
    /** The mode read from the screen after changing it. The conversation catches up with the next message. */
    var mode by mutableStateOf<String?>(null)
        private set
    /** Sent, but not in the conversation yet. */
    val pending = mutableStateListOf<String>()
    private val queues = mutableMapOf<String, FollowUps>()
    val followUps get() = queues.getOrPut(currentFile) { FollowUps() }
    private var sent = ""
    var reader by mutableStateOf<TranscriptReader?>(null)
        private set
    var items by mutableStateOf(emptyList<ChatItem>())
        private set
    /** True once the first part of the transcript has been read. */
    var loaded by mutableStateOf(false)
        private set
    var git by mutableStateOf<GitStatus?>(null)
        private set
    var gitChecked by mutableStateOf(false)
        private set
    var gitProblem by mutableStateOf<String?>(null)
        private set
    var projectFiles by mutableStateOf(emptyList<String>())
        private set
    var commands by mutableStateOf(emptyList<SlashCommand>())
        private set
    /** Null until the host was asked. */
    var pulls by mutableStateOf<PullRequests?>(null)
    val viewed = mutableStateMapOf<String, Int>()
    val pictures = Pictures(link)
    val position = ChatPosition()
    var transcriptRevision by mutableLongStateOf(0L)
        private set
    var currentFile by mutableStateOf("")
        private set
    fun rememberPosition(key: String) = position.store(key, items, scope)
    private val transcript = TranscriptSubscription(scope)
    private var folder = ""
    private var gitJob: Job? = null
    private var checkedFolder: String? = null
    private var checkedAt = 0L
    var projectRefresh by mutableIntStateOf(0)
        private set

    /** Reopening the same panel should not restart an in-flight status request. */
    fun showProject(at: String) {
        if (checkedFolder == at && (gitJob?.isActive == true ||
                (gitChecked && gitProblem == null && android.os.SystemClock.elapsedRealtime() - checkedAt < 2_000))) return
        refreshGit(at)
    }

    fun reloadProject(at: String) {
        projectRefresh++
        refreshGit(at)
    }

    suspend fun applyGit(expected: GitStatus, work: suspend () -> String?): String? {
        if (repo.status() != expected) return "The project changed. Review the updated changes and try again."
        val cache = (ServiceLocator.repo as? DeviceShellRepository)?.snapshots
        cache?.clear()
        return try { work() } finally { cache?.clear() }
    }

    data class Quote(val label: String, val text: String)
    val repo get() = GitRepo(folder) { command, seconds -> link.run(command, seconds) }

    /** Whether the agent is known to have ended. A script that runs in its shell afterwards isn't the agent. */
    var left by mutableStateOf(false)
        private set

    /** The shell the agent left is in use, so the card about it stays away. */
    var usingShell by mutableStateOf(false)

    /** The terminal's background while it is shown. */
    var backdrop by mutableStateOf<androidx.compose.ui.graphics.Color?>(null)

    /** Resuming ended straight away, usually because there was no conversation. Offer a new one. */
    var nothingToResume by mutableStateOf(false)
        private set

    /** Resume was chosen in the menu, so the card starts it by itself. */
    var resumeNow by mutableStateOf(false)

    /** Shelly is starting the agent, and it isn't in front yet. */
    var covered by mutableStateOf(false)
        private set
    /** This phone's client in tmux, so that one a lost connection left behind can be told from someone else. */
    private var client = ""

    /** Hides what tmux adds to the agent. What someone else would see stays as it is. */
    suspend fun clean(pane: AgentPane) {
        // Herdr shows only the agent.
        if (pane.runtime != TmuxRuntime) return
        client = link.run(TmuxView.clean(pane.pane, client), 15).output.lines().last().trim().takeIf { it.all(Char::isDigit) }.orEmpty()
    }

    private var present = false
    private var startJob: Job? = null

    fun see(pane: AgentPane) {
        present = pane.kind != null
        if (pane.kind != null) { lastKind = pane.kind; left = false; if (!pane.kind.fullscreen) covered = false }
        else if (!starting && (pane.dead || pane.command in Shells)) left = true
    }

    fun started(kind: AgentKind, resumed: Boolean = false) {
        lastKind = kind
        left = false
        usingShell = false
        starting = true
        nothingToResume = false
        startJob?.cancel()
        typing.clear()
        covered = true
        startJob = scope.launch {
            launch {
                try { link.snapshot.value?.panes?.firstOrNull { it.key == key }?.let { if (it.kind == null || kind.fullscreen) link.awaitAgent(it, kind) } } catch (_: Exception) { currentCoroutineContext().ensureActive() }
                covered = false
            }
            delay(25_000); starting = false; nothingToResume = resumed && !present
        }
    }

    private fun settle() {
        if (pending.isEmpty()) return
        val said = items.takeLast(40).mapNotNull { (it as? ChatItem.Prompt)?.text ?: (it as? ChatItem.Shell)?.let { shell -> "!" + shell.command } }.map { it.filterNot(Char::isWhitespace) }
        pending.removeAll { it.filterNot(Char::isWhitespace) in said }
    }

    fun changed(session: AgentSession) { 
        if (session.state == AgentState.Working) return
        pending.clear()
        refreshGit(session.pane.folder)
    }

    fun refreshGit(at: String = folder) {
        gitJob?.cancel()
        if (checkedFolder != at) {
            git = null
            gitChecked = false
            gitProblem = null
            filesFor = null
            pulls = null
            projectFiles = emptyList()
        }
        checkedFolder = at
        folder = at
        if (folder.isEmpty()) return
        gitJob = scope.launch {
            try {
                val latest = repo.status()
                ensureActive()
                git = latest
                checkedAt = android.os.SystemClock.elapsedRealtime()
                gitProblem = null
                gitChecked = true
            } catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                git = null
                gitProblem = failure.message ?: "Couldn’t read the project."
            }
        }
    }

    private var hintsFor: Pair<AgentKind, String>? = null
    private var hintsAt = 0L
    private var filesFor: GitStatus? = null
    private var filesAt = 0L

    suspend fun loadHints(kind: AgentKind, at: String) = coroutineScope {
        val key = kind to at
        if (hintsFor != key) { hintsFor = null; commands = SlashCommand.builtIn(kind) }
        if (hintsFor != key || android.os.SystemClock.elapsedRealtime() - hintsAt >= 30_000) launch {
            try {
                val command = SlashCommand.find(kind, at)
                val result = if (command == "true") ResultText("", 0) else link.run(command, 20)
                ensureActive()
                if (folder != at || result.exit != 0) return@launch
                commands = SlashCommand.builtIn(kind) + SlashCommand.parse(result.output)
                hintsFor = key
                hintsAt = android.os.SystemClock.elapsedRealtime()
            } catch (_: Exception) { ensureActive() }
        }
        while (gitJob?.isActive == true) gitJob?.join()
        val status = git ?: return@coroutineScope
        if (folder != at || (filesFor == status && android.os.SystemClock.elapsedRealtime() - filesAt < 15_000)) return@coroutineScope
        try {
            val files = repo.files(status.root)
            ensureActive()
            if (folder == at && git?.root == status.root) {
                projectFiles = files
                filesFor = status
                filesAt = android.os.SystemClock.elapsedRealtime()
            }
        } catch (_: Exception) { ensureActive() }
    }

    suspend fun follow(kind: AgentKind, path: String) = transcript.watch(kind, path) { different ->
        if (different) {
            currentFile = path
            items = emptyList()
            reader = null
            loaded = false
        }
        link.conversation(kind, path, waiting = { loaded = true }) { next, all ->
            items = all
            transcriptRevision++
            settle()
            mode = null
            reader = next
            loaded = true
        }
    }

    val canSend get() = !sending && uploads.none { !it.typed && it.path == null } && (draft.text.isNotBlank() || quotes.isNotEmpty() || uploads.any { !it.typed })

    fun message(): String = buildList {
        quotes.forEach { add(it.label + "\n" + it.text) }
        if (draft.text.isNotBlank()) add(draft.text.trim())
        uploads.filter { !it.typed }.mapNotNull { it.path }.forEach(::add)
    }.joinToString("\n\n")

    suspend fun send(pane: AgentPane): Boolean {
        if (!canSend) return false
        val text = message()
        if (!sendText(pane, text)) return false
        if (message() == text) {
            draft = TextFieldValue()
            quotes.clear()
            uploads.removeAll { !it.typed }
        }
        return true
    }

    /** Sending a saved follow-up or a control must leave the current draft intact. */
    suspend fun sendText(pane: AgentPane, text: String): Boolean {
        if (sending || text.isBlank()) return false
        if (text.length > 60_000) { problem = "This message is too long. Shorten it, or attach it as a file."; return false }
        sending = true
        problem = null
        try {
            problem = link.send(pane, text, sent)
            if (problem == null) {
                sent = text
                if (!text.startsWith("/")) pending += text
            }
            return problem == null
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            // The connection may have dropped after the host accepted it.
            problem = "Not sure this was sent. Check the terminal before sending it again."
            return false
        } finally { sending = false }
    }

    fun stop(pane: AgentPane) {
        scope.launch {
            problem = try { link.stop(pane) } catch (failure: Exception) { currentCoroutineContext().ensureActive(); "Couldn’t reach the session." }
        }
    }

    fun press(pane: AgentPane, key: String) {
        scope.launch {
            problem = try { link.press(pane, key) } catch (failure: Exception) { currentCoroutineContext().ensureActive(); "Couldn’t reach the session." }
        }
    }

    /** The conversation learns of a new mode only with the next message, so ask the screen. */
    suspend fun readMode(pane: AgentPane) {
        try { mode = onScreen(pane) ?: mode } catch (_: Exception) { currentCoroutineContext().ensureActive() }
    }

    private suspend fun onScreen(pane: AgentPane) = link.screen(pane).let { if (pane.kind == AgentKind.OpenCode) agentOnScreen(it) else modeOnScreen(it) }

    fun nextMode(pane: AgentPane) {
        scope.launch {
            problem = try {
                val failed = link.press(pane, "BTab")
                delay(350)
                mode = onScreen(pane)
                failed
            } catch (failure: Exception) { currentCoroutineContext().ensureActive(); "Couldn’t reach the session." }
        }
    }

    fun answer(ask: AgentAsk, decision: String) {
        if (ask.id in answered) return
        answered += ask.id
        scope.launch {
            problem = try { link.answer(ask, decision) } catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                "Couldn’t send the answer."
            }
            if (problem != null) answered -= ask.id
        }
    }

    /** Adds lines of code or output to the message. */
    fun quote(quote: Quote) { if (direct) insert(quote.label + "\n" + quote.text + "\n") else quotes += quote }

    fun insert(text: String) {
        if (direct) {
            // What someone types next should not stick to it.
            typing += if (text.isEmpty() || text.last().isWhitespace()) text else "$text "
            return
        }
        val at = draft.selection.min.coerceIn(0, draft.text.length)
        val before = draft.text.take(at)
        val gap = if (before.isEmpty() || before.last().isWhitespace()) "" else " "
        val next = before + gap + text
        val rest = draft.text.drop(draft.selection.max.coerceIn(at, draft.text.length))
        draft = TextFieldValue(next + (if (rest.isEmpty() || rest.first().isWhitespace()) rest else " $rest"), TextRange(next.length))
    }

    fun attach(name: String, finished: () -> Unit = {}, source: () -> InputStream) {
        val upload = Upload(name, direct)
        uploads += upload
        scope.launch {
            try {
                val host = checkNotNull(device.host(hostId))
                val path = device.uploadTemporary(TemporaryUploadPlan.create(hostId, host.endpoint, name), source, ServiceLocator.hostTrust::confirm)
                if (!upload.typed) upload.path = path
                // Someone may have closed the note about it meanwhile.
                else if (uploads.remove(upload)) typing += "$path "
            } catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                uploads -= upload
                problem = "Couldn’t upload $name. Check that SFTP is enabled and /tmp is writable."
            } finally { finished() }
        }
    }
}

/** Reads the conversation in [path] until canceled. [waiting] is called while there is no such file. */
internal suspend fun AgentLink.conversation(kind: AgentKind, path: String, inside: Boolean = false, waiting: () -> Unit, changed: (TranscriptReader, List<ChatItem>) -> Unit) {
    val next = TranscriptReader.of(kind) ?: return
    if (next is ClaudeTranscript) next.inside = inside
    val batch = mutableListOf<String>()
    while (true) {
        try {
            // A copy kept by Shelly's plugin repeats a row each time it changes, so it takes more of them to go as far back.
            follow(path, if (next is SharedTranscript) 1_200 else 400).collect { line ->
                when (line) {
                    "!" -> { batch.clear(); batch += "!" }
                    "." -> {
                        val all = withContext(Dispatchers.Default) {
                            for (row in batch) if (row == "!") next.clear() else next.add(row)
                            next.items
                        }
                        batch.clear()
                        changed(next, all)
                    }
                    "-" -> Unit
                    else -> batch += line
                }
            }
            // The agent names the file before its first message creates it.
            waiting()
        } catch (_: Exception) { currentCoroutineContext().ensureActive() }
        batch.clear()
        delay(2_000)
    }
}

/** [opensTerminal] commands show a menu that only the terminal can display. */
internal data class SlashCommand(val name: String, val detail: String, val opensTerminal: Boolean = false) {
    companion object {
        fun builtIn(kind: AgentKind): List<SlashCommand> = controls(kind) + when (kind) {
            AgentKind.Claude -> listOf(SlashCommand("clear", "Start a new conversation"), SlashCommand("compact", "Summarize to free up context"),
                SlashCommand("context", "Show context use", true), SlashCommand("init", "Write a CLAUDE.md for this project"),
                SlashCommand("permissions", "Manage permission rules", true),
                SlashCommand("resume", "Return to a past conversation", true), SlashCommand("usage", "Show plan limits", true))
            AgentKind.Codex -> listOf(SlashCommand("new", "Start a new conversation"), SlashCommand("compact", "Summarize to free up context"),
                SlashCommand("init", "Write an AGENTS.md for this project"),
                SlashCommand("permissions", "Choose what Codex may do", true), SlashCommand("hooks", "Review and trust hooks", true),
                SlashCommand("resume", "Return to a past conversation", true), SlashCommand("review", "Review changes", true),
                SlashCommand("status", "Show session settings", true))
            AgentKind.Pi -> listOf(SlashCommand("new", "Start a new conversation"), SlashCommand("compact", "Summarize to free up context"), SlashCommand("reload", "Reload extensions and settings"),
                SlashCommand("resume", "Return to a past conversation", true),
                SlashCommand("tree", "Go back to an earlier message", true), SlashCommand("session", "Show session details", true), SlashCommand("settings", "Open settings", true))
            AgentKind.OpenCode -> listOf(SlashCommand("new", "Start a new conversation"), SlashCommand("compact", "Summarize to free up context"), SlashCommand("undo", "Undo the last message and its edits"),
                SlashCommand("redo", "Bring back what was undone"), SlashCommand("agents", "Choose an agent", true),
                SlashCommand("sessions", "Return to a past conversation", true), SlashCommand("status", "Show status", true))
            else -> emptyList()
        }

        fun find(kind: AgentKind, folder: String): String = when (kind) {
            AgentKind.Claude -> "for d in ${quote(folder)}/.claude \"\$HOME/.claude\"; do " +
                "(cd \"\$d/commands\" 2>/dev/null && find . -name '*.md' | sed 's/^/C /'); (cd \"\$d/skills\" 2>/dev/null && find -L . -maxdepth 2 -name SKILL.md | sed 's/^/S /'); done | head -n 300"
            AgentKind.Codex -> "cd \"\$HOME/.codex/prompts\" 2>/dev/null && find . -name '*.md' | sed 's/^/P /' | head -n 300"
            AgentKind.Pi -> "(cd \"\$HOME/.pi/agent/prompts\" 2>/dev/null && find . -maxdepth 1 -name '*.md' | sed 's/^/C /'); (cd ${quote(folder)}/.pi/prompts 2>/dev/null && find . -maxdepth 1 -name '*.md' | sed 's/^/C /'); " +
                "for d in \"\$HOME/.pi/agent/skills\" \"\$HOME/.agents/skills\" ${quote(folder)}/.pi/skills; do (cd \"\$d\" 2>/dev/null && find -L . -maxdepth 2 -name SKILL.md | sed 's/^/K /'); done | head -n 300"
            AgentKind.OpenCode -> "for d in \"\$HOME/.config/opencode\" ${quote(folder)}/.opencode; do for n in command commands; do (cd \"\$d/\$n\" 2>/dev/null && find . -name '*.md' | sed 's/^/O /'); done; done | head -n 300"
            else -> "true"
        }

        /** Where to go back to an earlier conversation. */
        fun past(kind: AgentKind) = if (kind == AgentKind.OpenCode) "/sessions " else "/resume "

        fun parse(text: String): List<SlashCommand> = text.lines().mapNotNull { line ->
            val path = line.drop(2).removePrefix("./")
            when {
                line.startsWith("C ") -> SlashCommand(path.removeSuffix(".md").replace('/', ':'), "Your command")
                // OpenCode keeps the folder in the name.
                line.startsWith("O ") -> SlashCommand(path.removeSuffix(".md"), "Your command")
                line.startsWith("K ") -> SlashCommand("skill:" + path.substringBefore('/'), "Skill")
                line.startsWith("S ") -> SlashCommand(path.substringBefore('/'), "Skill")
                line.startsWith("P ") -> SlashCommand("prompts:" + path.removeSuffix(".md"), "Your prompt")
                else -> null
            }
        }.distinctBy { it.name }.sortedBy { it.name }
    }
}

/** OpenCode names its agent under the message field, as in "Build · model". */
internal fun agentOnScreen(screen: String): String? =
    screen.lines().asReversed().firstNotNullOfOrNull { Regex("^\\s*[┃│]\\s+(\\p{L}[\\w-]*)\\s+·\\s").find(it)?.groupValues?.get(1)?.lowercase() }

/** Claude Code names its mode in the last lines of the screen. */
internal fun modeOnScreen(screen: String): String? {
    val text = screen.lines().filter(String::isNotBlank).takeLast(4).joinToString("\n")
    return when {
        "plan mode on" in text -> "plan"
        "accept edits on" in text -> "acceptEdits"
        "auto mode on" in text -> "auto"
        "bypass permissions on" in text -> "bypassPermissions"
        "manual mode on" in text || "? for shortcuts" in text -> "default"
        else -> null
    }
}

internal fun modeLabel(mode: String?): String? = when (mode) {
    "default", "manual" -> "Ask first"
    "acceptEdits" -> "Accept edits"
    "plan" -> "Plan"
    "auto" -> "Auto"
    "bypassPermissions" -> "No limits"
    "dontAsk" -> "Allowed only"
    else -> null
}

/** What the type bar shows as the mode. Codex and Pi have none that can be changed with a key. */
internal fun modeLabel(kind: AgentKind, mode: String?): String? = when (kind) {
    AgentKind.Claude -> modeLabel(mode)
    AgentKind.OpenCode -> mode?.replaceFirstChar { it.uppercaseChar() }
    else -> null
}
