package com.shelly.app.data

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

internal const val ChatLimit = 20

internal data class ChatSummary(
    val id: String, val title: String,
    /** Null for a general chat that belongs to no host. */
    val hostId: String?, val hostLabel: String,
    val agent: Boolean, val updated: Long, val endpoint: String, val model: String,
)

/**
 * Saved assistant chats, one encrypted file each, kept out of system and Shelly backups.
 * All work runs in order on one background queue, so a delete can never be undone by an earlier save.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ChatStore(
    private val folder: () -> File,
    private val seal: (String, ByteArray) -> ByteArray,
    private val unseal: (String, ByteArray) -> ByteArray,
    dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
) {
    // Outlives the screen, so the last reply is still written when the app is closed.
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val revision = MutableStateFlow(0)
    val changes = revision.asStateFlow()
    private val failure = MutableStateFlow(false)
    val failed = failure.asStateFlow()

    private fun edit(block: () -> Unit) {
        scope.launch {
            failure.value = runCatching(block).isFailure
            revision.value++
        }
    }

    private fun file(id: String) = File(folder(), id).also { require(Regex("[0-9a-f-]{36}").matches(id)) }
    private fun files() = folder().listFiles { file -> Regex("[0-9a-f-]{36}").matches(file.name) }.orEmpty().toList()

    /** [body] is built on the queue. Chats in [open] are never dropped to make room. */
    fun save(chat: ChatSummary, open: Set<String>, body: () -> JSONObject) = edit {
        val json = JSONObject().put("version", 1).put("title", chat.title).put("hostId", chat.hostId ?: JSONObject.NULL)
            .put("host", chat.hostLabel).put("agent", chat.agent).put("updated", chat.updated)
            .put("endpoint", chat.endpoint).put("model", chat.model).put("body", body())
        folder().mkdirs()
        val target = file(chat.id)
        val sealed = seal("chat:" + chat.id, json.toString().encodeToByteArray())
        // Replace the old copy only after the new one is safely on disk.
        val part = File(folder(), chat.id + ".part")
        FileOutputStream(part).use { it.write(sealed); it.fd.sync() }
        Files.move(part.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        target.setLastModified(chat.updated)
        val saved = files().sortedByDescending { it.lastModified() }
        saved.filter { it.name != chat.id && it.name !in open }.takeLast((saved.size - ChatLimit).coerceAtLeast(0)).forEach { it.delete() }
    }

    fun delete(id: String) = edit { file(id).delete() }
    fun deleteAll() = edit { folder().deleteRecursively() }
    fun deleteHost(hostId: String) = edit { files().forEach { if (load(it.name)?.first?.hostId == hostId) it.delete() } }
    fun deleteBefore(time: Long, open: Set<String>) = edit { files().forEach { if (it.name !in open && it.lastModified() < time) it.delete() } }

    suspend fun list(): List<ChatSummary> = scope.async {
        files().mapNotNull { load(it.name)?.first }.sortedByDescending { it.updated }
    }.await()

    suspend fun read(id: String): Pair<ChatSummary, JSONObject>? = scope.async { load(id) }.await()

    /** A damaged file is skipped. */
    private fun load(id: String): Pair<ChatSummary, JSONObject>? = runCatching {
        val json = JSONObject(unseal("chat:$id", file(id).readBytes()).decodeToString())
        ChatSummary(id, json.getString("title"), if (json.isNull("hostId")) null else json.getString("hostId"), json.getString("host"),
            json.getBoolean("agent"), json.getLong("updated"), json.getString("endpoint"), json.getString("model")) to json.getJSONObject("body")
    }.getOrNull()
}
