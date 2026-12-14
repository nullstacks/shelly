package com.shelly.app.ui.components

import androidx.compose.runtime.compositionLocalOf
import com.shelly.app.data.WorkspaceSettings

/** The same persisted preferences drive navigation, shortcuts and tool defaults. */
internal val LocalWorkspace = compositionLocalOf { WorkspaceSettings() }
