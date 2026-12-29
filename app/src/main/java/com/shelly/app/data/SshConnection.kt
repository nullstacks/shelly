package com.shelly.app.data

import android.util.Base64
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.UserInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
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
        val snapshot = hosts().associateBy { it.id }
        if (expectedEndpoint != null) {
            check(snapshot[id]?.endpoint == expectedEndpoint) { "The saved connection changed. Reopen the terminal." }
        }
        return open(id, snapshot, null, confirm)
    }

    /** Connects with details that are not saved yet. Only a server fingerprint accepted on the way is kept. */
    suspend fun connectDraft(draft: Host, password: String?, confirm: ConfirmHost): ConnectionChain {
        val snapshot = hosts().associateBy { it.id }
        if (draft.authType == AuthType.PASSWORD && password == null) {
            // A saved password belongs to one account. Never offer it to another server.
            val saved = snapshot[draft.id]
            check(saved != null && saved.address == draft.address && saved.port == draft.port &&
                saved.username == draft.username) { "Enter the SSH password." }
        }
        return open(draft.id, snapshot + (draft.id to draft), password, confirm)
    }

    private suspend fun open(id: String, snapshot: Map<String, Host>, password: String?, confirm: ConfirmHost): ConnectionChain {
        val connecting = currentCoroutineContext()[kotlinx.coroutines.Job]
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
                    val sockets = ClosableSockets()
                    val tailscale = if (host.authType != AuthType.TAILSCALE) null else TailscaleLogin(host.label.ifBlank { host.address }, sockets::close)
                    try {
                        closingOnCancel(sockets) {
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
                            session.setSocketFactory(sockets)
                            configure(session, client, host, pin.endpoint, connecting, tailscale, password.takeIf { host.id == id })
                            // Tailscale may hold the login open until someone approves it in a browser.
                            session.connect(if (tailscale == null) 15_000 else 180_000)
                        }
                        break
                    } catch (error: Exception) {
                        currentCoroutineContext().ensureActive()
                        val request = pin.untrusted ?: throw if (tailscale == null) error else tailscaleFailure(host, sockets, error)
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
                    } finally {
                        tailscale?.finish()
                    }
                }
            }
            return connection
        } catch (error: Throwable) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { connection.close() }
            throw error
        }
    }

    private suspend fun closingOnCancel(sockets: ClosableSockets, connect: () -> Unit) = coroutineScope {
        val running = AtomicBoolean(true)
        val guard = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { if (running.get()) sockets.close() }
        }
        try { runInterruptible(Dispatchers.IO) { connect() } } finally {
            running.set(false)
            guard.cancel()
        }
    }

    private fun tailscaleFailure(host: Host, sockets: ClosableSockets, error: Exception): Exception {
        val message = when {
            sockets.closed -> "Sign-in was canceled."
            sockets.timedOut -> "Could not reach ${host.address}. Check that the Tailscale app is connected on this phone."
            listOf("timeout", "timed out").any { error.message.orEmpty().contains(it, true) } -> "Tailscale sign-in was not approved in time. Try again."
            error.message.orEmpty().contains("auth", true) ->
                "Tailscale SSH did not let ${host.username} in. Run \"tailscale set --ssh\" on the server and check that your tailnet policy allows this user."
            else -> return error
        }
        return java.io.IOException(message, error)
    }

    private fun configure(session: Session, client: JSch, host: Host, endpoint: String, connecting: kotlinx.coroutines.Job?,
        tailscale: TailscaleLogin?, typedPassword: String?) {
        session.setHostKeyAlias(endpoint)
        session.setConfig("StrictHostKeyChecking", "yes")
        session.setConfig("enable_server_sig_algs", "yes")
        session.setServerAliveInterval(host.keepAliveSec * 1_000)
        session.serverAliveCountMax = 3
        val proxy=store.note("proxy."+host.id)
        if(proxy.isNotBlank()){
            val uri=java.net.URI(proxy)
            require(host.jumpHostId==null) { "${host.label} has both a proxy and a jump host. Remove one of them." }
            if(uri.scheme=="http")session.setProxy(com.jcraft.jsch.ProxyHTTP(uri.host,uri.port))
            else session.setProxy(com.jcraft.jsch.ProxySOCKS5(uri.host,uri.port))
        }
        if (tailscale != null) {
            // JSch always tries "none" first. Naming it here keeps every other method out.
            session.userInfo = tailscale
            session.setConfig("enable_auth_none", "yes")
            session.setConfig("PreferredAuthentications", "none")
            return
        }
        val interactive=store.note("auth."+host.id)
        if(interactive.isNotEmpty())session.userInfo=Interactive(host.endpoint, connecting)
        if(interactive=="Interactive"){
            session.setConfig("PreferredAuthentications","keyboard-interactive")
            return
        }
        when (host.authType) {
            AuthType.PASSWORD -> {
                val password = checkNotNull(typedPassword?.toByteArray() ?: store.password(host.id)) { "Add a password for ${host.label}." }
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
            AuthType.TAILSCALE -> error("Tailscale login is set up above.")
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
    private val lease: TerminalConnections.Lease,
    private val shell: ChannelShell,
    override val input: InputStream,
    private val output: OutputStream,
    private val onClose: () -> Unit,
) : TerminalTransport {
    private val connection get() = lease.connection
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
            } finally {
                try { lease.close() } finally { onClose() }
            }
        }
    }
}

