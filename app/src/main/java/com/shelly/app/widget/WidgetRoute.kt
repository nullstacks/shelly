package com.shelly.app.widget

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shelly.app.MainActivity

internal enum class WidgetPlace { Host, Files, Session, Monitor, NewHost, Home }

internal data class WidgetTarget(
    val place: WidgetPlace, val id: String = "", val at: Long = SystemClock.elapsedRealtime(),
)

/** Where a widget tap wants to go. Held in this process only, so another app cannot supply a destination. */
internal object WidgetRoute {
    var pending by mutableStateOf<WidgetTarget?>(null)

    /** Returns the destination once. A tap left waiting at the lock screen expires instead of opening much later. */
    fun take(now: Long = SystemClock.elapsedRealtime()): WidgetTarget? {
        val target = pending
        pending = null
        return target?.takeIf { now - it.at in 0..Lifetime }
    }

    private const val Lifetime = 120_000L
}

/**
 * MainActivity is exported, so it never accepts a host to connect to. Widgets start this private activity,
 * which records the destination and opens Shelly. The app lock still comes first.
 */
class WidgetLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val place = WidgetPlace.entries.firstOrNull { it.name == intent.getStringExtra(Place) } ?: WidgetPlace.Home
        WidgetRoute.pending = WidgetTarget(place, intent.getStringExtra(Id).orEmpty())
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClass(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        finish()
    }

    internal companion object {
        private const val Place = "place"
        private const val Id = "id"

        fun intent(context: Context, place: WidgetPlace, id: String = ""): Intent =
            Intent(context, WidgetLaunchActivity::class.java)
                .setData(Uri.Builder().scheme("shelly-widget").authority(place.name.lowercase()).appendPath(id).build())
                .putExtra(Place, place.name).putExtra(Id, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
