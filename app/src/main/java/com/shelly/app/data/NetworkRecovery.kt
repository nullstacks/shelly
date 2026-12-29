package com.shelly.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** One application-scoped callback. Never tear down a working shell on a route change. */
internal object NetworkRecovery {
    private val available = MutableStateFlow(0L)
    private var installed = false

    @Synchronized fun install(context: Context, invalidate: () -> Unit) {
        if (installed) return
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var current = runCatching { manager.activeNetwork }.getOrNull()
            override fun onAvailable(network: Network) {
                if (network == current) return
                current = network
                invalidate()
                available.value++
            }

            override fun onLost(network: Network) {
                if (network != current) return
                current = null
                invalidate()
            }
        }
        try {
            manager.registerDefaultNetworkCallback(callback)
            installed = true
        } catch (_: RuntimeException) {
            // Keep the normal retry timer if callbacks are unavailable.
        }
    }

    suspend fun waitForRetry(millis: Long, changes: kotlinx.coroutines.flow.StateFlow<Long> = available) {
        val before = changes.value
        withTimeoutOrNull(millis) { changes.first { it != before } }
    }
}
