package com.shelly.app.data

import com.shelly.app.ui.design.*

import android.util.Base64
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jcraft.jsch.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.navigation.*
import com.shelly.app.ui.theme.*
import java.io.*
import java.net.*
import java.time.Instant
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.*

internal object Challenges {
    class Prompt(
        val host: String,
        val instruction: String,
        val labels: Array<String>,
        val echo: BooleanArray,
    ) {
        val reply = CompletableDeferred<Array<String>?>()
    }

    val active = MutableStateFlow<List<Prompt>>(emptyList())

    fun ask(p: Prompt, connecting: Job? = null): Array<String>? {
        active.update { it + p }
        return try {
            // JSch requires a synchronous callback. Its worker links this wait to the
            // initiating coroutine, including when JSch invokes it on another thread.
            runBlocking(connecting ?: kotlin.coroutines.EmptyCoroutineContext) {
                withTimeoutOrNull(120_000) { p.reply.await() }
            }
        } finally {
            p.reply.cancel()
            active.update { it - p }
        }
    }
}

@Composable
internal fun ChallengeDialog() {
    val queue by Challenges.active.collectAsStateWithLifecycle()
    val p = queue.firstOrNull() ?: return
    val values = remember(p) { List(p.labels.size) { mutableStateOf("") } }
    ShellyAlert(presentation = Presentation.Form, ownsScroll = true,
        onDismissRequest = { p.reply.complete(null) },
        title = { Text("Verify " + p.host) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (p.instruction.isNotBlank()) Text(p.instruction)
                p.labels.forEachIndexed { i, label ->
                    ShellyField(
                        values[i].value,
                        { values[i].value = it },
                        singleLine = true,
                        label = { Text(label) },
                        visualTransformation =
                            if (p.echo[i]) VisualTransformation.None
                            else PasswordVisualTransformation(),
                    )
                }
            }
        },
        confirmButton = {
            ShellyTextButton({ p.reply.complete(values.map { it.value }.toTypedArray()) }) {
                Text("Continue")
            }
        },
        dismissButton = { ShellyTextButton({ p.reply.complete(null) }) { Text("Cancel") } },
    )
}

/** Marks work with no screen behind it. Sign-in prompts are declined instead of waiting for an answer. */
internal object Unattended : kotlin.coroutines.AbstractCoroutineContextElement(UnattendedKey)
internal object UnattendedKey : kotlin.coroutines.CoroutineContext.Key<Unattended>

internal class Interactive(
    private val host: String, private val connecting: Job? = null, private val unattended: Boolean = false,
) : UserInfo, UIKeyboardInteractive {
    override fun getPassword(): String? = null

    override fun getPassphrase(): String? = null

    override fun promptPassword(message: String?) = false

    override fun promptPassphrase(message: String?) = false

    override fun promptYesNo(message: String?) = false

    override fun showMessage(message: String?) {}

    override fun promptKeyboardInteractive(
        destination: String?,
        name: String?,
        instruction: String?,
        prompt: Array<String>,
        echo: BooleanArray,
    ): Array<String>? {
        if (prompt.isEmpty()) return emptyArray()
        if (unattended) return null
        return Challenges.ask(Challenges.Prompt(host, instruction.orEmpty(), prompt, echo), connecting)
    }
}

internal fun certificateInfo(line: String, key: String): String {
    fun input(s: String) =
        DataInputStream(
            Base64.decode(s.trim().split(Regex("\\s+"))[1], Base64.DEFAULT).inputStream()
        )
    fun DataInputStream.field(): ByteArray {
        val n = readInt()
        require(n in 0..available())
        return ByteArray(n).also { readFully(it) }
    }
    val cert = input(line)
    val pub = input(key)
    val algorithm = pub.field().decodeToString()
    require(cert.field().decodeToString() == algorithm + "-cert-v01@openssh.com")
    cert.field()
    while (pub.available() > 0) require(pub.field().contentEquals(cert.field())) {
        "Certificate does not match this key"
    }
    cert.readLong()
    require(cert.readInt() == 1)
    val label = cert.field().decodeToString()
    val names = DataInputStream(cert.field().inputStream())
    val principals = mutableListOf<String>()
    while (names.available() > 0) principals.add(names.field().decodeToString())
    val from = cert.readLong()
    val to = cert.readLong()
    val now = Instant.now().epochSecond
    require(now >= from && (to == -1L || now < to)) { "Certificate expired or not yet valid" }
    repeat(5) { cert.field() }
    require(cert.available() == 0)
    return "$label · " +
        principals.joinToString() +
        " · expires " +
        if (to == -1L) "never" else Instant.ofEpochSecond(to).toString()
}

internal data class Forward(
    val name: String,
    val host: String,
    val type: String,
    val port: Int,
    val dest: String,
    val target: Int,
) {
    fun encode() = JSONArray(listOf(name, host, type, port, dest, target))

    val description
        get() = "$type · 127.0.0.1:$port" + if (type == "SOCKS") "" else " → $dest:$target"
}

internal fun forwards(): List<Forward> {
    val raw = storage.note("tunnels").ifEmpty { "[]" }
    val a = JSONArray(raw)
    return List(a.length()) { i ->
        val j = a.getJSONArray(i)
        Forward(
            j.getString(0),
            j.getString(1),
            j.getString(2),
            j.getInt(3),
            j.getString(4),
            j.getInt(5),
        )
    }
}

internal object Tunnels {
    private val relayUp = Dispatchers.IO.limitedParallelism(24)
    private val relayDown = Dispatchers.IO.limitedParallelism(24)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val jobs = mutableStateMapOf<String, Job>()
    val state = mutableStateMapOf<String, String>()

    fun stopAll() {
        jobs.values.toList().forEach { it.cancel() }
    }

    fun start(t: Forward) {
        if (jobs.containsKey(t.name)) return
        val task =
            scope.launch(start = CoroutineStart.LAZY) {
                state[t.name] = "Connecting…"
                try {
                    val chain = device.ssh.connect(t.host, ServiceLocator.hostTrust::confirm)
                    try {
                        val ssh = chain.session
                        withContext(Dispatchers.IO) {
                            when (t.type) {
                                "Local" ->
                                    ssh.setPortForwardingL("127.0.0.1", t.port, t.dest, t.target)
                                "Remote" ->
                                    ssh.setPortForwardingR("127.0.0.1", t.port, t.dest, t.target)
                                else -> Unit
                            }
                        }
                        coroutineScope {
                            val listener =
                                if (t.type == "SOCKS")
                                    withContext(Dispatchers.IO) {
                                        ServerSocket(t.port, 16, InetAddress.getByName("127.0.0.1"))
                                            .apply { soTimeout = 500 }
                                    }
                                else null
                            try {
                                state[t.name] = "Active"
                                if (listener == null) chain.disconnected.await()
                                else while (ssh.isConnected && isActive) {
                                    val socket =
                                        try {
                                            runInterruptible(Dispatchers.IO) { listener.accept() }
                                        } catch (e: SocketTimeoutException) {
                                            continue
                                        }
                                    launch(relayUp) {
                                        socket.use { runCatching { socks(ssh, it) } }
                                    }
                                }
                            } finally {
                                listener?.close()
                            }
                        }
                    } finally {
                        withContext(NonCancellable + Dispatchers.IO) { chain.close() }
                    }
                } catch (e: Exception) {
                    state[t.name] =
                        if (e is CancellationException) "Stopped" else e.message ?: "Failed"
                } finally {
                    jobs.remove(t.name)
                    if (state[t.name] == "Active") state[t.name] = "Disconnected"
                }
            }
        jobs[t.name] = task
        task.start()
    }

    private suspend fun socks(session: Session, socket: Socket) {
        socket.soTimeout = 10000
        val input = DataInputStream(socket.getInputStream())
        val output = socket.getOutputStream()
        fun bytes(n: Int) = ByteArray(n).also { input.readFully(it) }
        require(input.readUnsignedByte() == 5 && 0.toByte() in bytes(input.readUnsignedByte()))
        output.write(byteArrayOf(5, 0))
        require(input.readUnsignedByte() == 5 && input.readUnsignedByte() == 1 && input.read() == 0)
        val host =
            when (input.read()) {
                1 -> InetAddress.getByAddress(bytes(4)).hostAddress!!
                3 -> bytes(input.readUnsignedByte()).decodeToString()
                4 -> InetAddress.getByAddress(bytes(16)).hostAddress!!
                else -> error("Address not supported")
            }
        val channel = session.openChannel("direct-tcpip") as ChannelDirectTCPIP
        try {
            channel.setHost(host)
            channel.setPort(input.readUnsignedShort())
            val down = channel.inputStream
            val up = channel.outputStream
            channel.connect(10000)
            output.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0))
            socket.soTimeout = 0
            coroutineScope {
                // Separate copyTo calls allocate independent buffers. Closing both ends
                // also unblocks the peer pump when the tunnel is cancelled.
                fun closeBoth() {
                    runCatching { socket.close() }
                    runCatching { channel.disconnect() }
                }
                val cleanup = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                    try { awaitCancellation() } finally { closeBoth() }
                }
                launch(relayDown) {
                    try { down.copyTo(output, 16384) } finally { closeBoth() }
                }
                try {
                    val bytes = ByteArray(16384)
                    while (isActive) {
                        val count = input.read(bytes)
                        if (count < 0) break
                        up.write(bytes, 0, count)
                        up.flush()
                    }
                } finally {
                    cleanup.cancel()
                    closeBoth()
                }
            }
        } finally {
            channel.disconnect()
        }
    }
}

internal fun importConfig(raw: String): List<Host> {
    val groups = mutableListOf<MutableMap<String, String>>()
    var group: MutableMap<String, String>? = null
    for (line in raw.lines()) {
        val parts = line.substringBefore('#').trim().split(Regex("[\\s=]+"), limit = 2)
        if (parts.size != 2) continue
        val (k, v) = parts
        when (k.lowercase()) {
            "host" -> {
                group =
                    if (v.matches(Regex("[A-Za-z0-9_.-]+"))) mutableMapOf("label" to v) else null
                group?.let { groups.add(it) }
            }
            "match" -> group = null
            "hostname",
            "port",
            "user",
            "proxyjump" -> group?.putIfAbsent(k.lowercase(), v)
        }
    }
    val ids = groups.associate { it.getValue("label") to java.util.UUID.randomUUID().toString() }
    val built = mutableSetOf<String>()
    return groups.map { g ->
        val label = g.getValue("label")
        val parent = g["proxyjump"]
        require(parent == null || parent in built) { "Place jump hosts before dependent aliases" }
        require(built.add(label)) { "Duplicate alias" }
        val port = g["port"]?.toIntOrNull() ?: if ("port" in g) error("Invalid port") else 22
        require(port in 1..65535)
        val address = g["hostname"] ?: label
        require(address.matches(Regex("[a-zA-Z0-9.:_-]+")))
        Host(
            ids.getValue(label),
            label,
            address,
            port,
            g["user"] ?: "root",
            jumpHostId = ids[parent],
        )
    }
}

@Composable
internal fun AccessPage(addHost: () -> Unit, addKey: () -> Unit, back: () -> Unit) {
    val hosts by device.hosts.collectAsState()
    val keys by device.keys.collectAsState()
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(hosts.firstOrNull()?.id) }
    val h = hosts.find { it.id == selected } ?: hosts.firstOrNull()
    var section by rememberSaveable { mutableStateOf("Access") }
    var removing by remember { mutableStateOf<Forward?>(null) }
    var filter by remember { mutableStateOf("All") }
    var query by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val defaults = LocalWorkspace.current
    val showTunnels = defaults.shows(Feature.Tunnels)
    LaunchedEffect(showTunnels) { if (!showTunnels && section == "Tunnels") section = "Access" }
    var pendingStart by remember { mutableStateOf<Forward?>(null) }
    val savedTunnels =
        remember(showTunnels) { runCatching { if (showTunnels) forwards() else emptyList() } }
    var tunnels by remember(showTunnels) { mutableStateOf(savedTunnels.getOrDefault(emptyList())) }
    var editing by remember { mutableStateOf<Forward?>(null) }
    var creating by remember { mutableStateOf(false) }
    var raw by remember { mutableStateOf("") }
    var imported by remember { mutableStateOf(emptyList<Host>()) }
    var identity by remember { mutableStateOf(keys.firstOrNull()?.id) }
    fun save(list: List<Forward>): Boolean {
        return runCatching {
                check(savedTunnels.isSuccess)
                storage.note("tunnels", JSONArray(list.map { it.encode() }).toString())
            }
            .onSuccess { tunnels = list }
            .onFailure { status = "Could not save tunnels. Existing profiles have been kept." }
            .isSuccess
    }
    if (showTunnels && creating) {
        val old = editing
        val owner = if (old == null) h else hosts.find { it.id == old.host }
        if (owner != null) {
            TunnelEditor(owner, old, tunnels, defaults.tunnelType, { creating = false }) { profile
                ->
                save(tunnels.filterNot { it == old } + profile).also { ok ->
                    if (ok) {
                        query = ""
                        filter = "All"
                        Tunnels.state.remove(profile.name)
                    }
                }
            }
            return
        }
        LaunchedEffect(Unit) { creating = false }
    }
    val profile =
        remember(h?.id) {
            h?.let { host ->
                runCatching {
                        listOf("proxy", "env", "auth", "mosh").map {
                            storage.note("$it.${host.id}")
                        }
                    }
                    .getOrNull()
            }
        }
    var proxy by remember(h?.id) { mutableStateOf(profile?.get(0).orEmpty()) }
    var env by remember(h?.id) { mutableStateOf(profile?.get(1).orEmpty()) }
    var mfa by remember(h?.id) { mutableStateOf(profile?.get(2).orEmpty()) }
    var mobile by remember(h?.id) { mutableStateOf(profile?.get(3) == "yes") }
    val sections = listOfNotNull("Access", "Tunnels".takeIf { showTunnels }, "Import & keys")
    ToolPage(
        if (showTunnels) "Access & tunnels" else "SSH access",
        back,
        sections,
        section,
        {
            section = it
            status = ""
        },
        accessGuide(showTunnels),
    ) {
        if (section != "Import & keys") {
            if (h == null)
                WorkspaceStart(
                    Pose.Access,
                    "Add your first host",
                    "Save a server to set up SSH access.",
                    "Add a host",
                    addHost,
                )
            else
                HostSelector(hosts, h) {
                    selected = it.id
                    status = ""
                }
        }
        if (section == "Access" && h != null) {
            if (profile == null)
                Panel(
                    "Unable to read connection settings",
                    "Unlock your device and reopen this page.",
                )
            else {
                Panel("Connection options", "Applies to new sessions", ShellIcons.Lock) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Mosh")
                            Text(
                                "Requires direct UDP access and mosh-server.",
                                style = MaterialTheme.typography.bodySmall,
                                color = com.shelly.app.ui.theme.ShellColors.TextLo,
                            )
                        }
                        ShellyToggle(mobile, { mobile = it })
                    }
                    HorizontalDivider(color = com.shelly.app.ui.components.CardBorder)
                    Text("Authentication", style = MaterialTheme.typography.titleMedium)
                    Actions {
                        for (a in listOf("", "MFA", "Interactive")) ShellyFilter(
                            mfa == a,
                            { mfa = a },
                            { Text(a.ifBlank { "Default" }) },
                        )
                    }
                    Text(
                        when (mfa) {
                            "Interactive" -> "Sign in using prompts from the server."
                            "MFA" -> "Allow extra prompts after password or key authentication."
                            else -> "Use the password or key saved with this host."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ShellColors.TextLo,
                    )
                }
                Panel(
                    "Network & environment",
                    "Optional settings for this host",
                    ShellIcons.Route,
                    ShellColors.Sky,
                ) {
                    ShellyField(
                        proxy,
                        { proxy = it },
                        Modifier.fillMaxWidth(),
                        label = { Text("Proxy URL · http or socks5") },
                        singleLine = true,
                    )
                    ShellyField(
                        env,
                        { env = it },
                        Modifier.fillMaxWidth(),
                        label = { Text("Nonsecret SSH variables · NAME=value") },
                    )
                    Text(
                        "Test SSH uses your saved settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ShellColors.TextLo,
                    )
                    Actions {
                        ShellyButton({
                            runCatching {
                                    if (proxy.isNotBlank()) {
                                        val uri = URI(proxy)
                                        require(
                                            uri.scheme in listOf("http", "socks5") &&
                                                uri.port in 1..65535 &&
                                                uri.host != null &&
                                                uri.userInfo == null
                                        ) {
                                            "Use http://host:port or socks5://host:port"
                                        }
                                        require(h.jumpHostId == null) {
                                            "Set the proxy on the first hop"
                                        }
                                    }
                                    require(
                                        env.lines().all {
                                            it.isBlank() ||
                                                it.matches(Regex("[A-Za-z_][a-zA-Z_0-9]*=.*"))
                                        }
                                    ) {
                                        "Check environment variables"
                                    }
                                    storage.note("proxy." + h.id, proxy.trim())
                                    storage.note("env." + h.id, env)
                                    storage.note("auth." + h.id, mfa)
                                    storage.note("mosh." + h.id, if (mobile) "yes" else "")
                                    status = "Saved for new sessions"
                                }
                                .onFailure { status = it.message.orEmpty() }
                        }) {
                            Text("Save")
                        }
                        ShellySecondaryButton(
                            enabled = !testing,
                            onClick = {
                                testing = true
                                scope.launch {
                                    status = "Testing SSH…"
                                    val start = android.os.SystemClock.elapsedRealtime()
                                    val result =
                                        runCatching {
                                                device.ssh
                                                    .connect(
                                                        h.id,
                                                        ServiceLocator.hostTrust::confirm,
                                                    )
                                                    .use {
                                                        "Authenticated · ${android.os.SystemClock.elapsedRealtime()-start} ms · ${it.session.serverVersion}"
                                                    }
                                            }
                                            .getOrElse { it.message ?: "Connection failed" }
                                    testing = false
                                    if (
                                        section == "Access" &&
                                            (selected == null || selected == h.id)
                                    )
                                        status = result
                                }
                            },
                        ) {
                            Text("Test SSH")
                        }
                    }
                }
                if (status.isNotBlank()) Text(status, color = ShellColors.Accent)
            }
        }
        if (section == "Tunnels" && showTunnels) {
            if (savedTunnels.isFailure) Text("Saved tunnels could not be read.")
            if (status.isNotBlank()) Text(status, color = ShellColors.Danger)
            if (h != null && savedTunnels.isSuccess) {
                ShellyButton(
                    {
                        editing = null
                        creating = true
                    },
                    Modifier.fillMaxWidth(),
                ) {
                    ShellIcon(ShellIcons.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("New tunnel")
                }
                Text(
                    "New profiles use ${h.label}. Saved profiles below include all hosts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ShellColors.TextLo,
                )
            }
            if (tunnels.isEmpty() && h != null)
                Panel(
                    "No tunnels yet",
                    "Create a local or remote port forward, or a SOCKS proxy. Tap the info icon for examples.",
                    ShellIcons.Route,
                )
            if (tunnels.isNotEmpty()) {
                val count = tunnels.count { Tunnels.state[it.name] == "Active" }
                Text("Saved tunnels · $count active", Modifier.padding(start = com.shelly.app.ui.theme.CardInset),
                    style = MaterialTheme.typography.titleMedium)
                ShellySearchBar(
                    query,
                    { query = it },
                    "Search tunnels or hosts",
                    Modifier.fillMaxWidth(),
                    compact = true,
                )
                Actions {
                    for (option in listOf("All", "Active", "Stopped", "Issues")) ShellyFilter(
                        filter == option,
                        { filter = option },
                        { Text(option) },
                    )
                }
                val visible =
                    tunnels.filter { t ->
                        val owner = hosts.find { it.id == t.host }
                        val state = Tunnels.state[t.name] ?: "Stopped"
                        val matches =
                            when (filter) {
                                "Active" -> state == "Active"
                                "Stopped" -> state == "Stopped"
                                "Issues" ->
                                    owner == null ||
                                        state !in listOf("Active", "Connecting…", "Stopped")
                                else -> true
                            }
                        matches &&
                            listOfNotNull(t.name, owner?.label, owner?.endpoint, t.description)
                                .any { it.contains(query.trim(), true) }
                    }
                if (visible.isEmpty()) Text("No matching tunnels")
                for (t in visible) key(t.name) {
                    val owner = hosts.find { it.id == t.host }
                    TunnelCard(
                        t,
                        owner,
                        start = {
                            if (defaults.confirmTunnel) pendingStart = t else Tunnels.start(t)
                        },
                        edit = { duplicate ->
                            val copyName =
                                generateSequence(1) { it + 1 }
                                    .map { n -> t.name + " copy" + if (n == 1) "" else " $n" }
                                    .first { name -> tunnels.none { it.name == name } }
                            editing = if (duplicate) t.copy(name = copyName) else t
                            creating = true
                        },
                        remove = { removing = t },
                    )
                }
            }
        }
        if (section == "Import & keys") {
            if (status.isNotBlank()) Text(status)

            Panel(
                "OpenSSH config",
                "Paste simple Host blocks. Supports HostName, User, Port and earlier ProxyJump aliases. Skips wildcards, commands and other directives. Choose a shared identity.",
            ) {
                Actions {
                    keys.forEach { k ->
                        ShellyFilter(identity == k.id, { identity = k.id }, { Text(k.name) })
                    }
                }
                if (keys.isEmpty()) ShellySecondaryButton(addKey) { Text("Add an SSH key") }
                ShellyField(
                    raw,
                    { raw = it },
                    Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6,
                    label = { Text("Config text") },
                )
                ShellySecondaryButton(
                    {
                        runCatching {
                                imported = importConfig(raw)
                                require(imported.isNotEmpty()) { "No supported aliases" }
                            }
                            .onFailure { status = it.message.orEmpty() }
                    },
                    enabled = keys.any { it.id == identity } && raw.isNotBlank(),
                ) {
                    Text("Preview hosts")
                }
            }
            for (k in keys) key(k.id) {
                val current =
                    remember(k.id) { runCatching { storage.note("cert." + k.id) }.getOrNull() }
                if (current == null) {
                    Panel(k.name, "Certificate unavailable. Unlock your device and try again.")
                } else {
                    var cert by remember { mutableStateOf(current) }
                    Panel(k.name, "OpenSSH user certificate") {
                        ShellyField(
                            cert,
                            { cert = it },
                            maxLines = 3,
                            label = { Text("Paste certificate or clear") },
                        )
                        ShellyTextButton({
                            status =
                                runCatching {
                                        val info =
                                            if (cert.isBlank()) "Certificate removed"
                                            else certificateInfo(cert, k.publicKey)
                                        storage.note("cert." + k.id, cert.trim())
                                        info
                                    }
                                    .getOrElse { it.message ?: "Invalid certificate" }
                        }) {
                            Text("Validate & save")
                        }
                        if (cert.isNotBlank())
                            Text(
                                runCatching { certificateInfo(cert, k.publicKey) }
                                    .getOrElse { "Invalid or expired certificate" }
                            )
                    }
                }
            }
        }
    }
    removing?.let { t ->
        ShellyConfirmation("Delete ${t.name}?", t.description, { removing = null }) {
            if (t.name !in Tunnels.jobs && save(tunnels - t)) Tunnels.state.remove(t.name)
        }
    }
    if (imported.isNotEmpty()) {
        val batch = imported
        ShellyConfirmation(
            "Import hosts?",
            batch.joinToString("\n") { it.label + " · " + it.endpoint },
            { imported = emptyList() },
        ) {
            runCatching {
                    batch.forEach { device.upsertHost(it.copy(keyId = identity), null) }
                    status = "Imported ${batch.size} hosts"
                }
                .onFailure { status = it.message.orEmpty() }
        }
    }
    if (showTunnels)
        pendingStart?.let { tunnel ->
            val host = hosts.find { it.id == tunnel.host } ?: return@let
            ShellyConfirmation(
                "Start ${tunnel.name}?",
                "${host.label} · ${host.endpoint}\n${tunnel.description}",
                { pendingStart = null },
            ) {
                Tunnels.start(tunnel)
            }
        }
}

@Composable
private fun TunnelEditor(
    host: Host,
    old: Forward?,
    tunnels: List<Forward>,
    defaultType: String,
    close: () -> Unit,
    save: (Forward) -> Boolean,
) {
    androidx.activity.compose.BackHandler(onBack = close)
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    var type by remember { mutableStateOf(old?.type ?: defaultType) }
    var port by remember { mutableStateOf((old?.port ?: 8080).toString()) }
    var dest by remember { mutableStateOf(old?.dest ?: "127.0.0.1") }
    var target by remember { mutableStateOf((old?.target ?: 80).toString()) }
    var failed by remember { mutableStateOf(false) }
    val taken = tunnels.any { it != old && it.name == name.trim() }
    val listenPort = port.toIntOrNull()?.takeIf { it in 1..65535 }
    val destinationPort = target.toIntOrNull()?.takeIf { it in 1..65535 }
    val socks = type == "SOCKS"
    Page(if (old in tunnels) "Edit tunnel" else "New tunnel", close) {
        Panel(host.label, host.endpoint, com.shelly.app.ui.components.ShellIcons.Route) {
            Text(
                "Requests a loopback binding on 127.0.0.1. Remote server policies may override it. Verify exposure before use.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        ShellyField(
            name,
            { name = it },
            Modifier.fillMaxWidth(),
            singleLine = true,
            isError = taken,
            label = { Text("Unique name") },
        )
        if (taken) Text("This name is already in use.", color = MaterialTheme.colorScheme.error)
        Actions {
            for (v in WorkspaceSettings.tunnelTypes) ShellyFilter(
                type == v,
                { type = v },
                { Text(v) },
            )
        }
        Text(
            direction(type, port, host.label, dest, target),
            style = MaterialTheme.typography.bodyMedium,
            color = ShellColors.Sky,
        )
        ShellyField(
            port,
            { port = it },
            Modifier.fillMaxWidth(),
            singleLine = true,
            isError = port.isNotEmpty() && listenPort == null,
            label = { Text("Listen port") },
        )
        if (!socks) {
            if (dest.trim().any { it.isWhitespace() || it.isISOControl() })
                Text("Enter a destination without spaces.", color = ShellColors.Danger)
            ShellyField(
                dest,
                { dest = it },
                Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Destination") },
            )
            ShellyField(
                target,
                { target = it },
                Modifier.fillMaxWidth(),
                singleLine = true,
                isError = target.isNotEmpty() && destinationPort == null,
                label = { Text("Destination port") },
            )
        }
        if (listenPort == null || (!socks && destinationPort == null))
            Text("Enter a port from 1 to 65535.", color = ShellColors.Danger)
        if (failed) Text("Could not save this tunnel.", color = MaterialTheme.colorScheme.error)
        ShellyButton(
            {
                val profile =
                    Forward(
                        name.trim(),
                        host.id,
                        type,
                        listenPort ?: return@ShellyButton,
                        dest.trim(),
                        destinationPort ?: 0,
                    )
                if (save(profile)) close() else failed = true
            },
            Modifier.fillMaxWidth(),
            enabled =
                name.isNotBlank() &&
                    !taken &&
                    listenPort != null &&
                    (socks ||
                        (dest.trim().isNotEmpty() &&
                            dest.trim().none { it.isWhitespace() || it.isISOControl() } &&
                            destinationPort != null)),
        ) {
            Text("Save tunnel")
        }
    }
}

private fun direction(type: String, port: String, host: String, dest: String, target: String) =
    when (type) {
        "Local" -> "Phone :$port → $host → $dest:$target"
        "Remote" -> "$host :$port → phone → $dest:$target"
        else -> "App → phone :$port → $host → destination"
    }

@Composable
private fun TunnelCard(
    t: Forward,
    owner: Host?,
    start: () -> Unit,
    edit: (Boolean) -> Unit,
    remove: () -> Unit,
) {
    val running = t.name in Tunnels.jobs
    val state = Tunnels.state[t.name] ?: "Stopped"
    val tone =
        when (state) {
            "Active" -> ShellColors.Online
            "Connecting…" -> ShellColors.Amber
            "Stopped" -> ShellColors.TextLo
            else -> ShellColors.Danger
        }
    var menu by remember { mutableStateOf(false) }
    Panel(t.name, "${t.type} · ${owner?.label ?: "Host removed"}", ShellIcons.Route, tone) {
        Text(
            direction(
                t.type,
                t.port.toString(),
                owner?.label ?: "Host",
                t.dest,
                t.target.toString(),
            ),
            Modifier.fillMaxWidth().background(ShellColors.Ink, ControlShape).padding(12.dp),
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = Mono),
            color = ShellColors.Sky,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ShellIcon(
                if (state == "Active") ShellIcons.CheckCircle
                else if (tone == ShellColors.Danger) ShellIcons.ErrorOutline
                else ShellIcons.PauseCircle,
                null,
                tint = tone,
                modifier = Modifier.size(18.dp),
            )
            Text(
                state,
                Modifier.weight(1f),
                color = tone,
                style = MaterialTheme.typography.labelLarge,
            )
            if (running) ShellySecondaryButton({ Tunnels.jobs[t.name]?.cancel() }) { Text("Stop") }
            else {
                if (owner != null) ShellySecondaryButton(start) { Text("Start") }
                Box {
                    ShellyIconButton({ menu = true }) { ShellIcon(ShellIcons.MoreVert, "Manage ${t.name}") }
                    ShellyMenu(menu, { menu = false }) {
                        if (owner != null) {
                            ShellyMenuItem(
                                { Text("Edit") },
                                {
                                    menu = false
                                    edit(false)
                                },
                                leadingIcon = { ShellIcon(ShellIcons.Edit, null) },
                            )
                            ShellyMenuItem(
                                { Text("Duplicate") },
                                {
                                    menu = false
                                    edit(true)
                                },
                                leadingIcon = { ShellIcon(ShellIcons.ContentCopy, null) },
                            )
                        }
                        ShellyMenuItem(
                            { Text("Delete", color = ShellColors.Danger) },
                            {
                                menu = false
                                remove()
                            },
                            leadingIcon = { ShellIcon(ShellIcons.DeleteOutline, null) },
                        )
                    }
                }
            }
        }
    }
}
