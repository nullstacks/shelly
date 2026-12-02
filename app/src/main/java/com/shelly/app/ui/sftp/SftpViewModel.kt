package com.shelly.app.ui.sftp

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shelly.app.data.ConfirmHost
import com.shelly.app.data.RemoteFile
import com.shelly.app.data.RemoteDirectory
import com.shelly.app.data.ShellRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream

data class SftpState(
    val hostId: String? = null,
    val path: String = "",
    val files: List<RemoteFile> = emptyList(),
    val operation: String? = null,
    val message: String? = null,
    val failed: Boolean = false,
)

internal fun isRemoteEntryName(name: String): Boolean =
    name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\u0000' !in name

data class SftpLocation(val hostId: String, val folder: String) {
    fun child(name: String): String {
        require(isRemoteEntryName(name)) {
            "Enter a single file or folder name."
        }
        return "${folder.trimEnd('/')}/$name"
    }
}

class SftpViewModel(private val repo: ShellRepository, private val confirm: ConfirmHost) : ViewModel() {
    val hosts = repo.hosts
    private val screen = MutableStateFlow(SftpState())
    val state = screen.asStateFlow()
    private var job: Job? = null
    private var requestedPath = ""
    val location get() = screen.value.let { current ->
        current.hostId?.takeIf { current.path.isNotEmpty() }?.let { SftpLocation(it, current.path) }
    }

    fun select(id: String) {
        if (screen.value.hostId != id) screen.value = SftpState(hostId = id)
        open("")
    }

    fun open(path: String) {
        val id = screen.value.hostId ?: return
        requestedPath = path
        job?.cancel()
        run("Opening folder…") {
            val directory = repo.browse(id, path, confirm)
            screen.value = screen.value.copy(path = directory.path, files = directory.files)
            null
        }
    }

    fun refresh() = open(screen.value.path.ifEmpty { requestedPath })

    fun up() {
        val path = screen.value.path
        if (path.isNotEmpty() && path != "/") open(path.substringBeforeLast('/').ifEmpty { "/" })
    }

    fun mkdir(location: SftpLocation, name: String) = mutate(location, "Creating folder…", "Folder created.") {
        repo.mkdir(location.hostId, location.folder, location.child(name), confirm)
    }

    fun upload(location: SftpLocation, name: () -> String, source: () -> InputStream) =
        mutate(location, "Uploading…", "Upload complete.") {
            val filename = withContext(Dispatchers.IO) { name() }
            repo.upload(location.hostId, location.folder, location.child(filename), source, confirm)
        }

    fun download(location: SftpLocation, name: String, destination: () -> OutputStream, cleanup: () -> Unit) {
        run("Downloading…") {
            try {
                repo.download(location.hostId, location.child(name), destination, confirm)
            } catch (error: Exception) {
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { cleanup() }
                }
                throw error
            }
            "Download complete."
        }
    }

    private fun mutate(
        location: SftpLocation,
        label: String,
        success: String,
        action: suspend () -> Result<RemoteDirectory>,
    ) {
        run(label) {
            val refreshed = action()
            if (this.location == location) {
                val directory = refreshed.getOrElse { failure ->
                    error("$success Could not refresh the folder. ${failure.message.orEmpty()}")
                }
                screen.value = screen.value.copy(path = directory.path, files = directory.files)
            }
            success
        }
    }

    private fun run(label: String, action: suspend () -> String?) {
        job = viewModelScope.launch {
            screen.value = screen.value.copy(operation = label, message = null, failed = false)
            try {
                val message = action()
                screen.value = screen.value.copy(operation = null, message = message)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                screen.value = screen.value.copy(operation = null, message = error.message ?: "SFTP failed.", failed = true)
            }
        }
    }

    fun showError(message: String) {
        screen.value = screen.value.copy(message = message, failed = true)
    }
}

