package com.shelly.app.ui.design

import androidx.annotation.ColorRes
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.R
import com.shelly.app.ui.theme.*

/** The dark card that every notice shares. It looks the same in both themes. */
@Composable
internal fun ShellyNotice(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Surface(
    modifier, shape = RoundedCornerShape(22.dp), color = colorResource(R.color.notice_card), contentColor = colorResource(R.color.notice_text),
    shadowElevation = 10.dp, border = BorderStroke(1.dp, colorResource(R.color.notice_edge)), content = content)

@Composable
internal fun NoticeText(text: String, modifier: Modifier = Modifier) = Row(
    modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Box(Modifier.size(8.dp).background(ShellColors.NoticeAccent, CircleShape))
    Text(text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun NoticeButton(label: String, main: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val fill = if (main) ShellColors.NoticeAccent else colorResource(R.color.notice_quiet)
    Box(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(15.dp)).background(fill).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(label, color = if (fill.luminance() > .3f) Color.Black else Color.White, textAlign = TextAlign.Center, maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
    }
}
