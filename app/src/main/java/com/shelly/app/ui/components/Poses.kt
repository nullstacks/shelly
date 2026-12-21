package com.shelly.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal enum class Pose(val compact: Boolean = false) {
    Home, Sessions, Monitor, Paused, Access, Targets, Runs, Snippets, Commands, Recent,
    Connecting(true), Assistant(true), Files(true), Health(true),
}

@Composable
internal fun ShellBuddy(modifier: Modifier, pose: Pose) = ShellIllustration(modifier, pose)
