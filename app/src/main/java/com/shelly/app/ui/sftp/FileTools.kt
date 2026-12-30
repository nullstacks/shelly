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
import com.shelly.app.ui.components.*
import androidx.compose.ui.platform.LocalContext
import com.shelly.app.data.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.navigation.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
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
        Column(Modifier.padding(vertical = 12.dp)) {
            // The close button carries its own touch padding, so its glyph sits as far in as the leading icon.
            Row(Modifier.padding(start = CardInset, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(tone.copy(alpha = .13f), CircleShape), contentAlignment = Alignment.Center) {
                    androidx.compose.animation.Crossfade(symbol, animationSpec = androidx.compose.animation.core.tween(150), label = "Transfer status") {
                        ShellIcon(it, null, Modifier.size(21.dp), tint = tone)
                    }
                }
                Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (t.active && !t.paused && value == 1f) "Finishing" else if (t.active && value != null) "$label · ${(value * 100).toInt()}%" else label,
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
                    modifier = Modifier.padding(start = CardInset, end = CardInset, top = 12.dp).fillMaxWidth(),
                    color = tone, trackColor = ShellColors.TextLo.copy(alpha = .16f),
                )
            }
            if (failed || (t.active && t.currentFile != null)) {
                // Amount on the left, speed and time on the right, matching the ends of the bar.
                val amount = if (t.active) t.status.substringBefore(" · ") else t.status
                val pace = if (t.active && !t.paused) t.status.substringAfter(" · ", "") else ""
                Row(Modifier.fillMaxWidth().padding(start = CardInset, end = CardInset, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(amount, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
                    if (pace.isNotEmpty()) Text(pace, style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
                }
            }
        }
    }
}
internal val trust = ServiceLocator.hostTrust::confirm

internal fun root(uri: Uri) = Docs.buildDocumentUriUsingTree(uri, Docs.getTreeDocumentId(uri))

internal suspend fun Transfer.sendTree(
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

internal suspend fun Transfer.fetchTree(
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

/** Resumable documents and running transfers, shown above the listing. */
@Composable
internal fun FileActivity(vm: SftpViewModel) {
    if (vm.documents.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Actions {
            for ((path, f) in vm.documents) ShellySecondaryButton({ vm.resume(path) }) {
                Text(f.file.name + if (f.position.draft != null) " •" else "")
            }
        }
    }
    QueueView(Modifier.padding(horizontal = PageGutter).padding(top = 12.dp))
}

internal fun favoriteFolders(hostId: String): List<String> = runCatching {
    JSONArray(storage.note("favorites.$hostId")).let { saved -> List(saved.length()) { saved.getString(it) } }
}.getOrDefault(emptyList())

/** Folder-level tools. Actions on files start from a selection in the listing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FileTools(
    vm: SftpViewModel, loc: SftpLocation, canSelect: Boolean, close: () -> Unit,
    newFolder: () -> Unit, newFile: () -> Unit, uploadFolder: () -> Unit, select: () -> Unit,
) {
    var favorites by remember(loc.hostId) { mutableStateOf(favoriteFolders(loc.hostId)) }
    var follow by remember(loc.hostId) {
        mutableStateOf(runCatching { storage.note("follow." + loc.hostId) == "yes" }.getOrDefault(false))
    }
    fun toggleFavorite(path: String) {
        val next = if (path in favorites) favorites - path else favorites + path
        runCatching { storage.note("favorites." + loc.hostId, JSONArray(next).toString()) }
            .onSuccess { favorites = next }
            .onFailure { close(); vm.showError("Could not save favorites.") }
    }
    fun go(path: String) { close(); vm.open(path) }
    val starred = loc.folder in favorites
    val recent = vm.recent.filter { it != loc.folder && it !in favorites }

    ShellySheet(close, containerColor = ShellColors.Ink) {
        Row(Modifier.fillMaxWidth().padding(start = PageGutter, end = 6.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(loc.folder.trimEnd('/').substringAfterLast('/').ifEmpty { "/" },
                    Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(loc.folder, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                    maxLines = 1, overflow = TextOverflow.StartEllipsis)
            }
            ShellyIconButton({ toggleFavorite(loc.folder) }) {
                ShellIcon(ShellIcons.Star, if (starred) "Remove from favorites" else "Add to favorites",
                    tint = if (starred) ShellColors.Amber else ShellColors.TextLo)
            }
            ShellyTextButton(close) { Text("Done", fontWeight = FontWeight.SemiBold) }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(start = PageGutter, end = PageGutter, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ShellySection {
                GroupRow("New folder", null, ShellIcons.CreateNewFolder, tint = ShellColors.Sky) { close(); newFolder() }
                GroupDivider()
                GroupRow("New file", null, ShellIcons.Description, tint = ShellColors.Lilac) { close(); newFile() }
                GroupDivider()
                GroupRow("Upload folder", "Send a folder from this phone", ShellIcons.FileUpload,
                    tint = ShellColors.Online) { close(); uploadFolder() }
                if (canSelect) {
                    GroupDivider()
                    GroupRow("Select files", "Download, copy, move or delete several", ShellIcons.SelectAll) { close(); select() }
                }
            }
            if (favorites.isNotEmpty() || recent.isNotEmpty()) ShellySection(title = "Go to") {
                (favorites.map { it to true } + recent.map { it to false }).forEachIndexed { index, (path, favorite) ->
                    if (index > 0) GroupDivider()
                    ShellyListRow(path.trimEnd('/').substringAfterLast('/').ifEmpty { "/" }, path,
                        Modifier.clickable(onClickLabel = "Open folder") { go(path) },
                        padding = PaddingValues(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), lineLimit = 1,
                        leading = {
                            IconTile(if (favorite) ShellIcons.Folder else ShellIcons.History,
                                if (favorite) ShellColors.Amber else ShellColors.Offline, 32.dp)
                        }) {
                        if (favorite) ShellyIconButton({ toggleFavorite(path) }) {
                            ShellIcon(ShellIcons.Star, "Remove $path from favorites", Modifier.size(20.dp), tint = ShellColors.Amber)
                        }
                    }
                }
            }
            ShellySection(title = "Terminal") {
                SwitchRow("Follow terminal folder",
                    "Open Files in the terminal’s current folder. Your shell must report its folder (OSC 7).",
                    follow, { enabled ->
                        runCatching { storage.note("follow." + loc.hostId, if (enabled) "yes" else "") }
                            .onSuccess { follow = enabled }
                            .onFailure { close(); vm.showError("Could not save folder preference.") }
                    }, icon = ShellIcons.Terminal)
            }
        }
    }
}

/** Asks for whatever [action] still needs, then hands back the folder or mode to use. */
@Composable
internal fun BatchPrompt(
    action: BatchAction, loc: SftpLocation, files: List<RemoteFile>, recent: List<String>,
    dismiss: () -> Unit, accept: (String) -> Unit,
) {
    val count = countLabel(files.size, "item")
    var field by rememberSaveable(action, stateSaver = TextFieldValue.Saver) {
        val start = if (action == BatchAction.Permissions) "" else loc.folder.trimEnd('/') + "/"
        mutableStateOf(TextFieldValue(start, TextRange(start.length)))
    }
    val target = field.text
    val focus = remember { FocusRequester() }
    val cancel: @Composable () -> Unit = { ShellyTextButton(dismiss) { Text("Cancel") } }
    when (action) {
        BatchAction.Delete -> ShellyAlert(presentation = Presentation.Destructive, onDismissRequest = dismiss,
            title = { Text("Delete $count?") },
            text = {
                Text("${summarize(files.map { it.name })}\n\nThis is permanent." +
                    if (files.any { it.isDir }) " Folders are deleted with everything inside them." else "")
            },
            confirmButton = { ShellyTextButton({ accept("") }) { Text("Delete") } }, dismissButton = cancel)
        BatchAction.Permissions -> {
            val meaning = describeMode(target)
            ShellyAlert(presentation = Presentation.Form, onDismissRequest = dismiss,
                title = { Text("Permissions for $count") },
                text = {
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    ShellyField(field, { if (it.text.length <= 3 && it.text.all { digit -> digit in '0'..'7' }) field = it },
                        Modifier.fillMaxWidth().focusRequester(focus),
                        label = { Text("Mode, such as 644") }, singleLine = true, isError = false, shape = ControlShape,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = Mono),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = { Text(meaning ?: "Three digits: owner, group, everyone else.") })
                },
                confirmButton = { ShellyTextButton({ accept(target) }, enabled = meaning != null) { Text("Apply") } },
                dismissButton = cancel)
        }
        BatchAction.Copy, BatchAction.Move -> {
            val problem = destinationProblem(target, loc, files)
            val untouched = cleanFolder(target) == cleanFolder(loc.folder)
            val shortcuts = remember(loc.hostId) {
                (favoriteFolders(loc.hostId) + recent).distinct().filter { it != loc.folder }.take(6)
            }
            ShellyAlert(presentation = Presentation.Form, onDismissRequest = dismiss,
                title = { Text("${action.label} $count") },
                text = {
                    Column {
                        LaunchedEffect(Unit) { focus.requestFocus() }
                        ShellyField(field, { field = it }, Modifier.fillMaxWidth().focusRequester(focus),
                            label = { Text("To folder") }, singleLine = true, shape = ControlShape,
                            isError = !problem.isNullOrEmpty() && !untouched,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = Mono),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                            supportingText = { Text(problem?.ifEmpty { null } ?: "Existing files are never replaced.") })
                        for (path in shortcuts) ShellyListRow(path, null,
                            Modifier.clip(ControlShape).clickable(onClickLabel = "Use this folder") { field = TextFieldValue(path, TextRange(path.length)) },
                            padding = PaddingValues(horizontal = 4.dp, vertical = 4.dp), monospaceTitle = true, lineLimit = 1,
                            leading = { ShellIcon(ShellIcons.Folder, null, Modifier.size(20.dp), tint = ShellColors.Amber) })
                    }
                },
                confirmButton = { ShellyTextButton({ accept(target) }, enabled = problem == null) { Text(action.label) } },
                dismissButton = cancel)
        }
    }
}
