package com.shelly.app.ui.agents

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.DeviceShellRepository
import com.shelly.app.data.RemoteSnapshots
import com.shelly.app.data.agents.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException

/** Shows branches and never switches to one: an agent may be working in the same folder. */
@Composable
internal fun Branches(desk: AgentDesk, show: (Branch) -> Unit) {
    val git = desk.git ?: return NoRepository(desk)
    val cache = (ServiceLocator.repo as? DeviceShellRepository)?.snapshots
    var branches by remember(desk, git.root) { mutableStateOf(cache?.history(desk.hostId, git.root, null)?.branches) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(desk, git, desk.projectRefresh) {
        val version = cache?.generation ?: 0
        try {
            branches = desk.repo.branches(git.root)
            failed = false
            cache?.rememberHistory(version, desk.hostId, git.root, null, RemoteSnapshots.History(emptyList(), branches.orEmpty()))
        } catch (failure: CancellationException) { throw failure } catch (_: Exception) { branches = null; failed = true }
    }
    // GitHub can be slow, so branches never wait for it.
    LaunchedEffect(desk, git.root, desk.projectRefresh) {
        try { desk.pulls = desk.repo.pullRequests(git.root) } catch (failure: CancellationException) { throw failure } catch (_: Exception) { desk.pulls = PullRequests(note = "Couldn’t load pull requests.") }
    }
    val list = branches
    when {
        failed -> WorkspaceEmpty(ShellIcons.GitBranch, "Couldn’t load branches", "Refresh to try again.")
        list == null -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { ShellyProgress(Modifier.size(28.dp)) }
        else -> BranchList(list, git.branch, desk.pulls, show)
    }
}

@Composable
internal fun BranchList(branches: List<Branch>, current: String, pulls: PullRequests?, show: (Branch) -> Unit) {
    val context = LocalContext.current
    val banner = LocalBanner.current
    fun open(pull: PullRequest) {
        val page = Uri.parse(pull.url)
        if (page.scheme == "https") runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, page)) }.onFailure { banner("No browser is available.") }
    }
    val local = branches.filter { !it.remote }.sortedBy { it.name != current }
    val remote = branches.remoteOnly()
    val made = local.mapNotNull { branch -> pulls?.list?.of(branch)?.let { branch to it } }.toMap()
    val others = pulls?.list.orEmpty() - made.values.toSet()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = FloatingTabsSpace)) {
        if (branches.isEmpty()) item { WorkspaceEmpty(ShellIcons.GitBranch, "No branches yet", "The first commit creates one.") }
        if (local.isNotEmpty()) item(key = "local") { CountLabel("Local", local.size) }
        items(local, key = { it.ref }) { branch ->
            GitRow(ShellIcons.GitBranch, if (branch.name == current) ShellColors.Online else ShellColors.TextLo, if (branch.name == current) "Current branch" else null, branch.name, branch.subject, "Show history", { show(branch) }) {
                AheadBehind(branch.ahead, branch.behind)
                made[branch]?.let { pull ->
                    Row(Modifier.clip(CircleShape).clickable(onClickLabel = "Open in browser") { open(pull) }.heightIn(min = 48.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.background(ShellColors.Raised, CircleShape).padding(horizontal = 9.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            ShellIcon(ShellIcons.PullRequest, "Pull request", Modifier.size(14.dp), ShellColors.TextLo)
                            Text("#${pull.number}", color = ShellColors.TextLo, fontFamily = Mono, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                            CheckMark(pull.checks)
                        }
                    }
                }
            }
        }
        if (others.isNotEmpty()) item(key = "pulls") { CountLabel("Pull requests", others.size) }
        items(others, key = { "pull-${it.number}" }) { pull ->
            GitRow(ShellIcons.PullRequest, ShellColors.TextLo, null, pull.title, "#${pull.number} · ${pull.from} → ${pull.to} · ${pull.author}", "Open in browser", { open(pull) }) { CheckMark(pull.checks) }
        }
        if (remote.isNotEmpty()) item(key = "remote") { CountLabel("Remote", remote.size) }
        items(remote, key = { it.ref }) { branch ->
            GitRow(ShellIcons.GitBranch, ShellColors.TextLo, null, branch.name, listOf(branch.subject, ago(branch.at)).filter(String::isNotBlank).joinToString(" · "), "Show history", { show(branch) }) {}
        }
        pulls?.note?.let { note -> item(key = "note") { Text(note, Modifier.padding(horizontal = PageGutter, vertical = 14.dp), color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall) } }
    }
}

@Composable
private fun CountLabel(text: String, count: Int) {
    Row(Modifier.fillMaxWidth().padding(start = PageGutter, end = PageGutter, top = 14.dp, bottom = 4.dp).semantics(mergeDescendants = true) { heading() }) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Text("$count", color = ShellColors.TextLo, fontFamily = Mono, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun GitRow(icon: ImageVector, tint: Color, says: String?, title: String, detail: String, action: String, open: () -> Unit, end: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = action, onClick = open).heightIn(min = 56.dp).padding(horizontal = PageGutter, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ShellIcon(icon, says, Modifier.size(20.dp), tint)
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            if (detail.isNotBlank()) Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
        }
        end()
    }
}

@Composable
private fun CheckMark(checks: Checks) {
    val (icon, tint) = when (checks) {
        Checks.None -> return
        Checks.Passed -> ShellIcons.CheckCircle to ShellColors.Online
        Checks.Running -> ShellIcons.Schedule to ShellColors.Amber
        Checks.Failed -> ShellIcons.Error to ShellColors.Danger
    }
    ShellIcon(icon, checks.label, Modifier.size(18.dp), tint)
}
