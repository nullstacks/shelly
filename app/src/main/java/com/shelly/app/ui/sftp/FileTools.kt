package com.shelly.app.ui.sftp

import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.components.ShellSwitch
import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract as Docs
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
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

internal class Transfer(val name: String, val work: suspend Transfer.() -> Unit) {
    var status by mutableStateOf("Waiting")
    @Volatile var paused = false
    @Volatile var canceled = false
    var job: Job? = null
    private var started = System.currentTimeMillis()

    fun progress(total: Long) = TransferProgress { n ->
        while (paused && !canceled) Thread.sleep(120)
        val speed = n * 1000 / (System.currentTimeMillis() - started).coerceAtLeast(1)
        val eta = if (speed > 0 && total > n) " · ${(total-n)/speed}s left" else ""
        status = "${n.readableSize()} · ${speed.readableSize()}/s$eta"
        !canceled
    }

    fun start() {
        Transfers.running = true
        canceled = false
        paused = false
        status = "Queued"
        job =
            Transfers.scope.launch {
                try {
                    Transfers.lock.withLock {
                        started = System.currentTimeMillis()
                        status = "Working"
                        work()
                        status = "Done"
                    }
                } catch (e: Exception) {
                    status = if (canceled) "Canceled" else e.message ?: "Failed"
                } finally {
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

    fun add(name: String, work: suspend Transfer.() -> Unit) {
        running = true
        val t = Transfer(name, work)
        items.add(t)
        t.start()
    }
}

@Composable
internal fun QueueView() {
    Transfers.items.toList().forEach { t ->
        Panel(t.name, t.status) {
            Actions {
                if (t.job?.isCompleted == false) {
                    var hold by remember(t) { mutableStateOf(false) }
                    TextButton({
                        hold = !hold
                        t.paused = hold
                    }) {
                        Text(if (hold) "Resume" else "Pause")
                    }
                    TextButton({
                        t.canceled = true
                        t.job?.cancel()
                        t.status = "Canceled"
                    }) {
                        Text("Cancel")
                    }
                } else {
                    if (t.status != "Done") TextButton({ t.start() }) { Text("Retry") }
                    TextButton({ Transfers.items.remove(t) }) { Text("Dismiss") }
                }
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
                        progress(c.getLong(3)),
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
                    progress(f.sizeBytes),
                )
            } catch (e: Exception) {
                runCatching { Docs.deleteDocument(r, child) }
                throw e
            }
    }
}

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
                Transfers.add("Upload to ${loc.folder}") {
                    withContext(Dispatchers.IO) { this@add.sendTree(resolver, root(uri), loc) }
                    vm.refresh()
                }
        }
    val download =
        rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
            val copy = picked.toList()
            if (uri != null)
                Transfers.add("Download ${copy.size} items") {
                    withContext(Dispatchers.IO) {
                        this@add.fetchTree(resolver, root(uri), loc, copy)
                    }
                }
        }
    // File tools and Shell here live in the Files toolbar; only resumable documents stay here.
    if (vm.documents.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Actions {
            for ((path, f) in vm.documents) OutlinedButton({ vm.resume(path) }) {
                Text(f.file.name + if (f.position.draft != null) " •" else "")
            }
        }
    }
    QueueView()
    if (open)
        AlertDialog(
            onDismissRequest = { setOpen(false) },
            title = { Text("File tools") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(loc.folder)
                    var follow by
                        remember(loc.hostId) {
                            mutableStateOf(
                                runCatching { storage.note("follow." + loc.hostId) == "yes" }
                                    .getOrDefault(false)
                            )
                        }
                    Actions {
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
                    TextButton({
                        val l = (0 until paths.length()).map { paths.getString(it) }
                        val next =
                            JSONArray(if (loc.folder in l) l - loc.folder else l + loc.folder)
                        runCatching { storage.note(favorite, next.toString()) }
                            .onSuccess { paths = next }
                            .onFailure { vm.showError("Could not save favorites.") }
                    }) {
                        Text("Toggle favorite")
                    }
                    for (i in 0 until paths.length()) TextButton({
                        vm.open(paths.getString(i))
                        setOpen(false)
                    }) {
                        ShellIcon(ShellIcons.Star, "Favorite", Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(paths.getString(i))
                    }
                    for (path in vm.recent) TextButton({
                        vm.open(path)
                        setOpen(false)
                    }) {
                        Text("Recent · $path")
                    }
                    OutlinedTextField(
                        dest,
                        { dest = it },
                        label = { Text("Name, absolute folder or mode") },
                    )
                    Actions {
                        TextButton({
                            setOpen(false)
                            newFolder()
                        }) {
                            Text("New folder")
                        }
                        TextButton({ action = "Create" }, enabled = isRemoteEntryName(dest)) {
                            Text("New file")
                        }
                        TextButton({
                            upload.launch(null)
                            setOpen(false)
                        }) {
                            Text("Upload folder")
                        }
                    }
                    Actions {
                        for (a in listOf("Copy", "Move", "Permissions")) TextButton(
                            { action = a },
                            enabled =
                                picked.isNotEmpty() &&
                                    if (a == "Permissions") dest.matches(Regex("[0-7]{3}"))
                                    else dest.startsWith("/"),
                        ) {
                            Text(a)
                        }
                        TextButton(
                            {
                                download.launch(null)
                                setOpen(false)
                            },
                            enabled = picked.isNotEmpty(),
                        ) {
                            Text("Download")
                        }
                    }
                    for (f in files) Actions {
                        Checkbox(f in picked, { if (it) picked.add(f) else picked.remove(f) })
                        Text(f.name)
                    }
                }
            },
            confirmButton = { TextButton({ setOpen(false) }) { Text("Done") } },
        )
    if (action != "") {
        val op = action
        Ask("$op?", picked.joinToString { it.name } + " → " + dest, { action = "" }) {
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
