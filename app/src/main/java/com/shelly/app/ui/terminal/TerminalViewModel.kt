package com.shelly.app.ui.terminal

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shelly.app.data.CommandSource
import com.shelly.app.data.ConfirmHost
import com.shelly.app.data.ShellRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.util.ArrayDeque
import com.shelly.app.data.DeviceShellRepository
import kotlinx.coroutines.delay
import androidx.compose.runtime.*

data class TerminalStatus(
    val connected: Boolean = false,
    val connecting: Boolean = true,
    val message: String = "Connecting…",
    /** [SystemClock.elapsedRealtime] when the shell opened, or 0 while it is not connected. */
    val connectedAt: Long = 0,
)
data class TerminalSize(val columns: Int, val rows: Int, val width: Int, val height: Int)

internal val retrySeconds = listOf(1,2,4,8,16,30)
internal fun networkError(e:Exception) = generateSequence<Throwable>(e){it.cause}.any {
    it is java.net.SocketException || it is java.net.SocketTimeoutException ||
    it is java.net.UnknownHostException || it is java.io.EOFException
}
class TerminalTab(val id: String, val hostId: String = id, val mux: String? = null, name: String = "",
    internal val connectedEndpoint: String? = null,
) {
    var cwd by mutableStateOf("")
    var title by mutableStateOf(name)
    internal sealed interface Command {
        data class Input(val bytes: ByteArray) : Command
        data class Resize(val size: TerminalSize) : Command
    }

    private val currentStatus = MutableStateFlow(TerminalStatus())
    val status = currentStatus.asStateFlow()
    private val sessionPreview = MutableStateFlow("")
    val lastScreenPreview = sessionPreview.asStateFlow()

    /** Last painted excerpt, held only with the open shell. Never stored, sent or logged. */
    internal fun preview(text: String) {
        sessionPreview.value = if (currentStatus.value.connected) safeSessionPreview(text) else ""
    }

    internal fun clearPreview() { sessionPreview.value = "" }
    internal val commands = Channel<Command>(64)
    internal class OutputFeed(val history: List<ByteArray>, val updates: Channel<ByteArray>)
    private var output: Channel<ByteArray>? = null
    internal var job: Job? = null
    internal var transport: com.shelly.app.data.TerminalTransport? = null
    @Volatile
    internal var size: TerminalSize? = null
        private set
    private val history = ArrayDeque<ByteArray>()
    private var historyBytes = 0

    /** Saves a command to history. Set by [TerminalViewModel] when the tab opens. */
    internal var recorder: (String, CommandSource) -> Unit = { _, _ -> }

    internal var batchRecorder: ((List<String>, CommandSource) -> Unit)? = null

    fun recordCommands(commands: List<String>, source: CommandSource) {
        if (!currentStatus.value.connected || commands.isEmpty()) return
        batchRecorder?.invoke(commands, source) ?: commands.forEach { recorder(it, source) }
    }

    fun recordCommand(command: String, source: CommandSource) {
        recordCommands(listOf(command), source)
    }

    /** Queue one input event including Enter. Only accepted commands belong in history. */
    fun run(command: String, source: CommandSource): Boolean {
        val text = if (source == CommandSource.AI) command else command.replace("\r\n", "\n").trimEnd()
        if (text.isBlank() || !currentStatus.value.connected) return false
        if (!commands.trySend(Command.Input((text + "\r").toByteArray())).isSuccess) return false
        recordCommands(text.lines().filter(String::isNotBlank), source)
        return true
    }

    fun input(bytes: ByteArray) {
        if (currentStatus.value.connected && bytes.isNotEmpty()) commands.trySend(Command.Input(bytes))
    }

    fun resize(value: TerminalSize) {
        val previous = size
        size = value
        if (previous?.columns == value.columns && previous.rows == value.rows) return
        if (currentStatus.value.connected) commands.trySend(Command.Resize(value))
    }

    internal fun status(value: TerminalStatus) {
        currentStatus.value = value
        if (!value.connected) clearPreview()
    }
    internal fun attachOutput(): OutputFeed {
        output?.cancel()
        val updates = Channel<ByteArray>(16)
        output = updates
        return OutputFeed(history.toList(), updates)
    }

    internal fun detachOutput(feed: OutputFeed) {
        if (output === feed.updates) output = null
        feed.updates.cancel()
    }

    internal suspend fun publishOutput(bytes: ByteArray) {
        rememberOutput(bytes)
        try {
            output?.send(bytes)
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
        }
    }

    private fun rememberOutput(bytes: ByteArray) {
        history.addLast(bytes)
        historyBytes += bytes.size
        while (historyBytes > 512 * 1024) historyBytes -= history.removeFirst().size
    }
}

class TerminalViewModel(
    private val repo: ShellRepository,
    private val confirm: ConfirmHost,
    disconnectRequests: Flow<Unit> = emptyFlow(),
    private val cleared: () -> Unit = {},
) : ViewModel() {
    private val allTabs = MutableStateFlow<List<TerminalTab>>(emptyList())
    val tabs = allTabs.asStateFlow()
    private val selected = MutableStateFlow<String?>(null)
    val active = selected.asStateFlow()
    internal val uploads = TerminalUploads(viewModelScope, repo, confirm) { tab ->
        tab in allTabs.value && tab.status.value.connected && repo.host(tab.hostId)?.endpoint == tab.connectedEndpoint
    }

    init {
        viewModelScope.launch { disconnectRequests.collect { closeAll() } }
        // Follow tabs here rather than in the UI, which stops updating while Shelly is in the background.
        viewModelScope.launch {
            allTabs.collectLatest { tabs ->
                if (tabs.isEmpty()) com.shelly.app.widget.OpenShells.publish(emptyList())
                else combine(tabs.map { tab ->
                    combine(tab.status, snapshotFlow { tab.title }) { status, title ->
                        com.shelly.app.widget.OpenShell(tab.id, tab.hostId, title, status.connected, status.connecting)
                    }
                }) { it.toList() }.collect(com.shelly.app.widget.OpenShells::publish)
            }
        }
    }

    fun closeAll() {
        uploads.closeAll()
        allTabs.value.forEach { it.job?.cancel() }
        allTabs.value = emptyList()
        selected.value = null
    }

    override fun onCleared() {
        com.shelly.app.widget.OpenShells.publish(emptyList())
        cleared()
    }

    fun open(id: String) {
        val current=allTabs.value.firstOrNull{it.id==id}
            ?: allTabs.value.firstOrNull{it.hostId==id && it.id==selected.value}
            ?: allTabs.value.firstOrNull{it.hostId==id}
        if(current!=null) selected.value=current.id else create(id)
    }

    fun create(host:String,mux:String?=null,name:String="",restore:Boolean=false,folder:String?=null){
        val key=java.util.UUID.randomUUID().toString()
        val count=allTabs.value.count{it.hostId==host}
        val title=name.ifBlank { if(count==0) "" else "#${count+1}" }
        allTabs.value+=start(host,key,mux,title,!restore,folder=folder)
        selected.value=key
    }
    fun move(id:String,by:Int){
        val list=allTabs.value.toMutableList()
        val i=list.indexOfFirst{it.id==id}
        if(i+by in list.indices && i>=0) { java.util.Collections.swap(list,i,i+by);allTabs.value=list }
    }
    fun cancel(tab:TerminalTab){
        tab.job?.cancel()
        tab.status(TerminalStatus(false,false,"Canceled"))
    }

    fun close(id: String) {
        allTabs.value.firstOrNull { it.id == id }?.let(uploads::onClosed)
        allTabs.value.firstOrNull { it.id == id }?.job?.cancel()
        allTabs.value = allTabs.value.filterNot { it.id == id }
        if (selected.value == id) selected.value = allTabs.value.firstOrNull()?.id
    }

    fun reconnect(id: String) {
        allTabs.value = allTabs.value.map {
            if (it.id == id) {
                uploads.onClosed(it)
                it.job?.cancel()
                start(it.hostId,it.id,it.mux,it.title,false)
            } else it
        }
    }

    private fun start(id:String,key:String,mux:String?,name:String,initial:Boolean,attempt:Int=0,folder:String?=null): TerminalTab {
        val tab = TerminalTab(key,id,mux,name, repo.host(id)?.endpoint)
        tab.batchRecorder = { commands, source ->
            viewModelScope.launch {
                try {
                    repo.recordCommands(id, commands, source)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // History is best effort; a storage failure must not disturb the session.
                }
            }
        }
        tab.job = viewModelScope.launch {
            try {
                val start = SystemClock.elapsedRealtime()
                val terminal = if(repo is DeviceShellRepository) repo.shell(id, confirm, initial, mux, folder, tab.connectedEndpoint) else repo.openTerminal(id,confirm)
                tab.transport = terminal
                try {
                    if (!initial) tab.publishOutput(("\r\n[Sessions] "+(if(mux==null) "Fresh shell" else "Connecting to tmux $mux")+"\r\n").toByteArray())
                    val now = SystemClock.elapsedRealtime()
                    tab.status(TerminalStatus(connected = true, connecting = false,
                        message = "Connected in " + (now - start).let { if (it < 1000) "$it ms" else String.format(java.util.Locale.US, "%.1f s", it / 1000.0) }, connectedAt = now))
                    coroutineScope {
                        val writer = launch(Dispatchers.IO) {
                            tab.size?.let { terminal.resize(it.columns, it.rows, it.width, it.height) }
                            for (command in tab.commands) when (command) {
                                is TerminalTab.Command.Input -> terminal.send(command.bytes)
                                is TerminalTab.Command.Resize -> command.size.let { terminal.resize(it.columns, it.rows, it.width, it.height) }
                            }
                        }
                        val buffer = ByteArray(8192)
                        try {
                            while (true) {
                                val count = runInterruptible(Dispatchers.IO) { terminal.input.read(buffer) }
                                if (count < 0) { if(terminal.lost) throw java.io.EOFException("Connection lost"); break }
                                if (count > 0) tab.publishOutput(buffer.copyOf(count))
                            }
                        } finally {
                            writer.cancel()
                        }
                    }
                } finally {
                    tab.transport = null
                    withContext(NonCancellable + Dispatchers.IO) { terminal.close() }
                }
                tab.status(TerminalStatus(connecting = false, message = "Disconnected"))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val retry=if(tab.status.value.connected) 0 else attempt
                if(networkError(failure) && retry<retrySeconds.size && repo is DeviceShellRepository && runCatching { (repo.aiStore as com.shelly.app.data.LocalShellStore).note("retry")!="off" }.getOrDefault(false)){
                    val seconds=retrySeconds[retry]
                    tab.status(TerminalStatus(message="Retrying in $seconds s · ${retry+1}/6"))
                    delay(seconds*1000L)
                    allTabs.value=allTabs.value.map { if(it===tab) start(id,key,mux,tab.title,false,retry+1) else it }
                    return@launch
                }
                tab.status(TerminalStatus(connecting = false, message = failure.message ?: "SSH connection failed."))
            } finally {
                uploads.onClosed(tab)
                tab.commands.close()
            }
        }
        return tab
    }
}

