package com.shelly.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shelly.app.R
import com.shelly.app.data.OsType
import com.shelly.app.ui.theme.*

/** Reserved at the end of scrolling content, never around the viewport. */
val LocalDockInset = compositionLocalOf { 0.dp }

val CardBorder: Color @Composable get() = ShellColors.Outline.copy(alpha = if (ShellColors.dark) .9f else .75f)

// region Status & identity

@Composable
fun StatusDot(online: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).background(if (online) ShellColors.Online else ShellColors.Offline, RoundedCornerShape(2.dp)))
}

/** Presence ring that sits on the corner of an avatar. Drawn against the card surface so it reads as a cut-out. */
@Composable
fun StatusBadge(modifier: Modifier = Modifier) {
    Box(
        modifier.size(14.dp).background(ShellColors.Surface, CircleShape).padding(2.dp)
            .background(ShellColors.Online, RoundedCornerShape(2.dp)),
    )
}

@Composable
fun OsAvatar(os: OsType, size: Dp = 44.dp, online: Boolean = false) {
    val icon = when (os) {
        OsType.UBUNTU -> ShellIcons.Dns
        OsType.DEBIAN -> ShellIcons.Storage
        OsType.LINUX -> ShellIcons.Terminal
        OsType.MACOS -> ShellIcons.LaptopMac
        OsType.WINDOWS -> ShellIcons.DesktopWindows
        OsType.RASPI -> ShellIcons.Memory
    }
    Box {
        val tint = if (ShellColors.dark) os.tint else when (os) {
            OsType.UBUNTU, OsType.DEBIAN -> ShellColors.Danger
            OsType.RASPI -> ShellColors.Online
            else -> ShellColors.Sky
        }
        IconTile(icon, tint, size)
        if (online) StatusBadge(Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp))
    }
}

@Composable
fun IconTile(icon: ImageVector, tint: Color, size: Dp = 40.dp) {
    Box(Modifier.size(size).background(tint.copy(alpha = if (ShellColors.dark) .14f else .09f), RoundedCornerShape(28)), contentAlignment = Alignment.Center) {
        ShellIcon(icon, null, tint = tint, modifier = Modifier.size(size * .61f))
    }
}

@Composable
fun TagChip(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono), color = ShellColors.TextHi, maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.background(ShellColors.Raised, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
fun BrandMark(modifier: Modifier = Modifier, size: Dp = 28.dp) {
    Image(painterResource(R.drawable.ic_shelly), contentDescription = null, modifier = modifier.size(size))
}

// endregion

// region Page structure

/** Keeps lists and forms at a readable width and centred on tablets. */
@Composable
fun ConstrainedContent(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = ContentMaxWidth).fillMaxSize(), content = content)
    }
}

/**
 * Top-level screen frame: a Material medium top app bar that collapses as the content scrolls,
 * with slots for the screen's single FAB and snackbars.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    /** Replaces the title text, for example with an expanded search field. */
    titleContent: (@Composable () -> Unit)? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = if (compact) modifier.fillMaxSize() else modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
        containerColor = Color.Transparent,
        contentColor = ShellColors.TextHi,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            val colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent, scrolledContainerColor = ShellColors.Surface,
                navigationIconContentColor = ShellColors.TextHi, titleContentColor = ShellColors.TextHi,
                actionIconContentColor = ShellColors.TextLo,
            )
            val heading: @Composable () -> Unit = titleContent ?: {
                Text(title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (compact) {
                Column {
                    TopAppBar(title = heading, navigationIcon = navigationIcon, actions = actions, colors = colors)
                    HorizontalDivider(color = CardBorder)
                }
            } else {
                MediumTopAppBar(title = heading, navigationIcon = navigationIcon, actions = actions, colors = colors, scrollBehavior = scroll)
            }
        },
        // This empty slot positions the FAB and snackbar above the floating navigation.
        bottomBar = { Spacer(Modifier.height(LocalDockInset.current)) },
        floatingActionButton = floatingActionButton,
        snackbarHost = snackbarHost,
    ) { padding ->
        val top = PaddingValues(top = padding.calculateTopPadding())
        ConstrainedContent(Modifier.padding(top).consumeWindowInsets(top), content)
    }
}

/** A quiet overline that groups content without competing with it. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, topPadding: Dp = 20.dp, bottomPadding: Dp = 8.dp) {
    Text(
        text, modifier.padding(start = 4.dp, top = topPadding + 4.dp, bottom = bottomPadding)
            .semantics { heading() }.sectionMarker(ShellColors.Accent),
        color = ShellColors.TextLo, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun SurfaceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = CardShape, color = ShellColors.Surface, border = BorderStroke(1.dp, CardBorder)) {
        Column(content = content)
    }
}

/**
 * Related rows share one surface, separated by inset hairlines, instead of each row
 * carrying its own card and border.
 */
@Composable
fun ListGroup(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) SectionLabel(title, topPadding = 12.dp)
        SurfaceCard(content = content)
    }
}

/** Hairline between rows of a [ListGroup], aligned with the row text rather than the icon. */
@Composable
fun GroupDivider(startInset: Dp = 64.dp) =
    HorizontalDivider(Modifier.padding(start = startInset), thickness = 1.dp, color = CardBorder)

// endregion

// region Actions

@Composable
fun PrimaryAction(label: String, icon: ImageVector, onClick: () -> Unit, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick, Modifier.pressFeedback(interaction), enabled = enabled, shape = ControlShape,
        contentPadding = ActionPadding, interactionSource = interaction,
    ) {
        ShellIcon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

/** The one floating action a screen owns. Collapses to its icon while the list is scrolled. */
@Composable
fun ShellFab(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, expanded: Boolean = true) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        expanded = expanded,
        shape = ControlShape,
        containerColor = ShellColors.Accent,
        contentColor = ShellColors.Ink,
        icon = { ShellIcon(icon, contentDescription = if (expanded) null else label) },
        text = { Text(label) },
    )
}

// endregion

// region Inputs

@Composable
fun ShellTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    monospace: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Next),
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val textStyle = MaterialTheme.typography.bodyLarge
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        label = { Text(label) },
        leadingIcon = leadingIcon?.let { icon -> { ShellIcon(icon, null) } },
        trailingIcon = trailingIcon,
        isError = isError,
        supportingText = supportingText?.let { message -> { Text(message) } },
        textStyle = if (monospace) textStyle.copy(fontFamily = Mono) else textStyle,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        shape = ControlShape,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = ShellColors.Surface,
            focusedContainerColor = ShellColors.Surface,
            errorContainerColor = ShellColors.Surface,
            unfocusedBorderColor = ShellColors.FieldOutline,
        ),
    )
}

/** Filled, fully rounded search field with its own clear affordance. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    /** A 48 dp field for dense toolbars; the default matches Material's 56 dp text field. */
    compact: Boolean = false,
) {
    if (compact) {
        CompactSearchField(value, onValueChange, placeholder, modifier)
        return
    }
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { ShellIcon(ShellIcons.Search, null) },
        trailingIcon = {
            if (value.isNotEmpty()) IconButton({ onValueChange("") }) { ShellIcon(ShellIcons.Close, "Clear search") }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = CardShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = ShellColors.Raised,
            unfocusedContainerColor = ShellColors.Raised,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
internal fun ShellSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked, onCheckedChange, modifier = modifier, enabled = enabled,
        thumbContent = {
            ShellIcon(if (checked) ShellIcons.Check else ShellIcons.Remove, null, Modifier.size(16.dp))
        },
        colors = SwitchDefaults.colors(
            uncheckedThumbColor = ShellColors.TextLo,
            uncheckedTrackColor = ShellColors.Raised,
            uncheckedBorderColor = ShellColors.FieldOutline,
        ),
    )
}

/** The row owns the touch target and the switch reflects its state. */
@Composable
fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
) {
    Row(
        modifier.fillMaxWidth()
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = 64.dp).padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) IconTile(icon, if (enabled) ShellColors.Accent else ShellColors.Offline, 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (enabled) ShellColors.TextHi else ShellColors.TextLo)
            if (subtitle != null) Text(subtitle, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
        }
        ShellSwitch(checked, null, enabled = enabled)
    }
}

// endregion

// region Feedback

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    action: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp).background(ShellColors.AccentSurface, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
            ShellIcon(icon, null, Modifier.size(30.dp), tint = ShellColors.Accent)
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            description, Modifier.widthIn(max = 320.dp), color = ShellColors.TextLo,
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
        )
        action()
    }
}

/** Inline result of an operation. Announced to screen readers when it appears. */
@Composable
internal fun StatusBanner(
    message: String,
    failed: Boolean,
    modifier: Modifier = Modifier,
    successPose: Pose? = null,
) {
    val tint = if (failed) ShellColors.Danger else ShellColors.Online
    Row(
        modifier.fillMaxWidth().background(tint.copy(alpha = .12f), ControlShape).padding(12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (failed) ShellIcon(ShellIcons.Error, null, Modifier.size(20.dp), tint = tint)
        else if (successPose != null) ShellBuddy(Modifier.size(28.dp), successPose)
        else ShellIcon(ShellIcons.Check, null, Modifier.size(20.dp), tint = tint)
        Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

// endregion

@Composable
private fun CompactSearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier) {
    val shape = ControlShape
    BasicTextField(
        value, onValueChange,
        modifier.fillMaxWidth().heightIn(min = 48.dp),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = ShellColors.TextHi),
        cursorBrush = SolidColor(ShellColors.Accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        decorationBox = { field ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).background(ShellColors.Raised, shape).padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShellIcon(ShellIcons.Search, null, Modifier.size(20.dp), tint = ShellColors.TextLo)
                Box(Modifier.weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(placeholder, color = ShellColors.TextLo, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    field()
                }
                if (value.isNotEmpty()) {
                    IconButton({ onValueChange("") }, Modifier.size(48.dp)) {
                        ShellIcon(ShellIcons.Close, "Clear search", Modifier.size(18.dp), tint = ShellColors.TextLo)
                    }
                }
            }
        },
    )
}
