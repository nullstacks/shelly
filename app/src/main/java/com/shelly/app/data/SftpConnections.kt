package com.shelly.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Only idle SSH transports are cached. Each operation has exclusive ownership
 * and opens a fresh SFTP channel so cursors, paths and failures can't leak. */
internal class SftpConnections(private val scope: CoroutineScope) {
    private class Idle(val chain: ConnectionChain, val expiry: Job)
    private val idle = linkedMapOf<String, Idle>()
    @Volatile var generation = 0L
        private set

    @Synchronized fun take(host: String, version: Long): ConnectionChain? {
        if (version != generation) return null
        val entry = idle.remove(host) ?: return null
        entry.expiry.cancel()
        return entry.chain
    }

    @Synchronized fun release(host: String, version: Long, chain: ConnectionChain) {
        if (generation != version || !chain.sessions.all { it.isConnected }) {
            scope.launch { chain.close() }
            return
        }
        idle.remove(host)?.retire()
        if (idle.size >= 3) idle.remove(idle.keys.first())?.retire()
        val expiry = scope.launch {
            delay(30_000)
            val expired = synchronized(this@SftpConnections) {
                if (idle[host]?.chain === chain) idle.remove(host) else null
            }
            expired?.chain?.close()
        }
        idle[host] = Idle(chain, expiry)
    }

    @Synchronized fun invalidate() {
        generation++
        idle.values.forEach { it.retire() }
        idle.clear()
    }

    private fun Idle.retire() {
        expiry.cancel()
        scope.launch { chain.close() }
    }
}
