package com.shelly.app.ui.terminal

import com.shelly.app.ui.design.*

import com.shelly.app.ui.components.ShellIcon
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.delay

/** Search and selection buttons fill the bar without making it taller. */
internal val BarButton = Modifier.size(44.dp, TerminalControlHeight)

internal data class SearchHits(val index: Int, val total: Int)

@Composable
internal fun FindOutput(
    query: String,
    change: (String) -> Unit,
    find: (String, Int, (SearchHits?) -> Unit) -> Unit,
    close: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    var hits by remember(query) { mutableStateOf<SearchHits?>(null) }
    var request by remember { mutableIntStateOf(0) }
    fun search(direction: Int) {
        val ticket = ++request
        find(query, direction) { if (ticket == request) hits = it }
    }
    BackHandler(onBack = close)
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        val ticket = ++request
        if (query.isNotEmpty()) delay(180)
        if (ticket == request) search(0)
    }
    val available = query.isNotEmpty()
    Row(
        Modifier.fillMaxWidth().padding(start = 3.dp, end = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            query,
            { change(it.take(512)) },
            Modifier.weight(1f).padding(vertical = 3.dp).focusRequester(focus).semantics {
                contentDescription = "Find output"
            },
            singleLine = true,
            cursorBrush = SolidColor(ShellColors.Accent),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = ShellColors.TextHi),
            keyboardOptions =
                KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (available) search(1) }),
            decorationBox = { inner ->
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 34.dp)
                        .background(ShellColors.Raised, CircleShape)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (
                        !available ||
                            androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.3f
                    )
                        ShellIcon(ShellIcons.compact(ShellIcons.Search), null, Modifier.size(18.dp), ShellColors.Accent)
                    Box(Modifier.weight(1f)) {
                        if (!available)
                            Text(
                                "Find output",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ShellColors.TextLo,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        inner()
                    }
                    hits
                        ?.takeIf { available }
                        ?.let { value ->
                            Text(
                                "${value.index}/${value.total}",
                                Modifier.widthIn(max = 76.dp).clearAndSetSemantics {
                                    liveRegion = LiveRegionMode.Polite
                                    contentDescription =
                                        if (value.total == 0) "No matches"
                                        else "Match ${value.index} of ${value.total}"
                                },
                                color =
                                    if (value.total == 0) ShellColors.Danger
                                    else ShellColors.Accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                }
            },
        )
        ShellyIconButton({ search(-1) }, BarButton, enabled = available) {
            ShellIcon(
                ShellIcons.ExpandLess,
                "Previous match",
                tint = if (available) ShellColors.Accent else ShellColors.Offline,
            )
        }
        ShellyIconButton({ search(1) }, BarButton, enabled = available) {
            ShellIcon(
                ShellIcons.ExpandMore,
                "Next match",
                tint = if (available) ShellColors.Accent else ShellColors.Offline,
            )
        }
        ShellyIconButton(close, BarButton) { ShellIcon(ShellIcons.Close, "Close search") }
    }
}
