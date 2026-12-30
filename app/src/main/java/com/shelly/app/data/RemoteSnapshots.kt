package com.shelly.app.data

import com.shelly.app.data.agents.Branch
import com.shelly.app.data.agents.Commit

/** Display hints only. Never use these entries for authorization, writes or conflict detection. */
internal class RemoteSnapshots(private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private data class Key(val host: String, val path: String, val branch: String? = null)
    private data class Timed<T>(val value: T, val time: Long)
    data class History(val commits: List<Commit>, val branches: List<Branch>)

    private inner class Recent<T>(val capacity: Int) {
        val items = LinkedHashMap<Key, Timed<T>>(capacity, .75f, true)
        fun get(key: Key): T? {
            val hit = items[key] ?: return null
            if (now() - hit.time < 30_000) return hit.value
            items.remove(key)
            return null
        }
        fun put(key: Key, value: T?) {
            if (value == null) items.remove(key) else items[key] = Timed(value, now())
            if (items.size > capacity) items.remove(items.keys.first())
        }
    }

    private val folders = Recent<RemoteDirectory>(16)
    private val previews = Recent<Pair<RemoteFile, FileSample>>(8)
    private val histories = Recent<History>(6)
    @Volatile var generation = 0L
        private set

    @Synchronized fun clear() {
        generation++
        folders.items.clear()
        previews.items.clear()
        histories.items.clear()
    }

    @Synchronized fun folder(host: String, path: String) = folders.get(Key(host, path))

    @Synchronized fun rememberFolder(version: Long, host: String, path: String, directory: RemoteDirectory?) {
        if (version != generation) return
        val small = directory?.takeIf { it.files.size <= 512 }
        folders.put(Key(host, path), small)
        if (directory != null && directory.path != path) folders.put(Key(host, directory.path), small)
    }

    @Synchronized fun preview(host: String, path: String, file: RemoteFile): FileSample? =
        previews.get(Key(host, path))?.takeIf { it.first == file }?.second

    @Synchronized fun rememberText(version: Long, host: String, path: String, file: RemoteFile, sample: FileSample?) {
        if (version != generation) return
        val small = sample?.takeIf { !it.truncated && it.bytes.size <= 128 * 1024 }
        previews.put(Key(host, path), small?.let { file to it })
    }

    @Synchronized fun history(host: String, root: String, branch: String?) = histories.get(Key(host, root, branch))

    @Synchronized fun rememberHistory(version: Long, host: String, root: String, branch: String?, value: History?) {
        if (version == generation) histories.put(Key(host, root, branch), value?.takeIf {
            it.commits.sumOf { c -> c.subject.length + c.author.length } + it.branches.sumOf { b -> b.name.length + b.subject.length } <= 64 * 1024
        })
    }
}
