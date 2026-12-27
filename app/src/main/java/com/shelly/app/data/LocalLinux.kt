package com.shelly.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.system.Os
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request

/** What the on-device Alpine Linux environment is doing. */
sealed interface LocalLinuxState {
    data object Missing : LocalLinuxState
    /** [progress] is 0..1, or null while the size is unknown. */
    data class Working(val step: String, val progress: Float?) : LocalLinuxState
    data class Ready(val bytes: Long) : LocalLinuxState
    data class Failed(val message: String) : LocalLinuxState
    data object Unsupported : LocalLinuxState
}

/**
 * An optional Alpine Linux userland that runs on this device through PRoot, without root.
 *
 * The rootfs is downloaded only after the person asks for it, checked against a pinned SHA-256, and unpacked into
 * the app's private storage. PRoot and its libraries ship as `lib*.so` files so Android lets them execute.
 */
internal object LocalLinux {
    const val HostId = "local-alpine"
    const val Version = "3.25.1"

    private class Release(val arch: String, val sha256: String, val bytes: Long)

    private val releases = mapOf(
        "arm64-v8a" to Release("aarch64", "ec3045bc27d4fdb0a6f4405f7f8a71058477832225c03f853f062e949d442964", 4_048_131),
        "x86_64" to Release("x86_64", "b1382140c8e6c1b83d2aa7a1e2f1ea96d049110e9e75f79ea64af63ec0fa5a53", 3_722_961),
        "armeabi-v7a" to Release("armv7", "8613f913a130001b88e2477f6c032da5c170eb7854aff9a5f3e25c6225235469", 3_198_979),
        "x86" to Release("x86", "791a9ba30055c227a16aa05a0a21fc8c5c25c148861b0ce238c6082ca892d17e", 3_564_403),
    )

    /** The synthetic host that terminal tabs use for the local environment. It is never saved with remote hosts. */
    val host = Host(
        id = HostId, label = "Alpine Linux", address = "this device", port = 0, username = "root",
        group = "This device", os = OsType.ALPINE, local = true,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutable = MutableStateFlow<LocalLinuxState>(LocalLinuxState.Missing)
    val state = mutable.asStateFlow()
    private var job: Job? = null
    private var app: Context? = null

    private val release: Release?
        get() = Build.SUPPORTED_ABIS.firstNotNullOfOrNull { releases[it] }

    private fun home(context: Context) = File(context.filesDir, "alpine")
    private fun rootfs(context: Context) = File(home(context), "rootfs")
    private fun marker(context: Context) = File(home(context), ".installed")

    val ready: Boolean get() = state.value is LocalLinuxState.Ready

    /** File access to the installed rootfs for the file browser. */
    fun files(): LocalFiles {
        check(ready) { "Install Alpine Linux in Settings first." }
        return LocalFiles(rootfs(checkNotNull(app)))
    }

    @Synchronized
    fun initialize(context: Context) {
        if (app != null) return
        val appContext = context.applicationContext
        app = appContext
        if (release == null || !File(appContext.applicationInfo.nativeLibraryDir, "libproot.so").exists()) {
            mutable.value = LocalLinuxState.Unsupported
            return
        }
        if (marker(appContext).isFile) {
            mutable.value = LocalLinuxState.Ready(0)
        }
    }

    suspend fun measureInstalledSize() {
        val context = app ?: return
        if (state.value is LocalLinuxState.Ready) withContext(Dispatchers.IO) { refreshSize(context) }
    }

    private fun refreshSize(context: Context) {
        val size = runCatching { sizeOf(rootfs(context).toPath()) }.getOrDefault(0)
        if (state.value is LocalLinuxState.Ready) mutable.value = LocalLinuxState.Ready(size)
    }

    @Synchronized
    fun install() {
        val context = checkNotNull(app)
        val release = release ?: return
        if (job?.isActive == true || state.value is LocalLinuxState.Ready) return
        job = scope.launch {
            val home = home(context)
            val archive = File(context.cacheDir, "alpine-minirootfs.tar.gz")
            val staging = File(home, "rootfs.partial")
            try {
                home.mkdirs()
                mutable.value = LocalLinuxState.Working("Downloading", 0f)
                download(release, archive)
                mutable.value = LocalLinuxState.Working("Unpacking", null)
                deleteTree(staging)
                deleteTree(rootfs(context))
                staging.mkdirs()
                GZIPInputStream(archive.inputStream().buffered(), 64 * 1024).use { extract(it, staging) }
                prepare(staging)
                check(staging.renameTo(rootfs(context))) { "Could not finish installing Alpine Linux." }
                marker(context).writeText(Version)
                mutable.value = LocalLinuxState.Ready(0)
                refreshSize(context)
            } catch (failure: Throwable) {
                runCatching { deleteTree(staging) }
                mutable.value = if (failure is kotlinx.coroutines.CancellationException) LocalLinuxState.Missing
                    else LocalLinuxState.Failed(failure.message ?: "Alpine Linux could not be installed.")
                if (failure is kotlinx.coroutines.CancellationException) throw failure
            } finally {
                archive.delete()
            }
        }
    }

    @Synchronized
    fun cancel() {
        job?.cancel()
    }

    /** Deletes the rootfs and everything installed in it. Callers close local terminals first. */
    @Synchronized
    fun remove() {
        val context = checkNotNull(app)
        if (job?.isActive == true) return
        job = scope.launch {
            mutable.value = LocalLinuxState.Working("Removing", null)
            try {
                marker(context).delete()
                deleteTree(home(context))
                mutable.value = LocalLinuxState.Missing
            } catch (failure: Throwable) {
                mutable.value = LocalLinuxState.Failed(failure.message ?: "Some files could not be removed.")
            }
        }
    }

    private suspend fun download(release: Release, target: File) {
        val url = "https://dl-cdn.alpinelinux.org/alpine/v${Version.substringBeforeLast('.')}/releases/" +
            "${release.arch}/alpine-minirootfs-$Version-${release.arch}.tar.gz"
        val client = sharedHttpClient
        val call = client.newCall(Request.Builder().url(url).build())
        val digest = MessageDigest.getInstance("SHA-256")
        runInterruptible(Dispatchers.IO) {
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("Download failed (HTTP ${response.code}).")
                val body = response.body ?: throw IOException("The download was empty.")
                val total = body.contentLength().takeIf { it > 0 } ?: release.bytes
                var received = 0L
                body.byteStream().use { input ->
                    FileOutputStream(target).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            received += count
                            if (received > release.bytes * 4) throw IOException("The download is larger than expected.")
                            mutable.value = LocalLinuxState.Working("Downloading", (received.toFloat() / total).coerceAtMost(1f))
                        }
                    }
                }
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (actual != release.sha256) throw IOException("The download did not match the expected checksum.")
    }

    /** A minimal ustar/GNU/pax reader: regular files, folders, symbolic links and hard links (copied). */
    private suspend fun extract(source: InputStream, root: File) {
        val base = root.canonicalFile
        val header = ByteArray(512)
        var longName: String? = null
        var longLink: String? = null
        var paxPath: String? = null
        var paxLink: String? = null
        val links = mutableListOf<Pair<File, String>>()
        while (true) {
            kotlin.coroutines.coroutineContext.ensureActive()
            if (!source.readBlock(header)) break
            if (header.all { it == 0.toByte() }) break
            val size = octal(header, 124, 12)
            val type = header[156].toInt().toChar()
            fun field(offset: Int, length: Int): String {
                var end = offset
                while (end < offset + length && header[end] != 0.toByte()) end++
                return String(header, offset, end - offset, Charsets.UTF_8)
            }
            when (type) {
                'L', 'K', 'x' -> {
                    require(size < 1 shl 20) { "The archive has an oversized header." }
                    val data = source.readPadded(size)
                    when (type) {
                        'L' -> longName = String(data, Charsets.UTF_8).trimEnd('\u0000')
                        'K' -> longLink = String(data, Charsets.UTF_8).trimEnd('\u0000')
                        else -> parsePax(data).let { pax ->
                            pax["path"]?.let { paxPath = it }
                            pax["linkpath"]?.let { paxLink = it }
                        }
                    }
                    continue
                }
                'g' -> { source.readPadded(size); continue }
            }
            val prefix = if (field(257, 6) == "ustar") field(345, 155) else ""
            val rawName = paxPath ?: longName ?: (if (prefix.isNotEmpty()) "$prefix/" else "") + field(0, 100)
            val link = paxLink ?: longLink ?: field(157, 100)
            paxPath = null; paxLink = null; longName = null; longLink = null
            val mode = octal(header, 100, 8).toInt() and 0x1ff
            val target = resolve(base, rawName)
            if (target == null) { source.skipPadded(size); continue }
            target.parentFile?.let { parent ->
                parent.mkdirs()
                require(parent.canonicalPath.startsWith(base.path)) { "The archive tried to write outside the rootfs." }
            }
            when (type) {
                '5' -> { target.mkdirs(); Os.chmod(target.path, mode or 0x1c0) }
                '2' -> { target.delete(); Os.symlink(link, target.path) }
                '1' -> { links += target to link }
                '0', '\u0000', '7' -> {
                    target.delete()
                    FileOutputStream(target).use { out -> source.copyExactly(size, out) }
                    source.skipPadding(size)
                    Os.chmod(target.path, mode or 0x180)
                }
                else -> source.skipPadded(size)
            }
        }
        // Android denies hard links in app storage, so a copy stands in for each one.
        links.forEach { (target, name) ->
            val origin = resolve(base, name) ?: return@forEach
            if (origin.isFile) { origin.copyTo(target, overwrite = true); Os.chmod(target.path, Os.stat(origin.path).st_mode and 0x1ff) }
        }
    }

    private fun resolve(base: File, name: String): File? {
        val parts = name.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty()) return null
        require(parts.none { it == ".." }) { "The archive contains an unsafe path." }
        return File(base, parts.joinToString("/"))
    }

    private fun parsePax(data: ByteArray): Map<String, String> {
        val result = mutableMapOf<String, String>()
        var at = 0
        while (at < data.size) {
            val space = (at until data.size).firstOrNull { data[it] == ' '.code.toByte() } ?: break
            val length = String(data, at, space - at).toIntOrNull() ?: break
            if (length <= 0 || at + length > data.size) break
            val record = String(data, space + 1, length - (space - at) - 2, Charsets.UTF_8)
            result[record.substringBefore('=')] = record.substringAfter('=')
            at += length
        }
        return result
    }

    private fun octal(header: ByteArray, offset: Int, length: Int): Long {
        var value = 0L
        for (i in offset until offset + length) {
            val c = header[i].toInt()
            if (c == 0 || c == ' '.code) { if (value > 0) break else continue }
            require(c in '0'.code..'7'.code) { "The archive header is damaged." }
            value = value * 8 + (c - '0'.code)
        }
        return value
    }

    private fun InputStream.readBlock(block: ByteArray): Boolean {
        var filled = 0
        while (filled < block.size) {
            val count = read(block, filled, block.size - filled)
            if (count < 0) { if (filled == 0) return false else throw IOException("The archive ended early.") }
            filled += count
        }
        return true
    }

    private fun InputStream.copyExactly(size: Long, out: java.io.OutputStream) {
        val buffer = ByteArray(64 * 1024)
        var left = size
        while (left > 0) {
            val count = read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
            if (count < 0) throw IOException("The archive ended early.")
            out.write(buffer, 0, count)
            left -= count
        }
    }

    private fun InputStream.skipPadding(size: Long) {
        val pad = ((512 - size % 512) % 512).toInt()
        if (pad > 0) readBlock(ByteArray(pad))
    }

    private fun InputStream.skipPadded(size: Long) {
        copyExactly(size, object : java.io.OutputStream() {
            override fun write(b: Int) = Unit
            override fun write(b: ByteArray, off: Int, len: Int) = Unit
        })
        skipPadding(size)
    }

    private fun InputStream.readPadded(size: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream(size.toInt())
        copyExactly(size, out)
        skipPadding(size)
        return out.toByteArray()
    }

    /** First-run files inside the guest. resolv.conf is refreshed on every launch. */
    private fun prepare(root: File) {
        File(root, "etc/hosts").writeText("127.0.0.1 localhost\n::1 localhost ip6-localhost\n")
        File(root, "etc/hostname").writeText("shelly\n")
        File(root, "etc/motd").writeText(
            "\nAlpine Linux $Version on Shelly\n\n" +
                "Install software:\n  apk update\n  apk add git python3\n\n" +
                "Type exit to close this shell.\n\n",
        )
        File(root, "etc/profile.d").mkdirs()
        File(root, "etc/profile.d/shelly.sh").writeText(
            "export PS1='\\[\\e[1;32m\\]\\u@alpine\\[\\e[0m\\]:\\[\\e[1;34m\\]\\w\\[\\e[0m\\]\\$ '\n" +
                "[ -f \"\$HOME/.hushlogin\" ] || { cat /etc/motd; touch \"\$HOME/.hushlogin\"; }\n",
        )
        File(root, "root").mkdirs()
        File(root, "tmp").also { it.mkdirs(); Os.chmod(it.path, 0x1ff) }
    }

    private fun dns(context: Context): List<String> {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val servers = runCatching {
            manager?.getLinkProperties(manager.activeNetwork)?.dnsServers.orEmpty()
                .filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
        }.getOrDefault(emptyList())
        return (servers + listOf("1.1.1.1", "8.8.8.8")).distinct().take(3)
    }

    /** Starts a login shell in the guest on a new pseudo-terminal. */
    fun launch(context: Context, folder: String? = null, released: () -> Unit): TerminalTransport {
        val (script, native, home) = prepareLaunch(context, "start.sh", folder,
            "'if [ -x /bin/bash ]; then exec /bin/bash -l; else exec /bin/sh -l; fi'")
        val handle = Pty.launch(
            arrayOf("/system/bin/sh", script.path, "shelly", "SHELLY_NATIVE=" + native.path, "SHELLY_HOME=" + home.path),
        )
        check(handle > 0) { "Could not start Alpine Linux." }
        return LocalTransport(handle, released)
    }

    /** Runs one shell command in the guest without a terminal or keyboard input. */
    suspend fun run(command: String, seconds: Int, clip: Int): ResultText = withContext(Dispatchers.IO) {
        val (script, native, home) = prepareLaunch(checkNotNull(app), "agent.sh", null, "\"\$SHELLY_COMMAND\"")
        val process = ProcessBuilder("/system/bin/sh", script.path).redirectErrorStream(true).apply {
            environment()["SHELLY_NATIVE"] = native.path
            environment()["SHELLY_HOME"] = home.path
            environment()["SHELLY_COMMAND"] = command
        }.start()
        try {
            process.outputStream.close()
            val input = process.inputStream
            val out = ClippedOutput(clip)
            val buffer = ByteArray(8192)
            val deadline = System.nanoTime() + seconds * 1_000_000_000L
            while (true) {
                ensureActive()
                val done = runCatching { process.exitValue() }.isSuccess
                while (input.available() > 0 && System.nanoTime() < deadline) {
                    ensureActive()
                    val count = input.read(buffer, 0, minOf(input.available(), buffer.size))
                    if (count <= 0) break
                    out.write(buffer, count)
                }
                if (done) return@withContext ResultText(out.toString().trimEnd(), process.exitValue())
                if (System.nanoTime() >= deadline)
                    return@withContext ResultText(out.toString().trimEnd(), -1, timedOut = true)
                kotlinx.coroutines.delay(20)
            }
            @Suppress("UNREACHABLE_CODE") error("Unreachable")
        } finally {
            // PRoot ends its children when it exits. Ask first, then force it.
            process.destroy()
            withContext(kotlinx.coroutines.NonCancellable) {
                if (!process.waitFor(1, java.util.concurrent.TimeUnit.SECONDS)) process.destroyForcibly()
            }
        }
    }

    /** Writes the PRoot start script. [guest] is the quoted argument for the guest's `sh -c`. */
    private fun prepareLaunch(context: Context, name: String, folder: String?, guest: String): Triple<File, File, File> {
        check(ready) { "Install Alpine Linux in Settings first." }
        val native = File(context.applicationInfo.nativeLibraryDir)
        val proot = File(native, "libproot.so")
        check(proot.canExecute()) { "Local Linux is not available on this device." }
        val home = home(context)
        val root = rootfs(context)
        File(root, "etc/resolv.conf").writeText(dns(context).joinToString("") { "nameserver $it\n" })
        File(home, "tmp").mkdirs()
        val loader32 = File(native, "libproot_loader32.so")
        val binds = procBinds(home).joinToString("") { (fake, real) -> " -b \"$fake:$real\"" }
        val script = File(home, name)
        script.writeText(
            """
            |N="${'$'}SHELLY_NATIVE"; H="${'$'}SHELLY_HOME"
            |export LD_LIBRARY_PATH="${'$'}N" PROOT_LOADER="${'$'}N/libproot_loader.so" PROOT_TMP_DIR="${'$'}H/tmp"
            |${if (loader32.exists()) "export PROOT_LOADER_32=\"\$N/libproot_loader32.so\"" else ""}
            |unset PROOT_NO_SECCOMP
            |exec "${'$'}N/libproot.so" --kill-on-exit -0 --link2symlink -L --sysvipc \
            |  -r "${'$'}H/rootfs" -b /dev -b /proc -b /sys -b /proc/self/fd:/dev/fd$binds -w ${quote(folder?.takeIf { it.startsWith('/') && it.none(Char::isISOControl) } ?: "/root")} \
            |  /usr/bin/env -i HOME=/root USER=root LOGNAME=root SHELL=/bin/sh TERM=xterm-256color \
            |  LANG=C.UTF-8 TMPDIR=/tmp PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
            |  /bin/sh -c $guest
            |""".trimMargin(),
        )
        return Triple(script, native, home)
    }

    /**
     * Android hides some /proc files from apps, which breaks tools such as htop and ps. Like proot-distro, bind
     * plausible stand-ins over only the files this device refuses to show.
     */
    private fun procBinds(home: File): List<Pair<String, String>> {
        val folder = File(home, "proc").apply { mkdirs() }
        val cpus = Runtime.getRuntime().availableProcessors()
        val uptime = android.os.SystemClock.elapsedRealtime() / 1000
        val fakes = mapOf(
            "stat" to buildString {
                append("cpu  ${cpus * 1000} 0 ${cpus * 500} ${cpus * 90000} 100 0 50 0 0 0\n")
                repeat(cpus) { append("cpu$it 1000 0 500 90000 100 0 50 0 0 0\n") }
                append("intr 0\nctxt 0\nbtime ${System.currentTimeMillis() / 1000 - uptime}\n")
                append("processes 1\nprocs_running 1\nprocs_blocked 0\nsoftirq 0 0 0 0 0 0 0 0 0 0 0\n")
            },
            "loadavg" to "0.10 0.10 0.10 1/100 1\n",
            "uptime" to "$uptime.00 ${uptime * cpus}.00\n",
            "vmstat" to "nr_free_pages 100000\npgpgin 0\npgpgout 0\npswpin 0\npswpout 0\n",
            "version" to "Linux version ${System.getProperty("os.version")} (shelly) #1 SMP PREEMPT\n",
        )
        return fakes.mapNotNull { (name, text) ->
            val real = File("/proc", name)
            if (runCatching { real.inputStream().use { it.read() } }.isSuccess) return@mapNotNull null
            val fake = File(folder, name)
            fake.writeText(text)
            fake.path to real.path
        }
    }

    private fun sizeOf(path: Path): Long {
        var total = 0L
        Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (attrs.isRegularFile) total += attrs.size()
                return FileVisitResult.CONTINUE
            }
            override fun visitFileFailed(file: Path, exc: IOException) = FileVisitResult.CONTINUE
        })
        return total
    }

    /** Removes a tree without following symbolic links, so links into Android storage are never traversed. */
    private fun deleteTree(file: File) {
        val path = file.toPath()
        if (!Files.exists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return
        Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                runCatching { Os.chmod(dir.toString(), 0x1c0) }
                return FileVisitResult.CONTINUE
            }
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                Files.deleteIfExists(file)
                return FileVisitResult.CONTINUE
            }
            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                Files.deleteIfExists(file)
                return FileVisitResult.CONTINUE
            }
            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                Files.deleteIfExists(dir)
                return FileVisitResult.CONTINUE
            }
        })
    }
}

/** A child process on a pseudo-terminal. The pty reports EIO once the shell exits, which ends the stream. */
internal class LocalTransport(handle: Long, private val released: () -> Unit) : TerminalTransport {
    private val pid = (handle shr 32).toInt()
    private val master = android.os.ParcelFileDescriptor.adoptFd(handle.toInt())
    private val stream = android.os.ParcelFileDescriptor.AutoCloseInputStream(master)
    private val output = android.os.ParcelFileDescriptor.AutoCloseOutputStream(master.dup())
    override val lost = false
    override val input: InputStream = object : InputStream() {
        override fun read() = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xff }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            // A blocking pty read ignores thread interrupts, so wait in short polls that notice a closed tab.
            val poll = android.system.StructPollfd().apply {
                fd = master.fileDescriptor
                events = android.system.OsConstants.POLLIN.toShort()
            }
            while (true) {
                if (Thread.interrupted()) throw java.io.InterruptedIOException("Terminal closed.")
                val ready = try {
                    Os.poll(arrayOf(poll), 250)
                } catch (error: android.system.ErrnoException) {
                    if (error.errno == android.system.OsConstants.EINTR) 0 else return -1
                }
                if (ready > 0) break
            }
            return try { stream.read(b, off, len) } catch (_: IOException) { -1 }
        }
        override fun close() = stream.close()
    }

    override fun send(bytes: ByteArray) {
        output.write(bytes)
        output.flush()
    }

    override fun resize(columns: Int, rows: Int, width: Int, height: Int) = Pty.resize(master.fd, columns, rows)

    override fun close() {
        try {
            Pty.finish(pid)
        } finally {
            runCatching { stream.close() }
            runCatching { output.close() }
            released()
        }
    }
}
