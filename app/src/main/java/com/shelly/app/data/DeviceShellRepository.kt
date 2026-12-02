package com.shelly.app.data

import android.content.Context
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.KeyPair
import com.jcraft.jsch.SftpException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runInterruptible
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

class DeviceShellRepository(context: Context) : ShellRepository {
    private val store = LocalShellStore(context)
    private val savedHosts = MutableStateFlow(store.hosts())
    private val savedKeys = MutableStateFlow(store.keys())
    private val preferences = MutableStateFlow(store.settings())
    private val activeTerminals = mutableMapOf<String, Int>()
    private val ssh = SshConnection(store, { savedHosts.value }, { preferences.value.strictHostKeys })

    private val savedSnippets = MutableStateFlow(store.snippets())

    override val snippets = savedSnippets.asStateFlow()
    override val knownHosts = store.knownHosts
    override val hosts = savedHosts.asStateFlow()
    override val keys = savedKeys.asStateFlow()
    override val settings = preferences.asStateFlow()
    override fun host(id: String) = hosts.value.firstOrNull { it.id == id }
    override fun hasPassword(id: String) = store.hasPassword(id)

    @Synchronized
    override fun upsertHost(host: Host, password: String?) {
        require(host.label.isNotBlank() && host.address.isNotBlank() && host.username.isNotBlank() && host.port in 1..65535) {
            "Enter a label, hostname, username, and port from 1 to 65535."
        }
        val current = host(host.id)
        val sameAccount = current?.address == host.address && current.port == host.port && current.username == host.username
        val savedPassword = sameAccount && hasPassword(host.id)
        when (host.authType) {
            AuthType.KEY -> require(keys.value.any { it.id == host.keyId }) { "Select a saved SSH key." }
            AuthType.PASSWORD -> require(password != null || savedPassword) { "Enter the SSH password." }
        }
        val seen = mutableSetOf(host.id)
        var jump = host.jumpHostId
        while (jump != null) {
            require(seen.add(jump)) { "This jump host would create a loop." }
            jump = requireNotNull(host(jump)) { "The selected jump host was removed." }.jumpHostId
        }
        val updated = host.copy(
            online = current?.online == true,
            lastConnected = current?.lastConnected,
            lastConnectedAt = current?.lastConnectedAt ?: 0,
            keyId = host.keyId.takeIf { host.authType == AuthType.KEY },
        )
        val result = if (current == null) hosts.value + updated
            else hosts.value.map { if (it.id == host.id) updated else it }
        store.saveHosts(result, host.id, password, removePassword = host.authType != AuthType.PASSWORD)
        savedHosts.value = result
    }

    @Synchronized
    override fun deleteHost(id: String) {
        val dependent = hosts.value.firstOrNull { it.jumpHostId == id }
        require(dependent == null) { "${dependent?.label} uses this jump host. Change that host first." }
        val result = hosts.value.filterNot { it.id == id }
        store.saveHosts(result, id, removePassword = true)
        savedHosts.value = result
    }

    override suspend fun generateKey(name: String, passphrase: String) = runInterruptible(Dispatchers.IO) {
        val pair = KeyPair.genKeyPair(newSshClient(), KeyPair.ED25519)
        val secret = passphrase.takeIf { it.isNotEmpty() }?.toByteArray()
        try {
            val privateKey = ByteArrayOutputStream().also { pair.writeOpenSSHv1PrivateKey(it, secret) }.toByteArray()
            try { saveKey(name, pair, privateKey, secret) } finally { privateKey.fill(0) }
        } finally {
            pair.dispose()
            secret?.fill(0)
        }
    }

    override suspend fun importKey(name: String, material: ByteArray, passphrase: String) = runInterruptible(Dispatchers.IO) {
        val pair = KeyPair.load(newSshClient(), material, null)
        var secret: ByteArray? = null
        try {
            if (pair.isEncrypted) {
                require(passphrase.isNotEmpty()) { "This private key needs a passphrase." }
                secret = passphrase.toByteArray()
                require(pair.decrypt(secret)) { "The private key passphrase is incorrect." }
            }
            saveKey(name, pair, material, secret)
        } finally {
            pair.dispose()
            secret?.fill(0)
        }
    }

    @Synchronized
    private fun saveKey(name: String, pair: KeyPair, material: ByteArray, passphrase: ByteArray?) {
        require(name.isNotBlank()) { "Enter a name for the key." }
        val blob = requireNotNull(pair.publicKeyBlob) { "Could not read the public part of this key." }
        val publicKey = ByteArrayOutputStream().also { pair.writePublicKey(it, name.trim().replace(Regex("[\\r\\n]"), " ")) }
            .toString("UTF-8").trimEnd()
        val type = when (pair.keyType) {
            KeyPair.ED25519 -> "ED25519"
            KeyPair.ED448 -> "ED448"
            KeyPair.RSA -> "RSA"
            KeyPair.ECDSA -> "ECDSA"
            else -> error("Use an Ed25519, Ed448, RSA, or ECDSA private key.")
        }
        val bits = when (pair.keyType) {
            KeyPair.ED25519 -> 256
            KeyPair.ED448 -> 448
            else -> pair.keySize
        }
        val key = SshKey(UUID.randomUUID().toString(), name.trim(), type, bits, sshFingerprint(blob),
            LocalDate.now().toString(), passphrase != null, publicKey)
        val result = keys.value + key
        store.saveKeys(result, key.id, material, passphrase)
        savedKeys.value = result
    }

    @Synchronized
    override fun deleteKey(id: String) {
        val dependent = hosts.value.firstOrNull { it.keyId == id }
        require(dependent == null) { "${dependent?.label} uses this key. Change that host first." }
        val result = keys.value.filterNot { it.id == id }
        store.saveKeys(result, id)
        savedKeys.value = result
    }

    @Synchronized
    override fun updateSettings(value: AppSettings) {
        store.saveSettings(value)
        preferences.value = value
    }

    override suspend fun openTerminal(hostId: String, confirm: ConfirmHost): SshTerminal {
        val host = checkNotNull(host(hostId)) { "This host has been removed." }
        val connection = ssh.connect(hostId, confirm)
        var terminal: SshTerminal? = null
        try {
            return runInterruptible(Dispatchers.IO) {
                val shell = connection.session.openChannel("shell") as com.jcraft.jsch.ChannelShell
                shell.setPtyType("xterm-256color")
                shell.setAgentForwarding(host.agentForwarding && host.authType == AuthType.KEY)
                val input = shell.inputStream
                val output = shell.outputStream
                // JSch treats a channel connect timeout as a request for resize replies.
                // Window changes must stay asynchronous while terminal input is flowing.
                shell.connect()
                if (host.startupCommand.isNotBlank()) {
                    output.write((host.startupCommand + "\r").toByteArray())
                    output.flush()
                }
                recordConnection(hostId, terminal = true)
                SshTerminal(connection, shell, input, output) { terminalClosed(hostId) }.also { terminal = it }
            }
        } catch (error: Throwable) {
            terminal?.close() ?: connection.close()
            throw error
        }
    }

    override suspend fun browse(hostId: String, path: String, confirm: ConfirmHost): RemoteDirectory =
        sftp(hostId, confirm, record = true) { readDirectory(path) }

    private fun ChannelSftp.readDirectory(path: String): RemoteDirectory {
        val actualPath = if (path.isEmpty()) pwd() else realpath(path)
        val zone = ZoneId.systemDefault()
        val format = DateTimeFormatter.ofPattern("MMM d, yyyy")
        val files = ls(actualPath.literalPath()).asSequence()
            .filter { it.filename != "." && it.filename != ".." }
            .map { entry ->
                val attrs = entry.attrs
                val directory = attrs.isDir || (attrs.isLink && runCatching {
                    stat("${actualPath.trimEnd('/')}/${entry.filename}".literalPath()).isDir
                }.getOrDefault(false))
                val date = Instant.ofEpochSecond(attrs.mTime.toLong() and 0xffffffffL).atZone(zone).format(format)
                RemoteFile(entry.filename, directory, attrs.size, date, attrs.permissionsString)
            }.sortedWith(compareByDescending<RemoteFile> { it.isDir }.thenBy { it.name.lowercase() }).toList()
        return RemoteDirectory(actualPath, files)
    }

    override suspend fun mkdir(hostId: String, folder: String, path: String, confirm: ConfirmHost): Result<RemoteDirectory> =
        sftp(hostId, confirm, record = true) {
            mkdir(path)
            runCatching { readDirectory(folder) }
        }

    override suspend fun upload(
        hostId: String, folder: String, path: String, source: () -> InputStream, confirm: ConfirmHost,
    ): Result<RemoteDirectory> =
        sftp(hostId, confirm, record = true) {
            val destination = path.literalPath()
            val staging = "${path.substringBeforeLast('/')}/.shelly-upload-${UUID.randomUUID()}".literalPath()
            fun ensureAvailable() {
                try {
                    lstat(destination)
                    error("A file with this name already exists.")
                } catch (error: SftpException) {
                    if (error.id != ChannelSftp.SSH_FX_NO_SUCH_FILE) throw error
                }
            }
            ensureAvailable()
            var stagingMoved = false
            try {
                source().use { put(it, staging) }
                ensureAvailable()
                if (getExtension("hardlink@openssh.com") == "1") {
                    hardlink(staging, destination)
                } else {
                    rename(staging, destination)
                    stagingMoved = true
                }
            } finally {
                if (!stagingMoved) runCatching { rm(staging) }
            }
            runCatching { readDirectory(folder) }
        }

    override suspend fun download(hostId: String, path: String, destination: () -> OutputStream, confirm: ConfirmHost) =
        sftp<Unit>(hostId, confirm) {
            get(path.literalPath()).use { input -> destination().use { output -> input.copyTo(output) } }
        }

    override suspend fun saveSnippet(snippet: Snippet) = runInterruptible(Dispatchers.IO) {
        synchronized(savedSnippets) {
            val updated = savedSnippets.value.filterNot { it.id == snippet.id } + snippet
            store.saveSnippets(updated)
            savedSnippets.value = updated
        }
    }

    override suspend fun deleteSnippet(id: String) = runInterruptible(Dispatchers.IO) {
        synchronized(savedSnippets) {
            val updated = savedSnippets.value.filterNot { it.id == id }
            store.saveSnippets(updated)
            savedSnippets.value = updated
        }
    }

    override suspend fun forgetHost(endpoint: String) = runInterruptible(Dispatchers.IO) { store.forgetHost(endpoint) }


    private suspend fun <T> sftp(hostId: String, confirm: ConfirmHost, record: Boolean = false, block: ChannelSftp.() -> T): T {
        val connection = ssh.connect(hostId, confirm)
        try {
            return runInterruptible(Dispatchers.IO) {
                val channel = connection.session.openChannel("sftp") as ChannelSftp
                try {
                    channel.connect(15_000)
                    if (record) recordConnection(hostId)
                    channel.block()
                } finally {
                    channel.disconnect()
                }
            }
        } finally {
            connection.close()
        }
    }

    @Synchronized
    private fun recordConnection(id: String, terminal: Boolean = false) {
        if (host(id) == null) return
        val now = Instant.now()
        val label = now.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, HH:mm"))
        val updated = hosts.value.map {
            if (it.id == id) it.copy(lastConnected = label, lastConnectedAt = now.toEpochMilli(), online = it.online || terminal) else it
        }
        store.saveHosts(updated)
        if (terminal) activeTerminals[id] = (activeTerminals[id] ?: 0) + 1
        savedHosts.value = updated
    }

    @Synchronized
    private fun terminalClosed(id: String) {
        val remaining = (activeTerminals[id] ?: 1) - 1
        if (remaining > 0) activeTerminals[id] = remaining
        else {
            activeTerminals.remove(id)
            savedHosts.value = hosts.value.map { if (it.id == id) it.copy(online = false) else it }
        }
    }

    private fun String.literalPath() = replace("\\", "\\\\").replace("*", "\\*").replace("?", "\\?")
}

