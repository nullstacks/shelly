package com.shelly.app.data

data class SshTarget(val address: String, val username: String?, val port: Int) {
    fun matches(host: Host) = address.equals(host.address, ignoreCase = true) && host.port == port &&
        (username == null || username == host.username)
}

fun parseSshTarget(input: String): SshTarget? {
    val tokens = input.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
    if (tokens.isEmpty()) return null
    val args = if (tokens.first().equals("ssh", ignoreCase = true)) tokens.drop(1) else tokens
    var target: String? = null
    var optionPort: Int? = null
    var i = 0
    while (i < args.size) {
        val arg = args[i++]
        if (arg == "-p" || arg.startsWith("-p")) {
            if (optionPort != null) return null
            val value = if (arg == "-p") args.getOrNull(i++) else arg.drop(2)
            optionPort = value?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        } else {
            if (arg.startsWith('-') || target != null) return null
            target = if (arg.startsWith("ssh://", ignoreCase = true)) arg.drop("ssh://".length) else arg
        }
    }
    val endpoint = target ?: return null
    val user = endpoint.substringBefore('@').takeIf { '@' in endpoint }
    if (user != null && !user.matches(Regex("[A-Za-z0-9_.][A-Za-z0-9_.-]*"))) return null
    val hostAndPort = endpoint.substringAfter('@')
    val match = Regex("""(\[[0-9a-fA-F:.]+]|[A-Za-z0-9_][A-Za-z0-9_.-]*)(?::([0-9]{1,5}))?""")
        .matchEntire(hostAndPort) ?: return null
    val portPart = match.groupValues[2].takeIf(String::isNotEmpty)
    if (optionPort != null && portPart != null) return null
    val port = optionPort ?: portPart?.toIntOrNull() ?: 22
    if (port !in 1..65535) return null
    return SshTarget(match.groupValues[1].removeSurrounding("[", "]"), user, port)
}
