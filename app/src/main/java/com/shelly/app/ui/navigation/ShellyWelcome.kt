package com.shelly.app.ui.navigation

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.components.Pose
import com.shelly.app.ui.components.ShellBuddy
import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.design.ShellyButton
import com.shelly.app.ui.theme.ShellColors

internal class ShellyWelcomeState(context: Context) {
    // Keep onboarding separate from workspace imports and backups.
    private val preferences = context.getSharedPreferences("shelly_welcome", Context.MODE_PRIVATE)
    var visible by mutableStateOf(!preferences.getBoolean("completed", false))
        private set

    init {
        // Existing installations predate the completion flag.
        if (visible && context.getSharedPreferences("shelly", Context.MODE_PRIVATE).all.isNotEmpty()) {
            finish()
        }
    }

    fun finish() {
        preferences.edit().putBoolean("completed", true).apply()
        visible = false
    }
}

@Composable
internal fun ShellyWelcome(onStart: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(ShellColors.Surface).safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxSize().padding(horizontal = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) com.shelly.app.ui.theme.PageGutter else 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                ShellBuddy(Modifier.size(144.dp, 128.dp), Pose.Home)
                Spacer(Modifier.height(20.dp))
                Text(
                    "Welcome to Shelly", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge,
                    color = ShellColors.TextHi, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(40.dp))
                Feature(ShellIcons.Terminal, "Open a terminal", "Connect to your servers over SSH.")
                Spacer(Modifier.height(24.dp))
                Feature(ShellIcons.Folder, "Manage files", "Browse, edit and transfer files with SFTP.")
                Spacer(Modifier.height(24.dp))
                Feature(ShellIcons.MonitorHeart, "Check server health", "See CPU, memory and disk usage.")
            }
            ShellyButton(onClick = onStart, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                Text("Get started", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, description: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        ShellIcon(icon, null, Modifier.size(32.dp), ShellColors.Accent)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = ShellColors.TextHi)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = ShellColors.TextLo)
        }
    }
}
