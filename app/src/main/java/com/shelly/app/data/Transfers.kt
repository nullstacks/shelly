package com.shelly.app.data

import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.InterruptedIOException
import java.io.OutputStream

private const val ReportEveryBytes = 64 * 1024L

/** Counts bytes as they pass and stops the transfer when [TransferProgress] asks it to. */
private class TransferCounter(private val progress: TransferProgress) {
    private var total = 0L
    private var reported = 0L

    fun add(count: Int) {
        if (count <= 0) return
        TransferWatchdog.progress()
        total += count
        if (total - reported >= ReportEveryBytes) report()
    }

    fun report() {
        reported = total
        if (!progress.onBytes(total) || Thread.currentThread().isInterrupted) throw InterruptedIOException("Transfer canceled.")
    }
}

internal fun InputStream.counted(progress: TransferProgress): InputStream {
    if (progress === TransferProgress.None && !TransferWatchdog.active()) return this
    val counter = TransferCounter(progress)
    return object : FilterInputStream(this) {
        override fun read(): Int = super.read().also { if (it >= 0) counter.add(1) else counter.report() }
        override fun read(b: ByteArray, off: Int, len: Int): Int =
            super.read(b, off, len).also { if (it >= 0) counter.add(it) else counter.report() }
    }
}

internal fun OutputStream.counted(progress: TransferProgress): OutputStream {
    if (progress === TransferProgress.None && !TransferWatchdog.active()) return this
    val counter = TransferCounter(progress)
    return object : FilterOutputStream(this) {
        override fun write(b: Int) { out.write(b); counter.add(1) }
        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); counter.add(len) }
        override fun close() {
            try {
                counter.report()
            } finally {
                super.close()
            }
        }
    }
}
