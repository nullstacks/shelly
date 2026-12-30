package com.shelly.app.data

import kotlinx.coroutines.flow.StateFlow
import java.io.InputStream
import java.io.OutputStream



enum class AppMotion(val scale: Float) { Off(0f), Fast(.56f), Smooth(1f), Relaxed(1.6f) }

data class AppSettings(
    val biometric: Boolean = false,
    val strictHostKeys: Boolean = true,
    val keepAwake: Boolean = true,
    val haptics: Boolean = false,
    val fontSize: Float = DefaultTerminalFont,
    val scheme: String = "Midnight",
    val fontId: String = "system",
    /** Keep open shells alive with a foreground service while Shelly is in the background. */
    val backgroundSessions: Boolean = true,
    /** Save commands run in terminal sessions, encrypted on this device. */
    val recordHistory: Boolean = true,
    val accent: String = "Sky",
    val appearance: String = "System",
    val workspace: WorkspaceSettings = WorkspaceSettings(),
    val background: AppBackground = AppBackground.Default,
    val backgroundIntensity: Int = AppBackground.InitialIntensity,
    val backgroundColor: BackgroundColor = BackgroundColor.Original,
    val patternSize: PatternSize = PatternSize.Medium,
    val reduceTransparency: Boolean = false,
    val appMotion: AppMotion = AppMotion.Smooth,
)

data class HostTrust(
    val endpoint: String,
    val algorithm: String,
    val fingerprint: String,
    val previousFingerprint: String?,
)

typealias ConfirmHost = suspend (HostTrust) -> Boolean

interface ShellRepository {
    val hosts: StateFlow<List<Host>>
    val keys: StateFlow<List<SshKey>>
    val settings: StateFlow<AppSettings>
    val snippets: StateFlow<List<Snippet>>
    val knownHosts: StateFlow<List<KnownHost>>
    /** Commands run in terminal sessions, newest first. */
    val history: StateFlow<List<CommandRecord>>
    /** Adds a command to the history unless recording is off. Blank commands and ones that start with a space are skipped. */
    suspend fun recordCommand(hostId: String, command: String, source: CommandSource)
    suspend fun recordCommands(hostId: String, commands: List<String>, source: CommandSource) {
        commands.forEach { recordCommand(hostId, it, source) }
    }
    suspend fun deleteCommand(id: String)
    /** Clears the history for one host, or for every host when [hostId] is null. */
    suspend fun clearHistory(hostId: String? = null)
    suspend fun deleteCommands(ids: Set<String>)
    suspend fun saveSnippet(snippet: Snippet)
    suspend fun deleteSnippet(id: String)
    suspend fun forgetHost(endpoint: String)
    fun host(id: String): Host?
    fun hasPassword(id: String): Boolean
    fun upsertHost(host: Host, password: String?)
    /** Whether terminals on this host open over Mosh instead of SSH. */
    fun prefersMosh(id: String): Boolean = false
    fun hasProxy(id: String): Boolean = false
    fun saveHost(host: Host, password: String?, mosh: Boolean) = upsertHost(host, password)
    /** Signs in with details that may not be saved yet, then disconnects. Throws when that fails. */
    suspend fun testHost(host: Host, password: String?, confirm: ConfirmHost): Unit =
        error("Testing is unavailable for this connection.")
    fun deleteHost(id: String)
    fun setFavorite(id: String, favorite: Boolean)
    fun clearRecentConnections(ids: Set<String>)
    /** Copies a host's settings and saved password into a new host. Returns the copy's ID. */
    fun duplicateHost(id: String): String
    /** Appends a saved public key to ~/.ssh/authorized_keys on the host. */
    suspend fun installPublicKey(hostId: String, keyId: String, confirm: ConfirmHost)
    suspend fun generateKey(name: String, passphrase: String)
    suspend fun importKey(name: String, material: ByteArray, passphrase: String)
    fun deleteKey(id: String)
    fun updateSettings(value: AppSettings)
    suspend fun openTerminal(hostId: String, confirm: ConfirmHost): TerminalTransport
    suspend fun browse(hostId: String, path: String, confirm: ConfirmHost): RemoteDirectory
    suspend fun mkdir(hostId: String, folder: String, path: String, confirm: ConfirmHost): Result<RemoteDirectory>
    suspend fun upload(
        hostId: String, folder: String, path: String, source: () -> InputStream, confirm: ConfirmHost,
        progress: TransferProgress = TransferProgress.None,
    ): Result<RemoteDirectory>
    /** Send a single, explicitly chosen document without touching an existing remote file. */
    suspend fun uploadTemporary(
        plan: TemporaryUploadPlan, source: () -> InputStream, confirm: ConfirmHost,
        progress: TransferProgress = TransferProgress.None,
    ): String = error("Temporary uploads are unavailable for this connection.")
    suspend fun download(
        hostId: String, path: String, destination: () -> OutputStream, confirm: ConfirmHost,
        progress: TransferProgress = TransferProgress.None,
    )
    /** Reads at most [maxBytes] from the start of a remote file, for previewing it. */
    suspend fun readSample(hostId: String, path: String, maxBytes: Int, confirm: ConfirmHost): FileSample
    /**
     * Replaces the contents of an existing file, keeping its permissions. When [expected] is set and the file no longer
     * matches it, throws [RemoteFileChangedException] without writing.
     */
    suspend fun writeFile(
        hostId: String, folder: String, path: String, bytes: ByteArray, expected: FileVersion?, confirm: ConfirmHost,
    ): SavedFile
    suspend fun rename(hostId: String, folder: String, from: String, to: String, confirm: ConfirmHost): Result<RemoteDirectory>
    /** Deletes a file, a symbolic link, or a folder with everything inside it. */
    suspend fun delete(hostId: String, folder: String, path: String, confirm: ConfirmHost): Result<RemoteDirectory>
}


/**
 * The first bytes of a remote file. [truncated] is true when the file continues past [bytes].
 * [version] identifies the file's state when it was read, so a later save can tell if someone else changed it.
 */
class FileSample(val bytes: ByteArray, val truncated: Boolean, val version: FileVersion? = null)

/** Size and modification time (epoch seconds) reported by the server. */
data class FileVersion(val size: Long, val modifiedAt: Long)

class SavedFile(val version: FileVersion, val directory: Result<RemoteDirectory>)

/** The file was changed on the server after it was opened. */
class RemoteFileChangedException : Exception("This file changed on the server after you opened it.")

/** Reports bytes moved during a transfer. Called from an I/O thread; return false to cancel the transfer. */
fun interface TransferProgress {
    fun onBytes(transferred: Long): Boolean

    companion object {
        val None = TransferProgress { true }
    }
}
