package com.shelly.app.ui.sftp

import com.shelly.app.ui.design.*

import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.components.ShellSwitch
import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract as Docs
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import com.shelly.app.ui.components.FileIcon
import com.shelly.app.ui.theme.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.ShellIcons
import androidx.compose.ui.platform.LocalContext
import com.shelly.app.data.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.navigation.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

internal enum class TransferKind { Upload, Download, Operation }

internal class Transfer(val name: String, val kind: TransferKind, val work: suspend Transfer.() -> Unit) {
    var status by mutableStateOf("Queued")
    var paused by mutableStateOf(false)
    var active by mutableStateOf(false)
    var fraction by mutableStateOf<Float?>(null)
    var currentFile by mutableStateOf<String?>(null)
    @Volatile var canceled = false
    var job: Job? = null

    fun progress(total: Long, file: String = name): TransferProgress {
        currentFile = file
        fraction = if (total > 0) 0f else null
        status = if (total > 0) "0 B of ${total.readableSize()}" else "Starting…"
        var started = android.os.SystemClock.elapsedRealtime()
        return TransferProgress { n ->
            val before = android.os.SystemClock.elapsedRealtime()
            while (paused && !canceled) { TransferWatchdog.progress(); Thread.sleep(120) }
            val elapsed = (before - started).coerceAtLeast(250)
            started += android.os.SystemClock.elapsedRealtime() - before
            val speed = n * 1000 / elapsed
            fraction = if (total > 0) (n.toFloat() / total).coerceIn(0f, 1f) else null
            val seconds = if (speed > 0 && total > n) (total - n + speed - 1) / speed else 0
            status = buildString {
                append(n.readableSize())
                if (total > 0) append(" of ${total.readableSize()}")
                if (speed > 0) append(" · ${speed.readableSize()}/s")
                if (seconds > 0) append(if (seconds < 60) " · ${seconds}s left" else " · ${(seconds + 59) / 60}m left")
            }
            !canceled
        }
    }
    fun start() {
        Transfers.running = true
        canceled = false
        paused = false
        active = true
        fraction = null
        currentFile = null
        status = "Queued"
        job =
            Transfers.scope.launch {
                try {
                    Transfers.lock.withLock {
                        status = "Working"
                        work()
                        ensureActive()
                        status = "Done"
                    }
                } catch (e: Exception) {
                    status = if (canceled) "Canceled" else e.message ?: "Failed"
                } finally {
                    active = false
                    paused = false
                    // Keep retry actions available without retaining every past transfer.
                    Transfers.items.filter { it.job?.isCompleted == true }.dropLast(9)
                        .forEach { Transfers.items.remove(it) }
                    Transfers.running =
                        Transfers.items.any { it !== this@Transfer && it.job?.isActive == true }
                }
            }
    }
}

internal object Transfers {
    var shared by mutableStateOf<Uri?>(null)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val lock = Mutex()
    var running by mutableStateOf(false)
    val items = mutableStateListOf<Transfer>()

    fun add(name: String, kind: TransferKind = TransferKind.Operation, work: suspend Transfer.() -> Unit) {
        running = true
        val t = Transfer(name, kind, work)
        items.add(t)
        t.start()
    }
}

@Composable
internal fun QueueView(modifier: Modifier = Modifier) {
    if (Transfers.items.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Transfers.items.forEach { t -> key(t) { TransferCard(t) } }
    }
}

@Composable
internal fun TransferCard(t: Transfer) {
    val done = !t.active && t.status == "Done"
    val failed = !t.active && !done && !t.canceled
    val tone = when {
        done -> ShellColors.Online
        failed -> ShellColors.Danger
        t.paused || t.canceled -> ShellColors.TextLo
        else -> ShellColors.Accent
    }
    val symbol = when {
        done -> ShellIcons.Check
        failed -> ShellIcons.Warning
        t.kind == TransferKind.Upload -> ShellIcons.FileUpload
        t.kind == TransferKind.Download -> ShellIcons.FileDownload
        else -> ShellIcons.Refresh
    }
    val value = t.fraction
    val label = when {
        t.paused -> "Paused"
        !t.active -> if (failed) "Failed" else t.status
        t.status == "Queued" -> "Queued"
        t.kind == TransferKind.Upload -> "Uploading"
        t.kind == TransferKind.Download -> "Downloading"
        else -> "Working"
    }
    Surface(shape = CardShape, color = ShellColors.Surface, modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, tone.copy(alpha = .16f))) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).background(tone.copy(alpha = .13f), CircleShape), contentAlignment = Alignment.Center) {
                    ShellIcon(symbol, null, Modifier.size(21.dp), tint = tone)
                }
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(if (t.active && value != null) "$label · ${(value * 100).toInt()}%" else label,
                        style = MaterialTheme.typography.labelMedium, color = tone, fontWeight = FontWeight.SemiBold)
                    Text(if (t.active) t.currentFile ?: t.name else t.name, maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.titleSmall, color = ShellColors.TextHi)
                }
                if (t.active && t.kind != TransferKind.Operation && t.status != "Queued") {
                    ShellyIconButton({ t.paused = !t.paused }) {
                        ShellIcon(if (t.paused) ShellIcons.PlayArrow else ShellIcons.Pause,
                            if (t.paused) "Resume" else "Pause", Modifier.size(19.dp))
                    }
                } else if (!t.active && !done) {
                    ShellyIconButton({ t.start() }) { ShellIcon(ShellIcons.Refresh, "Retry") }
                }
                ShellyIconButton({
                    if (t.active) {
                        t.canceled = true
                        t.job?.cancel()
                    } else Transfers.items.remove(t)
                }) { ShellIcon(ShellIcons.Close, if (t.active) "Cancel" else "Dismiss", Modifier.size(20.dp), tint = ShellColors.TextLo) }
            }
            if (t.active && t.status != "Queued") {
                ShellyProgress(
                    progress = if (value == null && !t.paused) null else ({ value ?: 0f }),
                    modifier = Modifier.padding(top = 10.dp).fillMaxWidth(),
                    color = tone, trackColor = ShellColors.TextLo.copy(alpha = .16f),
                )
            }
            if (failed || (t.active && t.currentFile != null)) {
                Text(if (t.paused) t.status.substringBefore(" · ") else t.status, Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
            }
        }
    }
}
private val trust = ServiceLocator.hostTrust::confirm

private fun root(uri: Uri) = Docs.buildDocumentUriUsingTree(uri, Docs.getTreeDocumentId(uri))

private suspend fun Transfer.sendTree(
    r: ContentResolver,
    uri: Uri,
    loc: SftpLocation,
    depth: Int = 0,
) {
    require(depth < 40)
    val children = Docs.buildChildDocumentsUriUsingTree(uri, Docs.getDocumentId(uri))
    val cols = arrayOf("document_id", "_display_name", "mime_type", "_size")
    checkNotNull(r.query(children, cols, null, null, null)).use { c ->
        while (c.moveToNext()) {
            currentCoroutineContext().ensureActive()
            val child = Docs.buildDocumentUriUsingTree(uri, c.getString(0))
            val path = loc.child(c.getString(1))
            if (c.getString(2) == Docs.Document.MIME_TYPE_DIR) {
                device.mkdir(loc.hostId, loc.folder, path, trust).getOrThrow()
                sendTree(r, child, loc.copy(folder = path), depth + 1)
            } else
                device
                    .upload(
                        loc.hostId,
                        loc.folder,
                        path,
                        { checkNotNull(r.openInputStream(child)) },
                        trust,
                        progress(c.getLong(3), c.getString(1)),
                    )
                    .getOrThrow()
        }
    }
}

private suspend fun Transfer.fetchTree(
    r: ContentResolver,
    uri: Uri,
    loc: SftpLocation,
    files: List<RemoteFile>,
    depth: Int = 0,
) {
    require(depth < 40)
    for (f in files) {
        currentCoroutineContext().ensureActive()
        if (f.permissions.startsWith("l")) continue
        val path = loc.child(f.name)
        val child =
            checkNotNull(
                Docs.createDocument(
                    r,
                    uri,
                    if (f.isDir) Docs.Document.MIME_TYPE_DIR else "application/octet-stream",
                    f.name,
                )
            )
        if (f.isDir)
            fetchTree(
                r,
                child,
                loc.copy(folder = path),
                device.browse(loc.hostId, path, trust).files,
                depth + 1,
            )
        else
            try {
                device.download(
                    loc.hostId,
                    path,
                    { checkNotNull(r.openOutputStream(child)) },
                    trust,
                    progress(f.sizeBytes, f.name),
                )
            } catch (e: Exception) {
                runCatching { Docs.deleteDocument(r, child) }
                throw e
            }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FileTools(
    vm: SftpViewModel,
    loc: SftpLocation,
    files: List<RemoteFile>,
    open: Boolean,
    setOpen: (Boolean) -> Unit,
    newFolder: () -> Unit,
) {
    val resolver = LocalContext.current.contentResolver
    val picked = remember(loc) { mutableStateListOf<RemoteFile>() }
    val favorite = "favorites." + loc.hostId
    var paths by
        remember(loc) {
            mutableStateOf(
                runCatching { JSONArray(storage.note(favorite)) }.getOrDefault(JSONArray())
            )
        }
    var dest by remember(loc) { mutableStateOf("") }
    var action by remember(loc) { mutableStateOf("") }
    val upload =
        rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
            if (uri != null)
                Transfers.add("Upload to ${loc.folder}", TransferKind.Upload) {
                    withContext(Dispatchers.IO) { this@add.sendTree(resolver, root(uri), loc) }
                    vm.refresh()
                }
        }
    val download =
        rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
            val copy = picked.toList()
            if (uri != null)
                Transfers.add(copy.singleOrNull()?.name ?: "${copy.size} items", TransferKind.Download) {
                    withContext(Dispatchers.IO) {
                        this@add.fetchTree(resolver, root(uri), loc, copy)
                    }
                }
        }
    // File tools and Shell here live in the Files toolbar; only resumable documents stay here.
    if (vm.documents.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Actions {
            for ((path, f) in vm.documents) ShellySecondaryButton({ vm.resume(path) }) {
                Text(f.file.name + if (f.position.draft != null) " •" else "")
            }
        }
    }
    QueueView(Modifier.padding(horizontal = PageGutter, vertical = 4.dp))
    if (open) {
        ShellySheet({ setOpen(false) }) {
            SheetHeader("File tools", "Done") { setOpen(false) }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f, fill = false).imePadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            ) {
                item {
                    Text(loc.folder)
                    var follow by
                        remember(loc.hostId) {
                            mutableStateOf(
                                runCatching { storage.note("follow." + loc.hostId) == "yes" }
                                    .getOrDefault(false)
                            )
                        }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ShellSwitch(
                            follow,
                            {
                                val enabled = it
                                runCatching {
                                        storage.note(
                                            "follow." + loc.hostId,
                                            if (enabled) "yes" else "",
                                        )
                                    }
                                    .onSuccess { follow = enabled }
                                    .onFailure { vm.showError("Could not save folder preference.") }
                            },
                        )
                        Text("Follow shell folder (OSC 7)")
                    }
                    ShellyTextButton({
                        val l = (0 until paths.length()).map { paths.getString(it) }
                        val next =
                            JSONArray(if (loc.folder in l) l - loc.folder else l + loc.folder)
                        runCatching { storage.note(favorite, next.toString()) }
                            .onSuccess { paths = next }
                            .onFailure { vm.showError("Could not save favorites.") }
                    }) {
                        Text(if ((0 until paths.length()).any { paths.optString(it) == loc.folder }) "Remove favorite" else "Add favorite")
                    }
                    for (i in 0 until paths.length()) ShellyTextButton({
                        vm.open(paths.getString(i))
                        setOpen(false)
                    }) {
                        ShellIcon(ShellIcons.compact(ShellIcons.Star), "Favorite", Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(paths.getString(i))
                    }
                    for (path in vm.recent) ShellyTextButton({
                        vm.open(path)
                        setOpen(false)
                    }) {
                        Text("Recent · $path")
                    }
                    ShellyField(
                        dest,
                        { dest = it },
                        Modifier.fillMaxWidth(),
                        label = { Text("Name, absolute folder or mode") },
                    )
                    FlowRow(Modifier.fillMaxWidth()) {
                        ShellyTextButton({
                            setOpen(false)
                            newFolder()
                        }) {
                            Text("New folder")
                        }
                        ShellyTextButton({ action = "Create" }, enabled = isRemoteEntryName(dest)) {
                            Text("New file")
                        }
                        ShellyTextButton({
                            upload.launch(null)
                            setOpen(false)
                        }) {
                            Text("Upload folder")
                        }
                    }
                    FlowRow(Modifier.fillMaxWidth()) {
                        for (a in listOf("Copy", "Move", "Permissions")) ShellyTextButton(
                            { action = a },
                            enabled =
                                picked.isNotEmpty() &&
                                    if (a == "Permissions") dest.matches(Regex("[0-7]{3}"))
                                    else dest.startsWith("/"),
                        ) {
                            Text(a)
                        }
                        ShellyTextButton(
                            {
                                download.launch(null)
                                setOpen(false)
                            },
                            enabled = picked.isNotEmpty(),
                        ) {
                            Text("Download")
                        }
                    }
                    HorizontalDivider()
                }
                items(files, key = { it.name }) { file ->
                    val checked = file in picked
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(checked, role = Role.Checkbox) {
                            if (it) picked.add(file) else picked.remove(file)
                        }.padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        ShellyCheck(checked, null)
                        FileIcon(file, 28.dp)
                        Text(file.name, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
    if (action != "") {
        val op = action
        ShellyConfirmation("$op?", picked.joinToString { it.name } + " → " + dest, { action = "" }) {
            val batch = picked.toList()
            val target = dest
            setOpen(false)
            Transfers.add(op + " · " + target) {
                if (op == "Create")
                    device
                        .upload(
                            loc.hostId,
                            loc.folder,
                            loc.child(target),
                            { byteArrayOf().inputStream() },
                            trust,
                        )
                        .getOrThrow()
                else
                    for (f in batch) {
                        val src = loc.child(f.name)
                        val to = loc.copy(folder = target).child(f.name)
                        when {
                            op == "Move" ->
                                device.rename(loc.hostId, loc.folder, src, to, trust).getOrThrow()
                            // The local Alpine rootfs is edited directly; it has no SSH server to run these on.
                            loc.hostId == com.shelly.app.data.LocalLinux.HostId ->
                                kotlinx.coroutines.runInterruptible(kotlinx.coroutines.Dispatchers.IO) {
                                    val files = com.shelly.app.data.LocalLinux.files()
                                    if (op == "Permissions") files.chmod(src, target.toInt(8)) else files.copy(src, to)
                                }
                            op == "Permissions" ->
                                device.sftp(loc.hostId, trust) {
                                    chmod(
                                        target.toInt(8),
                                        src.replace("\\", "\\\\")
                                            .replace("*", "\\*")
                                            .replace("?", "\\?"),
                                    )
                                }
                            else -> {
                                val res =
                                    device.execute(
                                        loc.hostId,
                                        "test ! -e ${quote(to)} && cp -Rn -- ${quote(src)} ${quote(to)}",
                                    )
                                check(res.exit == 0) {
                                    res.output.ifBlank { "Copy failed or destination exists" }
                                }
                            }
                        }
                    }
                vm.refresh()
            }
        }
    }
}
