package com.shelly.app.ui.sftp

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.shelly.app.data.RemoteFile
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.rounded.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shelly.app.data.readableSize
import com.shelly.app.di.ServiceLocator
import com.shelly.app.di.vmFactory
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

private enum class FileOrder(val title: String, val comparator: Comparator<RemoteFile>) {
    Name("Name (A–Z)", compareBy { it.name.lowercase() }),
    NameDescending("Name (Z–A)", compareByDescending { it.name.lowercase() }),
    Size("Largest first", compareByDescending<RemoteFile> { if (it.isDir) 0L else it.sizeBytes }
        .thenBy { it.name.lowercase() }),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SftpScreen(onHosts: () -> Unit, onBack: () -> Unit) {
    val vm: SftpViewModel = viewModel(factory = vmFactory { SftpViewModel(ServiceLocator.repo, ServiceLocator.hostTrust::confirm) })
    val s by vm.state.collectAsStateWithLifecycle()
    val hosts by vm.hosts.collectAsStateWithLifecycle()
    var hostMenu by remember { mutableStateOf(false) }
    val resolver = LocalContext.current.contentResolver
    var uploadTarget by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var downloadTarget by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var newFolder by rememberSaveable(s.hostId, s.path) { mutableStateOf<String?>(null) }
    var filter by rememberSaveable(s.hostId, s.path) { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf(FileOrder.Name) }
    val focus = LocalFocusManager.current
    val sortedFiles = remember(s.files, order) {
        if (order == FileOrder.Name) s.files
        else s.files.sortedWith(compareByDescending(RemoteFile::isDir).then(order.comparator))
    }
    val visibleFiles = remember(sortedFiles, filter) {
        val query = filter.trim()
        if (query.isEmpty()) sortedFiles else sortedFiles.filter { it.name.contains(query, ignoreCase = true) }
    }
    val upload = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = uploadTarget
        uploadTarget = null
        if (uri != null && target != null) {
            val location = SftpLocation(target[0], target[1])
            vm.upload(location, source = {
                checkNotNull(resolver.openInputStream(uri)) { "Could not open the selected file." }
            }, name = { resolver.documentName(uri) })
        }
    }
    val download = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val target = downloadTarget
        downloadTarget = null
        if (uri != null && target != null) {
            vm.download(SftpLocation(target[0], target[1]), target[2],
                destination = { checkNotNull(resolver.openOutputStream(uri, "wt")) { "Could not open the download destination." } },
                cleanup = { DocumentsContract.deleteDocument(resolver, uri) },
            )
        }
    }
    val busy = s.operation != null
    val location = vm.location
    BackHandler(enabled = !busy && s.path.isNotEmpty() && (filter.isNotEmpty() || s.path != "/")) {
        if (filter.isNotEmpty()) filter = "" else vm.up()
    }
    val listState = key(s.hostId, s.path) { rememberLazyListState() }
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    val crumbState = rememberLazyListState()
    val crumbCount = s.path.split('/').count(String::isNotEmpty)
    // Keep the current folder in view when the path is deeper than the breadcrumb is wide.
    LaunchedEffect(s.path) { if (crumbCount > 0) crumbState.scrollToItem(crumbCount) }

    ScreenScaffold(
        title = "Files",
        compact = true,
        navigationIcon = { WorkspaceBack(onBack) },
        actions = {
            if (s.hostId != null) {
                IconButton({ newFolder = "" }, enabled = location != null && !busy) {
                    Icon(Icons.Rounded.CreateNewFolder, "New folder")
                }
                IconButton(vm::refresh, enabled = !busy) { Icon(Icons.Rounded.Refresh, "Refresh") }
            }
        },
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
        LazyColumn(Modifier.imePadding(), state = listState, contentPadding = PaddingValues(bottom = 96.dp)) {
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
                    Box(Modifier.padding(horizontal = PageGutter).padding(top = 4.dp)) {
                        Surface(
                            onClick = { hostMenu = true }, enabled = !busy, shape = ControlShape,
                            color = ShellColors.Surface, border = BorderStroke(1.dp, ShellColors.FieldOutline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.heightIn(min = 56.dp).padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(Icons.Rounded.Dns, null, Modifier.size(20.dp), tint = ShellColors.Accent)
                                Column(Modifier.weight(1f)) {
                                    val selectedHost = hosts.firstOrNull { it.id == s.hostId }
                                    Text(selectedHost?.label ?: "Select a host", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.titleMedium)
                                    if (selectedHost != null) Text(selectedHost.endpoint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono))
                                }
                                Icon(Icons.Rounded.ExpandMore, null, Modifier.size(20.dp), tint = ShellColors.TextLo)
                            }
                        }
                        DropdownMenu(hostMenu, { hostMenu = false }) {
                            hosts.forEach { host ->
                                DropdownMenuItem(
                                    text = { Text(host.label) },
                                    onClick = { hostMenu = false; focus.clearFocus(); vm.select(host.id) },
                                    trailingIcon = {
                                        if (s.hostId == host.id) Icon(Icons.Rounded.Check, "Selected", tint = ShellColors.Accent)
                                    },
                                )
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
                if (s.path.isNotEmpty()) {
                    item {
                        val segments = s.path.split('/').filter(String::isNotEmpty)
                        LazyRow(
                            Modifier.padding(horizontal = PageGutter, vertical = 12.dp).fillMaxWidth()
                                .background(ShellColors.Surface, ControlShape).border(1.dp, CardBorder, ControlShape),
                            state = crumbState,
                            contentPadding = PaddingValues(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            item {
                                TextButton({ focus.clearFocus(); vm.open("/") }, enabled = !busy, contentPadding = PaddingValues(horizontal = 10.dp)) {
                                    Icon(Icons.Rounded.Folder, "Root folder", Modifier.size(18.dp))
                                }
                            }
                            items(segments.size) { index ->
                                val target = "/" + segments.take(index + 1).joinToString("/")
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp), tint = ShellColors.TextLo)
                                    TextButton({ focus.clearFocus(); vm.open(target) }, enabled = !busy,
                                        contentPadding = PaddingValues(horizontal = 8.dp)) {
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
                s.operation?.let { operation ->
                    item {
                        Column(Modifier.padding(horizontal = PageGutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(operation, color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                }
                s.message?.let { message ->
                    item { StatusBanner(message, s.failed, Modifier.padding(horizontal = PageGutter, vertical = 8.dp)) }
                }
                if (s.path.isNotEmpty()) {
                    if (s.files.isNotEmpty() || filter.isNotEmpty()) {
                        item {
                            FileSearch(filter, { filter = it }, order, { order = it }, enabled = !busy)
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
                            if (filter.isNotBlank()) {
                                EmptyState(Icons.Rounded.SearchOff, "No matching files", "Try a different file or folder name.") {
                                    TextButton({ filter = "" }) { Text("Clear search") }
                                }
                            } else {
                                EmptyState(Icons.Rounded.FolderOpen, "This folder is empty", "Upload a file or create a folder here.")
                            }
                        }
                    }
                    items(visibleFiles, key = RemoteFile::name, contentType = { "remote-file" }) { file ->
                        val (icon, tint) = fileVisual(file)
                        val details = listOfNotNull(file.sizeBytes.readableSize().takeUnless { file.isDir }, file.modified, file.permissions)
                            .filter(String::isNotBlank).joinToString("  ·  ")
                        FileRow(icon, file.name, details, tint, trailing = !file.isDir, enabled = !busy && location != null) {
                            if (location != null) {
                                focus.clearFocus()
                                if (file.isDir) vm.open(location.child(file.name))
                                else {
                                    downloadTarget = listOf(location.hostId, location.folder, file.name)
                                    try {
                                        download.launch(file.name)
                                    } catch (_: ActivityNotFoundException) {
                                        downloadTarget = null
                                        vm.showError("Android could not open a file picker.")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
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
private fun FileSearch(
    filter: String,
    onFilter: (String) -> Unit,
    order: FileOrder,
    onOrder: (FileOrder) -> Unit,
    enabled: Boolean,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = PageGutter).padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SearchField(filter, onFilter, "Search this folder", Modifier.weight(1f))
        Box {
            OutlinedIconButton(onClick = { menu = true }, enabled = enabled) {
                Icon(Icons.AutoMirrored.Rounded.Sort, "Sort files: ${order.title}")
            }
            DropdownMenu(menu, { menu = false }) {
                FileOrder.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.title) },
                        onClick = { onOrder(option); menu = false },
                        trailingIcon = { if (option == order) Icon(Icons.Rounded.Check, "Selected") },
                    )
                }
            }
        }
    }
}

private fun ContentResolver.documentName(uri: Uri): String {
    val name = query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    return checkNotNull(name) { "Could not read the selected file name." }
}
private fun fileVisual(f: RemoteFile): Pair<androidx.compose.ui.graphics.vector.ImageVector, androidx.compose.ui.graphics.Color> {
    if (f.isDir) return Icons.Rounded.Folder to ShellColors.Amber
    return when (f.name.substringAfterLast('.', "").lowercase()) {
        "gz", "zip", "tar", "xz", "7z" -> Icons.Rounded.FolderZip to ShellColors.Amber
        "sh", "bash", "py", "js", "ts", "json" -> Icons.Rounded.Code to ShellColors.Online
        "csv", "tsv" -> Icons.Rounded.TableChart to ShellColors.Online
        "png", "jpg", "jpeg", "webp", "gif", "svg" -> Icons.Rounded.Image to ShellColors.Lilac
        "log", "md", "txt", "pdf" -> Icons.Rounded.Description to ShellColors.Accent
        else -> Icons.Rounded.Description to ShellColors.TextLo
    }
}

@Composable
private fun FileRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, meta: String,
    tint: androidx.compose.ui.graphics.Color, trailing: Boolean = false, enabled: Boolean, onClick: () -> Unit,
) {
    Column(Modifier.padding(horizontal = PageGutter)) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = enabled, onClickLabel = if (trailing) "Download" else "Open", onClick = onClick)
                .heightIn(min = 64.dp).padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            IconTile(icon, tint, 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(if (trailing) Icons.Rounded.FileDownload else Icons.AutoMirrored.Rounded.KeyboardArrowRight, null,
                Modifier.size(20.dp), tint = ShellColors.TextLo)
        }
        HorizontalDivider(Modifier.padding(start = 58.dp), color = CardBorder)
    }
}
