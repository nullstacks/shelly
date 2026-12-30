package com.shelly.app.ui.agents

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.shelly.app.data.DeviceShellRepository
import com.shelly.app.data.RemoteSnapshots
import com.shelly.app.data.agents.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException

/** Further lanes share the last one, so a busy history can't push the text away. */
private const val MaxLanes = 4
private val LaneWidth = 14.dp

/** [branch] is null for the one that is checked out. */
@Composable
internal fun History(desk: AgentDesk, branch: Branch?, choose: (Branch?) -> Unit, showChanges: () -> Unit, open: (String) -> Unit, afterComment: (() -> Unit)?) {
    val git = desk.git ?: return NoRepository(desk)
    val cache = (ServiceLocator.repo as? DeviceShellRepository)?.snapshots
    val ref = branch?.ref ?: git.branch
    val hint = remember(desk, git.root, ref) { cache?.history(desk.hostId, git.root, ref) }
    var branches by remember(desk, git.root) { mutableStateOf(hint?.branches.orEmpty()) }
    var commits by remember(desk, git.root, ref) { mutableStateOf(hint?.commits) }
    var failed by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(true) }
    var chosen by remember(desk, git.root) { mutableStateOf<Commit?>(null) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(desk, git, ref, desk.projectRefresh) {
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
    val uncommitted = branch == null && git.files.isNotEmpty()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = FloatingTabsSpace)) {
        if (checking && list != null) item { ShellyProgress(Modifier.fillMaxWidth()) }
        if (branches.size > 1 || branch != null) item {
            Box(Modifier.padding(horizontal = 6.dp)) {
                ShellyTextButton({ menu = true }) {
                    ShellIcon(ShellIcons.GitBranch, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(branch?.name ?: git.branch, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis); ShellIcon(ShellIcons.ExpandMore, "Show another branch", Modifier.size(18.dp))
                }
                ShellyMenu(menu, { menu = false }, Modifier.heightIn(max = 420.dp)) {
                    for (item in branches.filter { !it.remote }.take(40)) ShellyMenuItem({ Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, { menu = false; choose(item.takeIf { it.name != git.branch }) },
                        trailingIcon = { if (item.ref == (branch?.ref ?: "refs/heads/${git.branch}")) ShellIcon(ShellIcons.Check, "Selected") })
                }
            }
        }
        if (failed) item { WorkspaceEmpty(ShellIcons.History, "Couldn’t load history", "Refresh to try again.") }
        else if (list == null) item { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { ShellyProgress(Modifier.size(28.dp)) } }
        else if (list.isEmpty()) item { WorkspaceEmpty(ShellIcons.History, "No commits yet", "The first commit will appear here.") }
        else historyRows(list, uncommitted, showChanges) { chosen = it }
    }
}

/** The graph and its messages. [uncommitted] adds the ring for work that isn't in a commit yet. */
internal fun androidx.compose.foundation.lazy.LazyListScope.historyRows(commits: List<Commit>, uncommitted: Boolean, showChanges: () -> Unit, choose: (Commit) -> Unit) {
    // Drawn as a child of the newest commit.
    val pending = Commit("", "", 0, "Uncommitted changes", listOfNotNull(commits.firstOrNull()?.id)).takeIf { uncommitted }
    val all = listOfNotNull(pending) + commits
    val graph = graphLanes(all)
    itemsIndexed(all, key = { _, commit -> commit.id.ifEmpty { "uncommitted" } }) { index, commit ->
        CommitRow(commit, graph[index], commit === pending) { if (commit === pending) showChanges() else choose(commit) }
    }
}

@Composable
private fun CommitRow(commit: Commit, row: GraphRow, pending: Boolean, open: () -> Unit) {
    val colors = listOf(ShellColors.Online, ShellColors.ChartDisk, ShellColors.ChartCpu, ShellColors.ChartMemory)
    val subject = commit.subject.ifBlank { "No message" }
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (pending) "Show changes" else "Show commit", onClick = open).heightIn(min = 48.dp)
        .drawBehind { drawGraph(row, colors, pending) }
        .padding(start = 18.dp + LaneWidth * minOf(row.width, MaxLanes) + 6.dp, end = PageGutter, top = 6.dp, bottom = 6.dp)
        .then(if (pending) Modifier else Modifier.clearAndSetSemantics { contentDescription = "$subject, by ${commit.author}, ${ago(commit.at)}, ${commit.id.take(7)}" }),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(subject, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        if (!pending) Text(ago(commit.at), color = ShellColors.TextLo, fontFamily = Mono, style = MaterialTheme.typography.labelMedium)
    }
}

private fun DrawScope.drawGraph(row: GraphRow, colors: List<Color>, pending: Boolean) {
    fun lane(index: Int) = minOf(index, MaxLanes - 1)
    fun x(index: Int) = (18.dp + LaneWidth * lane(index) + LaneWidth / 2).toPx().let { if (layoutDirection == LayoutDirection.Rtl) size.width - it else it }
    val middle = size.height / 2
    val stroke = Stroke(2.dp.toPx())
    val dot = 4.5.dp.toPx()
    for (index in row.past) drawLine(colors[lane(index)], Offset(x(index), 0f), Offset(x(index), size.height), stroke.width)
    // A ring stays open in the middle, so its line starts at the edge.
    fun link(index: Int, edge: Float) {
        val from = x(row.lane)
        val to = x(index)
        val color = colors[lane(maxOf(index, row.lane))]
        if (from == to) drawLine(color, Offset(from, if (pending) middle + dot else middle), Offset(from, edge), stroke.width)
        else drawPath(Path().apply { moveTo(from, middle); cubicTo(to, middle, to, middle, to, (middle + edge) / 2); lineTo(to, edge) }, color, style = stroke)
    }
    row.into.forEach { link(it, 0f) }
    row.out.forEach { link(it, size.height) }
    val color = colors[lane(row.lane)]
    if (pending) drawCircle(color, dot, Offset(x(row.lane), middle), style = stroke) else drawCircle(color, dot, Offset(x(row.lane), middle))
}
