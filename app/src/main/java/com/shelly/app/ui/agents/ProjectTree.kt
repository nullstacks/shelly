@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.shelly.app.ui.agents

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shelly.app.data.RemoteFile
import com.shelly.app.data.device
import com.shelly.app.data.quote
import com.shelly.app.data.agents.AgentLink
import com.shelly.app.data.agents.GitStatus
import com.shelly.app.di.ServiceLocator
import com.shelly.app.di.vmFactory
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.sftp.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal class TreeRow(val path: String, val file: RemoteFile, val depth: Int)

/** Added or removed entries may affect every ancestor of the changed path. */
internal fun foldersToRefresh(root: String, expanded: List<String>, before: GitStatus?, after: GitStatus?): List<String> {
    val visible = listOf(root) + expanded
    if (before == null || after == null || before.root != after.root || before.branch != after.branch) return visible
    val old = before.files.toSet()
    val fresh = after.files.toSet()
    val parents = mutableSetOf<String>()
    for (file in (old - fresh) + (fresh - old)) for (path in listOfNotNull(file.path, file.from)) {
        if (path.substringAfterLast('/') == ".gitignore") return visible
        var parent = root.trimEnd('/') + "/" + path
        while (parent != "/" && parent.length > root.length) {
            parent = parent.substringBeforeLast('/', "").ifEmpty { "/" }
            parents.add(parent)
        }
    }
    return visible.filter { it in parents }
}

/** Open folders in order, each followed by what it holds. */
internal fun treeRows(root: String, folders: Map<String, List<RemoteFile>>, open: Set<String>, hidden: Boolean): List<TreeRow> = buildList {
    fun add(folder: String, depth: Int) {
        for (file in folders[folder].orEmpty()) {
            if (file.hidden && !hidden) continue
            val path = folder.trimEnd('/') + "/" + file.name
            add(TreeRow(path, file, depth))
            // A link to a parent folder would never end.
            if (file.isDir && path in open && depth < 40) add(path, depth + 1)
        }
    }
    add(root, 0)
}

@Composable
internal fun ProjectTree(desk: AgentDesk, session: AgentSession, open: (String) -> Unit, afterMention: (() -> Unit)?) {
    val root = desk.git?.root ?: session.pane.folder
    val confirm = ServiceLocator.hostTrust::confirm
    val folders = remember(desk, root) { mutableStateMapOf<String, List<RemoteFile>>() }
    val expanded = remember(desk, root) { mutableStateListOf<String>() }
    val loading = remember(desk, root) { mutableStateListOf<String>() }
    val ignored = remember(desk, root) { mutableStateListOf<String>() }
    var problem by remember(root) { mutableStateOf<String?>(null) }
    var hidden by remember { mutableStateOf(true) }
    var naming by remember { mutableStateOf<Naming?>(null) }
    var deleting by remember { mutableStateOf<TreeRow?>(null) }
    var downloading by remember { mutableStateOf<TreeRow?>(null) }
    val scope = rememberCoroutineScope()
    val banner = LocalBanner.current
    val clipboard = LocalClipboardManager.current
    val resolver = LocalContext.current.contentResolver
    val isRepo = desk.git != null
    suspend fun load(path: String) {
        if (path in loading) return
        loading += path
        val cached = if (folders[path] == null) (ServiceLocator.repo as? com.shelly.app.data.DeviceShellRepository)?.snapshots?.folder(session.hostId, path) else null
        var verified = false
        if (cached != null) folders[path] = cached.files
        try {
            folders[path] = device.browse(session.hostId, path, confirm).files
            verified = true
            problem = null
            if (isRepo) {
                val lines = desk.link.run("cd ${quote(path)} && ls -A | head -n 2000 | git check-ignore --stdin 2>/dev/null; true", 15).output.lines()
                ignored.removeAll { it.substringBeforeLast('/') == path.trimEnd('/') }
                ignored += lines.filter(String::isNotBlank).map { path.trimEnd('/') + "/" + it }
            }
        } catch (failure: CancellationException) { throw failure }
        catch (failure: Exception) {
            problem = failure.message ?: "Couldn’t read this folder."
            if (!verified && folders[path] == null) expanded -= path
        } finally {
            if (!verified && cached != null) folders.remove(path)
            loading -= path
        }
    }
    var previous by remember(desk, root, desk.projectRefresh) { mutableStateOf<GitStatus?>(null) }
    LaunchedEffect(desk, root, desk.git, desk.projectRefresh) {
        val latest = desk.git
        for (path in foldersToRefresh(root, expanded.toList(), previous, latest)) load(path)
        previous = latest
    }
    fun act(folder: String, work: suspend () -> Result<*>) {
        scope.launch {
            try { work().getOrThrow() } catch (failure: CancellationException) { throw failure } catch (failure: Exception) { banner(failure.message ?: "That didn’t work.") }
            load(folder)
            desk.refreshGit()
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val row = downloading
        downloading = null
        if (uri != null && row != null) Transfers.add(row.file.name, TransferKind.Download) {
            device.download(session.hostId, row.path, { checkNotNull(resolver.openOutputStream(uri, "wt")) }, confirm, progress(row.file.sizeBytes))
        }
    }
    val changed = remember(desk.git) { desk.git?.files.orEmpty().associate { "$root/${it.path}" to it.status } }
    val touched = remember(changed) { changed.keys.flatMap { path -> generateSequence(path.substringBeforeLast('/')) { it.substringBeforeLast('/', "") }.takeWhile { it.length > root.length } }.toSet() }
    val rows by remember(desk, root, hidden) { derivedStateOf { treeRows(root, folders, expanded.toSet(), hidden) } }
    LazyColumn(Modifier.fillMaxSize()) {
        stickyHeader(key = "root") {
            Column(Modifier.background(ShellColors.Surface)) {
                Row(Modifier.fillMaxWidth().padding(start = PageGutter), verticalAlignment = Alignment.CenterVertically) {
                    Text(inOrder(root), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.StartEllipsis, color = ShellColors.TextLo, fontFamily = Mono, style = MaterialTheme.typography.bodySmall)
                    ShellyIconButton({ hidden = !hidden }) { ShellIcon(if (hidden) ShellIcons.Visibility else ShellIcons.VisibilityOff, if (hidden) "Hide hidden files" else "Show hidden files", Modifier.size(20.dp)) }
                    if (root in loading && folders[root] != null) ShellyProgress(Modifier.size(16.dp))
                    AddMenu("this project") { naming = Naming(root, null, it) }
                }
                HorizontalDivider(color = CardBorder)
            }
        }
        problem?.let { item { StatusBanner(it, true, Modifier.padding(PageGutter)) } }
        if (folders[root] == null && problem == null) item { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { ShellyProgress(Modifier.size(28.dp)) } }
        else if (rows.isEmpty() && problem == null) item { WorkspaceEmpty(ShellIcons.FolderOpen, "Empty folder", "Files the agent creates appear here.") }
        items(rows, key = { it.path }) { row ->
            var menu by remember { mutableStateOf(false) }
            val status = changed[row.path]
            val isOpen = row.path in expanded
            val checking = row.path.substringBeforeLast('/').ifEmpty { "/" } in loading
            Box {
                Row(Modifier.fillMaxWidth().combinedClickable(enabled = !checking, onClickLabel = if (!row.file.isDir) "Open" else if (isOpen) "Close folder" else "Open folder", onLongClickLabel = "File options", onLongClick = { menu = true }) {
                    if (!row.file.isDir) open(row.path)
                    else if (isOpen) expanded -= row.path
                    else { expanded += row.path; scope.launch { load(row.path) } }
                }.heightIn(min = 48.dp).padding(start = 10.dp + 20.dp * minOf(row.depth, 9), end = PageGutter)
                    .alpha(if (row.file.hidden || row.path in ignored) .55f else 1f)
                    .semantics { if (row.file.isDir) stateDescription = if (isOpen) "Open" else "Closed" },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (row.path in loading && folders[row.path] == null) ShellyProgress(Modifier.size(16.dp))
                    else if (row.file.isDir) ShellIcon(if (isOpen) ShellIcons.ExpandMore else ShellIcons.KeyboardArrowRight, null, Modifier.size(16.dp), ShellColors.TextLo)
                    else Spacer(Modifier.width(16.dp))
                    FileIcon(row.file, 24.dp)
                    Text(inOrder(row.file.name), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                        color = if (status != null) statusTint(status) else if (row.path in touched) ShellColors.Amber else ShellColors.TextHi)
                    if (status != null) Text(status.toString(), Modifier.semantics { stateDescription = statusName(status) }, color = statusTint(status), fontFamily = Mono, style = MaterialTheme.typography.labelMedium)
                    Text(ago(row.file.modifiedAt / 1000), color = ShellColors.TextLo, style = MaterialTheme.typography.labelSmall)
                }
                ShellyMenu(menu, { menu = false }) {
                    val short = row.path.removePrefix("$root/")
                    ShellyMenuItem({ Text("Mention in message") }, { menu = false; desk.insert("@$short "); afterMention?.invoke() }, leadingIcon = { ShellIcon(ShellIcons.ArrowForward, null) })
                    ShellyMenuItem({ Text("Copy path") }, { menu = false; clipboard.setText(AnnotatedString(row.path)); banner("Path copied") }, leadingIcon = { ShellIcon(ShellIcons.ContentCopy, null) })
                    if (row.file.isDir) {
                        ShellyMenuItem({ Text("New file") }, { menu = false; naming = Naming(row.path, null, false) }, leadingIcon = { ShellIcon(ShellIcons.Description, null) })
                        ShellyMenuItem({ Text("New folder") }, { menu = false; naming = Naming(row.path, null, true) }, leadingIcon = { ShellIcon(ShellIcons.CreateNewFolder, null) })
                    } else ShellyMenuItem({ Text("Download") }, { menu = false; downloading = row; save.launch(row.file.name) }, leadingIcon = { ShellIcon(ShellIcons.FileDownload, null) })
                    ShellyMenuItem({ Text("Rename") }, { menu = false; naming = Naming(row.path.substringBeforeLast('/').ifEmpty { "/" }, row.file.name, row.file.isDir) }, leadingIcon = { ShellIcon(ShellIcons.DriveFileRenameOutline, null) })
                    ShellyMenuItem({ Text("Delete", color = ShellColors.Danger) }, { menu = false; deleting = row }, leadingIcon = { ShellIcon(ShellIcons.Delete, null, tint = ShellColors.Danger) })
                }
            }
        }
        item { Spacer(Modifier.height(FloatingTabsSpace)) }
    }
    naming?.let { task ->
        var name by remember(task) { mutableStateOf(task.from.orEmpty()) }
        val taken = folders[task.folder].orEmpty().any { it.name == name && name != task.from }
        ShellyAlert({ naming = null }, title = { Text(if (task.from != null) "Rename ${task.from}" else if (task.isFolder) "New folder" else "New file") },
            text = { ShellyField(name, { name = it }, label = { Text("Name") }, singleLine = true, isError = taken, supportingText = if (taken) ({ Text("This name is already used here.") }) else null) },
            confirmButton = { ShellyTextButton({
                naming = null
                val target = task.folder.trimEnd('/') + "/" + name
                act(task.folder) {
                    when {
                        task.from != null -> device.rename(session.hostId, task.folder, task.folder.trimEnd('/') + "/" + task.from, target, confirm)
                        task.isFolder -> device.mkdir(session.hostId, task.folder, target, confirm)
                        else -> device.upload(session.hostId, task.folder, target, { ByteArray(0).inputStream() }, confirm)
                    }
                }
                if (task.folder != root && task.folder !in expanded) expanded += task.folder
            }, enabled = isRemoteEntryName(name) && !taken && name != task.from) { Text(if (task.from != null) "Rename" else "Create") } },
            dismissButton = { ShellyTextButton({ naming = null }) { Text("Cancel") } }, presentation = Presentation.Form)
    }
    deleting?.let { row ->
        ShellyConfirmation("Delete ${row.file.name}?", if (row.file.isDir) "This deletes the folder and everything in it. This can’t be undone." else "This can’t be undone.",
            { deleting = null }, "Delete", Presentation.Destructive) {
            val folder = row.path.substringBeforeLast('/').ifEmpty { "/" }
            act(folder) { device.delete(session.hostId, folder, row.path, confirm) }
        }
    }
}

private class Naming(val folder: String, val from: String?, val isFolder: Boolean)

@Composable
private fun AddMenu(where: String, choose: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ShellyIconButton({ open = true }) { ShellIcon(ShellIcons.Add, "Add to $where") }
        ShellyMenu(open, { open = false }) {
            ShellyMenuItem({ Text("New file") }, { open = false; choose(false) }, leadingIcon = { ShellIcon(ShellIcons.Description, null) })
            ShellyMenuItem({ Text("New folder") }, { open = false; choose(true) }, leadingIcon = { ShellIcon(ShellIcons.CreateNewFolder, null) })
        }
    }
}

/** The same viewer and editor Files uses, with its own open file. */
@Composable
internal fun rememberAgentFiles(hostId: String): SftpViewModel =
    viewModel(key = "agent-files-$hostId", factory = vmFactory { SftpViewModel(ServiceLocator.repo, ServiceLocator.hostTrust::confirm) })

@Composable
internal fun AgentFile(vm: SftpViewModel, link: AgentLink, session: AgentSession, path: String, close: () -> Unit) {
    val current by vm.preview.collectAsStateWithLifecycle()
    val location = SftpLocation(session.hostId, path.substringBeforeLast('/').ifEmpty { "/" })
    LaunchedEffect(path) {
        ServiceLocator.repo.host(session.hostId)?.let { vm.start(it, location.folder) }
        val size = try { link.run("[ -f ${quote(path)} ] && wc -c < ${quote(path)}", 5).output.trim().toLongOrNull() } catch (_: Exception) { currentCoroutineContext().ensureActive(); null }
        vm.openPreview(location, RemoteFile(path.substringAfterLast('/'), false, sizeBytes = size ?: 0))
        vm.preview.first { it == null }
        close()
    }
    val resolver = LocalContext.current.contentResolver
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) Transfers.add(path.substringAfterLast('/'), TransferKind.Download) {
            device.download(session.hostId, path, { checkNotNull(resolver.openOutputStream(uri, "wt")) }, ServiceLocator.hostTrust::confirm, progress(0))
        }
    }
    val preview = current ?: return
    Dialog(vm::closePreview, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        DialogBars()
        Surface(Modifier.fillMaxSize(), color = ShellColors.Ink) {
            BannerHost {
                FilePreviewScreen(preview, vm::closePreview, { save.launch(preview.file.name) }, vm::saveEdit, vm::dismissSaveProblem,
                    vm::closePreview, vm::closePreview, { vm.openPreview(preview.location, preview.file, preview.position) }, onStash = vm::stash)
            }
        }
    }
}
