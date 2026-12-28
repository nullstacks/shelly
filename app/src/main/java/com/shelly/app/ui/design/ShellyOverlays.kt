package com.shelly.app.ui.design

import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.dialog
import androidx.activity.compose.BackHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.launch

internal enum class Presentation { Alert, Form, Action, Destructive, Disconnect }

// A floating dialog can be positioned below the status cutout while still measuring
// the full display height. Anchor action sheets to the same window as the app dock.
private class ActionHost(val view: android.view.View) {
    val entries = mutableStateListOf<State<@Composable () -> Unit>>()
}

private val LocalActionHost = staticCompositionLocalOf<ActionHost?> { null }

@Composable
internal fun ActionSheetHost(content: @Composable () -> Unit) {
    val view = LocalView.current
    val host = remember(view) { ActionHost(view) }
    CompositionLocalProvider(LocalActionHost provides host) {
        val top = host.entries.lastOrNull()
        Box(Modifier.fillMaxSize()) {
            Box(if (top == null) Modifier else Modifier.clearAndSetSemantics { }) { content() }
            if (top != null) key(top) { top.value() }
        }
    }
}

@Composable
private fun AlertWindow(bottom: Boolean, dismiss: () -> Unit, content: @Composable () -> Unit) {
    val host = LocalActionHost.current
    // Prompts launched inside an existing dialog must remain above that window.
    if (!bottom || host == null || host.view !== LocalView.current) {
        Dialog(dismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = !bottom)) { content() }
        return
    }
    val sheet: @Composable () -> Unit = {
        BackHandler(onBack = dismiss)
        val focus = LocalFocusManager.current
        LaunchedEffect(Unit) { focus.clearFocus(force = true) }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .56f)).semantics { dialog() }) {
            Box(Modifier.matchParentSize().clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                onClick = dismiss,
            ).clearAndSetSemantics { })
            content()
        }
    }
    val entry = rememberUpdatedState(sheet)
    DisposableEffect(host, entry) {
        host.entries.add(entry)
        onDispose { host.entries.remove(entry) }
    }
}

internal enum class AlertRole { Primary, Danger, Neutral }

/** Set around a prompt's buttons, so any Shelly button placed there takes the prompt's filled style. */
internal val LocalAlertRole = staticCompositionLocalOf<AlertRole?> { null }

@Composable
private fun AlertAction(role: AlertRole, modifier: Modifier = Modifier, block: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAlertRole provides role) {
        Box(modifier, contentAlignment = Alignment.Center) { block() }
    }
}

@Composable
internal fun ShellyConfirmation(
    question: String, detail: String, close: () -> Unit, label: String = "Confirm",
    presentation: Presentation = Presentation.Action, accept: () -> Unit,
) {
    ShellyAlert(presentation = presentation, onDismissRequest = close,
        title = { Text(question) }, text = { Text(detail) },
        confirmButton = { ShellyTextButton({ close(); accept() }) { Text(label) } },
        dismissButton = { ShellyTextButton(close) { Text("Cancel") } })
}

/** Simple prompts and forms use a centered card. Commands and destructive actions use a panel on the bottom edge of phones. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun ShellyAlert(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    presentation: Presentation = Presentation.Alert,
    ownsScroll: Boolean = false,
) {
    val actions = presentation in setOf(Presentation.Action, Presentation.Destructive, Presentation.Disconnect)
    val form = presentation == Presentation.Form
    val compact = LocalConfiguration.current.screenWidthDp < 600
    val bottom = actions && compact
    val role = if (presentation == Presentation.Disconnect || presentation == Presentation.Destructive) AlertRole.Danger
        else AlertRole.Primary
    // Keep gesture clearance even while system bars are transiently hidden.
    val gestures = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    val shape = if (bottom) RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) else RoundedCornerShape(28.dp)
    AlertWindow(bottom, onDismissRequest) {
        val entrance = remember { Animatable(0f) }
        LaunchedEffect(Unit) { entrance.animateTo(1f, if (bottom) ShellyMotion.panel else ShellyMotion.alert) }
        val area = if (bottom) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .imePadding().padding(top = 14.dp)
            else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets(bottom = gestures))).imePadding().padding(PageGutter)
        Box(Modifier.fillMaxSize().then(area), contentAlignment = if (bottom) Alignment.BottomCenter else Alignment.Center) {
            Box(Modifier.matchParentSize().clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                onClick = onDismissRequest,
            ))
            Surface(
                Modifier.then(if (bottom) Modifier else Modifier.widthIn(max = if (form) 520.dp else if (actions) 440.dp else 340.dp))
                    .fillMaxWidth().graphicsLayer {
                        val fraction = entrance.value
                        if (bottom) translationY = size.height * (1f - fraction)
                        else { alpha = fraction; scaleX = .94f + fraction * .06f; scaleY = scaleX }
                    }
                    // Taps on the panel itself must not reach the dismiss area behind it.
                    .pointerInput(Unit) { detectTapGestures { } },
                shape = shape, color = ShellColors.Surface, contentColor = ShellColors.TextHi,
                border = BorderStroke(Dp.Hairline, ShellColors.Outline), shadowElevation = 7.dp,
            ) {
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp,
                    bottom = if (bottom && WindowInsets.ime.getBottom(LocalDensity.current) == 0) maxOf(gestures, 20.dp) + 12.dp else 20.dp)) {
                    Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(if (form) 16.dp else 8.dp),
                    ) {
                        if (icon != null) CompositionLocalProvider(LocalContentColor provides
                            if (role == AlertRole.Danger) ShellColors.Danger else ShellColors.Accent) { icon() }
                        if (title != null) Box(Modifier.semantics { heading() }) {
                            ProvideTextStyle(MaterialTheme.typography.titleLarge) { title() }
                        }
                        if (text != null) {
                            val scrolling = if (ownsScroll) Modifier else Modifier.verticalScroll(rememberScrollState())
                            CompositionLocalProvider(LocalContentColor provides if (form) ShellColors.TextHi else ShellColors.TextLo) {
                                Box(scrolling) { ProvideTextStyle(MaterialTheme.typography.bodyLarge) { text() } }
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    if (dismissButton == null) AlertAction(role, Modifier.fillMaxWidth(), confirmButton)
                    else if (LocalDensity.current.fontScale > 1.25f) Column(verticalArrangement = Arrangement.spacedBy(ItemGap)) {
                        AlertAction(role, Modifier.fillMaxWidth(), confirmButton)
                        AlertAction(AlertRole.Neutral, Modifier.fillMaxWidth(), dismissButton)
                    } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ItemGap),
                        verticalAlignment = Alignment.CenterVertically) {
                        AlertAction(AlertRole.Neutral, Modifier.weight(1f), dismissButton)
                        AlertAction(role, Modifier.weight(1f), confirmButton)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShellySheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor: Color = ShellColors.Surface,
    contentColor: Color = ShellColors.TextHi,
    shape: Shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    dragHandle: (@Composable () -> Unit)? = { SheetGrip() },
    /** For a sheet with pages inside. Its content can then use BackHandler, which the system's own sheet handling would skip. */
    pages: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Tall sheets stop below the status bar and camera instead of running underneath them.
    val bars = WindowInsets.safeDrawing.asPaddingValues()
    val window = with(LocalDensity.current) { androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp() }
    val limit = (window - bars.calculateTopPadding() - bars.calculateBottomPadding() - 40.dp).coerceAtLeast(160.dp)
    ModalBottomSheet(
        onDismissRequest, sheetState = sheetState, shape = shape, sheetMaxWidth = 580.dp,
        containerColor = containerColor, contentColor = contentColor,
        scrimColor = Color.Black.copy(.5f), tonalElevation = 0.dp, dragHandle = dragHandle,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !pages),
    ) {
        val body = @Composable { Column(Modifier.heightIn(max = limit), content = content) }
        // The sheet is its own window, with its own back button handling.
        val owner = androidx.compose.ui.platform.LocalView.current.findViewTreeOnBackPressedDispatcherOwner()
        if (!pages || owner == null) body()
        else CompositionLocalProvider(androidx.activity.compose.LocalOnBackPressedDispatcherOwner provides owner) {
            val scope = rememberCoroutineScope()
            BackHandler { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismissRequest() } }
            body()
        }
    }
}

/** Icons in the status and navigation bars that suit a page with its own background. They follow the theme again afterwards. */
@Composable
internal fun SystemBars(light: Boolean) {
    val window = androidx.activity.compose.LocalActivity.current?.window ?: return
    val usual = !ShellColors.dark
    DisposableEffect(window, light, usual) {
        val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        fun use(value: Boolean) { bars.isAppearanceLightStatusBars = value; bars.isAppearanceLightNavigationBars = value }
        use(light)
        onDispose { use(usual) }
    }
}

/** A full-screen dialog has its own window, so its status bar icons need the theme's color too. */
@Composable
internal fun DialogBars() {
    val window = (LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return
    val light = !ShellColors.dark
    SideEffect {
        val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        bars.isAppearanceLightStatusBars = light
        bars.isAppearanceLightNavigationBars = light
    }
}

@Composable
private fun SheetGrip() {
    Box(Modifier.padding(vertical = 10.dp).size(36.dp, 5.dp)
        .background(ShellColors.TextLo.copy(.42f), RoundedCornerShape(50)))
}

@Composable
internal fun SheetHeader(title: String, action: String, close: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = PageGutter, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        ShellyTextButton(close) { Text(action, fontWeight = FontWeight.SemiBold) }
    }
    HorizontalDivider(thickness = Dp.Hairline, color = ShellColors.Outline)
}

/** A panel that slides in from the start edge. [open] stays with the caller. */
@Composable
internal fun ShellyDrawer(open: Boolean, dismiss: () -> Unit, panel: @Composable ColumnScope.() -> Unit, content: @Composable () -> Unit) {
    val state = rememberDrawerState(DrawerValue.Closed) { true }
    LaunchedEffect(open) { if (open) state.open() else state.close() }
    // Swiping closes it without a tap, so tell the caller.
    LaunchedEffect(state.currentValue) { if (state.currentValue == DrawerValue.Closed && open) dismiss() }
    BackHandler(open, dismiss)
    ModalNavigationDrawer(drawerState = state, gesturesEnabled = open, scrimColor = Color.Black.copy(.5f), drawerContent = {
        ModalDrawerSheet(Modifier.widthIn(max = 320.dp), drawerContainerColor = ShellColors.Surface, drawerContentColor = ShellColors.TextHi,
            drawerShape = RoundedCornerShape(topEnd = 30.dp, bottomEnd = 30.dp), drawerTonalElevation = 0.dp, content = panel)
    }, content = content)
}
