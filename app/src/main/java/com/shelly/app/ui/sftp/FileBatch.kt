package com.shelly.app.ui.sftp

import com.shelly.app.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible

internal enum class BatchAction(val label: String) { Copy("Copy"), Move("Move"), Permissions("Change permissions"), Delete("Delete") }

/** Finished items leave [remaining], so retrying a transfer continues with the ones that are left. */
internal suspend fun runBatch(remaining: MutableList<String>, step: suspend (String) -> Unit) {
    val done = mutableListOf<String>()
    while (remaining.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        val name = remaining.first()
        try {
            step(name)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val finished = if (done.isEmpty()) "Nothing else was changed." else "Finished: ${summarize(done)}."
            throw IllegalStateException("Stopped at $name. ${failure.message ?: "The server refused."} $finished", failure)
        }
        done += name
        remaining.removeAt(0)
    }
}

/** Queues one transfer for [names] in [from]. [target] is a folder for copy and move, or an octal mode. */
internal fun startBatch(action: BatchAction, from: SftpLocation, names: List<String>, target: String, finished: () -> Unit) {
    val remaining = names.toMutableList()
    Transfers.add("${action.label} · ${names.singleOrNull() ?: countLabel(names.size, "item")}") {
        try {
            runBatch(remaining) { name -> applyTo(action, from, name, target) }
        } finally {
            finished()
        }
    }
}

private suspend fun applyTo(action: BatchAction, from: SftpLocation, name: String, target: String) {
    val source = from.child(name)
    val local = from.hostId == LocalLinux.HostId
    when (action) {
        BatchAction.Move -> device.rename(from.hostId, from.folder, source, from.inFolder(target).child(name), trust).getOrThrow()
        BatchAction.Delete -> device.delete(from.hostId, from.folder, source, trust).getOrThrow()
        BatchAction.Permissions ->
            // The local Alpine rootfs is edited directly. It has no SSH server to run these on.
            if (local) runInterruptible(Dispatchers.IO) { LocalLinux.files().chmod(source, target.toInt(8)) }
            else device.sftp(from.hostId, trust, mutating = true) {
                chmod(target.toInt(8), source.replace("\\", "\\\\").replace("*", "\\*").replace("?", "\\?"))
            }
        BatchAction.Copy -> {
            val destination = from.inFolder(target).child(name)
            if (local) runInterruptible(Dispatchers.IO) { LocalLinux.files().copy(source, destination) }
            else {
                val result = device.execute(from.hostId,
                    "test ! -e ${quote(destination)} && cp -Rn -- ${quote(source)} ${quote(destination)}")
                check(result.exit == 0) { result.output.ifBlank { "Copy failed, or the destination already exists." } }
            }
        }
    }
}

private fun SftpLocation.inFolder(path: String) = copy(folder = cleanFolder(path))

internal fun cleanFolder(path: String) = path.trim().trimEnd('/').ifEmpty { "/" }

/** Why [path] cannot receive [files] from [from], or null when it can. An empty field gets an empty reason. */
internal fun destinationProblem(path: String, from: SftpLocation, files: List<RemoteFile>): String? {
    val target = cleanFolder(path)
    return when {
        path.isBlank() -> ""
        !path.trim().startsWith('/') || path.any { it.isISOControl() } -> "Enter a full path that starts with /."
        target == cleanFolder(from.folder) -> "Choose a different folder."
        files.any { it.isDir && "$target/".startsWith(from.child(it.name) + "/") } -> "A folder cannot go inside itself."
        else -> null
    }
}

/** Explains an octal mode such as 640, or returns null when it is not three octal digits. */
internal fun describeMode(mode: String): String? {
    if (!mode.matches(Regex("[0-7]{3}"))) return null
    return listOf("Owner", "Group", "Everyone else").zip(mode.map { it.digitToInt() }) { who, bits ->
        val rights = listOfNotNull("read".takeIf { bits and 4 != 0 }, "write".takeIf { bits and 2 != 0 }, "run".takeIf { bits and 1 != 0 })
        "$who: ${rights.joinToString().ifEmpty { "no access" }}"
    }.joinToString("\n")
}

internal fun summarize(names: List<String>, shown: Int = 3): String =
    names.take(shown).joinToString() + if (names.size > shown) " and ${names.size - shown} more" else ""
