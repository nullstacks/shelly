package com.shelly.app.ui.terminal

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shelly.app.data.ConfirmHost
import com.shelly.app.data.ShellRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.util.ArrayDeque

data class TerminalStatus(val connected: Boolean = false, val connecting: Boolean = true, val message: String = "Connecting…")
data class TerminalSize(val columns: Int, val rows: Int, val width: Int, val height: Int)

class TerminalTab(val id: String) {
    internal sealed interface Command {
        data class Input(val bytes: ByteArray) : Command
        data class Resize(val size: TerminalSize) : Command
    }

    private val currentStatus = MutableStateFlow(TerminalStatus())
    val status = currentStatus.asStateFlow()
    internal val commands = Channel<Command>(64)
    internal val output = Channel<ByteArray>(16)
    internal var job: Job? = null
    @Volatile
    internal var size: TerminalSize? = null
        private set
    private val history = ArrayDeque<ByteArray>()
    private var historyBytes = 0

    fun input(bytes: ByteArray) {
        if (currentStatus.value.connected && bytes.isNotEmpty()) commands.trySend(Command.Input(bytes))
    }

    fun resize(value: TerminalSize) {
        if (value == size) return
        size = value
        if (currentStatus.value.connected) commands.trySend(Command.Resize(value))
    }

    internal fun status(value: TerminalStatus) { currentStatus.value = value }
    internal fun history() = history.toList()

    internal fun rememberOutput(bytes: ByteArray) {
        history.addLast(bytes)
        historyBytes += bytes.size
        while (historyBytes > 512 * 1024) historyBytes -= history.removeFirst().size
    }
}

class TerminalViewModel(
    hostId: String,
    private val repo: ShellRepository,
    private val confirm: ConfirmHost,
) : ViewModel() {
    private val allTabs = MutableStateFlow<List<TerminalTab>>(emptyList())
    val tabs = allTabs.asStateFlow()
    private val selected = MutableStateFlow(hostId)
    val active = selected.asStateFlow()

    init { open(hostId) }

    fun open(id: String) {
        if (allTabs.value.none { it.id == id }) allTabs.value += start(id)
        selected.value = id
    }

    fun close(id: String) {
        allTabs.value.firstOrNull { it.id == id }?.job?.cancel()
        allTabs.value = allTabs.value.filterNot { it.id == id }
        if (selected.value == id) allTabs.value.firstOrNull()?.let { selected.value = it.id }
    }

    fun reconnect(id: String) {
        allTabs.value = allTabs.value.map {
            if (it.id == id) {
                it.job?.cancel()
                start(id)
            } else it
        }
    }

    private fun start(id: String): TerminalTab {
        val tab = TerminalTab(id)
        tab.job = viewModelScope.launch {
            try {
                val start = SystemClock.elapsedRealtime()
                val terminal = repo.openTerminal(id, confirm)
                try {
                    tab.status(TerminalStatus(connected = true, connecting = false,
                        message = "Connected in ${SystemClock.elapsedRealtime() - start} ms"))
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
                                if (count < 0) break
                                if (count > 0) tab.output.send(buffer.copyOf(count))
                            }
                        } finally {
                            writer.cancel()
                        }
                    }
                } finally {
                    withContext(NonCancellable + Dispatchers.IO) { terminal.close() }
                }
                tab.status(TerminalStatus(connecting = false, message = "Disconnected"))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                tab.status(TerminalStatus(connecting = false, message = failure.message ?: "SSH connection failed."))
            } finally {
                tab.commands.close()
                tab.output.close()
            }
        }
        return tab
    }
}

