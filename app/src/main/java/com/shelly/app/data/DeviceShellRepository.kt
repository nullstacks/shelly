package com.shelly.app.data

import android.content.Context
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.KeyPair
import com.jcraft.jsch.SftpException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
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

private const val HistoryLimit = 1_000
private val fileClock = DateTimeFormatter.ofPattern("HH:mm")
private val fileDate = DateTimeFormatter.ofPattern("MMM d, yyyy")

class DeviceShellRepository(context: Context) : ShellRepository {
    private val app=context.applicationContext
    private val store = LocalShellStore(context)
    internal val aiStore: AiStore get() = store
    internal val tailnet by lazy { Tailnet(store) }
    private val savedHosts = MutableStateFlow(store.hosts())
    private val savedKeys = MutableStateFlow(store.keys())
    private val preferences = MutableStateFlow(store.settings())
    internal val detector = OsDetector(::saveDetectedSystem)

    @Synchronized
    private fun saveDetectedSystem(snapshot: Host, os: OsType) {
        val current = savedHosts.value.find { it.id == snapshot.id } ?: return
        if (current.os != OsType.AUTO || current.detectedOs != null ||
            current.endpoint != snapshot.endpoint || current.jumpHostId != snapshot.jumpHostId) return
        val updated = savedHosts.value.map { if (it.id == current.id) it.copy(detectedOs = os) else it }
        store.saveHosts(updated)
        savedHosts.value = updated
    }

    private val activeTerminals = mutableMapOf<String, Int>()
    internal val ssh = SshConnection(store, { savedHosts.value }, { preferences.value.strictHostKeys })

    private val savedSnippets = MutableStateFlow(emptyList<Snippet>())
    private val savedHistory = MutableStateFlow(emptyList<CommandRecord>())
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val terminals = TerminalConnections()
    internal val fileConnections = SftpConnections(background).also { store.invalidateConnections = ::invalidateConnections }
    internal val snapshots = RemoteSnapshots()

    internal fun invalidateConnections() {
        synchronized(terminals) {
            terminals.invalidate()
            fileConnections.invalidate()
            snapshots.clear()
        }
    }
    // Mutations await the initial read, so a late load cannot overwrite an edit.
    private val snippetsLoaded = background.async { savedSnippets.value = store.snippets() }
    private val historyLoaded = background.async { savedHistory.value = store.history() }
    override val history = savedHistory.asStateFlow()

    override val snippets = savedSnippets.asStateFlow()
    override val knownHosts = store.knownHosts
    override val hosts = savedHosts.asStateFlow()
    override val keys = savedKeys.asStateFlow()
    override val settings = preferences.asStateFlow()
    override fun host(id: String) = hosts.value.firstOrNull { it.id == id } ?: localHost(id)

    init {
        LocalLinux.initialize(app)
    }

    /** The Alpine environment counts as a host only while it is enabled and installed. */
    private fun localHost(id: String) = LocalLinux.host.takeIf {
        id == LocalLinux.HostId && preferences.value.workspace.localLinux && LocalLinux.ready
    }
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
            AuthType.TAILSCALE -> Unit
        }
        val seen = mutableSetOf(host.id)
        var jump = host.jumpHostId
        while (jump != null) {
            require(seen.add(jump)) { "This jump host would create a loop." }
            jump = requireNotNull(host(jump)) { "The selected jump host was removed." }.jumpHostId
        }
        val updated = host.copy(
            detectedOs = host.detectedOs.takeIf { sameAccount && current.jumpHostId == host.jumpHostId && host.os == OsType.AUTO },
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

    override fun prefersMosh(id: String) = store.note("mosh.$id") == "yes"
    override fun hasProxy(id: String) = store.note("proxy.$id").isNotBlank()

    @Synchronized
    override fun saveHost(host: Host, password: String?, mosh: Boolean) {
        upsertHost(host, password)
        if (prefersMosh(host.id) != mosh) store.note("mosh.${host.id}", if (mosh) "yes" else "")
    }

    override suspend fun testHost(host: Host, password: String?, confirm: ConfirmHost) {
        val connection = ssh.connectDraft(host, password, confirm)
        withContext(NonCancellable + Dispatchers.IO) { connection.close() }
    }

    @Synchronized
    override fun deleteHost(id: String) {
        val dependent = hosts.value.firstOrNull { it.jumpHostId == id }
        require(dependent == null) { "${dependent?.label} uses this jump host. Change that host first." }
        val result = hosts.value.filterNot { it.id == id }
        store.saveHosts(result, id, removePassword = true)
        savedHosts.value = result
        store.chats.deleteHost(id)
    }

    @Synchronized
    override fun clearRecentConnections(ids: Set<String>) {
        val result = savedHosts.value.map { host ->
            if (host.id in ids) host.copy(lastConnected = null, lastConnectedAt = 0) else host
        }
        store.saveHosts(result)
        savedHosts.value = result
    }

    @Synchronized
    override fun setFavorite(id: String, favorite: Boolean) {
        val result = hosts.value.map { if (it.id == id) it.copy(favorite = favorite) else it }
        store.saveHosts(result)
        savedHosts.value = result
    }

    @Synchronized
    override fun duplicateHost(id: String): String {
        val source = checkNotNull(host(id)) { "This host has been removed." }
        val labels = hosts.value.mapTo(hashSetOf()) { it.label }
        val label = generateSequence(1) { it + 1 }
            .map { if (it == 1) "${source.label} copy" else "${source.label} copy $it" }
            .first { it !in labels }
        val copy = source.copy(
            id = UUID.randomUUID().toString(), label = label, online = false,
            lastConnected = null, lastConnectedAt = 0, favorite = false, detectedOs = null,
        )
        val password = if (source.authType == AuthType.PASSWORD) store.password(id) else null
        try {
            store.saveHosts(hosts.value + copy, copy.id, password?.toString(Charsets.UTF_8))
        } finally {
            password?.fill(0)
        }
        savedHosts.value = hosts.value + copy
        if (prefersMosh(id)) store.note("mosh.${copy.id}", "yes")
        return copy.id
    }

    override suspend fun installPublicKey(hostId: String, keyId: String, confirm: ConfirmHost) {
        val key = checkNotNull(keys.value.firstOrNull { it.id == keyId }) { "This key has been removed." }
        val connection = ssh.connect(hostId, confirm)
        try {
            runInterruptible(Dispatchers.IO) {
                val channel = connection.session.openChannel("exec") as ChannelExec
                // The key arrives on standard input, so its comment never needs shell quoting.
                channel.setCommand(
                    "umask 077 && mkdir -p ~/.ssh && touch ~/.ssh/authorized_keys && read -r key && " +
                        "{ grep -qxF \"\$key\" ~/.ssh/authorized_keys || printf '%s\\n' \"\$key\" >> ~/.ssh/authorized_keys; }",
                )
                val errors = channel.errStream
                val stdin = channel.outputStream
                try {
                    channel.connect(15_000)
                    stdin.write((key.publicKey.trim() + "\n").toByteArray())
                    stdin.close()
                    val message = errors.readBytes().toString(Charsets.UTF_8).trim()
                    while (!channel.isClosed) Thread.sleep(50)
                    check(channel.exitStatus == 0) {
                        message.ifEmpty { "The server could not add the key (exit status ${channel.exitStatus})." }
                    }
                } finally {
                    channel.disconnect()
                }
            }
        } finally {
            connection.close()
        }
    }

    override suspend fun generateKey(name:String,passphrase:String)=generate(name,passphrase,"Ed25519")
    internal suspend fun generate(name:String,passphrase:String,type:String) = runInterruptible(Dispatchers.IO) {
        val pair=when(type){
            "RSA"->KeyPair.genKeyPair(newSshClient(),KeyPair.RSA,3072)
            "ECDSA"->KeyPair.genKeyPair(newSshClient(),KeyPair.ECDSA,256)
            else->KeyPair.genKeyPair(newSshClient(),KeyPair.ED25519)
        }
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
        val normalized = value.copy(fontSize = terminalFontSize(value.fontSize))
        store.saveSettings(normalized)
        preferences.value = normalized
    }

    override suspend fun openTerminal(hostId: String, confirm: ConfirmHost) = shell(hostId,confirm,true,null)
    internal suspend fun shell(hostId:String,confirm:ConfirmHost,initial:Boolean,mux:String?,folder:String?=null,
        expectedEndpoint: String? = null): TerminalTransport {
        val host = checkNotNull(host(hostId)) { "This host has been removed." }
        check(expectedEndpoint == null || expectedEndpoint == host.endpoint) { "The saved connection changed. Reopen the terminal." }
        if (host.local) {
            check(mux == null) { "tmux sessions are only for remote hosts." }
            return runInterruptible(Dispatchers.IO) {
                LocalLinux.launch(app, folder) {}
            }
        }
        if(store.note("mosh.$hostId")=="yes" && mux==null && folder==null){
            val transport=mobile(app,host){terminalClosed(hostId)}
            recordConnection(hostId,terminal=true)
            return transport
        }
        val generation = fileConnections.generation
        // Never add a reconnecting tab to a transport that just reported a network failure.
        val borrowed = if (initial) terminals.borrow(hostId) else null
        if (borrowed != null) {
            try {
                return openShell(host, borrowed, initial, mux, folder)
            } catch (rejected: SharedChannelRejected) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
            }
        }
        val fresh = ssh.connect(hostId, confirm, host.endpoint)
        val lease = synchronized(terminals) {
            terminals.attach(hostId, fresh, generation == fileConnections.generation)
        }
        return openShell(host, lease, initial, mux, folder)
    }

    private class SharedChannelRejected(cause: Exception) : Exception(cause)

    private suspend fun openShell(host: Host, lease: TerminalConnections.Lease, initial: Boolean,
                                  mux: String?, folder: String?): SshTerminal {
        val hostId = host.id
        val connection = lease.connection
        var opening: com.jcraft.jsch.ChannelShell? = null
        var terminal: SshTerminal? = null
        var startupCommand: String? = null
        try {
            return runInterruptible(Dispatchers.IO) {
                val shell = connection.session.openChannel("shell") as com.jcraft.jsch.ChannelShell
                opening = shell
                store.note("env.$hostId").lines().filter{it.contains('=')}.forEach{shell.setEnv(it.substringBefore('='),it.substringAfter('='))}
                shell.setPtyType("xterm-256color")
                shell.setAgentForwarding(host.agentForwarding && host.authType == AuthType.KEY)
                val input = shell.inputStream
                val output = shell.outputStream
                // JSch treats a channel connect timeout as a request for resize replies.
                // Window changes must stay asynchronous while terminal input is flowing.
                try {
                    shell.connect()
                } catch (e: com.jcraft.jsch.JSchException) {
                    // MaxSessions can reject an extra channel. No startup input has been sent yet.
                    if (lease.reused) throw SharedChannelRejected(e)
                    throw e
                }
                if(folder!=null){
                    require(folder.none{it.isISOControl()})
                    output.write(("cd "+quote(folder)+"\r").toByteArray())
                    output.flush()
                }else if(mux!=null){
                    output.write((muxCommand(mux)+"\r").toByteArray())
                    output.flush()
                } else if (initial && host.startupCommand.isNotBlank()) {
                    output.write((host.startupCommand + "\r").toByteArray())
                    output.flush()
                }
                startupCommand = host.startupCommand.takeIf { initial && folder==null && mux==null && it.isNotBlank() }
                recordConnection(hostId, terminal = true)
                val result = SshTerminal(lease, shell, input, output) { terminalClosed(hostId) }
                terminal = result
                detector.request(host, connection.session)
                result
            }.also { startupCommand?.let { runCatching { recordCommand(hostId, it, CommandSource.STARTUP) } } }
        } catch (error: Throwable) {
            withContext(NonCancellable + Dispatchers.IO) {
                lease.retire()
                if (terminal != null) terminal.close()
                else try { opening?.disconnect() } finally { lease.close() }
            }
            throw error
        }
    }

    /** Runs a file operation on the local Alpine rootfs, or returns null for a remote host. */
    private suspend fun <T : Any> local(hostId: String, block: LocalFiles.() -> T): T? =
        if (hostId != LocalLinux.HostId) null else runInterruptible(Dispatchers.IO) { LocalLinux.files().block() }

    override suspend fun browse(hostId: String, path: String, confirm: ConfirmHost): RemoteDirectory =
        local(hostId) { browse(path) } ?: browseRemote(hostId, path, confirm)

    private suspend fun browseRemote(hostId: String, path: String, confirm: ConfirmHost): RemoteDirectory {
        val version = snapshots.generation
        try {
            val result = try {
                sftp(hostId, confirm, record = true, listing = true) { readDirectory(path) }
            } catch (stale: StaleListing) {
                // A server can expire a subsystem before the SSH socket reports it.
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                sftp(hostId, confirm, record = true, listing = true) { readDirectory(path) }
            }
            snapshots.rememberFolder(version, hostId, path, result)
            return result
        } catch (failure: Exception) {
            snapshots.rememberFolder(version, hostId, path, null)
            throw failure
        }
    }

    private fun ChannelSftp.readDirectory(path: String): RemoteDirectory {
        val actualPath = if (path.isEmpty()) pwd() else realpath(path)
        val zone = ZoneId.systemDefault()

        val today = LocalDate.now(zone)
        val files = ls(actualPath.literalPath()).asSequence()
            .filter { it.filename != "." && it.filename != ".." }
            .map { entry ->
                val attrs = entry.attrs
                val directory = attrs.isDir
                val modified = Instant.ofEpochSecond(attrs.mTime.toLong() and 0xffffffffL)
                RemoteFile(entry.filename, directory, attrs.size, modified.atZone(zone).let { time ->
                    if (time.toLocalDate() == today) "Today, ${time.format(fileClock)}" else time.format(fileDate)
                }, attrs.permissionsString,
                    modified.toEpochMilli())
            }.sortedWith(compareByDescending<RemoteFile> { it.isDir }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }).toList()
        return RemoteDirectory(actualPath, files)
    }

    override suspend fun mkdir(hostId: String, folder: String, path: String, confirm: ConfirmHost): Result<RemoteDirectory> =
        local(hostId) { mkdir(path); runCatching { browse(folder) } } ?: sftp(hostId, confirm, record = true, mutating = true) {
            mkdir(path)
            runCatching { readDirectory(folder) }
        }

    override suspend fun upload(
        hostId: String, folder: String, path: String, source: () -> InputStream, confirm: ConfirmHost,
        progress: TransferProgress,
    ): Result<RemoteDirectory> =
        local(hostId) { upload(path, source, progress); runCatching { browse(folder) } } ?:
        sftp(hostId, confirm, record = true, mutating = true) {
            val destination = path.literalPath()
            val staging = "${path.substringBeforeLast('/')}/.shelly-upload-${UUID.randomUUID()}".literalPath()
            fun ensureAvailable() = ensureMissing(destination)
            ensureAvailable()
            var stagingMoved = false
            try {
                source().counted(progress).use { put(it, staging) }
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

    override suspend fun uploadTemporary(
        plan: TemporaryUploadPlan, source: () -> InputStream, confirm: ConfirmHost, progress: TransferProgress,
    ): String = sftp(plan.hostId, confirm, expectedEndpoint = plan.endpoint) { writeTemporary(plan, source, progress) }

    internal suspend fun uploadTemporaryOn(
        terminal: SshTerminal, plan: TemporaryUploadPlan, source: () -> InputStream, progress: TransferProgress,
    ): String = terminal.withSftp { writeTemporary(plan, source, progress) }

    private fun ChannelSftp.writeTemporary(
        plan: TemporaryUploadPlan, source: () -> InputStream, progress: TransferProgress,
    ): String {
        val channel = this
        return object : TemporaryUploadTarget {
            override fun create(folder: String) = channel.mkdir(folder)
            override fun makePrivate(folder: String) {
                channel.chmod(0b111_000_000, folder)
                val attrs = channel.lstat(folder)
                check(attrs.isDir && (attrs.permissions and 0x1ff) == 0b111_000_000) {
                    "Could not protect the upload folder on this server."
                }
            }
            override fun verifyMissing(path: String) = channel.ensureMissing(path)
            override fun write(path: String, source: InputStream) = channel.put(source, path)
            override fun finish(path: String, bytes: Long) {
                val attrs = channel.lstat(path)
                check(!attrs.isDir && !attrs.isLink && attrs.size == bytes) { "The uploaded file could not be verified." }
            }
            override fun removeFile(path: String) {
                try { channel.rm(path) }
                catch (failure: SftpException) { if (failure.id != ChannelSftp.SSH_FX_NO_SUCH_FILE) throw failure }
            }
            override fun removeFolder(folder: String) = channel.rmdir(folder)
        }.uploadIsolated(plan, source, progress)
    }

    override suspend fun download(
        hostId: String, path: String, destination: () -> OutputStream, confirm: ConfirmHost, progress: TransferProgress,
    ) = local(hostId) { download(path, destination, progress) } ?: sftp<Unit>(hostId, confirm) {
        get(path.literalPath()).use { input -> destination().counted(progress).use { output -> input.copyTo(output) } }
    }

    override suspend fun readSample(hostId: String, path: String, maxBytes: Int, confirm: ConfirmHost) =
        local(hostId) { readSample(path, maxBytes) } ?: sftp(hostId, confirm) {
            val version = stat(path.literalPath()).version()
            get(path.literalPath()).use { input ->
                val buffer = ByteArray(maxBytes + 1)
                var filled = 0
                while (filled < buffer.size) {
                    if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException("Preview canceled.")
                    val count = input.read(buffer, filled, buffer.size - filled)
                    if (count < 0) break
                    TransferWatchdog.progress()
                    filled += count
                }
                FileSample(buffer.copyOf(minOf(filled, maxBytes)), truncated = filled > maxBytes, version = version)
            }
        }

    override suspend fun writeFile(
        hostId: String, folder: String, path: String, bytes: ByteArray, expected: FileVersion?, confirm: ConfirmHost,
    ) = local(hostId) { SavedFile(writeFile(path, bytes, expected), runCatching { browse(folder) }) } ?:
        sftp(hostId, confirm, record = true, mutating = true) {
        val target = path.literalPath()
        val current = stat(target)
        require(!current.isDir) { "Only files can be edited." }
        if (expected != null && current.version() != expected) throw RemoteFileChangedException()
        // Writing in place keeps the file's owner, permissions, and hard links, as nano and most editors do.
        bytes.inputStream().counted(TransferProgress.None).use { put(it, target, ChannelSftp.OVERWRITE) }
        SavedFile(stat(target).version(), runCatching { readDirectory(folder) })
    }

    override suspend fun rename(hostId: String, folder: String, from: String, to: String, confirm: ConfirmHost) =
        local(hostId) { rename(from, to); runCatching { browse(folder) } } ?: sftp(hostId, confirm, record = true, mutating = true) {
            // Servers with posix-rename replace an existing target silently, so check first.
            ensureMissing(to.literalPath())
            rename(from.literalPath(), to.literalPath())
            runCatching { readDirectory(folder) }
        }

    override suspend fun delete(hostId: String, folder: String, path: String, confirm: ConfirmHost) =
        local(hostId) { delete(path); runCatching { browse(folder) } } ?: sftp(hostId, confirm, record = true, mutating = true) {
            require(path.trimEnd('/').isNotEmpty()) { "Shelly will not delete the root folder." }
            removeTree(path)
            runCatching { readDirectory(folder) }
        }

    private fun ChannelSftp.ensureMissing(literalPath: String) {
        try {
            lstat(literalPath)
            error("A file or folder with this name already exists.")
        } catch (error: SftpException) {
            if (error.id != ChannelSftp.SSH_FX_NO_SUCH_FILE) throw error
        }
    }

    /** Removes [path] without following symbolic links, so a link to a folder never deletes the target's contents. */
    private fun ChannelSftp.removeTree(path: String) {
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
        val attrs = lstat(path.literalPath())
        if (attrs.isDir && !attrs.isLink) {
            ls(path.literalPath()).asSequence()
                .map { it.filename }
                .filter { it != "." && it != ".." }
                .toList()
                .forEach { removeTree("${path.trimEnd('/')}/$it") }
            rmdir(path.literalPath())
        } else {
            rm(path.literalPath())
        }
    }

    override suspend fun saveSnippet(snippet: Snippet) = withContext(Dispatchers.IO) {
        snippetsLoaded.await()
        synchronized(savedSnippets) {
            val updated = savedSnippets.value.filterNot { it.id == snippet.id } + snippet
            store.saveSnippets(updated)
            savedSnippets.value = updated
        }
    }

    override suspend fun deleteSnippet(id: String) = withContext(Dispatchers.IO) {
        snippetsLoaded.await()
        synchronized(savedSnippets) {
            val updated = savedSnippets.value.filterNot { it.id == id }
            store.saveSnippets(updated)
            savedSnippets.value = updated
        }
    }

    override suspend fun recordCommand(hostId: String, command: String, source: CommandSource) =
        recordCommands(hostId, listOf(command), source)

    override suspend fun recordCommands(hostId: String, commands: List<String>, source: CommandSource) {
        if (!preferences.value.recordHistory) return
        val label = host(hostId)?.label ?: return
        // Preserve ignorespace and newest-first ordering. One encrypted write per accepted paste.
        val records = withContext(Dispatchers.Default) {
            commands.asReversed().asSequence().filter { it.isNotBlank() && !it.first().isWhitespace() }
                .take(HistoryLimit).map {
                    CommandRecord(UUID.randomUUID().toString(), hostId, label, it.trimEnd().take(4_000),
                        System.currentTimeMillis(), source)
                }.toList()
        }
        if (records.isNotEmpty()) updateHistory { (records + it).take(HistoryLimit) }
    }

    override suspend fun deleteCommand(id: String) = updateHistory { history -> history.filterNot { it.id == id } }

    override suspend fun deleteCommands(ids: Set<String>) =
        updateHistory { records -> records.filterNot { it.id in ids } }

    override suspend fun clearHistory(hostId: String?) =
        updateHistory { history -> if (hostId == null) emptyList() else history.filterNot { it.hostId == hostId } }

    private suspend fun updateHistory(change: (List<CommandRecord>) -> List<CommandRecord>) = withContext(Dispatchers.IO) {
        historyLoaded.await()
        synchronized(savedHistory) {
            val updated = change(savedHistory.value)
            store.saveHistory(updated)
            savedHistory.value = updated
        }
    }

    override suspend fun forgetHost(endpoint: String) = runInterruptible(Dispatchers.IO) { store.forgetHost(endpoint) }


    private class StaleListing(cause: Exception) : Exception(cause)

    internal suspend fun <T> sftp(
        hostId: String, confirm: ConfirmHost, record: Boolean = false,
        expectedEndpoint: String? = null, mutating: Boolean = false, listing: Boolean = false, block: ChannelSftp.() -> T,
    ): T {
        require(hostId != LocalLinux.HostId) { "Files are not available for the local Linux terminal." }
        val version = fileConnections.generation
        val target = checkNotNull(host(hostId)) { "This host has been removed." }
        check(expectedEndpoint == null || expectedEndpoint == target.endpoint) { "The saved connection changed." }
        val cached = fileConnections.take(hostId, version)
        val transport = if (cached != null && cached.chain.sessions.all { it.isConnected }) cached else {
            if (cached != null) withContext(NonCancellable + Dispatchers.IO) { cached.chain.close() }
            SftpConnections.Transport(ssh.connect(hostId, confirm, target.endpoint))
        }
        val connection = transport.chain
        var successful = false
        try {
            val result = TransferWatchdog.watch(abort = { connection.session.disconnect() }) {
                val warm = transport.listing?.takeIf { listing && it.isConnected && !it.isClosed }
                if (warm == null) transport.listing?.disconnect()
                transport.listing = null
                val channel = warm ?: (connection.session.openChannel("sftp") as ChannelSftp)
                try {
                    if (warm == null) channel.connect(15_000)
                    if (record) detector.request(target, connection.session)
                    if (mutating) snapshots.clear()
                    try {
                        channel.block().also { if (listing) transport.listing = channel }
                    } catch (e: Exception) {
                        if (warm != null && !mutating && (!channel.isConnected || channel.isClosed ||
                            e is SftpException && e.id == ChannelSftp.SSH_FX_CONNECTION_LOST)) throw StaleListing(e)
                        throw e
                    } finally {
                        if (mutating) snapshots.clear()
                    }
                } finally {
                    if (transport.listing == null) channel.disconnect()
                }
            }
            successful = true
            return result
        } finally {
            // Failed or cancelled writes must never be retried implicitly.
            if (successful) fileConnections.release(hostId, version, transport)
            else withContext(NonCancellable + Dispatchers.IO) { connection.close() }
        }
    }

    internal suspend fun resolveLink(hostId: String, path: String, file: RemoteFile, confirm: ConfirmHost) =
        local(hostId) { resolveLink(path, file) } ?: sftp(hostId, confirm) {
            val target = stat(path.literalPath())
            file.copy(isDir = target.isDir, sizeBytes = target.size)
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

    private fun com.jcraft.jsch.SftpATTRS.version() = FileVersion(size, mTime.toLong() and 0xffffffffL)

    private fun String.literalPath() = replace("\\", "\\\\").replace("*", "\\*").replace("?", "\\?")
}

