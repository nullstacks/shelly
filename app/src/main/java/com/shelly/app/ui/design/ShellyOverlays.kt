package com.shelly.app.ui.design

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shelly.app.ui.components.GlassSurface
import com.shelly.app.ui.components.LocalSolidControls
import com.shelly.app.ui.theme.ShellColors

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
        Dialog(dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) { content() }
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

internal val LocalAlertTint = staticCompositionLocalOf<Color?> { null }

@Composable
private fun AlertAction(color: Color, modifier: Modifier = Modifier, block: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAlertTint provides color, LocalContentColor provides color) {
        Box(modifier.heightIn(min = 50.dp), contentAlignment = Alignment.Center) { block() }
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

/** Simple prompts use an alert. Commands and destructive actions keep Cancel separate. */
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
    // Keep gesture clearance even while system bars are transiently hidden.
    val hostBottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    val clearance = if (bottom) maxOf(32.dp, hostBottom) else hostBottom
    val tint = if (presentation == Presentation.Disconnect || presentation == Presentation.Destructive) ShellColors.Danger else ShellColors.Accent
    val radius = RoundedCornerShape(28.dp)
    AlertWindow(bottom, onDismissRequest) {
        val entrance = remember { Animatable(0f) }
        LaunchedEffect(Unit) { entrance.animateTo(1f, ShellyMotion.alert) }
        Box(Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets(bottom = clearance)))
            .imePadding().padding(14.dp),
            contentAlignment = if (bottom) Alignment.BottomCenter else Alignment.Center) {
            Box(Modifier.matchParentSize().clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                onClick = onDismissRequest,
            ))
            Column(
                Modifier.widthIn(max = if (form) 520.dp else if (actions) 440.dp else 322.dp)
                    .fillMaxWidth().graphicsLayer {
                        val fraction = entrance.value
                        alpha = fraction
                        if (bottom) translationY = 10.dp.toPx() * (1f - fraction)
                        else { scaleX = .91f + fraction * .09f; scaleY = scaleX }
                    },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassSurface(modifier = Modifier.weight(1f, fill = false).fillMaxWidth(), shape = radius) {
                    Column(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.weight(1f, fill = false).fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (icon != null) CompositionLocalProvider(LocalContentColor provides tint) { icon() }
                            if (title != null) Box(Modifier.semantics { heading() }) {
                                ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)) { title() }
                            }
                            if (text != null) {
                                val scrolling = if (ownsScroll) Modifier else Modifier.verticalScroll(rememberScrollState())
                                Box(scrolling) {
                                    ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(
                                        textAlign = if (form) TextAlign.Start else TextAlign.Center)) { text() }
                                }
                            }
                        }
                        HorizontalDivider(thickness = Dp.Hairline, color = ShellColors.Outline)
                        if (actions || dismissButton == null) {
                            AlertAction(tint, Modifier.fillMaxWidth(), confirmButton)
                        } else if (form || LocalDensity.current.fontScale > 1.25f) {
                            AlertAction(tint, Modifier.fillMaxWidth(), confirmButton)
                            HorizontalDivider(thickness = Dp.Hairline, color = ShellColors.Outline)
                            AlertAction(ShellColors.Accent, Modifier.fillMaxWidth(), dismissButton)
                        } else {
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                                AlertAction(ShellColors.Accent, Modifier.weight(1f), dismissButton)
                                VerticalDivider(thickness = Dp.Hairline, color = ShellColors.Outline)
                                AlertAction(tint, Modifier.weight(1f), confirmButton)
                            }
                        }
                    }
                }
                if (actions && dismissButton != null) {
                    GlassSurface(modifier = Modifier.fillMaxWidth(), shape = radius) {
                        AlertAction(ShellColors.Accent, Modifier.fillMaxWidth(), dismissButton)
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
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest, sheetState = sheetState, shape = shape, sheetMaxWidth = 580.dp,
        containerColor = containerColor.copy(alpha = if (LocalSolidControls.current) 1f else .985f),
        contentColor = contentColor, scrimColor = Color.Black.copy(.36f), tonalElevation = 0.dp,
        dragHandle = dragHandle, content = content,
    )
}

@Composable
private fun SheetGrip() {
    Box(Modifier.padding(vertical = 10.dp).size(36.dp, 5.dp)
        .background(ShellColors.TextLo.copy(.42f), RoundedCornerShape(50)))
}

@Composable
internal fun SheetHeader(title: String, action: String, close: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        ShellyTextButton(close) { Text(action, fontWeight = FontWeight.SemiBold) }
    }
    HorizontalDivider(thickness = Dp.Hairline, color = ShellColors.Outline)
}
