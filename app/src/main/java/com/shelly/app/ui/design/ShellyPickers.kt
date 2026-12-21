package com.shelly.app.ui.design

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.launch

internal val LocalTactile = staticCompositionLocalOf { false }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun FontSizeWheel(current: Int, range: IntRange, dismiss: () -> Unit, commit: (Int) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = current.coerceIn(range) - range.first)
    val scope = rememberCoroutineScope()
    val height = 48.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val pixels = with(LocalDensity.current) { height.toPx() }
    val selected by remember(state, pixels) {
        derivedStateOf {
            (state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > pixels / 2) 1 else 0)
                .coerceIn(0, range.last - range.first)
        }
    }
    val feedback = LocalHapticFeedback.current
    val haptics = LocalTactile.current
    LaunchedEffect(selected) {
        if (haptics && state.isScrollInProgress) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    ShellySheet(dismiss) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            ShellyTextButton(dismiss) { Text("Cancel") }
            Text("Text size", style = MaterialTheme.typography.titleMedium)
            ShellyTextButton({ commit(range.first + selected) }, enabled = !state.isScrollInProgress) { Text("Done") }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 8.dp)) {
            val rows = if (maxHeight >= height * 5) 5 else if (maxHeight >= height * 3) 3 else 1
            Box(Modifier.fillMaxWidth().height(height * rows), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().height(height).background(ShellColors.Raised, ControlShape))
                LazyColumn(state = state, contentPadding = PaddingValues(vertical = height * (rows / 2)),
                    flingBehavior = rememberSnapFlingBehavior(state)) {
                    items(range.last - range.first + 1) { index ->
                        Box(Modifier.fillMaxWidth().height(height)
                            .selectable(index == selected, role = Role.RadioButton) {
                                scope.launch { state.animateScrollToItem(index) }
                            }.graphicsLayer {
                                val distance = index - state.firstVisibleItemIndex - state.firstVisibleItemScrollOffset / pixels
                                rotationX = distance * -16f
                                alpha = (1f - kotlin.math.abs(distance) * .33f).coerceIn(.25f, 1f)
                            }, contentAlignment = Alignment.Center) {
                            Text("${range.first + index} sp", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShellyTooltip(label: String, content: @Composable () -> Unit) {
    TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = {
            PlainTooltip(shape = CircleShape, containerColor = ShellColors.TextHi, contentColor = ShellColors.Ink) {
                Text(label, Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.labelMedium)
            }
        }, state = rememberTooltipState(), content = content)
}
