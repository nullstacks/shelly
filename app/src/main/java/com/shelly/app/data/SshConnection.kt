package com.shelly.app.data

import android.util.Base64
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.UserInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

internal fun sshFingerprint(blob: ByteArray): String =
    "SHA256:" + Base64.encodeToString(
        MessageDigest.getInstance("SHA-256").digest(blob),
        Base64.NO_WRAP or Base64.NO_PADDING,
    )

private object AndroidSshConfiguration {
    init {
        // Android's platform providers vary by OS API level. Use JSch's BC implementations.
        JSch.setConfig("keypairgen.eddsa", "com.jcraft.jsch.bc.KeyPairGenEdDSA")
        JSch.setConfig("ssh-ed25519", "com.jcraft.jsch.bc.SignatureEd25519")
        JSch.setConfig("ssh-ed448", "com.jcraft.jsch.bc.SignatureEd448")
        JSch.setConfig("xdh", "com.jcraft.jsch.bc.XDH")
    }
}

internal fun newSshClient(): JSch {
    AndroidSshConfiguration
    return JSch()
}


internal class SshConnection(
    private val store: LocalShellStore,
    private val hosts: () -> List<Host>,
    private val strictHostKeys: () -> Boolean,
) {
    suspend fun connect(id: String, confirm: ConfirmHost, expectedEndpoint: String? = null): ConnectionChain {
        val connecting = currentCoroutineContext()[kotlinx.coroutines.Job]
        val unattended = currentCoroutineContext()[UnattendedKey] != null
        val snapshot = hosts().associateBy { it.id }
        if (expectedEndpoint != null) {
            check(snapshot[id]?.endpoint == expectedEndpoint) { "The saved connection changed. Reopen the terminal." }
        }
        val chain = ArrayDeque<Host>()
        val visited = mutableSetOf<String>()
        var next: String? = id
        while (next != null) {
            check(visited.add(next)) { "The jump host chain contains a loop." }
            val host = checkNotNull(snapshot[next]) { "A host in the connection has been removed." }
            chain.addFirst(host)
            next = host.jumpHostId
        }

        val connection = ConnectionChain()
        try {
            for (host in chain) {
                val route = connection.sessions.lastOrNull()?.let { previous ->
                    runInterruptible(Dispatchers.IO) {
                        "127.0.0.1" to previous.setPortForwardingL(0, host.address, host.port)
                    }
                } ?: (host.address to host.port)
                while (true) {
                    val pin = HostPin(host)
                    try {
                        runInterruptible(Dispatchers.IO) {
                            val client = newSshClient()
                            client.setHostKeyRepository(pin)
                            val session = client.getSession(host.username, route.first, route.second)
                            connection.sessions.add(session)
                            connection.clients.add(client)
                            val threads = session.threadFactory
                            session.setThreadFactory { runnable ->
                                threads.newThread {
                                    try { runnable.run() } finally {
                                        if (!session.isConnected) connection.disconnected.complete(Unit)
                                    }
                                }
                            }
                            configure(session, client, host, pin.endpoint, connecting, unattended)
                            session.connect(15_000)
                        }
                        break
                    } catch (error: Exception) {
                        currentCoroutineContext().ensureActive()
                        val request = pin.untrusted ?: throw error
                        connection.removeLast()
                        if (request.previousFingerprint != null && strictHostKeys()) {
                            error("Host key changed for ${request.endpoint}. Expected ${request.previousFingerprint}. Received ${request.fingerprint}.")
                        }
                        check(confirm(request)) { "Connection canceled because the server fingerprint was declined." }
                        synchronized(store) {
                            val current = store.fingerprint(request.endpoint)
                            check(current == request.previousFingerprint || current == request.fingerprint) {
                                "The saved fingerprint changed during verification. Connect again."
                            }
                            check(request.previousFingerprint == null || !strictHostKeys()) {
                                "Strict host key checking is enabled."
                            }
                            store.saveFingerprint(request.endpoint, request.fingerprint)
                        }
                    }
                }
            }
            return connection
        } catch (error: Throwable) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { connection.close() }
            throw error
        }
    }

    private fun configure(session: Session, client: JSch, host: Host, endpoint: String, connecting: kotlinx.coroutines.Job?,
        unattended: Boolean) {
        session.setHostKeyAlias(endpoint)
        session.setConfig("StrictHostKeyChecking", "yes")
        session.setConfig("enable_server_sig_algs", "yes")
        session.setServerAliveInterval(host.keepAliveSec * 1_000)
        session.serverAliveCountMax = 3
        val proxy=store.note("proxy."+host.id)
        if(proxy.isNotBlank()){
            val uri=java.net.URI(proxy)
            require(host.jumpHostId==null)
            if(uri.scheme=="http")session.setProxy(com.jcraft.jsch.ProxyHTTP(uri.host,uri.port))
            else session.setProxy(com.jcraft.jsch.ProxySOCKS5(uri.host,uri.port))
        }
        val interactive=store.note("auth."+host.id)
        if(interactive.isNotEmpty())session.userInfo=Interactive(host.endpoint, connecting, unattended)
        if(interactive=="Interactive"){
            session.setConfig("PreferredAuthentications","keyboard-interactive")
            return
        }
        when (host.authType) {
            AuthType.PASSWORD -> {
                val password = checkNotNull(store.password(host.id)) { "Add a password for ${host.label}." }
                try { session.setPassword(password) } finally { password.fill(0) }
                session.setConfig("PreferredAuthentications", if(interactive=="MFA")"password,keyboard-interactive" else "password")
            }
            AuthType.KEY -> {
                val keyId = checkNotNull(host.keyId) { "Select an SSH key for ${host.label}." }
                val material = checkNotNull(store.privateKey(keyId)) { "The SSH key for ${host.label} is missing." }
                var passphrase: ByteArray? = null
                try {
                    passphrase = store.passphrase(keyId)
                    val cert=store.note("cert."+keyId).takeIf{it.isNotBlank()}
                    if(cert!=null)certificateInfo(cert,store.keys().first{it.id==keyId}.publicKey)
                    client.addIdentity(keyId, material, cert?.toByteArray(), passphrase)
                } finally {
                    material.fill(0)
                    passphrase?.fill(0)
                }
                session.setConfig("PreferredAuthentications", if(interactive=="MFA")"publickey,keyboard-interactive" else "publickey")
            }
        }
    }

    private inner class HostPin(host: Host) : HostKeyRepository {
        val endpoint = "[${host.address.lowercase(Locale.ROOT)}]:${host.port}"
        var untrusted: HostTrust? = null
            private set

        override fun check(host: String, key: ByteArray): Int {
            val fingerprint = sshFingerprint(key)
            val previous = store.fingerprint(endpoint)
            if (previous == fingerprint) return HostKeyRepository.OK
            untrusted = HostTrust(endpoint, HostKey(host, key).type, fingerprint, previous)
            return if (previous == null) HostKeyRepository.NOT_INCLUDED else HostKeyRepository.CHANGED
        }

        override fun add(hostkey: HostKey, ui: UserInfo?) = Unit
        override fun remove(host: String?, type: String?) = Unit
        override fun remove(host: String?, type: String?, key: ByteArray?) = Unit
        override fun getKnownHostsRepositoryID() = "Shelly"
        override fun getHostKey(): Array<HostKey> = emptyArray()
        override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
    }
}

internal class ConnectionChain : Closeable {
    val disconnected = kotlinx.coroutines.CompletableDeferred<Unit>()
    val sessions = mutableListOf<Session>()
    val clients = mutableListOf<JSch>()
    val session get() = sessions.last()

    fun removeLast() {
        sessions.removeAt(sessions.lastIndex).disconnect()
        clients.removeAt(clients.lastIndex).removeAllIdentity()
    }

    override fun close() {
        disconnected.complete(Unit)
        while (sessions.isNotEmpty()) removeLast()
    }
}

class SshTerminal internal constructor(
    private val connection: ConnectionChain,
    private val shell: ChannelShell,
    override val input: InputStream,
    private val output: OutputStream,
    private val onClose: () -> Unit,
) : TerminalTransport {
    private val closed = AtomicBoolean()

    internal suspend fun <T> withSftp(block: com.jcraft.jsch.ChannelSftp.() -> T): T {
        val channel = java.util.concurrent.atomic.AtomicReference<com.jcraft.jsch.ChannelSftp>()
        return TransferWatchdog.watch(abort = { channel.get()?.disconnect() }) {
            check(!closed.get()) { "The terminal has disconnected." }
            val sftp = connection.session.openChannel("sftp") as com.jcraft.jsch.ChannelSftp
            channel.set(sftp)
            try {
                sftp.connect(15_000)
                sftp.block()
            } finally { sftp.disconnect() }
        }
    }

    override val lost get() = !connection.session.isConnected && shell.exitStatus < 0
    override fun send(bytes: ByteArray) {
        output.write(bytes)
        output.flush()
    }

    override fun resize(columns: Int, rows: Int, width: Int, height: Int) =
        shell.setPtySize(columns, rows, width, height)

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            try {
                shell.disconnect()
                connection.close()
            } finally {
                onClose()
            }
        }
    }
}

