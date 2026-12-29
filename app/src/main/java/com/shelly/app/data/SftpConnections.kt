package com.shelly.app.data

import com.jcraft.jsch.ChannelSftp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** An operation owns its transport exclusively. Only successful directory listings
 * may hand the channel to another listing. Reads and writes use fresh channels. */
internal class SftpConnections(private val scope: CoroutineScope) {
    class Transport(val chain: ConnectionChain, var listing: ChannelSftp? = null)
    private class Idle(val transport: Transport, val expiry: Job)
    private val idle = linkedMapOf<String, Idle>()
    @Volatile var generation = 0L
        private set

    @Synchronized fun take(host: String, version: Long): Transport? {
        if (version != generation) return null
        val entry = idle.remove(host) ?: return null
        entry.expiry.cancel()
        return entry.transport
    }

    @Synchronized fun release(host: String, version: Long, transport: Transport) {
        val chain = transport.chain
        if (generation != version || !chain.sessions.all { it.isConnected }) {
            scope.launch { chain.close() }
            return
        }
        idle.remove(host)?.retire()
        if (idle.size >= 3) idle.remove(idle.keys.first())?.retire()
        val expiry = scope.launch {
            delay(30_000)
            val expired = synchronized(this@SftpConnections) {
                if (idle[host]?.transport === transport) idle.remove(host) else null
            }
            expired?.transport?.chain?.close()
        }
        idle[host] = Idle(transport, expiry)
    }

    @Synchronized fun invalidate() {
        generation++
        idle.values.forEach { it.retire() }
        idle.clear()
    }

    private fun Idle.retire() {
        expiry.cancel()
        scope.launch { transport.chain.close() }
    }
}
