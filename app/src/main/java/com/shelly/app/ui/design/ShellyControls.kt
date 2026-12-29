package com.shelly.app.ui.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.shelly.app.ui.components.*
import com.shelly.app.ui.theme.*

@Composable
private fun AlertButton(
    role: AlertRole, onClick: () -> Unit, enabled: Boolean, modifier: Modifier, content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val (fill, label) = when (role) {
        AlertRole.Primary -> ShellColors.Accent to MaterialTheme.colorScheme.onPrimary
        AlertRole.Danger -> DangerFill to Color.White
        AlertRole.Neutral -> ShellColors.Raised to ShellColors.TextHi
    }
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 52.dp).pressFeedback(source), enabled = enabled,
        shape = ControlShape, interactionSource = source,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = label,
            disabledContainerColor = ShellColors.Raised.copy(.6f), disabledContentColor = ShellColors.TextLo.copy(.6f))) {
        ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center), content = { content() })
    }
}

/** White text stays readable on this red in every appearance. The brighter text red does not allow that. */
private val DangerFill = Color(0xFFD70015)

@Composable
internal fun ShellyButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = CircleShape, contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    interactionSource: MutableInteractionSource? = null, content: @Composable RowScope.() -> Unit,
) {
    LocalAlertRole.current?.let { return AlertButton(it, onClick, enabled, modifier, content) }
    val source = interactionSource ?: remember { MutableInteractionSource() }
    Button(onClick, modifier.pressFeedback(source), enabled, shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = ShellColors.Accent),
        contentPadding = contentPadding, interactionSource = source, content = content)
}

@Composable
internal fun ShellyTextButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp),
    colors: ButtonColors = ButtonDefaults.textButtonColors(), content: @Composable RowScope.() -> Unit,
) {
    LocalAlertRole.current?.let { return AlertButton(it, onClick, enabled, modifier, content) }
    val source = remember { MutableInteractionSource() }
    TextButton(onClick, modifier.pressFeedback(source), enabled, colors = colors,
        interactionSource = source, contentPadding = contentPadding, content = content)
}

@Composable
internal fun ShellySecondaryButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = CircleShape, contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    border: BorderStroke? = null, content: @Composable RowScope.() -> Unit,
) {
    LocalAlertRole.current?.let { return AlertButton(it, onClick, enabled, modifier, content) }
    val source = remember { MutableInteractionSource() }
    FilledTonalButton(onClick, modifier.pressFeedback(source), enabled, shape = shape, border = border,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor =
            if (ShellColors.dim) ShellColors.AccentSurface else ShellColors.Accent.copy(.12f),
            contentColor = ShellColors.Accent), interactionSource = source, contentPadding = contentPadding, content = content)
}

@Composable
internal fun ShellyIconButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    IconButton(onClick, modifier.pressFeedback(source), enabled = enabled, interactionSource = source,
        colors = IconButtonDefaults.iconButtonColors(contentColor = ShellColors.Accent), content = content)
}

@Composable
internal fun ShellyFilledIconButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = CircleShape, content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    FilledIconButton(onClick, modifier.pressFeedback(source), enabled = enabled, shape = shape,
        interactionSource = source, content = content)
}

@Composable
internal fun ShellyFilter(
    selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
    modifier: Modifier = Modifier, shape: Shape = CircleShape,
    leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
) {
    val fill by animateColorAsState(if (selected) ShellColors.Accent else ShellColors.Raised, label = "Filter")
    val source = remember { MutableInteractionSource() }
    FilterChip(selected, onClick, label, modifier.pressFeedback(source), leadingIcon = leadingIcon,
        trailingIcon = trailingIcon, interactionSource = source, shape = shape, border = null,
        colors = FilterChipDefaults.filterChipColors(containerColor = fill, selectedContainerColor = fill,
            labelColor = ShellColors.TextHi, selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
            selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimary))
}

@Composable
internal fun ShellyCheck(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val fill by animateColorAsState(if (checked) ShellColors.Accent else Color.Transparent, label = "Selection")
    val toggle = if (onCheckedChange == null) Modifier else Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .toggleable(checked, enabled, Role.Checkbox, onValueChange = onCheckedChange)
    Box(modifier.then(toggle).graphicsLayer { alpha = if (enabled) 1f else .45f }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(22.dp).background(fill, CircleShape)
            .border(1.5.dp, if (checked) fill else ShellColors.FieldOutline, CircleShape), contentAlignment = Alignment.Center) {
            if (checked) ShellIcon(ShellIcons.compact(ShellIcons.Check), null, Modifier.size(16.dp), MaterialTheme.colorScheme.onPrimary)
        }
    }
}

/** A labeled check whose circle meets the content edge. The whole row toggles. */
@Composable
internal fun ShellyCheckRow(
    checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, content: @Composable () -> Unit,
) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
        ShellyCheck(checked, null, enabled = enabled)
        Box(Modifier.weight(1f)) { content() }
    }
}

/** An on or off choice that sits among form fields and shares their shape, height and inset. */
@Composable
internal fun ShellyToggleField(
    label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
) {
    Row(modifier.fillMaxWidth().clip(ControlShape).background(fieldFill())
        .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
        .heightIn(min = 56.dp).padding(horizontal = CardInset, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        ShellyToggle(checked, null, enabled = enabled)
    }
}

@Composable
internal fun ShellyToggle(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val track by animateColorAsState(if (checked) Color(0xFF34C759) else ShellColors.TextLo.copy(.28f), label = "Switch")
    val offset by animateDpAsState(if (checked) 20.dp else 0.dp, ShellyMotion.thumb, label = "Thumb")
    val toggle = if (onCheckedChange == null) Modifier else Modifier.heightIn(min = 48.dp)
        .toggleable(checked, enabled, Role.Switch, onValueChange = onCheckedChange)
    Box(modifier.then(toggle).graphicsLayer { alpha = if (enabled) 1f else .45f }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(51.dp, 31.dp).background(track, CircleShape).padding(2.dp)) {
            Box(Modifier.offset(x = offset).size(27.dp).shadow(2.dp, CircleShape).background(Color.White, CircleShape))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShellySlider(value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int = 0, onValueChangeFinished: (() -> Unit)? = null) {
    val source = remember { MutableInteractionSource() }
    Slider(value, onValueChange, modifier, valueRange = valueRange, steps = steps,
        interactionSource = source, onValueChangeFinished = onValueChangeFinished,
        thumb = { Box(Modifier.size(28.dp).shadow(3.dp, CircleShape).background(Color.White, CircleShape)) },
        track = {
            val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(ShellColors.TextLo.copy(.22f))) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(ShellColors.Accent))
            }
        })
}

@Composable
internal fun ShellySegments(
    labels: List<String>, index: Int, enabled: Boolean = true, role: Role = Role.RadioButton,
    /** Positions that cannot be chosen now. Say why next to the control. */
    unavailable: Set<Int> = emptySet(), select: (Int) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup().background(ShellColors.Raised, ControlShape).padding(3.dp)) {
        val width = maxWidth / labels.size
        val x by animateDpAsState(width * index, ShellyMotion.selection, label = "Selection")
        // At the largest text sizes a word can be wider than its segment. Shrink it instead of breaking it.
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val base = MaterialTheme.typography.labelLarge
        val room = with(androidx.compose.ui.platform.LocalDensity.current) { (width - 10.dp).toPx() }
        val fit = remember(labels, base, room, measurer) {
            val words = labels.flatMap { it.split(' ') }
            // Android scales large text unevenly, so measure each size rather than working out a ratio.
            generateSequence(1f) { it - .05f }.takeWhile { it > .5f }.firstOrNull { scale ->
                words.all { measurer.measure(it, base.copy(fontSize = base.fontSize * scale, fontWeight = FontWeight.SemiBold)).size.width <= room }
            } ?: .5f
        }
        Box(Modifier.matchParentSize().offset(x = x)) {
            Box(Modifier.width(width).fillMaxHeight().shadow(2.dp, RoundedCornerShape(10.dp))
                .background(ShellColors.Surface, RoundedCornerShape(10.dp)))
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            labels.forEachIndexed { position, label ->
                Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).clip(ControlShape)
                    .selectable(index == position, enabled = enabled && position !in unavailable, role = role) { select(position) }.padding(5.dp),
                    contentAlignment = Alignment.Center) {
                    val off = position in unavailable
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(label, style = base.copy(fontSize = base.fontSize * fit), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = if (off) ShellColors.TextLo else Color.Unspecified,
                            fontWeight = if (index == position) FontWeight.SemiBold else FontWeight.Normal)
                        if (off) Text("N/A", Modifier.background(ShellColors.TextLo.copy(.16f), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
                            style = MaterialTheme.typography.labelSmall, color = ShellColors.TextLo, maxLines = 1)
                    }
                }
            }
        }
    }
}
