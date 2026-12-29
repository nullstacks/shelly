package com.shelly.app.ui.agents

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.shelly.app.R
import com.shelly.app.session.AgentAlert
import com.shelly.app.session.AlertAnswer
import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.delay

/** Alerts while Shelly is on screen, over whatever page is open. */
@Composable
internal fun ShellyAlertCards(vm: AgentsViewModel, open: (AgentAlert) -> Unit) {
    val newest = vm.cards.lastOrNull()
    // Keeps what leaves readable until it is gone.
    var last by remember { mutableStateOf(newest) }
    if (newest != null) last = newest
    // Nobody has to act on these.
    LaunchedEffect(newest) { if (newest?.needs == false) { delay(5_000); vm.cards.remove(newest) } }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(newest != null, Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            last?.let { alert ->
                ShellyAlertCard(alert, vm.cards.size - 1, { vm.cards.remove(alert) }, { vm.cards.remove(alert); open(alert) }) { allow ->
                    alert.askId?.let { vm.answer(AlertAnswer(alert.hostId, alert.key, it, allow)) }
                }
            }
        }
    }
}

@Composable
internal fun ShellyAlertCard(alert: AgentAlert, more: Int, dismiss: () -> Unit, open: () -> Unit, answer: (Boolean) -> Unit) {
    val faint = colorResource(R.color.notice_faint)
    val close by rememberUpdatedState(dismiss)
    ShellyNotice(Modifier.widthIn(max = 520.dp).pointerInput(Unit) {
        var moved = 0f
        detectVerticalDragGestures(onDragStart = { moved = 0f }) { change, by -> change.consume(); moved += by; if (moved < -24.dp.toPx()) { moved = 0f; close() } }
    }) {
        Column(Modifier.clickable(onClickLabel = "Open agent", onClick = open).semantics {
            liveRegion = LiveRegionMode.Polite
            customActions = listOf(CustomAccessibilityAction("Dismiss") { close(); true })
        }.padding(14.dp)) {
            Row(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(ShellColors.NoticeAccent, fontWeight = FontWeight.Medium)) { append(alert.project) }
                    append(" · " + (alert.model ?: alert.host))
                }, Modifier.weight(1f), color = faint, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                if (more > 0) Text("+$more more", color = faint, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                Box(Modifier.size(28.dp).background(agentTint(alert.kind), CircleShape), contentAlignment = Alignment.Center) {
                    ShellIcon(agentIcon(alert.kind), null, Modifier.size(16.dp), Color.White)
                }
            }
            Text(alert.question ?: alert.title, maxLines = 3, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            if (alert.detail.isNotBlank()) Text(alert.detail, Modifier.padding(top = 2.dp), maxLines = 3, overflow = TextOverflow.Ellipsis,
                color = colorResource(if (alert.needs) R.color.notice_amber else R.color.notice_green), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
                if (alert.askId != null) {
                    NoticeButton("Deny", false, Modifier.weight(1f)) { answer(false) }
                    NoticeButton("Approve", true, Modifier.weight(1f)) { answer(true) }
                } else NoticeButton(if (alert.needs) "Review" else "Open", true, Modifier.weight(1f), open)
            }
        }
    }
}
