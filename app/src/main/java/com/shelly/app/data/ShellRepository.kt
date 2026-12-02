package com.shelly.app.data

import kotlinx.coroutines.flow.StateFlow
import java.io.InputStream
import java.io.OutputStream

data class AppSettings(
    val biometric: Boolean = false,
    val strictHostKeys: Boolean = true,
    val keepAwake: Boolean = true,
    val haptics: Boolean = false,
    val fontSize: Float = 14f,
    val scheme: String = "Midnight",
    val fontId: String = "system",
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
    suspend fun saveSnippet(snippet: Snippet)
    suspend fun deleteSnippet(id: String)
    suspend fun forgetHost(endpoint: String)
    fun host(id: String): Host?
    fun hasPassword(id: String): Boolean
    fun upsertHost(host: Host, password: String?)
    fun deleteHost(id: String)
    suspend fun generateKey(name: String, passphrase: String)
    suspend fun importKey(name: String, material: ByteArray, passphrase: String)
    fun deleteKey(id: String)
    fun updateSettings(value: AppSettings)
    suspend fun openTerminal(hostId: String, confirm: ConfirmHost): SshTerminal
    suspend fun browse(hostId: String, path: String, confirm: ConfirmHost): RemoteDirectory
    suspend fun mkdir(hostId: String, folder: String, path: String, confirm: ConfirmHost): Result<RemoteDirectory>
    suspend fun upload(hostId: String, folder: String, path: String, source: () -> InputStream, confirm: ConfirmHost): Result<RemoteDirectory>
    suspend fun download(hostId: String, path: String, destination: () -> OutputStream, confirm: ConfirmHost)
}

