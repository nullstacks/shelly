package com.shelly.app.ui.design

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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.GlassSurface
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.delay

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
                GlassSurface(modifier = Modifier.widthIn(max = 480.dp)) {
                    Text(notice.orEmpty(), Modifier.clickable { notice = null }.padding(horizontal = 20.dp, vertical = 14.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
internal fun ShellySnackbarHost(state: SnackbarHostState) {
    SnackbarHost(state) { message ->
        GlassSurface(modifier = Modifier.padding(horizontal = PageGutter, vertical = 8.dp).widthIn(max = 480.dp)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(message.visuals.message, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                message.visuals.actionLabel?.let { action ->
                    ShellyTextButton(message::performAction) { Text(action) }
                }
                if (message.visuals.withDismissAction) ShellyTextButton(message::dismiss) { Text("Dismiss") }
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
