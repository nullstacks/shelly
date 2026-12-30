package com.shelly.app.ui.sftp

import com.shelly.app.ui.design.*

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.flow.first
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelly.app.data.RemoteFile
import com.shelly.app.data.readableSize
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class FileOrder(val title: String, val comparator: Comparator<RemoteFile>) {
    Name("Name (A–Z)", compareBy { it.name.lowercase() }),
    NameDescending("Name (Z–A)", compareByDescending { it.name.lowercase() }),
    Size("Largest first", compareByDescending<RemoteFile> { if (it.isDir) 0L else it.sizeBytes }
        .thenBy { it.name.lowercase() }),
    Newest("Newest first", compareByDescending<RemoteFile> { it.modifiedAt }.thenBy { it.name.lowercase() }),
    Oldest("Oldest first", compareBy<RemoteFile> { it.modifiedAt }.thenBy { it.name.lowercase() }),
}

/** Limits the listing to entries modified recently. Applies to folders too, like a desktop "Date modified" filter. */
internal enum class ModifiedWindow(val title: String, val chip: String, val millis: Long) {
    Any("Any time", "", 0),
    Day("Last 24 hours", "Modified in the last 24 hours", 24 * 3_600_000L),
    Week("Last 7 days", "Modified in the last 7 days", 7 * 24 * 3_600_000L),
    Month("Last 30 days", "Modified in the last 30 days", 30 * 24 * 3_600_000L),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SftpScreen(
    vm: SftpViewModel, onSelect: (String) -> Unit, onTerminal: (String) -> Unit,
    assistant:com.shelly.app.ui.ai.AssistantViewModel?=null,
    shellHere:(SftpLocation)->Unit={}, embeddedDock: Boolean = false, onHosts: () -> Unit, onMinimize: () -> Unit, onBack: () -> Unit,
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val localEnabled = com.shelly.app.di.ServiceLocator.repo.settings.collectAsStateWithLifecycle().value.workspace.localLinux
    val hosts = com.shelly.app.ui.local.rememberShellHosts(vm.hosts.collectAsStateWithLifecycle().value, localEnabled)
    val preview by vm.preview.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    val snackbars = remember { SnackbarHostState() }
    var uploadTarget by rememberSaveable { mutableStateOf<List<String>?>(null) }
    // Host, folder, file name, and size: the file picker result arrives after a possible configuration change.
    var downloadTarget by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var newFolder by rememberSaveable(s.hostId, s.path) { mutableStateOf<String?>(null) }
    var toolsOpen by remember(s.hostId, s.path) { mutableStateOf(false) }
    var newFile by rememberSaveable(s.hostId, s.path) { mutableStateOf<String?>(null) }
    var selecting by rememberSaveable(s.hostId, s.path) { mutableStateOf(false) }
    // Names survive a refresh and the system folder picker. Entries that disappear simply stop matching.
    var picked by rememberSaveable(s.hostId, s.path) { mutableStateOf(listOf<String>()) }
    val chosen = remember(s.files, picked) { val names = picked.toSet(); s.files.filter { it.name in names } }
    var batch by rememberSaveable(s.hostId, s.path) { mutableStateOf<BatchAction?>(null) }
    val stopSelecting = { selecting = false; picked = emptyList() }
    val toggle = { file: RemoteFile -> picked = if (file.name in picked) picked - file.name else picked + file.name }
    // Host and folder, then any names to download.
    var folderTarget by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var filter by vm::filter
    var searching by vm::searching
    var gridView by vm::gridView
    var order by vm::order
    var showHidden by vm::showHidden
    var window by vm::window
    var actionsFor by remember(s.hostId, s.path) { mutableStateOf<RemoteFile?>(null) }
    var renaming by remember(s.hostId, s.path) { mutableStateOf<RemoteFile?>(null) }
    var deleting by remember(s.hostId, s.path) { mutableStateOf<RemoteFile?>(null) }
    val focus = LocalFocusManager.current
    val sortedFiles = remember(s.files, order) {
        if (order == FileOrder.Name) s.files
        else s.files.sortedWith(compareByDescending(RemoteFile::isDir).then(order.comparator))
    }
    val visibleFiles = remember(sortedFiles, filter, showHidden, window) {
        val query = filter.trim()
        val since = if (window == ModifiedWindow.Any) 0L else System.currentTimeMillis() - window.millis
        sortedFiles.filter {
            (showHidden || !it.hidden) && (query.isEmpty() || it.name.contains(query, ignoreCase = true)) &&
                (since == 0L || it.modifiedAt >= since)
        }
    }
    val hiddenCount = remember(s.files, showHidden) { if (showHidden) 0 else s.files.count(RemoteFile::hidden) }
    val upload = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = uploadTarget
        uploadTarget = null
        if (uri != null && target != null) {
            val location = SftpLocation(target[0], target[1])
            if(com.shelly.app.di.ServiceLocator.repo is com.shelly.app.data.DeviceShellRepository){
                val name=resolver.documentName(uri)
                Transfers.add(name, TransferKind.Upload) {
                    com.shelly.app.data.device.upload(location.hostId,location.folder,location.child(name),{checkNotNull(resolver.openInputStream(uri))},com.shelly.app.di.ServiceLocator.hostTrust::confirm,progress(resolver.documentSize(uri)?:0L)).getOrThrow()
                    vm.refresh()
                }
            }else vm.upload(
                location,
                name = { resolver.documentName(uri) },
                size = { resolver.documentSize(uri) },
                source = { checkNotNull(resolver.openInputStream(uri)) { "Could not open the selected file." } },
            )
        }
    }
    val download = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val target = downloadTarget
        downloadTarget = null
        if (uri != null && target != null) {
            if(com.shelly.app.di.ServiceLocator.repo is com.shelly.app.data.DeviceShellRepository){
                Transfers.add(target[2], TransferKind.Download) {
                    com.shelly.app.data.device.download(target[0],SftpLocation(target[0],target[1]).child(target[2]),{checkNotNull(resolver.openOutputStream(uri,"wt"))},com.shelly.app.di.ServiceLocator.hostTrust::confirm,progress(target[3].toLong()))
                }
            }else vm.download(SftpLocation(target[0], target[1]), RemoteFile(target[2], isDir = false, sizeBytes = target[3].toLong()),
                destination = { checkNotNull(resolver.openOutputStream(uri, "wt")) { "Could not open the download destination." } },
                cleanup = { DocumentsContract.deleteDocument(resolver, uri) },
            )
        }
    }
    val uploadFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val target = folderTarget
        folderTarget = null
        if (uri != null && target != null) {
            val to = SftpLocation(target[0], target[1])
            Transfers.add("Upload to ${to.folder}", TransferKind.Upload) {
                withContext(Dispatchers.IO) { this@add.sendTree(resolver, root(uri), to) }
                vm.refresh()
            }
        }
    }
    val downloadFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val target = folderTarget
        folderTarget = null
        val from = target?.let { SftpLocation(it[0], it[1]) }
        if (uri != null && from != null && from == vm.location) {
            val names = target.drop(2).toSet()
            val files = vm.state.value.files.filter { it.name in names }
            if (files.isNotEmpty()) {
                stopSelecting()
                Transfers.add(files.singleOrNull()?.name ?: "${files.size} items", TransferKind.Download) {
                    withContext(Dispatchers.IO) { this@add.fetchTree(resolver, root(uri), from, files) }
                }
            }
        }
    }
    fun pickFolder(launcher: androidx.activity.result.ActivityResultLauncher<Uri?>, target: List<String>) {
        folderTarget = target
        try {
            launcher.launch(null)
        } catch (_: ActivityNotFoundException) {
            folderTarget = null
            vm.showError("Android could not open a folder picker.")
        }
    }
    val busy = s.operation != null
    val location = vm.location
    // Only a pull shows the refresh indicator; other folder loads use the inline progress card.
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(busy) { if (!busy) pulled = false }
    val closeSearch = {
        searching = false
        filter = ""
        focus.clearFocus()
    }
    BackHandler(enabled = searching || (!busy && s.path.isNotEmpty() && (filter.isNotEmpty() || s.path != "/"))) {
        when {
            searching -> closeSearch()
            filter.isNotEmpty() -> filter = ""
            else -> vm.up()
        }
    }
    BackHandler(selecting) { stopSelecting() }
    val listState = vm.folderScroll
    // A completed transfer can also drop an older item, keeping the queue size constant.
    val newest = Transfers.items.lastOrNull()
    var previous by remember(vm) { mutableStateOf(newest) }
    LaunchedEffect(vm, newest) {
        val added = newest != null && previous !== newest && (previous == null || Transfers.items.contains(previous))
        previous = newest
        if (added && preview == null && listState.firstVisibleItemIndex > 0) {
            val result = snackbars.showSnackbar("Transfer queued", "View", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed && vm.folderScroll === listState) listState.scrollToItem(0)
        }
    }
    val fabExpanded by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    val crumbState = rememberLazyListState()
    val crumbCount = s.path.split('/').count(String::isNotEmpty)
    // Keep the current folder in view when the path is deeper than the breadcrumb is wide.
    LaunchedEffect(s.path) { if (crumbCount > 0) crumbState.scrollToItem(crumbCount) }

    fun startDownload(file: RemoteFile) {
        val here = location ?: return
        downloadTarget = listOf(here.hostId, here.folder, file.name, file.sizeBytes.toString())
        try {
            download.launch(file.name)
        } catch (_: ActivityNotFoundException) {
            downloadTarget = null
            vm.showError("Android could not open a file picker.")
        }
    }

    fun copyPath(file: RemoteFile) {
        val here = location ?: return
        val path = here.child(file.name)
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(file.name, path))
        scope.launch { snackbars.showSnackbar("Path copied.") }
    }

    preview?.let { current ->
        if(vm.recovered!=null) ShellyAlert(onDismissRequest={vm.recovered=null},title={Text("Recovered draft")},
            text={Text(vm.recoveryWarning)},confirmButton={ShellyTextButton(vm::restoreDraft){Text("Review draft")}},
            dismissButton={ShellyTextButton({vm.recovered=null}){Text("Later")}})
        FilePreviewScreen(current,assistant=assistant,onStash=vm::stash, onDismiss = vm::closePreview, onDownload = {
            vm.closePreview()
            startDownload(current.file)
        }, onSave = vm::saveEdit, onDismissProblem = vm::dismissSaveProblem,
            onTerminal = { onTerminal(current.location.hostId) }, onMinimize = onMinimize,
            onReload = { vm.openPreview(current.location, current.file, current.position) })
        return
    }
    ScreenScaffold(
        title = "Files",
        compact = true,
        titleContent = {
            if (selecting) {
                Text(if (chosen.isEmpty()) "Select files" else "${chosen.size} selected",
                    Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }, maxLines = 1)
            } else if (searching) {
                val searchFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { searchFocus.requestFocus() }
                ShellySearchBar(filter, { filter = it }, "Search this folder", Modifier.focusRequester(searchFocus), compact = true)
            } else if (s.hostId == null) {
                Text("Files", Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                // The folder's tools replace the redundant "Files" title; the tab strip already names the workspace.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    ShellySecondaryButton({ toolsOpen = true }, enabled = location != null && !busy,
                        contentPadding = PaddingValues(horizontal = 12.dp)) {
                        ShellIcon(ShellIcons.compact(ShellIcons.Tune), null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("File tools", maxLines = 1)
                    }
                    ShellyTextButton({ location?.let { shellHere(it) } }, enabled = location != null,
                        contentPadding = PaddingValues(horizontal = 10.dp)) {
                        ShellIcon(ShellIcons.compact(ShellIcons.Terminal), null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Shell here", maxLines = 1)
                    }
                }
            }
        },
        navigationIcon = {
            if (selecting) ShellyIconButton(stopSelecting) { ShellIcon(ShellIcons.Close, "Stop selecting") }
            else if (searching) ShellyIconButton({ closeSearch() }) { ShellIcon(ShellIcons.ArrowBack, "Close search") }
            else if (!embeddedDock) WorkspaceBack(onBack)
        },
        actions = {
            if (selecting) {
                val all = visibleFiles.isNotEmpty() && visibleFiles.all { it.name in picked }
                ShellyTextButton({
                    picked = if (all) emptyList() else (picked + visibleFiles.map { it.name }).distinct()
                }, enabled = visibleFiles.isNotEmpty()) { Text(if (all) "Clear" else "Select all") }
            } else if (s.hostId != null) {
                if (searching) {
                    FileViewOptions(gridView, { gridView = !gridView }, order, { order = it }, showHidden, { showHidden = it }, window, { window = it }, enabled = !busy)
                } else {
                    ShellyIconButton({ searching = true }, enabled = location != null) { ShellIcon(ShellIcons.Search, "Search this folder") }
                    FileViewOptions(gridView, { gridView = !gridView }, order, { order = it }, showHidden, { showHidden = it }, window, { window = it },
                        enabled = !busy && location != null)

                }
            }
        },
        snackbarHost = { ShellySnackbarHost(snackbars) },
        floatingActionButton = {
            if (location != null && !selecting) {
                ShellFab(
                    "Upload", ShellIcons.FileUpload,
                    onClick = {
                        if (!busy) {
                            uploadTarget = listOf(location.hostId, location.folder)
                            try {
                                upload.launch(arrayOf("*/*"))
                            } catch (_: ActivityNotFoundException) {
                                uploadTarget = null
                                vm.showError("Android could not open a file picker.")
                            }
                        }
                    },
                    modifier = Modifier.alpha(if (busy) .5f else 1f).semantics { if (busy) disabled() },
                    expanded = fabExpanded,
                )
            }
        },
    ) {
        PullToRefreshBox(
            isRefreshing = pulled,
            onRefresh = { if (!busy && location != null) { pulled = true; vm.refresh() } },
            modifier = Modifier.fillMaxSize(),
        ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        fun openFile(file: RemoteFile) {
            if (location == null || busy) return
            focus.clearFocus()
            vm.openEntry(location, file)
        }
        val gridColumns = ((maxWidth - PageGutter * 2 + 8.dp) / (90.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)))
            .toInt().coerceIn(1, 8)
        LaunchedEffect(vm, listState) {
            val count = snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
            val anchor = vm.takeAnchor(s.path) ?: return@LaunchedEffect
            if (visibleFiles.isNotEmpty()) {
                val index = anchor.resolve(visibleFiles, if (gridView) gridColumns else 1, count)
                listState.scrollToItem(index, anchor.offset)
            }
        }
        LazyColumn(Modifier.fillMaxSize().imePadding(), state = listState, contentPadding = PaddingValues(bottom = LocalDockInset.current + 96.dp)) {
            val shared=Transfers.shared
            if(shared!=null&&location!=null)item{
                val name=remember(shared){runCatching{resolver.documentName(shared)}.getOrDefault("shared-file")}
                ShellyTextButton({
                    Transfers.shared=null
                    Transfers.add(name, TransferKind.Upload) {
                        com.shelly.app.data.device.upload(location.hostId,location.folder,location.child(name),{checkNotNull(resolver.openInputStream(shared))},com.shelly.app.di.ServiceLocator.hostTrust::confirm,progress(resolver.documentSize(shared)?:0L)).getOrThrow()
                        vm.refresh()
                    }
                }){Text("Upload shared file $name here")}
            }
            // Always present, so a refresh cannot scroll a transfer or its error out of view.
            item(key = "activity") { FileActivity(vm) }
            if (hosts.isEmpty()) {
                item {
                    EmptyState(ShellIcons.FolderOpen, "Connect to a host",
                        "Add an SSH host to browse and transfer its files.", Modifier.padding(top = 32.dp)) {
                        Spacer(Modifier.height(24.dp))
                        PrimaryAction("Go to Hosts", ShellIcons.Dns, onHosts)
                    }
                }
            } else {
                item {
                    // Host and current folder share one compact card so the file list starts higher on the screen.
                    Surface(
                        shape = ControlShape, color = ShellColors.Surface, border = BorderStroke(1.dp, CardBorder),
                        modifier = Modifier.padding(horizontal = PageGutter).padding(top = 12.dp, bottom = 8.dp).fillMaxWidth(),
                    ) {
                        Column {
                            HostSelector(hosts, hosts.firstOrNull { it.id == s.hostId },
                                enabled = !busy, embedded = true, refresh = vm::refresh) { host ->
                                focus.clearFocus()
                                onSelect(host.id)
                            }
                            if (s.path.isNotEmpty()) {
                                HorizontalDivider(color = CardBorder)
                                val segments = s.path.split('/').filter(String::isNotEmpty)
                                val crumbPadding = PaddingValues(horizontal = 6.dp)
                                LazyRow(
                                    Modifier.fillMaxWidth().heightIn(min = 48.dp), state = crumbState,
                                    contentPadding = PaddingValues(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    item {
                                        ShellyTextButton({ focus.clearFocus(); vm.open("/") }, enabled = !busy, contentPadding = crumbPadding,
                                            modifier = Modifier.heightIn(min = 36.dp)) {
                                            ShellIcon(ShellIcons.compact(ShellIcons.Folder), "Root folder", Modifier.size(18.dp), tint = ShellColors.Sky)
                                            if (segments.isEmpty()) {
                                                Spacer(Modifier.width(6.dp))
                                                Text("/", color = ShellColors.TextHi, style = MaterialTheme.typography.labelLarge.copy(fontFamily = Mono))
                                            }
                                        }
                                    }
                                    items(segments.size) { index ->
                                        val target = "/" + segments.take(index + 1).joinToString("/")
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            ShellIcon(ShellIcons.compact(ShellIcons.KeyboardArrowRight), null, Modifier.size(16.dp), tint = ShellColors.TextLo)
                                            ShellyTextButton({ focus.clearFocus(); vm.open(target) }, enabled = !busy,
                                                contentPadding = crumbPadding, modifier = Modifier.heightIn(min = 36.dp)) {
                                                Text(segments[index], Modifier.widthIn(max = 180.dp),
                                                    color = if (index == segments.lastIndex) ShellColors.TextHi else ShellColors.Accent,
                                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = Mono))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (s.hostId == null) {
                    item {
                        EmptyState(ShellIcons.FolderOpen, "Choose a host", "Select a host above to browse and transfer its files.",
                            Modifier.padding(top = 24.dp))
                    }
                }
                s.operation?.takeUnless { pulled }?.let { operation ->
                    item {
                        if (operation == "Opening folder…" && s.path.isEmpty() && s.files.isEmpty() && !s.cancelable)
                            ShellySkeleton(operation, SkeletonKind.Files, Modifier.padding(horizontal = PageGutter))
                        else if (operation == "Checking folder…" && !s.cancelable)
                            ShellyAfterDelay { ShellyProgress(Modifier.fillMaxWidth()) }
                        else OperationProgress(operation, s.progress, s.cancelable, vm::cancelTransfer)
                    }
                }
                s.message?.let { message ->
                    item {
                        Row(Modifier.padding(horizontal = PageGutter, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusBanner(message, s.failed, Modifier.weight(1f), successPose = Pose.Files)
                            ShellyIconButton(vm::dismissMessage) { ShellIcon(ShellIcons.Close, "Dismiss message", tint = ShellColors.TextLo) }
                        }
                    }
                }
                if (s.path.isNotEmpty()) {
                    if (window != ModifiedWindow.Any) {
                        item {
                            Row(Modifier.padding(horizontal = PageGutter).padding(top = 8.dp)) {
                                InputChip(
                                    selected = true, onClick = { window = ModifiedWindow.Any },
                                    label = { Text(window.chip) },
                                    leadingIcon = { ShellIcon(ShellIcons.compact(ShellIcons.Schedule), null, Modifier.size(18.dp)) },
                                    trailingIcon = { ShellIcon(ShellIcons.compact(ShellIcons.Close), "Clear time filter", Modifier.size(18.dp)) },
                                    shape = ControlShape,
                                )
                            }
                        }
                    }
                    if (s.path != "/") {
                        item {
                            FileRow(null, "Parent folder", "..", enabled = !busy && !selecting, divider = !selecting) {
                                focus.clearFocus()
                                vm.up()
                            }
                        }
                    }
                    if (!busy && visibleFiles.isEmpty()) {
                        item {
                            when {
                                filter.isNotBlank() -> EmptyState(ShellIcons.SearchOff, "No matching files", "Try a different file or folder name.") {
                                    ShellyTextButton({ filter = "" }) { Text("Clear search") }
                                }
                                window != ModifiedWindow.Any && s.files.isNotEmpty() -> EmptyState(ShellIcons.Schedule,
                                    "Nothing modified recently", "No files or folders here were changed in the ${window.title.lowercase()}.") {
                                    ShellyTextButton({ window = ModifiedWindow.Any }) { Text("Show all files") }
                                }
                                hiddenCount > 0 -> EmptyState(ShellIcons.VisibilityOff, "Only hidden files here",
                                    "This folder has ${countLabel(hiddenCount, "hidden item")}.") {
                                    ShellyTextButton({ showHidden = true }) { Text("Show hidden files") }
                                }
                                else -> EmptyState(ShellIcons.FolderOpen, "This folder is empty", "Upload a file or create a folder here.")
                            }
                        }
                    }
                    if (gridView) {
                        items((visibleFiles.size + gridColumns - 1) / gridColumns, key = { "entry:" + visibleFiles[it * gridColumns].name }, contentType = { "file-grid" }) { row ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                repeat(gridColumns) { column ->
                                    val file = visibleFiles.getOrNull(row * gridColumns + column)
                                    if (file == null) Spacer(Modifier.weight(1f))
                                    else FileTile(file, Modifier.weight(1f), enabled = !busy && location != null,
                                        selected = if (selecting) file.name in picked else null,
                                        onSelect = { selecting = true; toggle(file) },
                                        onMore = { focus.clearFocus(); actionsFor = file }) {
                                        openFile(file)
                                    }
                                }
                            }
                        }
                    } else items(visibleFiles, key = { "entry:" + it.name }, contentType = { "remote-file" }) { file ->
                        val details = listOfNotNull(file.sizeBytes.readableSize().takeUnless { file.isDir }, file.modified, file.permissions)
                            .filter(String::isNotBlank).joinToString("  ·  ")
                        FileRow(
                            file, file.name, details, enabled = !busy && location != null,
                            onMore = { focus.clearFocus(); actionsFor = file },
                            selected = if (selecting) file.name in picked else null,
                            onSelect = { selecting = true; toggle(file) },
                        ) {
                            openFile(file)
                        }
                    }
                    if (visibleFiles.isNotEmpty()) {
                        item { FolderSummary(visibleFiles, hiddenCount) }
                    }
                }
            }
        }
        }
        }
        if (selecting && location != null) SelectionBar(
            enabled = chosen.isNotEmpty() && !busy,
            Modifier.align(Alignment.BottomCenter)
                .then(if (LocalDockInset.current == 0.dp) Modifier.navigationBarsPadding() else Modifier)
                .padding(start = PageGutter, end = PageGutter, bottom = LocalDockInset.current + 8.dp),
            download = { pickFolder(downloadFolder, listOf(location.hostId, location.folder) + chosen.map { it.name }) },
            choose = { batch = it },
        )
    }

    if (toolsOpen && location != null) FileTools(
        vm, location, canSelect = visibleFiles.isNotEmpty(), close = { toolsOpen = false },
        newFolder = { newFolder = "" }, newFile = { newFile = "" },
        uploadFolder = { pickFolder(uploadFolder, listOf(location.hostId, location.folder)) },
        select = { focus.clearFocus(); selecting = true },
    )
    batch?.let { action ->
        if (location != null && chosen.isNotEmpty()) BatchPrompt(action, location, chosen, vm.recent, { batch = null }) { target ->
            val names = chosen.map { it.name }
            batch = null
            stopSelecting()
            startBatch(action, location, names, target) { if (vm.location == location) vm.refresh() }
        }
    }
    actionsFor?.let { file ->
        FileActionsSheet(
            file,
            onSelect = { actionsFor = null; selecting = true; picked = listOf(file.name) },
            onDismiss = { actionsFor = null },
            onOpen = { actionsFor = null; location?.let { vm.openEntry(it, file) } },
            onPreview = { actionsFor = null; location?.let { vm.openEntry(it, file) } },
            onDownload = { actionsFor = null; startDownload(file) },
            onRename = { actionsFor = null; renaming = file },
            onCopyPath = { actionsFor = null; copyPath(file) },
            onDelete = { actionsFor = null; deleting = file },
        )
    }
    renaming?.let { file ->
        // Select the name without its extension, as desktop file managers do, so typing replaces just that part.
        val stem = file.name.lastIndexOf('.').takeIf { it > 0 && !file.isDir } ?: file.name.length
        var field by remember(file.name) { mutableStateOf(TextFieldValue(file.name, TextRange(0, stem))) }
        val name = field.text
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(file.name) { focusRequester.requestFocus() }
        val trimmed = name.trim()
        val invalid = trimmed.isNotEmpty() && !isRemoteEntryName(trimmed)
        val taken = trimmed != file.name && s.files.any { it.name == trimmed }
        ShellyAlert(presentation = Presentation.Form,
            onDismissRequest = { renaming = null },
            title = { Text("Rename ${if (file.isDir) "folder" else "file"}") },
            text = {
                ShellyField(
                    field, { field = it }, Modifier.fillMaxWidth().focusRequester(focusRequester),
                    label = { Text("New name") }, singleLine = true, isError = invalid || taken, shape = ControlShape,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = Mono),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                    supportingText = when {
                        invalid -> { { Text("Enter a single file or folder name.") } }
                        taken -> { { Text("Something in this folder already has that name.") } }
                        else -> null
                    },
                )
            },
            confirmButton = {
                ShellyTextButton({
                    renaming = null
                    location?.let { vm.rename(it, file, trimmed) }
                }, enabled = trimmed.isNotEmpty() && trimmed != file.name && !invalid && !taken && !busy) { Text("Rename") }
            },
            dismissButton = { ShellyTextButton({ renaming = null }) { Text("Cancel") } },
        )
    }
    deleting?.let { file ->
        ShellyAlert(presentation = Presentation.Destructive,
            onDismissRequest = { deleting = null },
            icon = { ShellIcon(ShellIcons.DeleteForever, null, tint = ShellColors.Danger) },
            title = { Text("Delete ${file.name}?") },
            text = {
                Text(if (file.isDir) "This permanently deletes the folder and everything inside it on the server."
                    else "This permanently deletes the file on the server.")
            },
            confirmButton = {
                ShellyTextButton({
                    deleting = null
                    location?.let { vm.delete(it, file) }
                }, enabled = !busy) { Text("Delete") }
            },
            dismissButton = { ShellyTextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
    newFile?.let { name ->
        val trimmed = name.trim()
        val invalid = trimmed.isNotEmpty() && !isRemoteEntryName(trimmed)
        val taken = s.files.any { it.name == trimmed }
        ShellyAlert(presentation = Presentation.Form, onDismissRequest = { newFile = null }, title = { Text("New file") },
            text = {
                val start = remember { FocusRequester() }
                LaunchedEffect(Unit) { start.requestFocus() }
                ShellTextField(name, { newFile = it }, "File name", Modifier.focusRequester(start), isError = invalid || taken,
                    supportingText = if (invalid) "Enter a single file name."
                        else if (taken) "Something in this folder already has that name." else null)
            },
            confirmButton = {
                ShellyTextButton({
                    newFile = null
                    location?.let { here ->
                        Transfers.add("Create $trimmed") {
                            com.shelly.app.data.device.upload(here.hostId, here.folder, here.child(trimmed),
                                { byteArrayOf().inputStream() }, com.shelly.app.di.ServiceLocator.hostTrust::confirm).getOrThrow()
                            vm.refresh()
                        }
                    }
                }, enabled = trimmed.isNotEmpty() && !invalid && !taken && location != null && !busy) { Text("Create") }
            },
            dismissButton = { ShellyTextButton({ newFile = null }) { Text("Cancel") } },
        )
    }
    newFolder?.let { name ->
        val trimmedName = name.trim()
        val invalid = trimmedName.isNotEmpty() && !isRemoteEntryName(trimmedName)
        ShellyAlert(presentation = Presentation.Form, onDismissRequest = { newFolder = null }, title = { Text("New folder") },
            text = {
                val start = remember { FocusRequester() }
                LaunchedEffect(Unit) { start.requestFocus() }
                ShellTextField(name, { newFolder = it }, "Folder name", Modifier.focusRequester(start), isError = invalid,
                    supportingText = if (invalid) "Enter a single folder name." else null)
            },
            confirmButton = {
                ShellyTextButton({
                    newFolder = null
                    location?.let { vm.mkdir(it, trimmedName) }
                }, enabled = trimmedName.isNotEmpty() && !invalid && location != null && !busy) { Text("Create") }
            },
            dismissButton = { ShellyTextButton({ newFolder = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SelectionBar(enabled: Boolean, modifier: Modifier, download: () -> Unit, choose: (BatchAction) -> Unit) {
    var more by remember { mutableStateOf(false) }
    Surface(modifier.widthIn(max = 480.dp).fillMaxWidth(), shape = CardShape, color = ShellColors.Surface,
        border = BorderStroke(1.dp, CardBorder), shadowElevation = 6.dp) {
        Row(Modifier.padding(4.dp)) {
            BarAction("Download", ShellIcons.FileDownload, enabled, Modifier.weight(1f), download)
            BarAction("Copy", ShellIcons.ContentCopy, enabled, Modifier.weight(1f)) { choose(BatchAction.Copy) }
            BarAction("Move", ShellIcons.ArrowForward, enabled, Modifier.weight(1f)) { choose(BatchAction.Move) }
            Box(Modifier.weight(1f)) {
                BarAction("More", ShellIcons.MoreHoriz, enabled, Modifier.fillMaxWidth()) { more = true }
                ShellyMenu(more, { more = false }) {
                    ShellyMenuItem({ Text("Permissions") }, { more = false; choose(BatchAction.Permissions) },
                        leadingIcon = { ShellIcon(ShellIcons.Key, null) })
                    ShellyMenuItem({ Text("Delete", color = ShellColors.Danger) }, { more = false; choose(BatchAction.Delete) },
                        leadingIcon = { ShellIcon(ShellIcons.DeleteOutline, null, tint = ShellColors.Danger) })
                }
            }
        }
    }
}

@Composable
private fun BarAction(label: String, icon: ImageVector, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(ControlShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 56.dp).padding(vertical = 8.dp).alpha(if (enabled) 1f else .4f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
        ShellIcon(icon, null, Modifier.size(22.dp), tint = ShellColors.Accent)
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Opens on tap and starts a selection on long press. While selecting, [selected] is not null and a tap toggles. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.fileTap(enabled: Boolean, selected: Boolean?, onSelect: (() -> Unit)?, open: () -> Unit) =
    if (selected != null && onSelect != null) toggleable(selected, enabled = enabled, role = Role.Checkbox) { onSelect() }
    else combinedClickable(enabled = enabled, onClickLabel = "Open", onClick = open,
        onLongClickLabel = if (onSelect != null) "Select" else null, onLongClick = onSelect)

@Composable
private fun OperationProgress(label: String, progress: Float?, cancelable: Boolean, onCancel: () -> Unit) {
    GlassSurface(modifier = Modifier.padding(horizontal = PageGutter, vertical = 8.dp)) {
        Column(
            Modifier.padding(start = CardInset, end = 4.dp, top = 10.dp, bottom = 14.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (progress != null) {
                    Text("${(progress * 100).toInt()}%", color = ShellColors.TextLo,
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = Mono))
                }
                if (cancelable) ShellyTextButton(onCancel) { Text("Cancel") } else Spacer(Modifier.height(40.dp))
            }
            Box(Modifier.padding(end = 12.dp)) {
                if (progress != null) {
                    ShellyProgress({ progress }, Modifier.fillMaxWidth(), trackColor = ShellColors.Raised)
                } else {
                    ShellyProgress(Modifier.fillMaxWidth(), trackColor = ShellColors.Raised)
                }
            }
        }
    }
}

@Composable
private fun FolderSummary(files: List<RemoteFile>, hiddenCount: Int) {
    val folders = files.count(RemoteFile::isDir)
    val regular = files.filterNot(RemoteFile::isDir)
    val parts = listOfNotNull(
        countLabel(folders, "folder").takeIf { folders > 0 },
        countLabel(regular.size, "file").takeIf { regular.isNotEmpty() },
        regular.sumOf(RemoteFile::sizeBytes).readableSize().takeIf { regular.isNotEmpty() },
        "$hiddenCount hidden".takeIf { hiddenCount > 0 },
    )
    Text(
        parts.joinToString("  ·  "), Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 16.dp),
        color = ShellColors.Offline, style = MaterialTheme.typography.labelMedium,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileActionsSheet(
    file: RemoteFile,
    onSelect: () -> Unit,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onPreview: () -> Unit,
    onDownload: () -> Unit,
    onRename: () -> Unit,
    onCopyPath: () -> Unit,
    onDelete: () -> Unit,
) {
    ShellySheet(onDismiss, containerColor = ShellColors.Surface) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Row(
                Modifier.padding(horizontal = PageGutter).padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap),
            ) {
                FileIcon(file, CardIcon)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val meta = listOfNotNull(file.sizeBytes.readableSize().takeUnless { file.isDir }, file.modified, file.permissions)
                        .filter(String::isNotBlank).joinToString("  ·  ")
                    if (meta.isNotEmpty()) Text(meta, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                }
            }
            HorizontalDivider(color = CardBorder)
            if (file.isDir || file.permissions.startsWith("l")) SheetAction(ShellIcons.FolderOpen, "Open", onClick = onOpen)
            else {
                SheetAction(ShellIcons.Visibility, "Preview", onClick = onPreview)
                SheetAction(ShellIcons.FileDownload, "Download", onClick = onDownload)
            }
            SheetAction(ShellIcons.SelectAll, "Select", onClick = onSelect)
            SheetAction(ShellIcons.DriveFileRenameOutline, "Rename", onClick = onRename)
            SheetAction(ShellIcons.ContentCopy, "Copy path", onClick = onCopyPath)
            SheetAction(ShellIcons.DeleteOutline, "Delete", ShellColors.Danger, onDelete)
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, tint: Color = ShellColors.TextHi, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label, color = tint) },
        leadingContent = { ShellIcon(icon, null, tint = if (tint == ShellColors.TextHi) ShellColors.TextLo else tint) },
        colors = ListItemDefaults.colors(containerColor = ShellColors.Surface),
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 4.dp),
    )
}

@Composable
private fun FileViewOptions(
    grid: Boolean,
    toggleLayout: () -> Unit,
    order: FileOrder,
    onOrder: (FileOrder) -> Unit,
    showHidden: Boolean,
    onShowHidden: (Boolean) -> Unit,
    window: ModifiedWindow,
    onWindow: (ModifiedWindow) -> Unit,
    enabled: Boolean,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
            ShellyIconButton(onClick = { menu = true }, enabled = enabled) {
                BadgedBox(badge = { if (window != ModifiedWindow.Any) Badge(containerColor = ShellColors.Accent) }) {
                    ShellIcon(ShellIcons.Sort, "View options: ${order.title}" +
                        if (window != ModifiedWindow.Any) ", ${window.title.lowercase()}" else "")
                }
            }
            ShellyMenu(menu, { menu = false }) {
                ShellyMenuItem(
                    text = { Text(if (grid) "List view" else "Grid view") },
                    onClick = { toggleLayout(); menu = false },
                )
                HorizontalDivider(color = CardBorder)
                Text("Sort by", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = ShellColors.TextLo,
                    style = MaterialTheme.typography.labelMedium)
                FileOrder.entries.forEach { option ->
                    ShellyMenuItem(
                        text = { Text(option.title) },
                        onClick = { onOrder(option); menu = false },
                        trailingIcon = { if (option == order) ShellIcon(ShellIcons.Check, "Selected") },
                    )
                }
                HorizontalDivider(color = CardBorder)
                Text("Modified", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = ShellColors.TextLo,
                    style = MaterialTheme.typography.labelMedium)
                ModifiedWindow.entries.forEach { option ->
                    ShellyMenuItem(
                        text = { Text(option.title) },
                        onClick = { onWindow(option); menu = false },
                        trailingIcon = { if (option == window) ShellIcon(ShellIcons.Check, "Selected") },
                    )
                }
                HorizontalDivider(color = CardBorder)
                ShellyMenuItem(
                    text = { Text("Show hidden files") },
                    onClick = { onShowHidden(!showHidden); menu = false },
                    leadingIcon = { ShellIcon(if (showHidden) ShellIcons.Visibility else ShellIcons.VisibilityOff, null) },
                    trailingIcon = { ShellyCheck(showHidden, onCheckedChange = null) },
                )
            }
        }
}

internal fun countLabel(count: Int, noun: String) = "$count $noun" + if (count == 1) "" else "s"

internal fun ContentResolver.documentName(uri: Uri): String {
    val name = query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    return checkNotNull(name) { "Could not read the selected file name." }
}

internal fun ContentResolver.documentSize(uri: Uri): Long? =
    runCatching {
        query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
        }
    }.getOrNull()

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    file: RemoteFile?, name: String, meta: String,
    enabled: Boolean, onMore: (() -> Unit)? = null, selected: Boolean? = null, onSelect: (() -> Unit)? = null,
    divider: Boolean = selected == null, onClick: () -> Unit,
) {
    // Icons line up with the host card. Spacing is the same in both modes, so rows stay under the finger.
    Column(Modifier.padding(horizontal = PageGutter).padding(top = 2.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clip(ControlShape)
                .background(if (selected == true) ShellColors.AccentSurface else Color.Transparent)
                .fileTap(enabled, selected, onSelect, onClick)
                .alpha(if (file == null && !divider) .4f else 1f)
                .heightIn(min = 68.dp).padding(start = CardInset, top = 10.dp, bottom = 10.dp,
                    end = if (selected != null) CardInset else if (onMore != null) 4.dp else CardInset),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap),
        ) {
            if (file == null) IconTile(ShellIcons.ArrowUpward, ShellColors.TextLo, 40.dp) else FileIcon(file)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (selected != null) {
                ShellyCheck(selected, null)
            } else if (onMore != null) {
                ShellyIconButton(onMore, enabled = enabled) { ShellIcon(ShellIcons.MoreVert, "More actions for $name", tint = ShellColors.TextLo) }
            } else {
                ShellIcon(ShellIcons.KeyboardArrowRight, null, Modifier.size(20.dp), tint = ShellColors.TextLo)
            }
        }
        HorizontalDivider(Modifier.padding(start = CardInset + CardIcon + ItemGap, top = 2.dp), color = if (divider) CardBorder else Color.Transparent)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileTile(
    file: RemoteFile, modifier: Modifier, enabled: Boolean, selected: Boolean?,
    onSelect: () -> Unit, onMore: () -> Unit, open: () -> Unit,
) {
    Surface(modifier, shape = CardShape, color = if (selected == true) ShellColors.AccentSurface else ShellColors.Surface,
        contentColor = ShellColors.TextHi) {
        Box(Modifier.fileTap(enabled, selected, onSelect, open)) {
            Column(Modifier.fillMaxWidth().padding(start = 5.dp, end = 5.dp, top = 25.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                FileIcon(file, 36.dp)
                Spacer(Modifier.height(4.dp))
                Text(file.name, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 16.sp),
                    minLines = 2, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    overflow = TextOverflow.Ellipsis)
            }
            if (selected != null) ShellyCheck(selected, null, Modifier.align(Alignment.TopEnd).padding(6.dp))
            else ShellyIconButton(onMore, Modifier.align(Alignment.TopEnd).size(36.dp), enabled = enabled) {
                ShellIcon(ShellIcons.MoreHoriz, "More actions for ${file.name}",
                    Modifier.offset(y = (-3).dp).size(19.dp), tint = ShellColors.TextLo)
            }
        }
    }
}
