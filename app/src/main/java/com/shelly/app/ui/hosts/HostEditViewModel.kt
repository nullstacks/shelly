package com.shelly.app.ui.hosts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shelly.app.data.AuthType
import com.shelly.app.data.ConfirmHost
import com.shelly.app.data.Host
import com.shelly.app.data.ShellRepository
import com.shelly.app.data.SshKey
import com.shelly.app.data.SshTarget
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class HostTest(val details: List<Any?>, val status: Status, val message: String = "") {
    enum class Status { Running, Passed, Failed }
}

internal class HostEditViewModel(
    private val repo: ShellRepository,
    hostId: String?,
    target: SshTarget?,
) : ViewModel() {
    val host = mutableStateOf(hostId?.let(repo::host) ?: Host(
        id = UUID.randomUUID().toString(),
        label = target?.address.orEmpty(),
        address = target?.address.orEmpty(),
        port = target?.port ?: 22,
        username = target?.username ?: "root",
    ))
    val tags = mutableStateOf(host.value.tags.joinToString(", "))
    val port = mutableStateOf(host.value.port.toString())
    val password = mutableStateOf("")
    var error by mutableStateOf<String?>(null)
        private set
    var saving by mutableStateOf(false)
        private set
    var savedHostId by mutableStateOf<String?>(null)
        private set

    private val adding = hostId == null
    private val startedWithMosh = hostId != null && runCatching { repo.prefersMosh(hostId) }.getOrDefault(false)
    private val mosh = mutableStateOf(startedWithMosh)
    val proxied = hostId != null && runCatching { repo.hasProxy(hostId) }.getOrDefault(false)

    /** The switch can be on before a jump host is chosen. Turning it off keeps the choice until the form closes. */
    var jumping by mutableStateOf(host.value.jumpHostId != null)
    val missingJump get() = jumping && host.value.jumpHostId == null
    val directRoute get() = !jumping && !proxied
    var useMosh: Boolean
        get() = mosh.value && directRoute
        set(value) { mosh.value = value }

    var test by mutableStateOf<HostTest?>(null)
        private set
    private var testing: Job? = null

    /** With a single saved key there is nothing to choose, so a new host starts with it. */
    fun useOnlyKey(keys: List<SshKey>) {
        val only = keys.singleOrNull() ?: return
        if (adding && host.value.keyId == null) host.value = host.value.copy(keyId = only.id)
    }

    private fun edited(): Host? {
        val parsedPort = port.value.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        val draft = host.value
        return draft.copy(
            label = draft.label.trim(),
            port = parsedPort,
            group = draft.group.trim().ifEmpty { "Ungrouped" },
            tags = tags.value.split(",").map(String::trim).filter(String::isNotEmpty).distinct(),
            address = draft.address.removeSurrounding("[", "]"),
            jumpHostId = draft.jumpHostId.takeIf { jumping },
        )
    }

    private fun typedPassword(edited: Host) = password.value.takeIf { edited.authType == AuthType.PASSWORD && it.isNotEmpty() }

    /** Everything that decides whether a login works. A result counts only while this stays the same. */
    private fun details(): List<Any?> = host.value.let {
        listOf(it.address, port.value, it.username, it.authType, it.keyId, it.jumpHostId.takeIf { jumping }, password.value)
    }
    val currentTest get() = test?.takeIf { it.details == details() }

    fun test(confirm: ConfirmHost) {
        if (missingJump) return
        val draft = edited() ?: return
        val tried = details()
        testing?.cancel()
        test = HostTest(tried, HostTest.Status.Running)
        testing = viewModelScope.launch {
            val started = System.nanoTime()
            val result = try {
                repo.testHost(draft, typedPassword(draft), confirm)
                HostTest(tried, HostTest.Status.Passed, "Signed in · ${(System.nanoTime() - started) / 1_000_000} ms")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                HostTest(tried, HostTest.Status.Failed, failure.message ?: "Could not connect.")
            }
            test = result
        }
    }

    fun stopTest() {
        testing?.cancel()
        test = null
    }

    fun save() {
        if (saving || savedHostId != null || missingJump) return
        val edited = edited() ?: return
        stopTest()
        val newPassword = typedPassword(edited)
        val overMosh = useMosh
        saving = true
        error = null
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { repo.saveHost(edited, newPassword, overMosh) }
                password.value = ""
                savedHostId = edited.id
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "Could not save this host."
            } finally {
                saving = false
            }
        }
    }
}
