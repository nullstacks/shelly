package com.shelly.app.session

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.shelly.app.MainActivity
import com.shelly.app.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

private const val ChannelId = "sessions"
private const val NotificationId = 1
private const val ActionUpdate = "com.shelly.app.session.UPDATE"
private const val ActionDisconnectAll = "com.shelly.app.session.DISCONNECT_ALL"
private const val ExtraLabels = "labels"

/**
 * Keeps the process alive while terminal tabs are open and Shelly is in the background.
 * The sessions themselves stay in the terminal view model; this only holds a foreground service and its notification.
 */
object SessionKeeper {
    private val disconnects = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits when the user taps Disconnect all in the notification. */
    val disconnectRequests = disconnects.asSharedFlow()

    internal fun requestDisconnectAll() {
        disconnects.tryEmit(Unit)
    }

    /** Shows the session notification for [labels], or removes it when the list is empty. */
    private var started = false
    private var previous: List<String> = emptyList()
    fun update(context: Context, labels: List<String>) {
        val app = context.applicationContext
        if (labels == previous) return
        val intent = Intent(app, SessionService::class.java)
        if (labels.isEmpty()) {
            previous = emptyList()
            if (started) {
                started = false
                app.stopService(intent)
            }
            return
        }
        intent.action = ActionUpdate
        intent.putStringArrayListExtra(ExtraLabels, ArrayList(labels))
        try {
            ContextCompat.startForegroundService(app, intent)
            started = true
            previous = labels.toList()
        } catch (_: IllegalStateException) {
            // Android refuses foreground service starts from the background. The next update from the foreground retries.
        } catch (_: SecurityException) {
        }
    }
}

class SessionService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val manager = NotificationManagerCompat.from(this)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(ChannelId, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName("Open sessions")
                .setDescription("Shows while SSH sessions stay connected in the background.")
                .setShowBadge(false)
                .build(),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ActionDisconnectAll) {
            com.shelly.app.data.Tunnels.stopAll()
            com.shelly.app.ui.sftp.Transfers.items.forEach{it.canceled=true;it.job?.cancel()}
            SessionKeeper.requestDisconnectAll()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val labels = intent?.getStringArrayListExtra(ExtraLabels).orEmpty()
        if (labels.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NotificationId, notification(labels), type)
        return START_NOT_STICKY
    }

    internal fun notification(labels: List<String>): Notification {
        val open = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val disconnect = Intent(this, SessionService::class.java).setAction(ActionDisconnectAll)
        val immutable = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val title = if (labels.size == 1) "Connected to ${labels.first()}" else "${labels.size} connections open"
        val text = if (labels.size == 1) (if (labels[0].startsWith("Agents ·")) "Tap to open Shelly." else "Tap to return to the terminal.") else labels.joinToString(", ")
        val end = PendingIntent.getService(this, 1, disconnect, immutable)
        return NotificationCompat.Builder(this, ChannelId)
            .setSmallIcon(R.drawable.ic_notice)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(noticeAccent(this))
            .addAction(0, if (labels.size == 1) "Disconnect" else "Disconnect all", end)
            .setContentIntent(PendingIntent.getActivity(this, 0, open, immutable))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }
}
