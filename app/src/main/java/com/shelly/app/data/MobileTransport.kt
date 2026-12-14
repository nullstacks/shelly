package com.shelly.app.data

import android.content.Context
import android.os.ParcelFileDescriptor
import java.io.*
import java.net.InetAddress
import kotlinx.coroutines.*

interface TerminalTransport : Closeable {
    val input: InputStream
    val lost: Boolean

    fun send(bytes: ByteArray)

    fun resize(columns: Int, rows: Int, width: Int, height: Int)
}

internal object Pty {
    init {
        System.loadLibrary("shellypty")
    }

    external fun launch(args: Array<String>): Long

    external fun resize(fd: Int, cols: Int, rows: Int)

    external fun finish(pid: Int)
}

internal class MoshTransport(handle: Long, private val released: () -> Unit) : TerminalTransport {
    private val pid = (handle shr 32).toInt()
    private val master = ParcelFileDescriptor.adoptFd(handle.toInt())
    override val input = ParcelFileDescriptor.AutoCloseInputStream(master)
    private val output = ParcelFileDescriptor.AutoCloseOutputStream(master.dup())
    override val lost = false

    override fun send(bytes: ByteArray) {
        output.write(bytes)
        output.flush()
    }

    override fun resize(columns: Int, rows: Int, width: Int, height: Int) {
        Pty.resize(master.fd, columns, rows)
    }

    override fun close() {
        try {
            Pty.finish(pid)
        } finally {
            runCatching { input.close() }
            runCatching { output.close() }
            released()
        }
    }
}

internal suspend fun DeviceShellRepository.mobile(
    context: Context,
    host: Host,
    release: () -> Unit,
): MoshTransport {
    require(host.jumpHostId == null && storage.note("proxy." + host.id).isBlank()) {
        "Mosh requires a direct UDP route. Choose SSH."
    }
    val bootstrap = execute(host.id, "mosh-server new -s -c 256 -l LANG=C.UTF-8")
    val m =
        Regex("""MOSH CONNECT (\d{1,5}) ([A-Za-z0-9+/]{22})""").find(bootstrap.output)
            ?: error("Mosh server unavailable. Select SSH in Access.")
    return runInterruptible(Dispatchers.IO) {
        val client = File(context.applicationInfo.nativeLibraryDir, "libmoshexec.so")
        check(client.canExecute()) { "No compatible Mosh client. Select SSH." }
        val db = File(context.filesDir, "terminfo")
        val term = File(db, "x/xterm-256color")
        try {
            synchronized(Pty) {
                if (!term.exists()) {
                    term.parentFile!!.mkdirs()
                    context.assets.open("xterm-256color").use { src ->
                        term.outputStream().use { src.copyTo(it) }
                    }
                }
            }
            val addr = InetAddress.getByName(host.address).hostAddress!!
            val result =
                Pty.launch(
                    arrayOf(
                        client.path,
                        addr,
                        m.groupValues[1],
                        "MOSH_KEY=" + m.groupValues[2],
                        "TERMINFO=" + db.path,
                    )
                )
            check(result > 0) { "Unable to open Mosh. Select SSH." }
            MoshTransport(result, release)
        } catch (e: LinkageError) {
            throw java.io.IOException(
                "Mosh is unavailable on this device. Switch to SSH in Access & tunnels.",
                e,
            )
        }
    }
}
