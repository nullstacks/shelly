package com.shelly.app.ui.agents

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.shelly.app.data.agents.*
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*

internal fun progress(lines: List<TaskLine>) = "${lines.count { it.state == TaskState.Done || it.state == TaskState.Skipped }} of ${lines.size} done"

/** An older checklist, folded into the steps around it. */
internal fun foldedTasks(item: ChatItem.Tasks) = ChatItem.Step(item.id, StepKind.Plan, "Tasks", progress(item.lines),
    item.lines.joinToString("\n") { it.text + " (" + it.state.label.lowercase() + ")" }, done = true)

@Composable
internal fun TasksCard(item: ChatItem.Tasks, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(true) }
    SurfaceCard(modifier.padding(horizontal = PageGutter)) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Hide tasks" else "Show tasks") { open = !open }.heightIn(min = 48.dp).padding(horizontal = CardInset),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Tasks", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(progress(item.lines), color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
            ShellIcon(if (open) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null, Modifier.padding(start = 6.dp).size(18.dp), ShellColors.TextLo)
        }
        if (open) Column(Modifier.padding(start = CardInset, end = CardInset, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (line in item.lines) Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.padding(top = 1.dp).size(18.dp), contentAlignment = Alignment.Center) {
                    when (line.state) {
                        TaskState.Done -> ShellIcon(ShellIcons.CheckCircle, line.state.label, Modifier.size(18.dp), ShellColors.Online)
                        TaskState.Current -> ShellIcon(ShellIcons.PlayCircle, line.state.label, Modifier.size(18.dp), ShellColors.Accent)
                        TaskState.Skipped -> ShellIcon(ShellIcons.Remove, line.state.label, Modifier.size(16.dp), ShellColors.TextLo)
                        TaskState.Waiting -> ShellIcon(ShellIcons.Schedule, line.state.label, Modifier.size(17.dp), ShellColors.TextLo)
                    }
                }
                val quiet = line.state == TaskState.Done || line.state == TaskState.Skipped
                Text(line.text, Modifier.weight(1f), color = if (quiet) ShellColors.TextLo else ShellColors.TextHi, style = MaterialTheme.typography.bodyMedium,
                    textDecoration = if (line.state == TaskState.Skipped) TextDecoration.LineThrough else null)
            }
        }
    }
}
