package com.shelly.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.theme.ShellColors

@Composable
internal fun ShellIllustration(modifier: Modifier, pose: Pose) {
    val glyph = when (pose) {
        Pose.Home -> ShellIcons.Add
        Pose.Sessions, Pose.Commands -> ShellIcons.Terminal
        Pose.Monitor, Pose.Health -> ShellIcons.MonitorHeart
        Pose.Paused -> ShellIcons.PauseCircle
        Pose.Access -> ShellIcons.Key
        Pose.Targets -> ShellIcons.Dns
        Pose.Runs -> ShellIcons.PlayCircle
        Pose.Snippets -> ShellIcons.DataObject
        Pose.Recent -> ShellIcons.History
        Pose.Connecting -> ShellIcons.Language
        Pose.Assistant -> ShellIcons.AutoAwesome
        Pose.Files -> ShellIcons.Folder
    }
    val tint = ShellColors.Accent
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        val shape = RoundedCornerShape(28)
        Box(Modifier.size(side).background(Brush.linearGradient(listOf(tint.copy(.24f), tint.copy(.04f))), shape)
            .border(1.dp, tint.copy(.22f), shape), contentAlignment = Alignment.Center) {
            if (side >= 48.dp) {
                BrandMark(size = side * .66f)
                Box(Modifier.align(Alignment.BottomEnd).size(side * .38f).shadow(2.dp, CircleShape)
                    .background(ShellColors.Surface, CircleShape), contentAlignment = Alignment.Center) {
                    ShellIcon(glyph, null, Modifier.size(side * .24f), tint)
                }
            } else ShellIcon(glyph, null, Modifier.size(side * .67f), tint)
        }
    }
}
