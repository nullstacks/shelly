package com.shelly.app.data

import androidx.compose.ui.graphics.Color

enum class AuthType { PASSWORD, KEY }

enum class OsType(val glyph: String, val tint: Color) {
    UBUNTU("U", Color(0xFFFF8A5B)), DEBIAN("D", Color(0xFFFF5C8A)), LINUX("L", Color(0xFFFFC857)),
    MACOS("M", Color(0xFF9AA5B8)), WINDOWS("W", Color(0xFF4DA3FF)), RASPI("R", Color(0xFF5EEAD4))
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
    val os: OsType = OsType.LINUX,
    val online: Boolean = false,
    val lastConnected: String? = null,
    val lastConnectedAt: Long = 0,
    val jumpHostId: String? = null,
    val startupCommand: String = "",
    val keepAliveSec: Int = 30,
    val agentForwarding: Boolean = false,
) {
    val endpoint: String
        get() {
            val endpointAddress = if (':' in address && !address.startsWith('[')) "[$address]" else address
            return "$username@$endpointAddress:$port"
        }
}

data class SshKey(
    val id: String, val name: String, val type: String, val bits: Int,
    val fingerprint: String, val createdAt: String, val hasPassphrase: Boolean, val publicKey: String,
)

data class Snippet(val id: String, val title: String, val command: String)

data class KnownHost(val endpoint: String, val fingerprint: String)

data class RemoteDirectory(val path: String, val files: List<RemoteFile>)

data class RemoteFile(
    val name: String, val isDir: Boolean, val sizeBytes: Long = 0,
    val modified: String = "", val permissions: String = "",
)

fun Long.readableSize(): String = when {
    this < 1_024 -> "$this B"
    this < 1_048_576 -> "%.1f KB".format(this / 1_024.0)
    this < 1_073_741_824 -> "%.1f MB".format(this / 1_048_576.0)
    else -> "%.2f GB".format(this / 1_073_741_824.0)
}
