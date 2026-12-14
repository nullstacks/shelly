package com.shelly.app.ui.sftp

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import kotlinx.coroutines.launch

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
    shellHere:(SftpLocation)->Unit={}, onHosts: () -> Unit, onMinimize: () -> Unit, onBack: () -> Unit,
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val hosts by vm.hosts.collectAsStateWithLifecycle()
    val preview by vm.preview.collectAsStateWithLifecycle()
    var hostMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    val snackbars = remember { SnackbarHostState() }
    var uploadTarget by rememberSaveable { mutableStateOf<List<String>?>(null) }
    // Host, folder, file name, and size: the file picker result arrives after a possible configuration change.
    var downloadTarget by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var newFolder by rememberSaveable(s.hostId, s.path) { mutableStateOf<String?>(null) }
    var filter by vm::filter
    var searching by vm::searching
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
                Transfers.add(name){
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
                Transfers.add(target[2]){
                    com.shelly.app.data.device.download(target[0],SftpLocation(target[0],target[1]).child(target[2]),{checkNotNull(resolver.openOutputStream(uri,"wt"))},com.shelly.app.di.ServiceLocator.hostTrust::confirm,progress(target[3].toLong()))
                }
            }else vm.download(SftpLocation(target[0], target[1]), RemoteFile(target[2], isDir = false, sizeBytes = target[3].toLong()),
                destination = { checkNotNull(resolver.openOutputStream(uri, "wt")) { "Could not open the download destination." } },
                cleanup = { DocumentsContract.deleteDocument(resolver, uri) },
            )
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
    val listState = vm.folderScroll
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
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
        if(vm.recovered!=null) AlertDialog(onDismissRequest={vm.recovered=null},title={Text("Recovered draft")},
            text={Text(vm.recoveryWarning)},confirmButton={TextButton(vm::restoreDraft){Text("Review draft")}},
            dismissButton={TextButton({vm.recovered=null}){Text("Later")}})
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
            if (searching) {
                val searchFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) { searchFocus.requestFocus() }
                SearchField(filter, { filter = it }, "Search this folder", Modifier.focusRequester(searchFocus), compact = true)
            } else {
                Text("Files", Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        navigationIcon = {
            if (searching) IconButton({ closeSearch() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close search") }
            else WorkspaceBack(onBack)
        },
        actions = {
            if (s.hostId != null) {
                if (searching) {
                    FileViewOptions(order, { order = it }, showHidden, { showHidden = it }, window, { window = it }, enabled = !busy)
                } else {
                    IconButton({ s.hostId?.let(onTerminal) }) {
                        Icon(Icons.Rounded.Terminal, "Switch to terminal", tint = ShellColors.Accent)
                    }
                    IconButton({ searching = true }, enabled = location != null) { Icon(Icons.Rounded.Search, "Search this folder") }
                    FileViewOptions(order, { order = it }, showHidden, { showHidden = it }, window, { window = it },
                        enabled = !busy && location != null)
                    IconButton({ newFolder = "" }, enabled = location != null && !busy) {
                        Icon(Icons.Rounded.CreateNewFolder, "New folder")
                    }

                }
            }
        },
        snackbarHost = { SnackbarHost(snackbars) },
        floatingActionButton = {
            if (location != null) {
                ShellFab(
                    "Upload", Icons.Rounded.FileUpload,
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
        LazyColumn(Modifier.fillMaxSize().imePadding(), state = listState, contentPadding = PaddingValues(bottom = LocalDockInset.current + 96.dp)) {
            val shared=Transfers.shared
            if(shared!=null&&location!=null)item{
                val name=remember(shared){runCatching{resolver.documentName(shared)}.getOrDefault("shared-file")}
                TextButton({
                    Transfers.shared=null
                    Transfers.add(name){
                        com.shelly.app.data.device.upload(location.hostId,location.folder,location.child(name),{checkNotNull(resolver.openInputStream(shared))},com.shelly.app.di.ServiceLocator.hostTrust::confirm,progress(resolver.documentSize(shared)?:0L)).getOrThrow()
                        vm.refresh()
                    }
                }){Text("Upload shared file $name here")}
            }
            if(location!=null && !busy)item{FileTools(vm,location,visibleFiles){shellHere(location)}}
            if (hosts.isEmpty()) {
                item {
                    EmptyState(Icons.Rounded.FolderOpen, "Connect to a host",
                        "Add an SSH host to browse and transfer its files.", Modifier.padding(top = 32.dp)) {
                        Spacer(Modifier.height(24.dp))
                        PrimaryAction("Go to Hosts", Icons.Rounded.Dns, onHosts)
                    }
                }
            } else {
                item {
                    // Host and current folder share one compact card so the file list starts higher on the screen.
                    Surface(
                        shape = ControlShape, color = ShellColors.Surface, border = BorderStroke(1.dp, CardBorder),
                        modifier = Modifier.padding(horizontal = PageGutter).padding(top = DetailTopInset).fillMaxWidth(),
                    ) {
                        Column {
                            Box {
                                Row(
                                    Modifier.fillMaxWidth().clickable(enabled = !busy, onClickLabel = "Change host") { hostMenu = true }
                                        .heightIn(min = 48.dp).padding(start = 12.dp, end = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    val selectedHost = hosts.firstOrNull { it.id == s.hostId }
                                    if (selectedHost != null) OsAvatar(selectedHost.os, 28.dp)
                                    else Icon(Icons.Rounded.Dns, null, Modifier.size(20.dp), tint = ShellColors.Accent)
                                    Text(selectedHost?.label ?: "Select a host", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.titleSmall)
                                    if (selectedHost != null && selectedHost.endpoint != selectedHost.label) {
                                        Text(selectedHost.endpoint, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono))
                                    } else Spacer(Modifier.weight(1f))
                                    Icon(Icons.Rounded.ExpandMore, null, Modifier.size(20.dp), tint = ShellColors.TextLo)
                                    if (selectedHost != null) IconButton(vm::refresh, enabled = !busy) {
                                        Icon(Icons.Rounded.Refresh, "Refresh", Modifier.size(20.dp), tint = ShellColors.TextLo)
                                    }
                                }
                                DropdownMenu(hostMenu, { hostMenu = false }) {
                                    hosts.sortedWith(compareByDescending<com.shelly.app.data.Host> { it.favorite }.thenBy { it.label.lowercase() })
                                        .forEach { host ->
                                            DropdownMenuItem(
                                                text = { Text(host.label) },
                                                onClick = { hostMenu = false; focus.clearFocus(); onSelect(host.id) },
                                                leadingIcon = if (host.favorite) {
                                                    { Icon(Icons.Rounded.PushPin, "Pinned", Modifier.size(18.dp), tint = ShellColors.Amber) }
                                                } else null,
                                                trailingIcon = {
                                                    if (s.hostId == host.id) Icon(Icons.Rounded.Check, "Selected", tint = ShellColors.Accent)
                                                },
                                            )
                                        }
                                }
                            }
                            if (s.path.isNotEmpty()) {
                                HorizontalDivider(color = CardBorder)
                                val segments = s.path.split('/').filter(String::isNotEmpty)
                                val crumbPadding = PaddingValues(horizontal = 6.dp)
                                LazyRow(
                                    Modifier.fillMaxWidth().height(40.dp), state = crumbState,
                                    contentPadding = PaddingValues(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    item {
                                        TextButton({ focus.clearFocus(); vm.open("/") }, enabled = !busy, contentPadding = crumbPadding,
                                            modifier = Modifier.heightIn(min = 36.dp)) {
                                            Icon(Icons.Rounded.Folder, "Root folder", Modifier.size(18.dp), tint = ShellColors.Amber)
                                            if (segments.isEmpty()) {
                                                Spacer(Modifier.width(6.dp))
                                                Text("/", color = ShellColors.TextHi, style = MaterialTheme.typography.labelLarge.copy(fontFamily = Mono))
                                            }
                                        }
                                    }
                                    items(segments.size) { index ->
                                        val target = "/" + segments.take(index + 1).joinToString("/")
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp), tint = ShellColors.TextLo)
                                            TextButton({ focus.clearFocus(); vm.open(target) }, enabled = !busy,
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
                        EmptyState(Icons.Rounded.FolderOpen, "Choose a host", "Select a host above to browse and transfer its files.",
                            Modifier.padding(top = 24.dp))
                    }
                }
                s.operation?.takeUnless { pulled }?.let { operation ->
                    item { OperationProgress(operation, s.progress, s.cancelable, vm::cancelTransfer) }
                }
                s.message?.let { message ->
                    item {
                        Row(Modifier.padding(horizontal = PageGutter, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusBanner(message, s.failed, Modifier.weight(1f))
                            IconButton(vm::dismissMessage) { Icon(Icons.Rounded.Close, "Dismiss message", tint = ShellColors.TextLo) }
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
                                    leadingIcon = { Icon(Icons.Rounded.Schedule, null, Modifier.size(18.dp)) },
                                    trailingIcon = { Icon(Icons.Rounded.Close, "Clear time filter", Modifier.size(18.dp)) },
                                    shape = ControlShape,
                                )
                            }
                        }
                    }
                    if (s.path != "/") {
                        item {
                            FileRow(Icons.Rounded.ArrowUpward, "Parent folder", "..", ShellColors.TextLo, enabled = !busy) {
                                focus.clearFocus()
                                vm.up()
                            }
                        }
                    }
                    if (!busy && visibleFiles.isEmpty()) {
                        item {
                            when {
                                filter.isNotBlank() -> EmptyState(Icons.Rounded.SearchOff, "No matching files", "Try a different file or folder name.") {
                                    TextButton({ filter = "" }) { Text("Clear search") }
                                }
                                window != ModifiedWindow.Any && s.files.isNotEmpty() -> EmptyState(Icons.Rounded.Schedule,
                                    "Nothing modified recently", "No files or folders here were changed in the ${window.title.lowercase()}.") {
                                    TextButton({ window = ModifiedWindow.Any }) { Text("Show all files") }
                                }
                                hiddenCount > 0 -> EmptyState(Icons.Rounded.VisibilityOff, "Only hidden files here",
                                    "This folder has ${countLabel(hiddenCount, "hidden item")}.") {
                                    TextButton({ showHidden = true }) { Text("Show hidden files") }
                                }
                                else -> EmptyState(Icons.Rounded.FolderOpen, "This folder is empty", "Upload a file or create a folder here.")
                            }
                        }
                    }
                    items(visibleFiles, key = RemoteFile::name, contentType = { "remote-file" }) { file ->
                        val (icon, tint) = fileVisual(file)
                        val details = listOfNotNull(file.sizeBytes.readableSize().takeUnless { file.isDir }, file.modified, file.permissions)
                            .filter(String::isNotBlank).joinToString("  ·  ")
                        FileRow(
                            icon, file.name, details, tint, enabled = !busy && location != null,
                            onMore = { focus.clearFocus(); actionsFor = file },
                        ) {
                            if (location != null) {
                                focus.clearFocus()
                                if (file.isDir) vm.open(location.child(file.name)) else vm.openPreview(location, file)
                            }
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

    actionsFor?.let { file ->
        FileActionsSheet(
            file,
            onDismiss = { actionsFor = null },
            onOpen = { actionsFor = null; location?.let { vm.open(it.child(file.name)) } },
            onPreview = { actionsFor = null; location?.let { vm.openPreview(it, file) } },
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
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename ${if (file.isDir) "folder" else "file"}") },
            text = {
                OutlinedTextField(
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
                TextButton({
                    renaming = null
                    location?.let { vm.rename(it, file, trimmed) }
                }, enabled = trimmed.isNotEmpty() && trimmed != file.name && !invalid && !taken && !busy) { Text("Rename") }
            },
            dismissButton = { TextButton({ renaming = null }) { Text("Cancel") } },
        )
    }
    deleting?.let { file ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            icon = { Icon(Icons.Rounded.DeleteForever, null, tint = ShellColors.Danger) },
            title = { Text("Delete ${file.name}?") },
            text = {
                Text(if (file.isDir) "This permanently deletes the folder and everything inside it on the server."
                    else "This permanently deletes the file on the server.")
            },
            confirmButton = {
                TextButton({
                    deleting = null
                    location?.let { vm.delete(it, file) }
                }, enabled = !busy) { Text("Delete", color = ShellColors.Danger) }
            },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
    newFolder?.let { name ->
        val trimmedName = name.trim()
        val invalid = trimmedName.isNotEmpty() && !isRemoteEntryName(trimmedName)
        AlertDialog(onDismissRequest = { newFolder = null }, title = { Text("New folder") },
            text = {
                ShellTextField(name, { newFolder = it }, "Folder name", isError = invalid,
                    supportingText = if (invalid) "Enter a single folder name." else null)
            },
            confirmButton = {
                TextButton({
                    newFolder = null
                    location?.let { vm.mkdir(it, trimmedName) }
                }, enabled = trimmedName.isNotEmpty() && !invalid && location != null && !busy) { Text("Create") }
            },
            dismissButton = { TextButton({ newFolder = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun OperationProgress(label: String, progress: Float?, cancelable: Boolean, onCancel: () -> Unit) {
    SurfaceCard(Modifier.padding(horizontal = PageGutter, vertical = 8.dp)) {
        Column(
            Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 14.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (progress != null) {
                    Text("${(progress * 100).toInt()}%", color = ShellColors.TextLo,
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = Mono))
                }
                if (cancelable) TextButton(onCancel) { Text("Cancel") } else Spacer(Modifier.height(40.dp))
            }
            Box(Modifier.padding(end = 8.dp)) {
                if (progress != null) {
                    LinearProgressIndicator({ progress }, Modifier.fillMaxWidth(), trackColor = ShellColors.Raised)
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), trackColor = ShellColors.Raised)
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
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onPreview: () -> Unit,
    onDownload: () -> Unit,
    onRename: () -> Unit,
    onCopyPath: () -> Unit,
    onDelete: () -> Unit,
) {
    val (icon, tint) = fileVisual(file)
    ModalBottomSheet(onDismiss, containerColor = ShellColors.Surface) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Row(
                Modifier.padding(horizontal = PageGutter).padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                IconTile(icon, tint, 44.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val meta = listOfNotNull(file.sizeBytes.readableSize().takeUnless { file.isDir }, file.modified, file.permissions)
                        .filter(String::isNotBlank).joinToString("  ·  ")
                    if (meta.isNotEmpty()) Text(meta, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                }
            }
            HorizontalDivider(color = CardBorder)
            if (file.isDir) SheetAction(Icons.Rounded.FolderOpen, "Open", onClick = onOpen)
            else {
                SheetAction(Icons.Rounded.Visibility, "Preview", onClick = onPreview)
                SheetAction(Icons.Rounded.FileDownload, "Download", onClick = onDownload)
            }
            SheetAction(Icons.Rounded.DriveFileRenameOutline, "Rename", onClick = onRename)
            SheetAction(Icons.Rounded.ContentCopy, "Copy path", onClick = onCopyPath)
            SheetAction(Icons.Rounded.DeleteOutline, "Delete", ShellColors.Danger, onDelete)
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, tint: Color = ShellColors.TextHi, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label, color = tint) },
        leadingContent = { Icon(icon, null, tint = if (tint == ShellColors.TextHi) ShellColors.TextLo else tint) },
        colors = ListItemDefaults.colors(containerColor = ShellColors.Surface),
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 4.dp),
    )
}

@Composable
private fun FileViewOptions(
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
            IconButton(onClick = { menu = true }, enabled = enabled) {
                BadgedBox(badge = { if (window != ModifiedWindow.Any) Badge(containerColor = ShellColors.Accent) }) {
                    Icon(Icons.AutoMirrored.Rounded.Sort, "View options: ${order.title}" +
                        if (window != ModifiedWindow.Any) ", ${window.title.lowercase()}" else "")
                }
            }
            DropdownMenu(menu, { menu = false }) {
                Text("Sort by", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = ShellColors.TextLo,
                    style = MaterialTheme.typography.labelMedium)
                FileOrder.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.title) },
                        onClick = { onOrder(option); menu = false },
                        trailingIcon = { if (option == order) Icon(Icons.Rounded.Check, "Selected") },
                    )
                }
                HorizontalDivider(color = CardBorder)
                Text("Modified", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = ShellColors.TextLo,
                    style = MaterialTheme.typography.labelMedium)
                ModifiedWindow.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.title) },
                        onClick = { onWindow(option); menu = false },
                        trailingIcon = { if (option == window) Icon(Icons.Rounded.Check, "Selected") },
                    )
                }
                HorizontalDivider(color = CardBorder)
                DropdownMenuItem(
                    text = { Text("Show hidden files") },
                    onClick = { onShowHidden(!showHidden); menu = false },
                    leadingIcon = { Icon(if (showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, null) },
                    trailingIcon = { Checkbox(showHidden, onCheckedChange = null) },
                )
            }
        }
}

private fun countLabel(count: Int, noun: String) = "$count $noun" + if (count == 1) "" else "s"

private fun ContentResolver.documentName(uri: Uri): String {
    val name = query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    return checkNotNull(name) { "Could not read the selected file name." }
}

private fun ContentResolver.documentSize(uri: Uri): Long? =
    runCatching {
        query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
        }
    }.getOrNull()

private fun fileVisual(f: RemoteFile): Pair<ImageVector, Color> {
    if (f.isDir) return Icons.Rounded.Folder to ShellColors.Amber
    return when (f.name.substringAfterLast('.', "").lowercase()) {
        "gz", "zip", "tar", "xz", "7z", "bz2", "tgz", "zst", "rar" -> Icons.Rounded.FolderZip to ShellColors.Amber
        "sh", "bash", "zsh", "py", "js", "ts", "go", "rs", "rb", "kt", "java", "c", "h", "cpp", "php" -> Icons.Rounded.Code to ShellColors.Online
        "json", "yaml", "yml", "toml", "ini", "conf", "cfg", "env", "xml" -> Icons.Rounded.Tune to ShellColors.Online
        "csv", "tsv" -> Icons.Rounded.TableChart to ShellColors.Online
        "png", "jpg", "jpeg", "webp", "gif", "svg" -> Icons.Rounded.Image to ShellColors.Lilac
        "mp4", "mkv", "mov", "webm" -> Icons.Rounded.Movie to ShellColors.Lilac
        "mp3", "wav", "flac", "ogg" -> Icons.Rounded.AudioFile to ShellColors.Lilac
        "pem", "key", "pub", "crt" -> Icons.Rounded.VpnKey to ShellColors.Lilac
        "log", "md", "txt", "pdf" -> Icons.Rounded.Description to ShellColors.Sky
        else -> Icons.Rounded.Description to ShellColors.TextLo
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    icon: ImageVector, name: String, meta: String,
    tint: Color, enabled: Boolean, onMore: (() -> Unit)? = null, onClick: () -> Unit,
) {
    Column(Modifier.padding(horizontal = PageGutter)) {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(
                    enabled = enabled,
                    onClickLabel = "Open",
                    onLongClickLabel = if (onMore != null) "More actions" else null,
                    onLongClick = onMore,
                    onClick = onClick,
                )
                .heightIn(min = 64.dp).padding(start = 4.dp, top = 10.dp, bottom = 10.dp, end = if (onMore != null) 0.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            IconTile(icon, tint, 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (onMore != null) {
                IconButton(onMore, enabled = enabled) { Icon(Icons.Rounded.MoreVert, "More actions for $name", tint = ShellColors.TextLo) }
            } else {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), tint = ShellColors.TextLo)
            }
        }
        HorizontalDivider(Modifier.padding(start = 58.dp), color = CardBorder)
    }
}
