package com.shelly.app.ui.hosts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shelly.app.data.AuthType
import com.shelly.app.data.Host
import com.shelly.app.data.ShellRepository
import com.shelly.app.data.SshTarget
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    fun save() {
        if (saving || savedHostId != null) return
        val parsedPort = port.value.toIntOrNull()?.takeIf { it in 1..65535 } ?: return
        val draft = host.value
        val edited = draft.copy(
            label = draft.label.trim(),
            port = parsedPort,
            group = draft.group.trim().ifEmpty { "Ungrouped" },
            tags = tags.value.split(",").map(String::trim).filter(String::isNotEmpty).distinct(),
            address = draft.address.removeSurrounding("[", "]"),
        )
        val newPassword = password.value.takeIf { edited.authType == AuthType.PASSWORD && it.isNotEmpty() }
        saving = true
        error = null
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { repo.upsertHost(edited, newPassword) }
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
