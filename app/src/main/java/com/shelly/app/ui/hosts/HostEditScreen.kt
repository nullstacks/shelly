package com.shelly.app.ui.hosts

import com.shelly.app.ui.design.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shelly.app.data.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.di.vmFactory
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostEditScreen(hostId: String?, target: SshTarget?, onKeys: () -> Unit, onSaved: (String) -> Unit, onBack: () -> Unit) {
    val repo = ServiceLocator.repo
    val keys by repo.keys.collectAsStateWithLifecycle()
    val allHosts by repo.hosts.collectAsStateWithLifecycle()
    val vm: HostEditViewModel = viewModel(factory = vmFactory { HostEditViewModel(repo, hostId, target) })
    var h by vm.host
    var tags by vm.tags
    var password by vm.password
    var port by vm.port
    var advanced by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val place = remember { AdvancedPlace() }
    LaunchedEffect(keys) { vm.useOnlyKey(keys) }
    var showPassword by remember { mutableStateOf(false) }
    val latestOnSaved by rememberUpdatedState(onSaved)
    LaunchedEffect(vm.savedHostId) { vm.savedHostId?.let(latestOnSaved) }
    val focus = LocalFocusManager.current
    val original = hostId?.let(repo::host)
    val hasSavedPassword = original != null && original.address == h.address && original.port == port.toIntOrNull() &&
        original.username == h.username && repo.hasPassword(original.id)
    val portInRange = port.toIntOrNull()?.let { it in 1..65535 } == true
    val signIn = h.address.isNotBlank() && h.username.isNotBlank() && portInRange && !vm.missingJump && when (h.authType) {
        AuthType.PASSWORD -> password.isNotEmpty() || hasSavedPassword
        AuthType.KEY -> keys.any { it.id == h.keyId }
        AuthType.TAILSCALE -> true
    }
    val valid = h.label.isNotBlank() && signIn
    val identifier = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = ShellColors.TextHi,
        topBar = {
            // The divider has to share a Column with the bar: Scaffold places every topBar child at the same origin.
            Column {
                CenterAlignedTopAppBar(
                    title = { Text(if (hostId == null) "New host" else "Edit host") },
                    navigationIcon = { WorkspaceBack(onBack) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
                HorizontalDivider(color = CardBorder)
            }
        },
        bottomBar = {
            TestBar(vm.currentTest, signIn && !vm.saving, valid && !vm.saving && vm.savedHostId == null,
                if (vm.saving) "Saving…" else if (target != null) "Save & connect" else "Save",
                test = { focus.clearFocus(); vm.test(ServiceLocator.hostTrust::confirm) }, stop = vm::stopTest, save = vm::save)
        },
    ) { pad ->
        // The page runs on beneath the floating bar. While typing it stops above the bar, so the field in use stays in view.
        val ime = WindowInsets.ime
        val density = LocalDensity.current
        val typing by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
        val direction = LocalLayoutDirection.current
        val bar = pad.calculateBottomPadding()
        ConstrainedContent(Modifier.padding(pad.calculateStartPadding(direction), pad.calculateTopPadding(),
            pad.calculateEndPadding(direction), if (typing) bar else 0.dp).consumeWindowInsets(pad)) {
            Column(
                Modifier.fillMaxSize().onGloballyPositioned { place.page = it }.verticalScroll(scroll).padding(horizontal = PageGutter),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                vm.error?.let { StatusBanner(it, failed = true, modifier = Modifier.padding(top = 12.dp)) }

                SectionLabel("Connection", topPadding = 12.dp, bottomPadding = 0.dp)
                ShellTextField(
                    h.label, { h = h.copy(label = it) }, "Label", leadingIcon = ShellIcons.Label,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                )
                ShellTextField(
                    h.address, { h = h.copy(address = it.trim()) }, "Address (IP or hostname)",
                    leadingIcon = ShellIcons.Language, keyboardOptions = identifier,
                )
                ShellyPair(288.dp, ItemGap) {
                    ShellTextField(
                        port, { port = it.filter(Char::isDigit).take(5) }, "Port", Modifier.weight(.38f),
                        isError = port.isNotEmpty() && !portInRange, supportingText = if (port.isNotEmpty() && !portInRange) "1–65535" else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    )
                    ShellTextField(
                        h.username, { h = h.copy(username = it.trim()) }, "Username", Modifier.weight(.62f),
                        leadingIcon = ShellIcons.Person,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                    )
                }

                SectionLabel("Authentication", topPadding = 12.dp, bottomPadding = 0.dp)
                ShellySegments(logins.map { it.second }, logins.indexOfFirst { it.first == h.authType }) {
                    h = h.copy(authType = logins[it].first)
                }
                if (h.authType == AuthType.PASSWORD) {
                    ShellTextField(
                        password, { password = it }, if (hasSavedPassword) "Password saved · enter to replace" else "Password",
                        leadingIcon = ShellIcons.Lock,
                        trailingIcon = {
                            ShellyIconButton({ showPassword = !showPassword }) {
                                ShellIcon(if (showPassword) ShellIcons.VisibilityOff else ShellIcons.Visibility,
                                    if (showPassword) "Hide password" else "Show password")
                            }
                        },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                    )
                } else if (h.authType == AuthType.TAILSCALE) {
                    Text(buildAnnotatedString {
                        append("No key or password. Keep the Tailscale app connected on this phone, run ")
                        withStyle(SpanStyle(fontFamily = Mono, color = ShellColors.TextHi)) { append("tailscale set --ssh") }
                        append(" on the server, and use its 100.x address or tailnet name.")
                    }, Modifier.padding(horizontal = CardInset), color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                    if (portInRange && port.toInt() != 22) Note("Tailscale SSH works only on port 22.", ShellColors.Amber)
                } else ShellyKeyField(keys, h.keyId, onKeys) { h = h.copy(keyId = it.id) }

                SectionLabel("Organize", topPadding = 12.dp, bottomPadding = 0.dp)
                ShellTextField(
                    h.group, { h = h.copy(group = it) }, "Group",
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                )
                ShellTextField(
                    tags, { tags = it }, "Tags (comma separated)",
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                )
                FieldLabel("System")
                SystemPicker(h) { h = h.copy(os = it, detectedOs = null) }

                val candidates = remember(allHosts, h.id) { jumpCandidates(allHosts, h.id) }
                val jump = allHosts.firstOrNull { it.id == h.jumpHostId }
                val keyAuth = h.authType == AuthType.KEY
                val unchosen = vm.jumping && jump == null
                AdvancedRow(advanced, if (unchosen) "Choose a jump host" else listOfNotNull(
                    jump?.takeIf { vm.jumping }?.let { "Via ${it.label}" },
                    "Mosh".takeIf { vm.useMosh },
                    "Startup command".takeIf { h.startupCommand.isNotBlank() },
                    if (h.keepAliveSec == 0) "Keep-alive off" else "Keep-alive ${h.keepAliveSec} s".takeIf { h.keepAliveSec != 30 },
                    "SSH agent".takeIf { h.agentForwarding && keyAuth },
                ).joinToString(" · ").ifEmpty { "Jump host, transport, startup command" },
                    warn = unchosen, Modifier.onGloballyPositioned { place.row = it }.padding(top = 12.dp)) {
                    advanced = !advanced
                    if (advanced) scope.launch {
                        // The fields need a frame to take up space before the page can scroll to them.
                        repeat(2) { withFrameNanos { } }
                        place.offset()?.let { scroll.animateScrollBy(it) }
                    }
                }
                AnimatedVisibility(advanced, enter = fadeIn(ShellyMotion.reveal), exit = ExitTransition.None) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionLabel("Jump host", topPadding = 12.dp, bottomPadding = 0.dp)
                        SurfaceCard {
                            SwitchRow("Connect through a jump host", when {
                                vm.jumping -> "This phone connects to another host first."
                                candidates.isEmpty() -> "Save another host first."
                                else -> "Off. This phone connects directly."
                            }, vm.jumping, { vm.jumping = it }, enabled = vm.jumping || candidates.isNotEmpty())
                        }
                        if (vm.jumping) {
                            val address = h.address.ifBlank { "address" }
                            ShellyRouteCard(jump, candidates, jump?.jumpHostId?.let { id -> allHosts.firstOrNull { it.id == id } },
                                "${h.username.ifBlank { "user" }}@$address") { h = h.copy(jumpHostId = it.id) }
                            if (vm.missingJump) Note("Choose a jump host, or turn this off to save.", ShellColors.Amber)
                        }

                        SectionLabel("Preferred transport", topPadding = 12.dp, bottomPadding = 0.dp)
                        ShellySegments(listOf("SSH", "Mosh"), if (vm.useMosh) 1 else 0,
                            unavailable = if (vm.directRoute) emptySet() else setOf(1)) { vm.useMosh = it == 1 }
                        Note(when {
                            vm.jumping -> "Mosh is unavailable with a jump host."
                            vm.proxied -> "Mosh is unavailable with a proxy. This host has one in SSH access."
                            vm.useMosh -> "Keeps a session alive when your network changes. The server needs mosh-server and open UDP ports."
                            else -> "Works with every server. Choose Mosh if your connection often drops."
                        })

                        SectionLabel("Session", topPadding = 12.dp, bottomPadding = 0.dp)
                        ShellTextField(
                            h.startupCommand, { h = h.copy(startupCommand = it) }, "Startup command (optional)", monospace = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        )
                        SurfaceCard {
                            Column(Modifier.padding(start = CardInset, end = CardInset, top = 14.dp, bottom = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Keep-alive", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (h.keepAliveSec == 0) "Off" else "${h.keepAliveSec} s", color = ShellColors.Accent,
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono),
                                    )
                                }
                                ShellySlider(h.keepAliveSec.toFloat(), { h = h.copy(keepAliveSec = it.toInt()) }, valueRange = 0f..120f)
                            }
                            GroupDivider(CardInset)
                            SwitchRow(
                                "Forward SSH agent", if (keyAuth) null else "Available with SSH key authentication",
                                checked = h.agentForwarding && keyAuth, onCheckedChange = { h = h.copy(agentForwarding = it) },
                                enabled = keyAuth,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(if (typing) 12.dp else bar + 12.dp))
            }
        }
    }
}

private val logins = listOf(AuthType.KEY to "SSH key", AuthType.PASSWORD to "Password", AuthType.TAILSCALE to "Tailscale")

/** Where the Advanced row sits, so that opening it can bring it to the top of the page. */
private class AdvancedPlace {
    var page: LayoutCoordinates? = null
    var row: LayoutCoordinates? = null
    fun offset(): Float? {
        val from = page?.takeIf { it.isAttached } ?: return null
        val to = row?.takeIf { it.isAttached } ?: return null
        return to.positionInRoot().y - from.positionInRoot().y
    }
}

@Composable
private fun AdvancedRow(open: Boolean, summary: String, warn: Boolean, modifier: Modifier, toggle: () -> Unit) {
    SurfaceCard(modifier) {
        ShellyListRow("Advanced", summary.takeUnless { open },
            Modifier.clickable(role = Role.Button, onClick = toggle)
                .semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
            detailColor = if (warn) ShellColors.Amber else ShellColors.TextLo,
            leading = { IconTile(ShellIcons.Tune, ShellColors.TextLo, RowIcon) }) {
            ShellIcon(if (open) ShellIcons.ExpandLess else ShellIcons.ExpandMore, null, tint = ShellColors.TextLo)
        }
    }
}

@Composable
private fun Note(text: String, color: Color = ShellColors.TextLo) {
    Text(text, Modifier.padding(horizontal = CardInset), color = color, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun TestBar(
    result: HostTest?, canTest: Boolean, canSave: Boolean, saveLabel: String,
    test: () -> Unit, stop: () -> Unit, save: () -> Unit,
) {
    val running = result?.status == HostTest.Status.Running
    val (text, tint) = when (result?.status) {
        null, HostTest.Status.Running -> "Signing in…" to ShellColors.Sky
        HostTest.Status.Passed -> result.message to ShellColors.Online
        HostTest.Status.Failed -> result.message to ShellColors.Danger
    }
    val edges = WindowInsets.ime.union(WindowInsets.navigationBars).union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
    Box(Modifier.fillMaxWidth().windowInsetsPadding(edges).padding(horizontal = PageGutter, vertical = 8.dp), contentAlignment = Alignment.Center) {
        // Solid, so text scrolling beneath it does not show through a test result.
        CompositionLocalProvider(LocalSolidControls provides true) { GlassSurface(Modifier.widthIn(max = 640.dp)) {
            Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (result != null) Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(ListGap), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(tint, CircleShape))
                    Text(text, Modifier.weight(1f).heightIn(max = 96.dp).verticalScroll(rememberScrollState())
                        .semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (result.status == HostTest.Status.Failed) tint else ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShellySecondaryButton(if (running) stop else test, Modifier.weight(1f).heightIn(min = 48.dp), enabled = running || canTest) {
                        // Half a narrow screen has no room for the long label at large text sizes.
                        val short = LocalDensity.current.fontScale > 1.3f
                        Text(if (running) "Stop" else if (short) "Test" else "Test connection", textAlign = TextAlign.Center,
                            modifier = if (short && !running) Modifier.semantics { contentDescription = "Test connection" } else Modifier)
                    }
                    ShellyButton(save, Modifier.weight(1f).heightIn(min = 48.dp), enabled = canSave) { Text(saveLabel, textAlign = TextAlign.Center) }
                }
            }
        } }
    }
}

@Composable
private fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(start = CardInset), color = ShellColors.TextLo, style = MaterialTheme.typography.labelLarge)
}
