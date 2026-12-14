package com.shelly.app.data

import android.util.Base64
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jcraft.jsch.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.LocalWorkspace
import com.shelly.app.ui.navigation.*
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

    fun ask(p: Prompt): Array<String>? {
        active.update { it + p }
        return try {
            runBlocking { withTimeoutOrNull(120000) { p.reply.await() } }
        } finally {
            active.update { it - p }
        }
    }
}

@Composable
internal fun ChallengeDialog() {
    val queue by Challenges.active.collectAsStateWithLifecycle()
    val p = queue.firstOrNull() ?: return
    val values = remember(p) { List(p.labels.size) { mutableStateOf("") } }
    AlertDialog(
        onDismissRequest = { p.reply.complete(null) },
        title = { Text("Verify " + p.host) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(p.instruction)
                p.labels.forEachIndexed { i, label ->
                    OutlinedTextField(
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
            TextButton({ p.reply.complete(values.map { it.value }.toTypedArray()) }) {
                Text("Continue")
            }
        },
        dismissButton = { TextButton({ p.reply.complete(null) }) { Text("Cancel") } },
    )
}

internal class Interactive(private val host: String) : UserInfo, UIKeyboardInteractive {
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
        return Challenges.ask(Challenges.Prompt(host, instruction.orEmpty(), prompt, echo))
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
                                while (ssh.isConnected && isActive) {
                                    if (listener == null) {
                                        delay(1000)
                                        continue
                                    }
                                    val socket =
                                        try {
                                            runInterruptible(Dispatchers.IO) { listener.accept() }
                                        } catch (e: SocketTimeoutException) {
                                            continue
                                        }
                                    launch(Dispatchers.IO) {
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
            socket.soTimeout = 250
            val buf = ByteArray(16384)
            while (currentCoroutineContext().isActive && !channel.isClosed) {
                while (down.available() > 0) {
                    val n = down.read(buf, 0, minOf(buf.size, down.available()))
                    if (n <= 0) break
                    output.write(buf, 0, n)
                }
                val n =
                    try {
                        input.read(buf)
                    } catch (e: SocketTimeoutException) {
                        continue
                    }
                if (n < 0) break
                up.write(buf, 0, n)
                up.flush()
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
internal fun AccessPage(back: () -> Unit) {
    val hosts by device.hosts.collectAsState()
    val keys by device.keys.collectAsState()
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(hosts.firstOrNull()?.id) }
    val h = hosts.find { it.id == selected }
    var status by remember { mutableStateOf("") }
    val defaults = LocalWorkspace.current
    val showTunnels = defaults.shows(Feature.Tunnels)
    var pendingStart by remember { mutableStateOf<Forward?>(null) }
    val savedTunnels = remember(showTunnels) { runCatching { if (showTunnels) forwards() else emptyList() } }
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
            TunnelEditor(owner, old, tunnels, defaults.tunnelType, { creating = false }) { profile ->
                save(tunnels.filterNot { it == old } + profile)
            }
            return
        }
        LaunchedEffect(Unit) { creating = false }
    }
    Page(if (showTunnels) "Access & tunnels" else "SSH access", back) {
        HostSelector(hosts, h) {
            selected = it.id
            status = ""
        }
        if (savedTunnels.isFailure) Text("Saved tunnels could not be read.")
        if (status.isNotEmpty()) Text(status)
        if (h != null)
            key(h.id) {
                val profile =
                    remember(h.id) {
                        runCatching {
                                listOf("proxy", "env", "auth", "mosh").map {
                                    storage.note("$it.${h.id}")
                                }
                            }
                            .getOrNull()
                    }
                if (profile == null) {
                    Panel(
                        "Unable to read connection settings",
                        "Unlock your device and reopen this page.",
                    )
                } else {
                    var proxy by remember { mutableStateOf(profile[0]) }
                    var env by remember { mutableStateOf(profile[1]) }
                    var mfa by remember { mutableStateOf(profile[2]) }
                    var mobile by remember { mutableStateOf(profile[3] == "yes") }
                    Panel("Connection options") {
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
                            Switch(mobile, { mobile = it })
                        }
                        HorizontalDivider(color = com.shelly.app.ui.components.CardBorder)
                        Text("Interactive authentication")
                        Actions {
                            for (a in listOf("", "MFA", "Interactive")) FilterChip(
                                mfa == a,
                                { mfa = a },
                                { Text(a.ifBlank { "Default" }) },
                            )
                        }
                        OutlinedTextField(
                            proxy,
                            { proxy = it },
                            Modifier.fillMaxWidth(),
                            label = { Text("Proxy URL · http or socks5") },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            env,
                            { env = it },
                            Modifier.fillMaxWidth(),
                            label = { Text("Nonsecret SSH variables · NAME=value") },
                        )
                        Actions {
                            Button({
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
                            TextButton({
                                scope.launch {
                                    status = "Testing SSH…"
                                    val start = android.os.SystemClock.elapsedRealtime()
                                    status =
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
                                }
                            }) {
                                Text("Test SSH")
                            }
                        }
                    }
                    if (showTunnels) Button({
                        editing = null
                        creating = true
                    }) {
                        Text("New tunnel")
                    }
                }
            }
        for (t in tunnels) {
            val active = t.name in Tunnels.jobs
            val owner = hosts.find { it.id == t.host }
            Panel(
                t.name + " · " + (owner?.label ?: "Host removed"),
                t.description + " · " + (Tunnels.state[t.name] ?: "Stopped"),
            ) {
                Actions {
                    if (active) Button({ Tunnels.jobs[t.name]?.cancel() }) { Text("Stop") }
                    else {
                        if (owner != null) Button({
                            if (defaults.confirmTunnel) pendingStart = t else Tunnels.start(t)
                        }) { Text("Start") }
                        if (owner != null) TextButton({
                            editing = t
                            creating = true
                        }) {
                            Text("Edit")
                        }
                        if (owner != null) TextButton({
                            editing = t.copy(name = t.name + " copy")
                            creating = true
                        }) {
                            Text("Duplicate")
                        }
                        TextButton({ save(tunnels - t) }) { Text("Delete") }
                    }
                }
            }
        }
        Panel(
            "OpenSSH config",
            "Paste simple Host blocks. Supports HostName, User, Port and earlier ProxyJump aliases. Skips wildcards, commands and other directives. Choose a shared identity.",
        ) {
            Actions {
                keys.forEach { k ->
                    FilterChip(identity == k.id, { identity = k.id }, { Text(k.name) })
                }
            }
            if (keys.isEmpty())
                Text(
                    "Add an SSH key in Library to enable import.",
                    style = MaterialTheme.typography.bodySmall,
                )
            OutlinedTextField(
                raw,
                { raw = it },
                Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 6,
                label = { Text("Config text") },
            )
            TextButton(
                {
                    runCatching {
                            imported = importConfig(raw)
                            require(imported.isNotEmpty()) { "No supported aliases" }
                        }
                        .onFailure { status = it.message.orEmpty() }
                },
                enabled = identity != null,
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
                    OutlinedTextField(
                        cert,
                        { cert = it },
                        maxLines = 3,
                        label = { Text("Paste certificate or clear") },
                    )
                    TextButton({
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
    if (imported.isNotEmpty()) {
        val batch = imported
        Ask(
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
    if (showTunnels) pendingStart?.let { tunnel ->
        val host = hosts.find { it.id == tunnel.host } ?: return@let
        Ask("Start ${tunnel.name}?", "${host.label} · ${host.endpoint}\n${tunnel.description}",
            { pendingStart = null }) { Tunnels.start(tunnel) }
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
            Text("Requests a loopback binding on 127.0.0.1. Remote server policies may override it. Verify exposure before use.",
                style = MaterialTheme.typography.bodySmall)
        }
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, isError = taken,
            label = { Text("Unique name") })
        if (taken) Text("This name is already in use.", color = MaterialTheme.colorScheme.error)
        Actions {
            for (v in WorkspaceSettings.tunnelTypes) FilterChip(type == v, { type = v }, { Text(v) })
        }
        OutlinedTextField(port, { port = it }, Modifier.fillMaxWidth(), singleLine = true,
            isError = port.isNotEmpty() && listenPort == null, label = { Text("Listen port") })
        if (!socks) {
            OutlinedTextField(dest, { dest = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Destination") })
            OutlinedTextField(target, { target = it }, Modifier.fillMaxWidth(), singleLine = true,
                isError = target.isNotEmpty() && destinationPort == null, label = { Text("Destination port") })
        }
        if (failed) Text("Could not save this tunnel.", color = MaterialTheme.colorScheme.error)
        Button(
            {
                val profile = Forward(name.trim(), host.id, type, listenPort ?: return@Button,
                    dest.trim(), destinationPort ?: 0)
                if (save(profile)) close() else failed = true
            },
            Modifier.fillMaxWidth(),
            enabled = name.isNotBlank() && !taken && listenPort != null &&
                (socks || (dest.isNotBlank() && destinationPort != null)),
        ) { Text("Save tunnel") }
    }
}
