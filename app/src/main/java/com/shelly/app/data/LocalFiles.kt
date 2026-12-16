package com.shelly.app.data

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * The file browser backend for the local Alpine environment. It works on the rootfs directly instead of over SFTP.
 *
 * Every path is a guest path such as `/etc/apk`. Symbolic links are resolved the way Alpine sees them, so an absolute
 * link like `/bin/sh -> /bin/busybox` stays inside the rootfs and can never reach the rest of Android's storage.
 */
internal class LocalFiles(private val root: File) {
    private val base = root.canonicalFile

    /** Resolves a guest path to a host file. [followLast] decides whether a final symlink is followed. */
    private fun resolve(path: String, followLast: Boolean = true): Pair<String, File> {
        val pending = ArrayDeque(path.split('/').filter { it.isNotEmpty() })
        val parts = ArrayList<String>()
        var hops = 0
        while (pending.isNotEmpty()) {
            val name = pending.removeFirst()
            when (name) {
                "." -> continue
                ".." -> { parts.removeLastOrNull(); continue }
            }
            parts += name
            if (pending.isEmpty() && !followLast) break
            val host = File(base, parts.joinToString("/"))
            val target = runCatching { Os.readlink(host.path) }.getOrNull() ?: continue
            if (++hops > 40) throw ErrnoException("readlink", OsConstants.ELOOP)
            parts.removeAt(parts.lastIndex)
            if (target.startsWith('/')) parts.clear()
            target.split('/').filter { it.isNotEmpty() }.asReversed().forEach(pending::addFirst)
        }
        val guest = "/" + parts.joinToString("/")
        return guest to if (parts.isEmpty()) base else File(base, parts.joinToString("/"))
    }

    private fun file(path: String, followLast: Boolean = true) = resolve(path, followLast).second

    private fun stat(file: File) = runCatching { Os.lstat(file.path) }.getOrNull()

    fun browse(path: String): RemoteDirectory {
        val (guest, folder) = resolve(path.ifEmpty { "/root" })
        require(folder.isDirectory) { "This folder does not exist." }
        val zone = ZoneId.systemDefault()
        val format = DateTimeFormatter.ofPattern("MMM d, yyyy")
        val clock = DateTimeFormatter.ofPattern("HH:mm")
        val today = LocalDate.now(zone)
        val entries = folder.list().orEmpty().mapNotNull { name ->
            val entry = File(folder, name)
            val info = stat(entry) ?: return@mapNotNull null
            val link = OsConstants.S_ISLNK(info.st_mode)
            val target = if (link) runCatching { file("$guest/$name") }.getOrNull() else entry
            val directory = OsConstants.S_ISDIR(info.st_mode) || (link && target?.isDirectory == true)
            val modified = Instant.ofEpochSecond(info.st_mtime)
            val time = modified.atZone(zone)
            RemoteFile(
                name, directory, if (directory) 0 else if (link) target?.length() ?: 0 else info.st_size,
                if (time.toLocalDate() == today) "Today, ${time.format(clock)}" else time.format(format),
                permissions(info.st_mode), modified.toEpochMilli(),
            )
        }.sortedWith(compareByDescending<RemoteFile> { it.isDir }.thenBy { it.name.lowercase() })
        return RemoteDirectory(guest, entries)
    }

    private fun permissions(mode: Int) = buildString {
        append(when {
            OsConstants.S_ISDIR(mode) -> 'd'
            OsConstants.S_ISLNK(mode) -> 'l'
            else -> '-'
        })
        "rwxrwxrwx".forEachIndexed { i, c -> append(if (mode and (1 shl (8 - i)) != 0) c else '-') }
    }

    private fun ensureMissing(target: File) {
        check(stat(target) == null) { "A file or folder with this name already exists." }
    }

    fun mkdir(path: String) {
        val target = file(path, followLast = false)
        ensureMissing(target)
        check(target.mkdir()) { "Could not create the folder." }
    }

    fun upload(path: String, source: () -> InputStream, progress: TransferProgress) {
        val target = file(path, followLast = false)
        ensureMissing(target)
        val staging = File(target.parentFile, ".shelly-upload-" + UUID.randomUUID())
        try {
            source().counted(progress).use { input -> staging.outputStream().use { input.copyTo(it) } }
            ensureMissing(target)
            check(staging.renameTo(target)) { "Could not save the file." }
        } finally {
            staging.delete()
        }
    }

    fun download(path: String, destination: () -> OutputStream, progress: TransferProgress) {
        val source = file(path)
        require(source.isFile) { "Only files can be downloaded." }
        source.inputStream().use { input -> destination().counted(progress).use { input.copyTo(it) } }
    }

    fun version(path: String): FileVersion {
        val target = file(path)
        return FileVersion(target.length(), target.lastModified() / 1000)
    }

    fun readSample(path: String, maxBytes: Int): FileSample {
        val target = file(path)
        require(target.isFile) { "Only files can be previewed." }
        val version = version(path)
        target.inputStream().use { input ->
            val buffer = ByteArray(maxBytes + 1)
            var filled = 0
            while (filled < buffer.size) {
                if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException("Preview canceled.")
                val count = input.read(buffer, filled, buffer.size - filled)
                if (count < 0) break
                filled += count
            }
            return FileSample(buffer.copyOf(minOf(filled, maxBytes)), truncated = filled > maxBytes, version = version)
        }
    }

    /** Writes in place, which keeps the file's mode, as an editor would. */
    fun writeFile(path: String, bytes: ByteArray, expected: FileVersion?): FileVersion {
        val target = file(path)
        require(target.isFile) { "Only files can be edited." }
        if (expected != null && version(path) != expected) throw RemoteFileChangedException()
        target.outputStream().use { it.write(bytes) }
        return version(path)
    }

    fun rename(from: String, to: String) {
        val source = file(from, followLast = false)
        val target = file(to, followLast = false)
        checkNotNull(stat(source)) { "This file no longer exists." }
        ensureMissing(target)
        Os.rename(source.path, target.path)
    }

    fun chmod(path: String, mode: Int) = Os.chmod(file(path).path, mode and 0xfff)

    /** Copies a file or folder; links are copied as links, so their targets are untouched. */
    fun copy(from: String, to: String) {
        val source = file(from, followLast = false)
        val target = file(to, followLast = false)
        ensureMissing(target)
        copyTree(source, target)
    }

    private fun copyTree(source: File, target: File) {
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
        val info = checkNotNull(stat(source)) { "This file no longer exists." }
        when {
            OsConstants.S_ISLNK(info.st_mode) -> Os.symlink(Os.readlink(source.path), target.path)
            OsConstants.S_ISDIR(info.st_mode) -> {
                check(target.mkdir()) { "Could not create ${target.name}." }
                source.list().orEmpty().forEach { copyTree(File(source, it), File(target, it)) }
                Os.chmod(target.path, info.st_mode and 0xfff or 0x1c0)
            }
            else -> {
                source.copyTo(target)
                Os.chmod(target.path, info.st_mode and 0xfff)
            }
        }
    }

    fun delete(path: String) {
        val target = file(path, followLast = false)
        require(target != base) { "Shelly will not delete the root folder." }
        removeTree(target)
    }

    private fun removeTree(target: File) {
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
        val info = stat(target) ?: return
        if (OsConstants.S_ISDIR(info.st_mode)) {
            runCatching { Os.chmod(target.path, info.st_mode and 0xfff or 0x1c0) }
            target.list().orEmpty().forEach { removeTree(File(target, it)) }
        }
        Os.remove(target.path)
    }
}
