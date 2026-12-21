package com.shelly.app.data

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.Session
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

/** A best-effort probe on an already authenticated transport. Never opens a connection or a PTY. */
internal class OsDetector(private val save: (Host, OsType) -> Unit) {
    private val pending = ConcurrentHashMap.newKeySet<Pair<String, String>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun request(host: Host, session: Session) {
        if (host.local || host.os != OsType.AUTO || host.detectedOs != null) return
        val key = host.id to host.endpoint
        if (!pending.add(key)) return
        scope.launch {
            try {
                val channel = session.openChannel("exec") as ChannelExec
                try {
                    channel.setCommand("uname -s; grep '^ID=' /etc/os-release || grep '^ID=' /usr/lib/os-release")
                    val input = channel.inputStream
                    channel.connect(2000)
                    val bytes = ByteArray(512)
                    var used = 0
                    withTimeout(2500) {
                        while (used < bytes.size) {
                            val available = input.available()
                            if (available > 0) {
                                val count = input.read(bytes, used, minOf(available, bytes.size - used))
                                if (count <= 0) break
                                used += count
                            } else if (channel.isClosed) break else delay(35)
                        }
                    }
                    val detected = parse(bytes.decodeToString(0, used), session.serverVersion)
                    if (detected != OsType.UNKNOWN) save(host, detected)
                } finally {
                    channel.disconnect()
                }
            } catch (_: Exception) {
                // Restricted shell, no spare channels, timeout or disconnect. Retry next connection.
            } finally {
                pending.remove(key)
            }
        }
    }

    companion object {
        internal fun parse(output: String, banner: String = ""): OsType {
            val lines = output.lineSequence().map { it.trim().lowercase() }.toList()
            val id = lines.firstOrNull { it.startsWith("id=") }?.substringAfter('=')?.trim('"', '\'')
            return when (id) {
                "ubuntu" -> OsType.UBUNTU
                "debian" -> OsType.DEBIAN
                "arch", "archlinux" -> OsType.ARCH
                "fedora" -> OsType.FEDORA
                "kali" -> OsType.KALI
                "alpine" -> OsType.ALPINE
                "raspbian" -> OsType.RASPI
                "linuxmint" -> OsType.MINT
                "centos" -> OsType.CENTOS
                "rocky" -> OsType.ROCKY
                "almalinux" -> OsType.ALMA
                "rhel" -> OsType.RHEL
                "opensuse", "opensuse-leap", "opensuse-tumbleweed" -> OsType.SUSE
                "freebsd" -> OsType.FREEBSD
                else -> when {
                    "darwin" in lines -> OsType.MACOS
                    "freebsd" in lines -> OsType.FREEBSD
                    "linux" in lines -> OsType.LINUX
                    banner.contains("OpenSSH_for_Windows", true) ||
                        lines.any { it.startsWith("mingw") || it.startsWith("cygwin") } -> OsType.WINDOWS
                    else -> OsType.UNKNOWN
                }
            }
        }
    }
}
