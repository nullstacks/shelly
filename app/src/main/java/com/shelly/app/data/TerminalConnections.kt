package com.shelly.app.data

import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

/** Only live terminals keep a transport open. Each shell owns an independent channel. */
internal class TerminalConnections {
    internal class Entry(val connection: ConnectionChain) {
        var owners = 1
    }

    private val live = mutableMapOf<String, Entry>()

    inner class Lease internal constructor(
        private val id: String,
        private val entry: Entry,
        val reused: Boolean,
    ) : Closeable {
        val connection get() = entry.connection
        private val closed = AtomicBoolean()

        fun retire() = synchronized(this@TerminalConnections) {
            if (live[id] === entry) live.remove(id)
        }

        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            val last = synchronized(this@TerminalConnections) {
                if (--entry.owners == 0) {
                    retire()
                    true
                } else false
            }
            if (last) connection.close()
        }
    }

    @Synchronized fun borrow(id: String): Lease? {
        val entry = live[id] ?: return null
        if (entry.connection.disconnected.isCompleted || entry.connection.sessions.any { !it.isConnected }) {
            live.remove(id)
            return null
        }
        entry.owners++
        return Lease(id, entry, true)
    }

    @Synchronized fun attach(id: String, chain: ConnectionChain, share: Boolean): Lease {
        val entry = Entry(chain)
        if (share) live[id] = entry
        return Lease(id, entry, false)
    }

    // Existing shells keep their leases. New tabs must authenticate again.
    @Synchronized fun invalidate() = live.clear()
}
