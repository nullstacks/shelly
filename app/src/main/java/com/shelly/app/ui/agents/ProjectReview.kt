@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.shelly.app.ui.agents

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.agents.*
import com.shelly.app.data.DeviceShellRepository
import com.shelly.app.data.RemoteSnapshots
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.sftp.Syntax
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Lines picked in one file, by position in its diff. */
internal data class LinePick(val key: String, val path: String, val from: Int, val to: Int) {
    val range get() = minOf(from, to)..maxOf(from, to)
}

/** "sign-in.ts:40–43" with the code under it, ready to go above a message. */
internal fun quoteLines(pick: LinePick, lines: List<CodeLine>): AgentDesk.Quote {
    val chosen = lines.slice(pick.range.first.coerceAtLeast(0)..pick.range.last.coerceAtMost(lines.lastIndex)).filter { it.kind != '…' }
    val numbers = chosen.mapNotNull { it.new ?: it.old }
    val where = when (numbers.size) { 0 -> ""; 1 -> ":${numbers[0]}"; else -> ":${numbers.min()}–${numbers.max()}" }
    // The full path tells the agent which file; the short one fits the chip.
    return AgentDesk.Quote(pick.path + where, "```\n" + chosen.joinToString("\n") { (if (it.kind == ' ') "  " else "${it.kind} ") + it.text } + "\n```")
}

private class LoadedDiff(val changes: FileChanges?, val problem: String?)

@Composable
internal fun ProjectReview(desk: AgentDesk, session: AgentSession, page: Int, select: (Int) -> Unit, close: () -> Unit, modifier: Modifier, sheet: Boolean) {
    val files = rememberAgentFiles(session.hostId)
    var opened by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(desk, session.pane.folder) { desk.showProject(session.pane.folder) }
    val open: (String) -> Unit = { path -> opened = path }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            ShellyIconButton(close) { ShellIcon(ShellIcons.Close, "Close project") }
            Column(Modifier.weight(1f)) {
                Text(session.pane.project, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                desk.git?.let { git ->
                    Text(listOfNotNull(git.branch, "↑${git.ahead}".takeIf { git.ahead > 0 }, "↓${git.behind}".takeIf { git.behind > 0 }).joinToString("  "),
                        color = ShellColors.TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
            }
            ShellyIconButton({ desk.reloadProject(session.pane.folder) }) { ShellIcon(ShellIcons.Refresh, "Refresh") }
        }
        Box(Modifier.weight(1f)) {
            when (page) {
                0 -> ProjectTree(desk, session, open, close.takeIf { sheet })
                1 -> Changes(desk, open, close.takeIf { sheet })
                else -> History(desk, open, close.takeIf { sheet })
            }
        }
        Box(Modifier.padding(horizontal = PageGutter, vertical = 10.dp)) { ShellySegments(listOf("Browse", "Changes", "History"), page, select = select) }
    }
    opened?.let { path -> AgentFile(files, desk.link, session, path) { opened = null; desk.refreshGit() } }
}

@Composable
private fun NoRepository(desk: AgentDesk) {
    if (desk.gitProblem != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
        WorkspaceEmpty(ShellIcons.GitBranch, "Couldn’t read the project", desk.gitProblem.orEmpty())
        ShellyTextButton({ desk.refreshGit() }) { Text("Try again") }
    } else if (!desk.gitChecked) Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { ShellyProgress(Modifier.size(28.dp)) }
    else WorkspaceEmpty(ShellIcons.GitBranch, "Not a git project", "Changes and history appear when this folder is in a git repository.")
}

@Composable
private fun Changes(desk: AgentDesk, open: (String) -> Unit, afterComment: (() -> Unit)?) {
    val git = desk.git ?: return NoRepository(desk)
    if (git.files.isEmpty()) return Column {
        WorkspaceEmpty(Pose.Home, "No changes", if (git.ahead > 0) "${git.ahead} commits are ready to push." else "Everything is committed.")
        CommitBar(desk, git)
    }
    val scope = rememberCoroutineScope()
    val banner = LocalBanner.current
    var discarding by remember { mutableStateOf<ChangedFile?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun act(work: suspend () -> String?) {
        scope.launch {
            busy = true
            val problem = try { desk.applyGit(git, work) } catch (failure: CancellationException) { throw failure } catch (failure: Exception) { failure.message ?: "Couldn’t reach the host." }
            busy = false
            problem?.let(banner)
            desk.refreshGit()
        }
    }
    DiffList(desk, git.files, load = { file, whole -> desk.repo.changes(git.root, file, if (whole) 100_000 else 3) }, open = { open(git.root + "/" + it) }, afterComment = afterComment,
        groups = true, version = git, footer = { CommitBar(desk, git) }, actions = { file, dismiss ->
            if (file.area == ChangeArea.Staged) ShellyMenuItem({ Text("Unstage") }, { dismiss(); act { desk.repo.unstage(git.root, file) } }, enabled = !busy)
            else {
                ShellyMenuItem({ Text("Stage") }, { dismiss(); act { desk.repo.stage(git.root, file) } }, enabled = !busy)
                ShellyMenuItem({ Text("Discard changes", color = ShellColors.Danger) }, { dismiss(); discarding = file }, enabled = !busy)
            }
        }, quick = { file ->
            ShellyIconButton({ act { if (file.area == ChangeArea.Staged) desk.repo.unstage(git.root, file) else desk.repo.stage(git.root, file) } }, enabled = !busy) {
                if (file.area == ChangeArea.Staged) ShellIcon(ShellIcons.Remove, "Unstage ${file.path}") else ShellIcon(ShellIcons.Add, "Stage ${file.path}")
            }
        })
    discarding?.let { file ->
        val new = file.area == ChangeArea.Untracked
        ShellyConfirmation(if (new) "Delete ${file.path}?" else "Discard changes to ${file.path}?",
            if (new) "Git has no copy of this file. This can’t be undone." else "Changes that aren’t staged or committed will be lost. This can’t be undone.",
            { discarding = null }, if (new) "Delete" else "Discard", Presentation.Destructive) { act { desk.repo.discard(git.root, file) } }
    }
}

@Composable
private fun CommitBar(desk: AgentDesk, git: GitStatus) {
    val scope = rememberCoroutineScope()
    val banner = LocalBanner.current
    var committing by remember { mutableStateOf(false) }
    var pushing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val staged = git.files.filter { it.area == ChangeArea.Staged }
    fun act(done: String, work: suspend () -> String?) {
        scope.launch {
            busy = true
            problem = try { desk.applyGit(git, work) } catch (failure: CancellationException) { throw failure } catch (failure: Exception) { failure.message ?: "Couldn’t reach the host." }
            busy = false
            if (problem == null) banner(done)
            desk.refreshGit()
        }
    }
    val canPush = git.branch != "Detached" && (git.ahead > 0 || git.upstream == null)
    problem?.let {
        SurfaceCard(Modifier.padding(PageGutter)) {
            Column(Modifier.padding(CardInset)) {
                Text("Git couldn’t finish", style = MaterialTheme.typography.titleSmall)
                Text(it, fontFamily = Mono, style = MaterialTheme.typography.bodySmall.leftToRight())
                ShellyTextButton({ problem = null }) { Text("Dismiss") }
            }
        }
    }
    if (staged.isNotEmpty() || canPush) Row(Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
        if (canPush) ShellySecondaryButton({ pushing = true }, Modifier.weight(1f), enabled = !busy) { Text(if (git.ahead > 0) "Push ${git.ahead}" else "Push branch", maxLines = 1) }
        if (staged.isNotEmpty()) ShellyButton({ committing = true }, Modifier.weight(1f), enabled = !busy) { Text(if (busy) "Working…" else "Commit ${staged.size}", maxLines = 1) }
    }
    if (committing) {
        var message by remember { mutableStateOf("") }
        ShellyAlert({ committing = false }, title = { Text("Commit ${staged.size} " + if (staged.size == 1) "file" else "files") },
            text = { ShellyField(message, { message = it.take(5_000) }, label = { Text("Message") }, minLines = 2, maxLines = 6) },
            confirmButton = { ShellyTextButton({ committing = false; act("Committed") { desk.repo.commit(git.root, message.trim()) } }, enabled = message.isNotBlank()) { Text("Commit") } },
            dismissButton = { ShellyTextButton({ committing = false }) { Text("Cancel") } }, presentation = Presentation.Form)
    }
    if (pushing) ShellyConfirmation("Push ${git.branch}?", "Sends your commits to ${git.upstream ?: "origin/${git.branch}, as a new branch"}.", { pushing = false }, "Push") {
        act("Pushed") { desk.repo.push(git.root, git.branch, git.upstream != null) }
    }
}

/** All files in one scroll. Each file's lines load when it comes into view. */
@Composable
private fun DiffList(desk: AgentDesk, files: List<ChangedFile>, load: suspend (ChangedFile, Boolean) -> FileChanges, open: (String) -> Unit, afterComment: (() -> Unit)?,
    groups: Boolean, version: Any, footer: @Composable () -> Unit = {}, actions: @Composable ColumnScope.(ChangedFile, () -> Unit) -> Unit = { _, _ -> },
    quick: @Composable (ChangedFile) -> Unit = {}, header: (LazyListScope.() -> Unit)? = null) {
    val loaded = remember(version) { mutableStateMapOf<String, LoadedDiff>() }
    val whole = remember { mutableStateMapOf<String, Boolean>() }
    val folded = remember { mutableStateMapOf<String, Boolean>() }
    var pick by remember(version) { mutableStateOf<LinePick?>(null) }
    val clipboard = LocalClipboardManager.current
    val banner = LocalBanner.current
    fun closed(file: ChangedFile) = folded[file.key] ?: (desk.viewed[file.key] == file.added * 31 + file.removed || file.added + file.removed > 600)
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f)) {
            header?.invoke(this)
            if (groups) item(key = "total") {
                Row(Modifier.padding(horizontal = PageGutter, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val count = files.map { it.path }.distinct().size
                    Text(if (count == 1) "1 file" else "$count files", color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
                    Counts(files.sumOf { it.added }, files.sumOf { it.removed })
                }
            }
            var area: ChangeArea? = null
            for (file in files) {
                if (groups && file.area != area) {
                    area = file.area
                    item(key = "area-" + file.area) { SectionLabel(file.area.label, topPadding = 4.dp, bottomPadding = 4.dp) }
                }
                stickyHeader(key = "head-" + file.key, contentType = "head") {
                    FileHeader(desk, file, closed(file), { folded[file.key] = !closed(file) }, { open(file.path) }, groups, actions, quick)
                }
                if (closed(file)) continue
                val diff = loaded[file.key]
                if (diff == null) {
                    item(key = "load-" + file.key) {
                        LaunchedEffect(file, whole[file.key]) {
                            loaded[file.key] = try { LoadedDiff(load(file, whole[file.key] == true), null) }
                            catch (failure: CancellationException) { throw failure } catch (_: Exception) { LoadedDiff(null, "Couldn’t load this diff.") }
                        }
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { ShellyProgress(Modifier.size(20.dp)) }
                    }
                    continue
                }
                val lines = diff.changes?.lines.orEmpty()
                val note = diff.problem ?: when {
                    diff.changes?.binary == true -> "Binary file"
                    diff.changes?.cut == true -> "This diff is over 1 MB. Only the start is shown."
                    lines.isEmpty() -> "No text changes"
                    else -> null
                }
                if (note != null) item(key = "note-" + file.key) { Text(note, Modifier.padding(PageGutter), color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium) }
                val marks = if (lines.size > 20_000) emptyMap() else diffMarks(lines)
                val syntax = Syntax.forFile(file.path.substringAfterLast('/'))
                items(lines.size, key = { file.key + "-" + it }, contentType = { if (lines[it].kind == '…') "gap" else "line" }) { index ->
                    val line = lines[index]
                    if (line.kind == '…') ShellyDiffGap(line.text.toIntOrNull(), if (groups && file.area != ChangeArea.Untracked) ({ whole[file.key] = true; pick = null; loaded.remove(file.key) }) else null)
                    else ShellyDiffLine(line, marks[index], syntax, selected = pick?.let { it.key == file.key && index in it.range } == true) {
                        val now = pick
                        // A second tap in the same file extends the selection to there.
                        pick = if (now == null || now.key != file.key) LinePick(file.key, file.path, index, index)
                            else if (now.from == index && now.to == index) null else if (now.from == now.to) now.copy(to = index) else LinePick(file.key, file.path, index, index)
                    }
                }
                item(key = "end-" + file.key) { Spacer(Modifier.height(10.dp)) }
            }
        }
        val now = pick
        if (now == null) footer() else {
            val lines = loaded[now.key]?.changes?.lines.orEmpty()
            HorizontalDivider(color = CardBorder)
            Column(Modifier.fillMaxWidth().background(ShellColors.Surface).padding(start = PageGutter, end = 4.dp)) {
                val quote = quoteLines(now, lines)
                Text(if (now.from == now.to) "${quote.label.substringAfterLast('/')} · tap another line to select a range" else quote.label.substringAfterLast('/'), Modifier.padding(top = 8.dp),
                    color = ShellColors.TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    ShellyTextButton({ desk.quote(quote); pick = null; banner(if (desk.direct) "Typed into the terminal" else "Added to your message"); afterComment?.invoke() }) { Text("Comment") }
                    ShellyTextButton({ clipboard.setText(AnnotatedString(lines.slice(now.range).filter { it.kind != '…' }.joinToString("\n") { it.text })); pick = null; banner("Copied") }) { Text("Copy") }
                    ShellyTextButton({ open(now.path) }) { Text("Open file") }
                    ShellyTextButton({ pick = null }) { Text("Cancel") }
                }
            }
        }
    }
}

// Pairing lines is cheap but runs for every scroll otherwise.
private val markCache = java.util.WeakHashMap<List<CodeLine>, Map<Int, IntRange>>()
private fun diffMarks(lines: List<CodeLine>) = markCache.getOrPut(lines) { changeMarks(lines) }

@Composable
private fun Counts(added: Int, removed: Int) {
    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "$added ${if (added == 1) "line" else "lines"} added, $removed removed" }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (added > 0) Text("+$added", color = ShellColors.Online, style = MaterialTheme.typography.labelLarge)
        if (removed > 0) Text("−$removed", color = ShellColors.Danger, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun FileHeader(desk: AgentDesk, file: ChangedFile, closed: Boolean, toggle: () -> Unit, open: () -> Unit, review: Boolean,
    actions: @Composable ColumnScope.(ChangedFile, () -> Unit) -> Unit, quick: @Composable (ChangedFile) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val mark = file.added * 31 + file.removed
    val viewed = desk.viewed[file.key] == mark
    val clipboard = LocalClipboardManager.current
    Column(Modifier.background(ShellColors.Surface)) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (closed) "Show changes" else "Hide changes", onClick = toggle).heightIn(min = 48.dp).padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            ShellIcon(if (closed) ShellIcons.KeyboardArrowRight else ShellIcons.ExpandMore, null, Modifier.size(18.dp), ShellColors.TextLo)
            Text(file.status.toString(), Modifier.padding(horizontal = 6.dp).semantics { contentDescription = statusName(file.status) }, color = statusTint(file.status), fontFamily = Mono, style = MaterialTheme.typography.labelLarge)
            Column(Modifier.weight(1f)) {
                Text(file.path.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = if (viewed) ShellColors.TextLo else ShellColors.TextHi)
                val folder = file.from?.let { "from $it" } ?: file.path.substringBeforeLast('/', "")
                if (folder.isNotEmpty()) Text(folder, maxLines = 1, overflow = TextOverflow.StartEllipsis, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
            }
            Counts(file.added, file.removed)
            if (viewed) ShellIcon(ShellIcons.CheckCircle, "Viewed", Modifier.padding(start = 6.dp).size(16.dp), ShellColors.TextLo)
            quick(file)
            Box {
                ShellyIconButton({ menu = true }) { ShellIcon(ShellIcons.MoreVert, "Options for ${file.path}") }
                ShellyMenu(menu, { menu = false }) {
                    if (review) ShellyMenuItem({ Text(if (viewed) "Mark as not viewed" else "Mark as viewed") }, {
                        menu = false
                        if (viewed) desk.viewed.remove(file.key) else desk.viewed[file.key] = mark
                    })
                    ShellyMenuItem({ Text("Mention in message") }, { menu = false; desk.insert("@${file.path} ") })
                    ShellyMenuItem({ Text("Open file") }, { menu = false; open() }, enabled = file.status != 'D')
                    ShellyMenuItem({ Text("Copy path") }, { menu = false; clipboard.setText(AnnotatedString(file.path)) })
                    actions(file) { menu = false }
                }
            }
        }
        HorizontalDivider(color = CardBorder)
    }
}

internal fun statusName(status: Char) = when (status) { 'A' -> "Added"; 'D' -> "Deleted"; 'R' -> "Renamed"; 'C' -> "Copied"; 'U' -> "Conflict"; else -> "Modified" }

@Composable
internal fun statusTint(status: Char) = when (status) { 'A' -> ShellColors.Online; 'D', 'U' -> ShellColors.Danger; 'R', 'C' -> ShellColors.Sky; else -> ShellColors.Amber }

@Composable
private fun History(desk: AgentDesk, open: (String) -> Unit, afterComment: (() -> Unit)?) {
    val git = desk.git ?: return NoRepository(desk)
    val cache = (ServiceLocator.repo as? DeviceShellRepository)?.snapshots
    var branch by remember(desk, git.root) { mutableStateOf<String?>(null) }
    val ref = branch ?: git.branch
    val hint = remember(desk, git.root, ref) { cache?.history(desk.hostId, git.root, ref) }
    var branches by remember(desk, git.root) { mutableStateOf(hint?.branches.orEmpty()) }
    var commits by remember(desk, git.root, ref) { mutableStateOf(hint?.commits) }
    var failed by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(true) }
    var chosen by remember(desk, git.root) { mutableStateOf<Commit?>(null) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(desk, git, branch, desk.projectRefresh) {
        val version = cache?.generation ?: 0
        failed = false
        checking = true
        try {
            val repo = desk.repo
            commits = repo.log(git.root, branch)
            checking = false
            branches = repo.branches(git.root)
            cache?.rememberHistory(version, desk.hostId, git.root, ref, RemoteSnapshots.History(commits.orEmpty(), branches))
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            cache?.rememberHistory(version, desk.hostId, git.root, ref, null)
            if (checking) {
                commits = null
                failed = true
            }
            checking = false
        }
    }
    chosen?.let { commit -> return CommitPage(desk, git, commit, open, afterComment) { chosen = null } }
    val list = commits
    LazyColumn(Modifier.fillMaxSize()) {
        if (checking && list != null) item { ShellyProgress(Modifier.fillMaxWidth()) }
        if (branches.size > 1) item {
            Box(Modifier.padding(horizontal = 8.dp)) {
                ShellyTextButton({ menu = true }) {
                    ShellIcon(ShellIcons.GitBranch, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(branch ?: git.branch, maxLines = 1); ShellIcon(ShellIcons.ExpandMore, "Show another branch", Modifier.size(18.dp))
                }
                ShellyMenu(menu, { menu = false }, Modifier.heightIn(max = 420.dp)) {
                    for (name in branches.take(40)) ShellyMenuItem({ Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, { menu = false; branch = name.takeIf { it != git.branch } },
                        trailingIcon = { if (name == (branch ?: git.branch)) ShellIcon(ShellIcons.Check, "Selected") })
                }
            }
        }
        if (failed) item { WorkspaceEmpty(ShellIcons.History, "Couldn’t load history", "Refresh to try again.") }
        else if (list == null) item { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { ShellyProgress(Modifier.size(28.dp)) } }
        else if (list.isEmpty()) item { WorkspaceEmpty(ShellIcons.History, "No commits yet", "The first commit will appear here.") }
        items(list.orEmpty(), key = { it.id }) { commit ->
            ShellyListRow(commit.subject.ifBlank { "No message" }, "${commit.author} · ${ago(commit.at)} · ${commit.id.take(7)}", Modifier.clickable { chosen = commit }) {
                ShellIcon(ShellIcons.KeyboardArrowRight, null, Modifier.size(20.dp), ShellColors.TextLo)
            }
            GroupDivider(CardInset)
        }
    }
}

@Composable
private fun CommitPage(desk: AgentDesk, git: GitStatus, commit: Commit, open: (String) -> Unit, afterComment: (() -> Unit)?, back: () -> Unit) {
    var files by remember(commit) { mutableStateOf<List<ChangedFile>?>(null) }
    var failed by remember(commit) { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(onBack = back)
    LaunchedEffect(commit) {
        try { files = desk.repo.commitFiles(git.root, commit.id) } catch (failure: CancellationException) { throw failure } catch (_: Exception) { failed = true }
    }
    DiffList(desk, files.orEmpty(), { file, _ -> desk.repo.commitChanges(git.root, commit.id, file.path) }, { open(git.root + "/" + it) }, afterComment, false, commit, header = {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WorkspaceBack(back)
                Column(Modifier.weight(1f).padding(end = PageGutter, top = 6.dp, bottom = 6.dp)) {
                    Text(commit.subject, style = MaterialTheme.typography.titleSmall)
                    Text("${commit.author} · ${historyTime(commit.at * 1000)} · ${commit.id.take(7)}", color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (failed) Text("Couldn’t load this commit.", Modifier.padding(PageGutter), color = ShellColors.TextLo)
            else if (files == null) Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { ShellyProgress(Modifier.size(24.dp)) }
            else if (files.orEmpty().isEmpty()) Text("No file changes. This may be a merge.", Modifier.padding(PageGutter), color = ShellColors.TextLo)
        }
    })
}
