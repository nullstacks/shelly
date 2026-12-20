package com.shelly.app.ui.navigation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

internal val automationGuide =
    listOf(
        "Build a runbook" to
            "Tap Disk usage to add df -h. You can also type one command per line or add a saved snippet. Each step runs separately. Fill in any requested values and check the command preview.",
        "Choose targets" to
            "Choose a server or a group. Groups skip production servers. Select those individually and approve the extra production review. Parallel runs use up to three hosts at once.",
        "Review and run" to
            "Check the exact command and endpoints. Run sends just the selected step. For Disk usage, look for Use% in the output to see how full each disk is.",
        "Read the results" to
            "Exit 0 usually means success. Inspect errors before reviewing a retry or selecting the next step. Stop on error skips pending hosts. Stopping a batch locally may leave remote work running.",
    )

internal fun accessGuide(tunnels: Boolean) = buildList {
    add(
        "Connect to a host" to
            "Choose a saved host. Default uses its password or SSH key. MFA allows extra server prompts. Interactive uses the server’s keyboard prompts alone. Save changes before testing SSH. Existing shells keep their original settings."
    )
    add(
        "Mobile connections" to
            "Mosh helps a session survive changing networks. It needs a direct UDP connection and mosh-server on the host. Test SSH checks authentication only."
    )
    add(
        "Proxy and environment" to
            "Set an HTTP or SOCKS5 proxy on the first hop. Enter nonsecret variables one per line as NAME=value. The server decides which variables it accepts."
    )
    if (tunnels) {
        add(
            "Local forwarding" to
                "Phone port → SSH host → service\nReach a remote service through a port on this phone."
        )
        add(
            "Remote forwarding" to
                "Server port → phone → destination\nExpose a destination reachable from your phone to the SSH host. Server policy can override the loopback binding."
        )
        add(
            "SOCKS proxy" to
                "App → phone proxy → SSH host → destination\nSet a SOCKS5 proxy in a compatible app using 127.0.0.1 and the listen port."
        )
        add(
            "Start and stop" to
                "Choose Tunnels, select the host for a new profile, set the ports and save. Tap Start, wait for Active and test the service from the listening side. Verify who can reach it. Stop closes the tunnel and keeps the profile."
        )
    }
    add(
        "Import and certificates" to
            "Choose an SSH key and paste simple OpenSSH Host blocks. Preview the aliases and endpoints before importing. Wildcards and unsupported directives are skipped. ProxyJump must reference an earlier alias. A user certificate must match its key and be valid."
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ToolPage(
    title: String,
    back: () -> Unit,
    tabs: List<String>,
    selected: String,
    choose: (String) -> Unit,
    guide: List<Pair<String, String>>,
    locked: Boolean = false,
    body: @Composable ColumnScope.() -> Unit,
) {
    var help by remember { mutableStateOf(false) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    ConstrainedContent(Modifier.statusBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WorkspaceBack(back)
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton({
                    focus.clearFocus()
                    help = true
                }) {
                    ShellIcon(ShellIcons.Info, "How $title works", tint = ShellColors.Accent)
                }
            }
            Row(
                Modifier.padding(horizontal = PageGutter)
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .background(ShellColors.Surface, CardShape)
                    .padding(4.dp)
                    .selectableGroup()
            ) {
                for (label in tabs) {
                    val current = selected == label
                    Box(
                        Modifier.weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 48.dp)
                            .clip(ControlShape)
                            .then(
                                if (current) Modifier.background(ShellColors.AccentSurface)
                                else Modifier
                            )
                            .selectable(current, enabled = !locked, role = Role.Tab) {
                                focus.clearFocus()
                                choose(label)
                            }
                            .padding(4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (current) ShellColors.Accent else ShellColors.TextLo,
                        )
                    }
                }
            }
            key(selected) {
                Column(
                    Modifier.fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = PageGutter, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = body,
                )
            }
        }
    }
    if (help)
        ModalBottomSheet(
            { help = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = ShellColors.Surface,
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PageGutter),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Text("How $title works", style = MaterialTheme.typography.titleLarge)
                guide.forEachIndexed { index, (heading, text) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            Modifier.size(32.dp).background(ShellColors.AccentSurface, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                (index + 1).toString(),
                                color = ShellColors.Accent,
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(heading, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ShellColors.TextLo,
                            )
                        }
                    }
                }
                FilledTonalButton({ help = false }, Modifier.fillMaxWidth()) { Text("Got it") }
                Spacer(Modifier.height(8.dp))
            }
        }
}
