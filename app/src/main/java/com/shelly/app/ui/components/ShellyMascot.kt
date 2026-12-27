package com.shelly.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.shelly.app.R

internal enum class Pose(@get:DrawableRes val artwork: Int, val compact: Boolean = false) {
    Home(R.drawable.shelly_home),
    Sessions(R.drawable.shelly_sessions),
    Monitor(R.drawable.shelly_monitor),
    Paused(R.drawable.shelly_paused),
    Access(R.drawable.shelly_access),
    Targets(R.drawable.shelly_targets),
    Runs(R.drawable.shelly_runs),
    Snippets(R.drawable.shelly_snippets),
    Commands(R.drawable.shelly_commands),
    Recent(R.drawable.shelly_recent),
    Chat(R.drawable.shelly_chat),
    Chip(R.drawable.shelly_chip),
    Linux(R.drawable.shelly_linux),
    History(R.drawable.shelly_books),
    Connecting(R.drawable.shelly_connecting, compact = true),
    Assistant(R.drawable.shelly_assistant, compact = true),
    Files(R.drawable.shelly_files, compact = true),
    Health(R.drawable.shelly_health, compact = true),
}

@Composable
internal fun ShellBuddy(modifier: Modifier, pose: Pose) {
    Image(
        painter = painterResource(pose.artwork),
        contentDescription = null,
        modifier = modifier,
    )
}
