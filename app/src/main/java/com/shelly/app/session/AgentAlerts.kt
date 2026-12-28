package com.shelly.app.session

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.shelly.app.MainActivity
import com.shelly.app.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow

private const val ChannelId = "agents"
private const val ExtraHost = "agent_host"
private const val ExtraKey = "agent_key"
private const val ExtraAsk = "agent_ask"
private const val ExtraAllow = "agent_allow"

/** What an alert says. [detail] never shows on the lock screen. */
internal class AgentAlert(val hostId: String, val key: String, val title: String, val detail: String, val project: String, val askId: String?)

internal class AlertAnswer(val hostId: String, val key: String, val askId: String, val allow: Boolean)

/** Alerts from a connection Shelly already holds. Nothing is sent through a server. */
internal object AgentAlerts {
    private val replies = MutableSharedFlow<AlertAnswer>(extraBufferCapacity = 8)
    val answers = replies.asSharedFlow()
    /** A session to open, as host and key. Set by a tapped alert and cleared once shown. */
    val opened = MutableStateFlow<Pair<String, String>?>(null)

    private fun tag(hostId: String, key: String) = "$hostId/$key"

    fun show(context: Context, alert: AgentAlert) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(NotificationChannelCompat.Builder(ChannelId, NotificationManagerCompat.IMPORTANCE_HIGH)
            .setName("Coding agents").setDescription("When an agent needs an answer or finishes.").build())
        fun builder() = NotificationCompat.Builder(context, ChannelId).setSmallIcon(R.drawable.ic_classic_nav_sessions).setColor(0xFF8BD9FF.toInt())
            .setContentTitle(alert.title)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val tag = tag(alert.hostId, alert.key)
        val open = Intent(context, MainActivity::class.java).setAction("agent.$tag").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(ExtraHost, alert.hostId).putExtra(ExtraKey, alert.key)
        val note = builder().setContentText(listOf(alert.project, alert.detail).filter(String::isNotBlank).joinToString(" · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOf(alert.project, alert.detail).filter(String::isNotBlank).joinToString("\n")))
            .setContentIntent(PendingIntent.getActivity(context, tag.hashCode(), open, flags)).setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(builder().setContentText(alert.project).build())
        // Older Android can't ask for an unlock first, so there the only choice is to open Shelly.
        if (alert.askId != null && Build.VERSION.SDK_INT >= 31) for (allow in listOf(false, true)) {
            val intent = Intent(context, AgentAlertReceiver::class.java).setAction("$tag/${alert.askId}/$allow").putExtra(ExtraHost, alert.hostId).putExtra(ExtraKey, alert.key)
                .putExtra(ExtraAsk, alert.askId).putExtra(ExtraAllow, allow)
            note.addAction(NotificationCompat.Action.Builder(0, if (allow) "Allow once" else "Decline",
                PendingIntent.getBroadcast(context, 0, intent, flags)).setAuthenticationRequired(true).build())
        }
        manager.notify(tag, 2, note.build())
    }

    fun dismiss(context: Context, hostId: String, key: String) = NotificationManagerCompat.from(context).cancel(tag(hostId, key), 2)

    fun receive(intent: Intent) {
        val host = intent.getStringExtra(ExtraHost) ?: return
        opened.value = host to (intent.getStringExtra(ExtraKey) ?: return)
    }

    internal fun reply(context: Context, intent: Intent) {
        val answer = AlertAnswer(intent.getStringExtra(ExtraHost) ?: return, intent.getStringExtra(ExtraKey) ?: return, intent.getStringExtra(ExtraAsk) ?: return, intent.getBooleanExtra(ExtraAllow, false))
        replies.tryEmit(answer)
        dismiss(context, answer.hostId, answer.key)
    }
}

class AgentAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = AgentAlerts.reply(context, intent)
}
