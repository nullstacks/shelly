package com.shelly.app.ui.ai.agent

/** How far the agent may go before it has to ask. Ordered from strictest to loosest. */
internal enum class AgentLevel(val title: String, val hint: String) {
    ReadOnly("Read only", "Looks around. Changes are blocked."),
    Ask("Ask for changes", "Checks run on their own. Changes wait for you."),
    Auto("Auto", "Makes changes on its own. Destructive commands still ask."),
}

internal enum class Effect { Read, Change, Danger }

/** What a request would do, decided on this device. The model's own description is never used. */
internal data class Verdict(val effect: Effect, val reason: String = "", val secret: Boolean = false)

internal enum class Ruling { Run, Ask, Block }

internal fun rule(level: AgentLevel, verdict: Verdict): Ruling = when {
    level == AgentLevel.ReadOnly && verdict.effect != Effect.Read -> Ruling.Block
    verdict.secret || verdict.effect == Effect.Danger -> Ruling.Ask
    verdict.effect == Effect.Change && level == AgentLevel.Ask -> Ruling.Ask
    else -> Ruling.Run
}

/** Text that could look different on screen from what the shell receives. */
internal fun hasHiddenCharacters(text: String) = text.any {
    (it.isISOControl() && it != '\n' && it != '\t') || it == '\u2028' || it == '\u2029' ||
        Character.getType(it) == Character.FORMAT.toInt()
}

/**
 * A guardrail, not a sandbox. Only commands on a strict list count as read-only, and anything unclear is a change.
 */
internal fun judgeCommand(command: String): Verdict {
    val segments = parseSimple(command)
    val plain = command.replace("\\", "").replace("'", "").replace("\"", "")
    val secret = namesSecret(command) || namesSecret(plain) ||
        plain.split(Regex("[\\s=:]+")).any { hiddenGlob.containsMatchIn(it) }
    if (segments != null && segments.all(::readsOnly)) return Verdict(Effect.Read, secretReason(secret), secret)
    for ((pattern, reason) in dangers) {
        if (pattern.containsMatchIn(command) || pattern.containsMatchIn(plain)) return Verdict(Effect.Danger, reason, secret)
    }
    return Verdict(Effect.Change, if (secret) secretReason(true) else "This command may change the host.", secret)
}

internal fun judgeRead(path: String) = namesSecret(path).let { Verdict(Effect.Read, secretReason(it), it) }

internal fun judgeWrite(path: String): Verdict {
    val secret = namesSecret(path)
    return if (sensitiveTarget.containsMatchIn(path)) Verdict(Effect.Danger, "This file controls sign-in, startup or system access.", secret)
    else Verdict(Effect.Change, if (secret) secretReason(true) else "This edits a file on the host.", secret)
}

private fun secretReason(secret: Boolean) =
    if (secret) "This may contain passwords or keys. Its contents would go to your AI provider." else ""

private val secrets = Regex(
    """(?i)(?:^|[/\s"'=@])(?:\.env(?!\.(?:example|sample|template)\b)(?:\.[\w-]+)?|\.netrc|\.pgpass|\.npmrc|\.pypirc|\.git-credentials|\.htpasswd|\.my\.cnf|\.vault-token|g?shadow-?|sudoers)(?=$|[\s"';|&)*?/])""" +
        """|id_(?:rsa|dsa|ecdsa|ed25519)(?!\.pub)|\.ssh/?(?=$|[\s"';|&)*?])|\.ssh/(?!known_hosts|authorized_keys|config\b|[^\s/]*\.pub\b)""" +
        """|\.(?:pem|key|p12|pfx|kdbx|jks|keystore|ppk)(?=$|[\s"';|&)])|\.(?:aws|gnupg|kube|azure)(?=$|[/\s"';|&)*?])|\.docker/config""" +
        """|\.config/(?:gcloud|gh|rclone)|/environ\b|(?:credentials?|secrets?)(?:\.(?:json|ya?ml|toml|txt|env|ini|xml))(?=$|[\s"';|&)])|(?:^|/)credentials$|wp-config\.php"""
)

internal fun namesSecret(text: String) = secrets.containsMatchIn(text)

/** `.e*` or `.*` can expand to a hidden secret. */
private val hiddenGlob = Regex("""(?:^|/)\.(?!\.?/)[^/]*[*?\[]""")

private val sensitiveTarget = Regex(
    """(?i)^/(?:boot|dev|proc|sys)/|^/etc/(?:sudoers|passwd|shadow|gshadow|group|fstab|crypttab|ssh/|pam\.d/|security/|cron|init|systemd/|ld\.so)|/authorized_keys$|/\.ssh/|^/(?:var/spool/cron|usr/s?bin|s?bin|lib)"""
)

private const val Shell = """(?:ba|z|da|k|a|fi|c|tc)?sh"""
private const val Script = """(?:python[\d.]*|perl|ruby|node|php|lua)"""

private val dangers: List<Pair<Regex, String>> = listOf(
    """\brm\b[^|;&\n]*\s(?:-[a-zA-Z]*[rR]|--recursive|--no-preserve-root)""" to "This deletes folders and everything in them.",
    """\brm\b[^|;&\n]*[*?]""" to "This deletes every file that matches a pattern.",
    """\bfind\b[^|;\n]*-(?:delete|(?:exec|ok)(?:dir)?\s+(?:\S*/)?(?:rm|sh|bash))|\bxargs\b[^;\n]*\b(?:rm|$Shell)\b""" to "This can delete many files at once.",
    """\b(?:shred|wipefs|fdisk|sfdisk|sgdisk|gdisk|parted|cryptsetup|blkdiscard|mdadm|dd|zpool|mke2fs|mkswap)\b|\bmkfs|\b(?:lv|vg|pv)(?:remove|reduce|create|resize)\b|\bzfs\s+(?:destroy|rollback)|\bbtrfs\b.*\bdelete\b|>\s*/dev/(?:sd|hd|vd|xvd|nvme|mmcblk|disk|mapper)""" to "This works directly on disks and can erase data.",
    """\b(?:reboot|shutdown|halt|poweroff|telinit)\b|\binit\s+[016]\b|\bsystemctl\b[^|;&\n]*\s(?:reboot|poweroff|halt|suspend|hibernate|kexec|isolate|rescue|emergency)\b""" to "This restarts or shuts down the host.",
    """\b(?:systemctl|service|rc-service)\b[^|;&\n]*\b(?:sshd?|dropbear|networking|network|NetworkManager|systemd-networkd|netplan)\b""" to "This could cut your connection to the host.",
    """\b(?:iptables|ip6tables|nft|ufw|firewall-cmd|pfctl|netplan|ifdown|ifconfig|nmcli)\b|\bip\s[^|;&\n]*\b(?:down|del|delete|flush|add|replace|set)\b""" to "This changes the firewall or network and could lock you out.",
    """\b(?:useradd|adduser|usermod|userdel|deluser|groupadd|groupdel|groupmod|gpasswd|passwd|chpasswd|visudo|chsh)\b|authorized_keys|/etc/(?:sudoers|passwd|shadow|group|pam\.d|ssh|fstab)""" to "This changes accounts or system access.",
    """\b(?:chmod|chown|chgrp|setfacl|chattr)\b[^|;&\n]*\s(?:-[a-zA-Z]*R|--recursive)""" to "This changes permissions on many files.",
    """\bgit\b[^|;&\n]*\bpush\b[^|;&\n]*(?:\s-[a-zA-Z]*f|--force|--mirror|--delete|\s\+)|\bgit\b[^|;&\n]*(?:\breset\b.*--hard|\bclean\b|\bfilter-branch\b|\bcheckout\s+(?:--|\.)|\brestore\b|\bstash\s+(?:drop|clear)|\bbranch\s+-D)""" to "This discards or overwrites work in Git.",
    """(?i)\b(?:drop|truncate)\s+(?:table|database|schema|user)\b|\bdelete\s+from\b|\bdropdb\b|\bflushall\b|\bflushdb\b""" to "This deletes data from a database.",
    """\b(?:docker|podman|nerdctl)\b[^|;&\n]*\b(?:prune|rm|rmi|kill|down)\b|\bkubectl\b[^|;&\n]*\b(?:delete|drain)\b|\bterraform\b[^|;&\n]*\b(?:destroy|apply)\b|\bhelm\b[^|;&\n]*\b(?:uninstall|delete)\b""" to "This removes containers or infrastructure.",
    """\b(?:apt|apt-get|dnf|yum|apk|pacman|zypper|brew|snap)\b[^|;&\n]*(?:\b(?:remove|purge|autoremove|del|erase|uninstall|dist-upgrade|full-upgrade)\b|\s-R)""" to "This removes or replaces installed packages.",
    """\btruncate\b|\brsync\b[^|;&\n]*--(?:delete|remove)|\bmv\b[^|;&\n]*/dev/null|\bcrontab\s+(?:-\w+\s+)*-r|\bkill(?:all)?\b[^|;&\n]*\s-1(?:\s*$|\s)|:\(\)\s*\{""" to "This can destroy data or stop running work.",
    """\b(?:eval|source|nsenter|chroot|unshare)\b|(?:^|[;&|\n])\s*\.\s|(?:^|[;&|\n])\s*(?:sudo\s+(?:-\S+\s+)*)?[$`]""" to "Shelly can’t tell what this will run.",
    """\b$Shell\s+(?:-\S+\s+)*-\w*[cs]\b|\|\s*(?:\S*sudo\s+(?:-\S+\s+)*)?(?:\S*/)?(?:env\s+)?(?:$Shell|$Script)\b|\b(?:$Shell|$Script)\b[^|;&\n]*<|\b$Script\s+(?:-\S+\s+)*-(?:c|e|r|pe|ne)\b|\bawk\b.*\b(?:system|getline)\b""" to "This runs a script that Shelly can’t check.",
    """\bbase64\b[^|;&\n]*\s(?:-d|-D|--decode)|\bxxd\s+-r""" to "This decodes hidden content.",
    """\b(?:ssh|scp|sftp|telnet|nc|ncat|socat)\s""" to "This connects to another machine.",
).map { (pattern, reason) -> Regex(pattern) to reason }

/** Splits a command into plain segments, or returns null for shell syntax that isn't on the safe list. */
internal fun parseSimple(command: String): List<List<String>>? {
    if (hasHiddenCharacters(command)) return null
    // Harmless redirections are removed first. Any other redirection fails below.
    val text = command.trim()
    val segments = mutableListOf<List<String>>()
    var words = mutableListOf<String>()
    var word: StringBuilder? = null
    var i = 0
    fun endWord() { word?.let { words.add(it.toString()) }; word = null }
    fun endSegment(): Boolean {
        endWord()
        if (words.isEmpty()) return false
        segments.add(words)
        words = mutableListOf()
        return true
    }
    fun put(c: Char) { word = (word ?: StringBuilder()).append(c) }
    fun variable(at: Int) = text.getOrNull(at + 1)?.let { it.isLetter() || it == '_' || it == '?' } == true
    while (i < text.length) {
        val c = text[i]
        when {
            c == '\'' -> {
                val end = text.indexOf('\'', i + 1)
                if (end < 0) return null
                word = word ?: StringBuilder()
                for (at in i + 1 until end) put(quoted(text[at]))
                i = end
            }
            c == '"' -> {
                word = word ?: StringBuilder()
                i++
                while (true) {
                    val d = text.getOrNull(i) ?: return null
                    if (d == '"') break
                    if (d == '`' || (d == '$' && text.getOrNull(i + 1).let { it == '(' || it == '{' })) return null
                    if (d == '\\') { put(quoted(text.getOrNull(++i) ?: return null)) } else put(if (d == '$') d else quoted(d))
                    i++
                }
            }
            c == '\\' -> { i++; val next = text.getOrNull(i) ?: return null; if (next == '\n') return null; put(quoted(next)) }
            c == ' ' || c == '\t' -> endWord()
            c == '\n' || c == ';' -> if (!endSegment() && c == ';') return null
            c == '|' -> {
                if (!endSegment()) return null
                if (text.getOrNull(i + 1) == '|') i++ else if (text.getOrNull(i + 1) == '&') return null
            }
            c == '&' -> {
                if (text.startsWith("&>/dev/null", i) && boundary(text, i + 11)) { endWord(); i += 10 }
                else if (text.getOrNull(i + 1) == '&') { if (!endSegment()) return null; i++ } else return null
            }
            c == '>' -> {
                if (word != null && word.toString() !in setOf("1", "2")) return null
                word = null
                val match = listOf("> /dev/null", ">/dev/null", ">&1", ">&2").firstOrNull { text.startsWith(it, i) && boundary(text, i + it.length) }
                    ?: return null
                i += match.length - 1
            }
            c == '$' -> { if (!variable(i)) return null; put(c) }
            c == '#' && word == null -> return null
            c in "`<(){}" -> return null
            else -> put(c)
        }
        i++
    }
    endWord()
    if (words.isNotEmpty()) segments.add(words)
    return segments.takeIf { it.isNotEmpty() }
}

/** Quoted wildcards and dollar signs are never expanded, so they are kept apart from the ones the shell replaces. */
private fun quoted(c: Char) = when (c) { '*' -> '\uE000'; '?' -> '\uE001'; '[' -> '\uE002'; '$' -> '\uE003'; else -> c }

private fun boundary(text: String, at: Int) = text.getOrNull(at).let { it == null || it.isWhitespace() || it in ";|&" }

private val binFolders = listOf("/usr/bin/", "/usr/sbin/", "/bin/", "/sbin/")
private val plainReads = setOf(
    "ls", "pwd", "whoami", "id", "uname", "uptime", "df", "du", "free", "ps", "cat", "head", "tail", "wc", "grep", "egrep",
    "fgrep", "zgrep", "zcat", "stat", "which", "nproc", "lscpu", "lsblk", "lsusb", "lspci", "lsmod", "cut", "tr", "nl", "tac",
    "rev", "basename", "dirname", "realpath", "readlink", "echo", "printf", "true", "false", "test", "[", "md5sum", "sha1sum",
    "sha256sum", "cmp", "diff", "column", "strings", "hexdump", "od", "jq", "who", "w", "last", "vmstat", "iostat", "lsof",
    "netstat", "sleep", "cd", "type", "groups", "arch", "getconf", "findmnt", "pgrep", "pidof",
)
private val versioned = setOf("python", "python3", "node", "npm", "java", "go", "gcc", "php", "ruby", "cargo", "rustc", "docker", "podman", "git", "nginx", "bash", "make")
private val journalFlags = setOf("--no-pager", "--unit", "--user-unit", "--since", "--until", "--lines", "--priority", "--boot",
    "--dmesg", "--reverse", "--output", "--grep", "--catalog", "--list-boots", "--disk-usage", "--identifier", "--utc", "--no-hostname", "--quiet", "--system", "--user")

private fun readsOnly(words: List<String>): Boolean {
    var name = words.first()
    binFolders.firstOrNull { name.startsWith(it) }?.let { name = name.removePrefix(it) }
    val args = words.drop(1)
    val flags = args.filter { it.startsWith("-") }
    val values = args.filterNot { it.startsWith("-") }
    fun short(letters: String) = flags.any { flag -> !flag.startsWith("--") && flag.drop(1).any { it in letters } }
    fun long(vararg prefixes: String) = flags.any { flag -> prefixes.any { flag.startsWith(it) } }
    // A file name such as "-delete" could turn a wildcard or variable into an option.
    val wild = args.any { arg -> '$' in arg || arg.any { it in "*?[" } && arg.first() in "*?[-" }
    if (name in versioned && args.size == 1 && args[0] in setOf("--version", "-V", "-v", "version", "-version")) return true
    if (wild && name !in plainReads) return false
    return when (name) {
        in plainReads -> true
        "command" -> args.firstOrNull() == "-v"
        "file" -> !short("C") && !long("--c")
        "hostname" -> values.isEmpty() && !short("Fb") && !long("--f", "--b")
        "date" -> values.all { it.startsWith("+") } && !short("s") && !long("--s")
        "uniq" -> values.size <= 1
        "sort" -> !short("oT") && !long("--o", "--co", "--t")
        "tree" -> !short("oR")
        "find" -> args.none { it.startsWith("-exec") || it.startsWith("-ok") || it.startsWith("-delete") || it.startsWith("-f") && it != "-follow" }
        "sed" -> args.firstOrNull() == "-n" && flags.size == 1 && Regex("(?:\\d+|\uE003)(?:,(?:\\d+|\uE003))?p").matches(args.getOrNull(1).orEmpty())
        "ss" -> !short("KD") && !long("--k", "--d")
        "ip" -> flags.all { it in setOf("-4", "-6", "-s", "-br", "-brief", "-o", "-c", "-color", "-d", "-j", "-p") } &&
            values.firstOrNull() in setOf("a", "addr", "address", "r", "route", "l", "link", "n", "neigh", "rule") &&
            values.getOrNull(1).let { it == null || it in setOf("show", "list", "ls") }
        "systemctl" -> !long("--h", "--root", "--image") && !short("HM") &&
            values.firstOrNull() in setOf("status", "show", "cat", "list-units", "list-unit-files", "list-timers", "list-sockets",
                "list-dependencies", "is-active", "is-enabled", "is-failed", "is-system-running")
        "service", "rc-service" -> args.size == 2 && args[1] == "status"
        "rc-status" -> true
        "journalctl" -> flags.all { !it.startsWith("--") || it.substringBefore('=') in journalFlags }
        "dmesg" -> values.isEmpty() && flags.all { it in setOf("-T", "-H", "-x", "-P", "--ctime", "--nopager") || it.startsWith("--level=") }
        "top" -> short("b") && args.any { it.startsWith("-n") || it == "-bn1" || it == "-bn" }
        "git" -> gitReads(args)
        "docker", "podman" -> when (args.firstOrNull()) {
            "ps", "images", "logs", "version", "info", "top", "port" -> true
            "stats" -> "--no-stream" in args
            "compose" -> args.getOrNull(1) in setOf("ps", "logs", "ls", "images")
            else -> false
        }
        "apt" -> args.firstOrNull() in setOf("list", "show", "search", "policy") && !short("oc") && !long("--o", "--c")
        "apt-cache" -> args.firstOrNull() in setOf("policy", "show", "search", "madison")
        "dpkg" -> args.firstOrNull() in setOf("-l", "-s", "-L", "-S")
        "rpm" -> args.firstOrNull()?.startsWith("-q") == true && !long("--p", "--e", "--d")
        "apk" -> args.firstOrNull() in setOf("info", "list", "policy", "search")
        "crontab" -> args == listOf("-l")
        "ping" -> short("c") && !short("f")
        else -> false
    }
}

private fun gitReads(input: List<String>): Boolean {
    var args = input
    while (true) args = when (args.firstOrNull()) {
        "--no-pager" -> args.drop(1)
        "-C" -> args.drop(2)
        else -> break
    }
    val rest = args.drop(1)
    if (rest.any { it.startsWith("--out") || it.startsWith("--ext") || it.startsWith("--textconv") || it.startsWith("-O") || it.startsWith("*") }) return false
    return when (args.firstOrNull()) {
        "status", "log", "diff", "show", "rev-parse", "ls-files", "blame", "describe", "shortlog" -> true
        "branch" -> rest.all { it in setOf("-a", "-r", "-v", "-vv", "--list", "--show-current", "--all") }
        "remote" -> rest.isEmpty() || rest == listOf("-v")
        "stash" -> rest == listOf("list")
        else -> false
    }
}
