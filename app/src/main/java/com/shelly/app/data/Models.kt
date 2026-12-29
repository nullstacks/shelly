package com.shelly.app.data

import androidx.compose.ui.graphics.Color

/** Stored by name. TAILSCALE needs no secret: the tailnet itself identifies this device. */
enum class AuthType { PASSWORD, KEY, TAILSCALE }

enum class OsType(val label: String) {
    AUTO("Automatic"), UBUNTU("Ubuntu"), DEBIAN("Debian"), ARCH("Arch Linux"), FEDORA("Fedora"),
    KALI("Kali Linux"), ALPINE("Alpine Linux"), RASPI("Raspberry Pi OS"), MINT("Linux Mint"),
    CENTOS("CentOS"), ROCKY("Rocky Linux"), ALMA("AlmaLinux"), RHEL("Red Hat Enterprise Linux"),
    SUSE("openSUSE"), LINUX("Linux"), WINDOWS("Windows"), MACOS("macOS"), FREEBSD("FreeBSD"),
    UNKNOWN("Other system"),
}

data class Host(
    val id: String,
    val label: String,
    val address: String,
    val port: Int = 22,
    val username: String = "root",
    val authType: AuthType = AuthType.KEY,
    val keyId: String? = null,
    val group: String = "Ungrouped",
    val tags: List<String> = emptyList(),
    val os: OsType = OsType.AUTO,
    val online: Boolean = false,
    val lastConnected: String? = null,
    val lastConnectedAt: Long = 0,
    val jumpHostId: String? = null,
    val startupCommand: String = "",
    val keepAliveSec: Int = 30,
    val agentForwarding: Boolean = false,
    val favorite: Boolean = false,
    /** The on-device Alpine environment, not a remote server. Never persisted. */
    val local: Boolean = false,
    val detectedOs: OsType? = null,
) {
    val displayOs: OsType get() = if (os == OsType.AUTO) detectedOs ?: OsType.UNKNOWN else os
    val endpoint: String
        get() {
            if (local) return "alpine · this device"
            val endpointAddress = if (':' in address && !address.startsWith('[')) "[$address]" else address
            return "$username@$endpointAddress:$port"
        }
}

data class SshKey(
    val id: String, val name: String, val type: String, val bits: Int,
    val fingerprint: String, val createdAt: String, val hasPassphrase: Boolean, val publicKey: String,
)

data class Snippet(val id: String, val title: String, val command: String,val folder:String="",val tags:String="",val favorite:Boolean=false)

data class KnownHost(val endpoint: String, val fingerprint: String)

/** How a command reached the shell. */
enum class CommandSource(val label: String) {
    TYPED("Typed"), SNIPPET("Snippet"), PASTE("Pasted"), STARTUP("Startup"), HISTORY("From history"), AI("AI")
}

/** One command sent to a host's shell. [hostLabel] is kept so entries stay readable after the host is deleted. */
data class CommandRecord(
    val id: String,
    val hostId: String,
    val hostLabel: String,
    val command: String,
    val at: Long,
    val source: CommandSource,
)

data class RemoteDirectory(val path: String, val files: List<RemoteFile>)

data class RemoteFile(
    val name: String, val isDir: Boolean, val sizeBytes: Long = 0,
    val modified: String = "", val permissions: String = "",
    /** Modification time in epoch milliseconds, or 0 when the server did not report one. */
    val modifiedAt: Long = 0,
) {
    val hidden: Boolean get() = name.startsWith('.')
}

fun Long.readableSize(): String = when {
    this < 1_024 -> "$this B"
    this < 1_048_576 -> "%.1f KB".format(this / 1_024.0)
    this < 1_073_741_824 -> "%.1f MB".format(this / 1_048_576.0)
    else -> "%.2f GB".format(this / 1_073_741_824.0)
}
