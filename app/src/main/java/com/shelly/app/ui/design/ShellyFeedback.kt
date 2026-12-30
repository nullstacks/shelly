package com.shelly.app.ui.design

import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.components.ShellIcons
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.delay

@Composable
internal fun ShellyCopyButton(label: String, copy: () -> Unit) {
    var copies by remember { mutableIntStateOf(0) }
    LaunchedEffect(copies) {
        if (copies != 0) { delay(1200); copies = 0 }
    }
    ShellyIconButton({ copy(); copies++ }, Modifier.semantics {
        contentDescription = label
        if (copies != 0) stateDescription = "Copied"
    }) {
        Crossfade(copies != 0, animationSpec = tween(150), label = "Copy") { copied ->
            ShellIcon(if (copied) ShellIcons.Check else ShellIcons.ContentCopy, null, Modifier.size(20.dp),
                if (copied) ShellColors.Online else ShellColors.Accent)
        }
    }
}

internal val LocalBanner = staticCompositionLocalOf<(String) -> Unit> { {} }

@Composable
internal fun BannerHost(content: @Composable () -> Unit) {
    var notice by remember { mutableStateOf<String?>(null) }
    val show = remember { { text: String -> notice = text } }
    LaunchedEffect(notice) {
        if (notice != null) { delay(3200); notice = null }
    }
    CompositionLocalProvider(LocalBanner provides show) {
        Box(Modifier.fillMaxSize()) {
            content()
            AnimatedVisibility(visible = notice != null,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = PageGutter, vertical = 12.dp),
                enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
                ShellyNotice(Modifier.widthIn(max = 480.dp)) {
                    NoticeText(notice.orEmpty(), Modifier.clickable { notice = null }.padding(horizontal = 16.dp, vertical = 14.dp))
                }
            }
        }
    }
}

@Composable
internal fun ShellySnackbarHost(state: SnackbarHostState) {
    SnackbarHost(state) { message ->
        ShellyNotice(Modifier.padding(horizontal = PageGutter, vertical = 8.dp).widthIn(max = 480.dp)) {
            val buttons: @Composable () -> Unit = {
                message.visuals.actionLabel?.let { action -> NoticeButton(action, true, onClick = message::performAction) }
                if (message.visuals.withDismissAction) NoticeButton("Dismiss", false, onClick = message::dismiss)
            }
            // Large text needs the whole width for itself.
            if (LocalDensity.current.fontScale > 1.3f) Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 8.dp)) {
                NoticeText(message.visuals.message, Modifier.padding(vertical = 8.dp))
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(Modifier.align(Alignment.End), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) { buttons() }
            } else Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                NoticeText(message.visuals.message, Modifier.weight(1f).padding(vertical = 8.dp))
                buttons()
            }
        }
    }
}

@Composable
internal fun ShellyProgress(
    progress: (() -> Float)?, modifier: Modifier = Modifier,
    trackColor: Color = ShellColors.Raised, color: Color = ShellColors.Accent,
) {
    val bar = modifier.height(5.dp).clip(CircleShape)
    if (progress == null) LinearProgressIndicator(bar, color = color, trackColor = trackColor, strokeCap = StrokeCap.Round)
    else LinearProgressIndicator(progress, bar, color = color, trackColor = trackColor,
        strokeCap = StrokeCap.Round, drawStopIndicator = {})
}

@Composable
internal fun ShellyProgress(modifier: Modifier = Modifier, trackColor: Color = ShellColors.Raised) {
    val tint = ShellColors.TextLo
    val tick = rememberInfiniteTransition(label = "Activity").animateFloat(0f, 8f,
        infiniteRepeatable(tween(800, easing = LinearEasing)), label = "Rotation")
    Box(modifier.progressSemantics(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(20.dp)) {
            repeat(8) { i ->
                rotate(45f * (i + tick.value.toInt())) {
                    drawLine(tint.copy(alpha = .16f + i * .12f), Offset(center.x, size.height * .10f),
                        Offset(center.x, size.height * .28f), size.width * .104f, StrokeCap.Round)
                }
            }
        }
    }
}
