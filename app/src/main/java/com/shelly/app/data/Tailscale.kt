package com.shelly.app.data

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import com.jcraft.jsch.SocketFactory
import com.jcraft.jsch.UserInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject
import kotlin.coroutines.resumeWithException

internal const val TailscaleKeyNote = "token.tailscale.api"
private const val TailscaleConfigNote = "tailscale"
private const val MaxResponse = 16L * 1024 * 1024

// region Sign-in

/** A sign-in that Tailscale wants approved in a browser. The dialog closes when the login ends, either way. */
internal class TailscaleApproval(val host: String, val url: String, val cancel: () -> Unit) {
    val domain: String get() = java.net.URI(url).host
}

internal object TailscaleApprovals {
    private val pending = MutableStateFlow<List<TailscaleApproval>>(emptyList())
    val active = pending.asStateFlow()
    fun show(approval: TailscaleApproval) = pending.update { it + approval }
    fun remove(approval: TailscaleApproval) = pending.update { it - approval }
}

/** The first https link in a server's login message. */
internal fun approvalLink(message: String?): String? =
    Regex("""https://[^\s"'<>\p{Cntrl}]+""").findAll(message.orEmpty()).map { it.value.trimEnd('.', ',', ')') }
        .firstOrNull { link -> runCatching { java.net.URI(link) }.getOrNull()?.let { it.host != null && it.userInfo == null } == true }

/** Tailscale SSH never asks for a secret. It can only send a message with a link to approve the login. */
internal class TailscaleLogin(private val host: String, private val cancel: () -> Unit) : UserInfo {
    private var shown: TailscaleApproval? = null

    @Synchronized override fun showMessage(message: String?) {
        val link = approvalLink(message) ?: return
        finish()
        shown = TailscaleApproval(host, link, cancel).also(TailscaleApprovals::show)
    }

    @Synchronized fun finish() {
        shown?.let(TailscaleApprovals::remove)
        shown = null
    }

    override fun getPassword(): String? = null
    override fun getPassphrase(): String? = null
    override fun promptPassword(message: String?) = false
    override fun promptPassphrase(message: String?) = false
    override fun promptYesNo(message: String?) = false
}

/** Keeps hold of the socket, because interrupting a thread does not end a blocked read. */
internal class ClosableSockets(private val connectTimeout: Int = 15_000) : SocketFactory {
    private var socket: Socket? = null
    @Volatile var closed = false
        private set
    @Volatile var timedOut = false
        private set

    override fun createSocket(host: String, port: Int): Socket {
        val next = Socket()
        synchronized(this) {
            if (closed) throw SocketException("Connection canceled.")
            socket = next
        }
        try {
            val address = InetSocketAddress(host, port)
            if (address.isUnresolved) throw UnknownHostException("Could not find $host.")
            next.connect(address, connectTimeout)
            return next
        } catch (error: IOException) {
            timedOut = error is SocketTimeoutException
            runCatching { next.close() }
            throw error
        }
    }

    override fun getInputStream(socket: Socket) = socket.getInputStream()
    override fun getOutputStream(socket: Socket) = socket.getOutputStream()

    @Synchronized fun close() {
        closed = true
        runCatching { socket?.close() }
    }
}

// endregion

// region Tailnet

internal class TailscaleError(message: String) : IOException(message)

internal data class TailnetConfig(val username: String = "root", val tailnet: String = "")

internal data class TailnetDevice(
    val id: String,
    val name: String,
    /** The address Shelly connects to. A 100.x address works even when MagicDNS is off. */
    val address: String,
    /** Every address and name of this device, in lower case. */
    val aliases: Set<String>,
    val os: String,
    /** Null when Tailscale did not say. */
    val online: Boolean?,
    val ssh: Boolean,
) {
    fun isSaved(hosts: List<Host>) = hosts.any { it.address.trimEnd('.').lowercase() in aliases }
    fun matches(term: String) = term.isEmpty() || name.contains(term, true) || os.contains(term, true) ||
        aliases.any { it.contains(term, true) }
    fun toHost(username: String) = Host(java.util.UUID.randomUUID().toString(), name, address,
        username = username, authType = AuthType.TAILSCALE)
}

/** Tailscale reports browser SSH consoles as "js". They only initiate connections. */
private val clientsOnly = setOf("android", "ios", "ipados", "tvos", "js")

internal fun parseTailnet(body: String): List<TailnetDevice> {
    val list = try { JSONObject(body).getJSONArray("devices") }
    catch (_: JSONException) { throw TailscaleError("Tailscale sent a reply Shelly could not read.") }
    return (0 until list.length()).mapNotNull { index ->
        val row = list.optJSONObject(index) ?: return@mapNotNull null
        val os = row.optString("os")
        if (os.lowercase() in clientsOnly || !row.optBoolean("authorized", true) ||
            row.optBoolean("blocksIncomingConnections")) return@mapNotNull null
        val addresses = row.optJSONArray("addresses")
            ?.let { all -> (0 until all.length()).map { all.optString(it) } }.orEmpty()
            .filter { it.matches(Regex("[0-9a-fA-F:.]+")) }
        val address = addresses.firstOrNull { ':' !in it } ?: addresses.firstOrNull() ?: return@mapNotNull null
        val full = row.optString("name").trimEnd('.')
        val name = full.substringBefore('.').ifBlank { row.optString("hostname") }.ifBlank { address }
        TailnetDevice(
            id = row.optString("nodeId").ifBlank { row.optString("id") }.ifBlank { address },
            name = name, address = address,
            aliases = (addresses + full + full.substringBefore('.')).filter(String::isNotBlank).mapTo(mutableSetOf()) { it.lowercase() },
            os = os,
            online = if (row.has("connectedToControl")) row.optBoolean("connectedToControl") else null,
            ssh = row.optBoolean("sshEnabled"),
        )
    }.distinctBy { it.id }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}

internal class TailscaleClient(
    private val base: HttpUrl = "https://api.tailscale.com/api/v2/".toHttpUrl(),
    private val http: OkHttpClient = sharedHttpClient.newBuilder()
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS).build(),
) {
    suspend fun devices(key: String, tailnet: String): List<TailnetDevice> {
        when {
            key.isBlank() -> throw TailscaleError("Enter an API key.")
            key.startsWith("tskey-auth-") -> throw TailscaleError("That is an auth key. Create an API access token instead.")
            key.startsWith("tskey-client-") -> throw TailscaleError("That is an OAuth client secret. Create an API access token instead.")
            key.any { it.code !in 33..126 } -> throw TailscaleError("Check the API key for spaces or invalid characters.")
        }
        // "-" is the tailnet the key belongs to. Only `all` includes sshEnabled.
        val url = base.newBuilder().addPathSegment("tailnet").addPathSegment(tailnet.trim().ifEmpty { "-" })
            .addPathSegment("devices").addQueryParameter("fields", "all").build()
        val request = Request.Builder().url(url).header("Authorization", "Bearer $key").build()
        return http.newCall(request).await().use { response ->
            when (response.code) {
                200 -> Unit
                401 -> throw TailscaleError("Tailscale did not accept this API key. It may have expired or been revoked.")
                403 -> throw TailscaleError("This API key is not allowed to list devices.")
                404 -> throw TailscaleError("Tailnet not found. Check its name, or leave it blank.")
                429 -> throw TailscaleError("Too many requests to Tailscale. Wait a moment and try again.")
                else -> throw TailscaleError("Tailscale returned an error (${response.code}). Try again later.")
            }
            runInterruptible(Dispatchers.IO) {
                val source = response.body.source()
                if (source.request(MaxResponse + 1)) throw TailscaleError("The device list is too large.")
                parseTailnet(source.readUtf8())
            }
        }
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (waiting.isActive) waiting.resumeWithException(e) }
            @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
            override fun onResponse(call: Call, response: Response) {
                waiting.resume(response) { response.close() }
            }
        })
    }
}

internal fun tailscaleMessage(error: Throwable): String = when (error) {
    is TailscaleError -> error.message.orEmpty()
    is SocketTimeoutException, is java.io.InterruptedIOException -> "Tailscale took too long to answer. Try again."
    is IOException -> "Could not reach Tailscale. Check your internet connection."
    else -> "Could not update your tailnet."
}

/** The connected tailnet. Its devices stay in memory and become hosts only when someone opens one. */
internal class Tailnet(
    private val store: LocalShellStore,
    private val client: TailscaleClient = TailscaleClient(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class State(
        val connected: Boolean, val loading: Boolean = false, val devices: List<TailnetDevice> = emptyList(),
        val error: String? = null, val loadedAt: Long = 0,
    )

    private val current = MutableStateFlow(State(connected = TailscaleKeyNote in store.extras()))
    val state = current.asStateFlow()
    private val lock = Mutex()
    @Volatile private var generation = 0

    fun config(): TailnetConfig {
        val saved = store.note(TailscaleConfigNote).ifEmpty { return TailnetConfig() }
        val json = JSONObject(saved)
        return TailnetConfig(json.optString("username").ifBlank { "root" }, json.optString("tailnet"))
    }

    /** Checks the key with Tailscale before saving it. A blank [key] keeps the saved one. */
    suspend fun connect(key: String, config: TailnetConfig) = lock.withLock {
        val secret = key.trim().ifEmpty { withContext(Dispatchers.IO) { store.note(TailscaleKeyNote) } }
        val devices = client.devices(secret, config.tailnet)
        withContext(Dispatchers.IO) {
            store.note(TailscaleConfigNote, JSONObject().put("username", config.username.trim())
                .put("tailnet", config.tailnet.trim()).toString())
            store.note(TailscaleKeyNote, secret)
        }
        current.value = State(connected = true, devices = devices, loadedAt = clock())
    }

    suspend fun refresh(force: Boolean = false) = lock.withLock {
        val before = current.value
        if (!before.connected || (!force && before.error == null && clock() - before.loadedAt < 60_000)) return@withLock
        val started = generation
        fun publish(next: State) = synchronized(this) { if (started == generation) current.value = next }
        publish(before.copy(loading = true, error = null))
        try {
            val secret = withContext(Dispatchers.IO) { store.note(TailscaleKeyNote) }
            val devices = client.devices(secret, withContext(Dispatchers.IO) { config() }.tailnet)
            publish(State(connected = true, devices = devices, loadedAt = clock()))
        } catch (canceled: CancellationException) {
            publish(before)
            throw canceled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            publish(before.copy(loading = false, error = tailscaleMessage(failure)))
        }
    }

    /** Forgets the key and the list. Hosts that were already saved stay. */
    @Synchronized fun disconnect() {
        store.note(TailscaleKeyNote, "")
        store.note(TailscaleConfigNote, "")
        generation++
        current.value = State(connected = false)
    }
}

// endregion

/** Hosts that [id] can go through. Leaves out itself and every host whose own route already passes through it. */
internal fun jumpCandidates(hosts: List<Host>, id: String): List<Host> {
    val byId = hosts.associateBy { it.id }
    return hosts.filter { candidate ->
        val seen = mutableSetOf<String>()
        var next: String? = candidate.id
        while (next != null && next != id && seen.add(next)) next = byId[next]?.jumpHostId
        next == null
    }
}
