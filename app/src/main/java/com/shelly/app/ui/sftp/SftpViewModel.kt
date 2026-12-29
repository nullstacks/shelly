package com.shelly.app.ui.sftp

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.shelly.app.data.Host
import com.shelly.app.di.vmFactory
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import androidx.lifecycle.viewModelScope
import com.shelly.app.data.ConfirmHost
import com.shelly.app.data.RemoteFile
import com.shelly.app.data.RemoteFileChangedException
import com.shelly.app.data.RemoteDirectory
import com.shelly.app.data.ShellRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.shelly.app.data.TransferProgress
import java.util.concurrent.atomic.AtomicBoolean
import java.io.InputStream
import java.io.OutputStream

/** Store only small anchors, never a folder's Compose layout or its full listing. */
internal data class FolderAnchor(val key: String?, val index: Int, val offset: Int) {
    fun resolve(names: List<RemoteFile>, columns: Int, total: Int): Int {
        val rowCount = (names.size + columns - 1) / columns
        // The folder summary is the single item following the file rows.
        val firstRow = total - rowCount - 1
        val entry = key?.let { name -> names.indexOfFirst { it.name == name } } ?: -1
        return if (entry >= 0 && firstRow >= 0) firstRow + entry / columns
        else index.coerceIn(0, (total - 1).coerceAtLeast(0))
    }
}

data class SftpState(
    val hostId: String? = null,
    val path: String = "",
    val files: List<RemoteFile> = emptyList(),
    val operation: String? = null,
    /** Fraction from 0 to 1 while a transfer with a known size runs. */
    val progress: Float? = null,
    /** Whether the running operation is a transfer that can be canceled. */
    val cancelable: Boolean = false,
    val message: String? = null,
    val failed: Boolean = false,
)

internal fun isRemoteEntryName(name: String): Boolean =
    name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\u0000' !in name

data class SftpLocation(val hostId: String, val folder: String) {
    fun child(name: String): String {
        require(isRemoteEntryName(name)) {
            "Enter a single file or folder name."
        }
        return "${folder.trimEnd('/')}/$name"
    }
}

/** A draft can be hundreds of KiB. Keep it out of saved instance state. */
class PreviewPosition {
    internal val undo=UndoBuffer()
    val lines = LazyListState()
    val horizontal = ScrollState(0)
    val editorX = ScrollState(0)
    val editorY = ScrollState(0)
    internal var largeX = 0
    internal var largeY = 0
    internal var largeEditor = false
    // The native editor owns its mutable buffer while attached. Only take a snapshot
    // for an explicit action, after idle, or when leaving the editor.
    internal var live: LargeFileEditor? = null
    internal var nativeDirty by mutableStateOf(false)
    internal var cursorLabel by mutableStateOf("")
    internal val seed get() = value
    internal fun edited() {
        nativeDirty = true
        persist(value)
    }
    internal fun detach(editor: LargeFileEditor) {
        if (live !== editor) return
        value = editor.snapshot()
        live = null
        nativeDirty = false
    }
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(androidx.compose.ui.geometry.Offset.Zero)
    var wrap by mutableStateOf(false)
    var persist: (TextFieldValue?) -> Unit = {}
    private var value by mutableStateOf<TextFieldValue?>(null, neverEqualPolicy())
    var draft:TextFieldValue?
        get() = live?.snapshot() ?: value
        set(new) {
            val changed = nativeDirty || value?.text != new?.text
            live = null
            nativeDirty = false
            cursorLabel = ""
            if (new == null) {
                undo.clear()
                largeEditor = false
                largeX = 0
                largeY = 0
            } else if (!largeEditor && changed) {
                largeEditor = useLargeEditor(new.text)
            }
            value = new
            if (changed) persist(new)
        }
    var notifiedSave = 0
}

/** A file opened for preview. [content] is null while it loads. */
data class FilePreviewState(
    val location: SftpLocation,
    val file: RemoteFile,
    val content: PreviewContent? = null,
    val checking: Boolean = false,
    val saving: Boolean = false,
    /** The file changed on the server since it was opened; saving needs confirmation. */
    val conflict: Boolean = false,
    val saveError: String? = null,
    /** Increases after each successful save. */
    val saved: Int = 0,
    val position: PreviewPosition = PreviewPosition(),
)

/** Each tab owns its browser, folder, scroll and drafts independently of navigation. */
internal class FileSessions(private val repo: ShellRepository, private val confirm: ConfirmHost) : ViewModel() {
    private val stores = mutableMapOf<String, ViewModelStore>()
    private val browsers = mutableStateMapOf<String, SftpViewModel>()
    val open: Map<String, SftpViewModel> get() = browsers
    var current by mutableStateOf<String?>(null)
        private set
    private val picker = browser("")
    val active get() = current?.let { browsers[it] } ?: picker

    private fun browser(id: String): SftpViewModel {
        val store = ViewModelStore()
        stores[id] = store
        return ViewModelProvider(store, vmFactory { SftpViewModel(repo, confirm) })[SftpViewModel::class.java]
    }

    fun select(hostId: String) {
        val host = repo.host(hostId) ?: return
        val active = current?.let(browsers::get)
        if (active?.hostId == hostId && active.endpoint == host.endpoint) return
        val saved = browsers.entries.firstOrNull { (_, b) -> b.hostId == hostId && b.endpoint == host.endpoint }
        if (saved != null) current = saved.key
        else add(host, host.id, "")
    }

    fun create(hostId: String, path: String = ""): String? {
        val host = repo.host(hostId) ?: return null
        val tab = "files-" + java.util.UUID.randomUUID().toString()
        add(host, tab, path)
        return tab
    }

    private fun add(host: Host, id: String, path: String) {
        close(id)
        browsers[id] = browser(id).also { it.start(host, path) }
        current = id
    }

    fun activate(id: String): Boolean {
        if (browsers[id] == null) return false
        current = id
        return true
    }

    fun retain(hosts: List<Host>) {
        val endpoints = hosts.associate { it.id to it.endpoint }
        browsers.keys.toList().filter { id ->
            browsers[id]?.let { it.endpoint != endpoints[it.hostId] } ?: true
        }.forEach(::close)
    }

    fun close(id: String) {
        browsers.remove(id)
        stores.remove(id)?.clear()
        if (current == id) current = browsers.keys.firstOrNull()
    }

    override fun onCleared() {
        stores.values.forEach { it.clear() }
        stores.clear()
    }
}

class SftpViewModel(private val repo: ShellRepository, private val confirm: ConfirmHost) : ViewModel() {
    val hosts = repo.hosts
    private val snapshots = (repo as? com.shelly.app.data.DeviceShellRepository)?.snapshots
    private val screen = MutableStateFlow(SftpState())
    val state = screen.asStateFlow()
    val hostId: String? get() = screen.value.hostId
    val documents=mutableStateMapOf<String,FilePreviewState>()
    val recent=mutableStateListOf<String>()
    fun stash(){
        val v=preview.value?:return
        if(v.saving||v.checking||v.content==null)return
        documents[v.location.child(v.file.name)]=v
        closePreview()
    }
    fun resume(path:String){documents.remove(path)?.let{previewing.value=it}}
    var recovered by mutableStateOf<String?>(null)
    var recoveryWarning by mutableStateOf("")
    fun restoreDraft(){
        recovered?.let { preview.value?.position?.draft=TextFieldValue(it) }
        recovered=null
    }
    private val previewing = MutableStateFlow<FilePreviewState?>(null)
    val preview = previewing.asStateFlow()
    private var previewJob: Job? = null
    private var job: Job? = null
    private var requestedPath = ""
    val location get() = screen.value.let { current ->
        current.hostId?.takeIf { current.path.isNotEmpty() }?.let { SftpLocation(it, current.path) }
    }

    var endpoint: String? = null
        private set
    var folderScroll = LazyListState()
        private set
    private val positions = linkedMapOf<String, FolderAnchor>()
    internal fun takeAnchor(path: String) = positions.remove(path)

    private fun changeFolder() {
        val current = screen.value.path
        if (current.isNotEmpty()) {
            val first = folderScroll.layoutInfo.visibleItemsInfo.firstOrNull()
            val key = (first?.key as? String)?.takeIf { it.startsWith("entry:") }?.removePrefix("entry:")
            positions.remove(current)
            positions[current] = FolderAnchor(key, folderScroll.firstVisibleItemIndex, folderScroll.firstVisibleItemScrollOffset)
            if (positions.size > 32) positions.remove(positions.keys.first())
        }
        folderScroll = LazyListState()
        filter = ""
    }

    var filter by mutableStateOf("")
    var searching by mutableStateOf(false)
    internal var gridView by mutableStateOf(false)
    internal var order by mutableStateOf(FileOrder.Name)
    internal var showHidden by mutableStateOf(true)
    internal var window by mutableStateOf(ModifiedWindow.Any)

    internal fun start(host: Host, path: String = "") {
        positions.clear()
        endpoint = host.endpoint
        screen.value = SftpState(hostId = host.id)
        open(path)
    }

    fun open(path: String) {
        val id = screen.value.hostId ?: return
        if(path.isNotEmpty()){
            recent.remove(path);recent.add(0,path)
            if(recent.size>6)recent.removeAt(6)
        }
        requestedPath = path
        job?.cancel()
        val cached = snapshots?.folder(id, path)?.takeIf { it.path != screen.value.path }
        if (cached != null) {
            changeFolder()
            screen.value = SftpState(hostId = id, path = cached.path, files = cached.files, operation = "Checking folder…")
        }
        run(if (cached == null) "Opening folder…" else "Checking folder…") {
            val directory = try {
                repo.browse(id, path, confirm)
            } catch (failure: Exception) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (cached != null) screen.value = screen.value.copy(files = emptyList())
                throw failure
            }
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (screen.value.path != directory.path) {
                changeFolder()
            }
            screen.value = screen.value.copy(path = directory.path, files = directory.files)
            null
        }
    }

    private fun digest(text:String)=java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString(""){"%02x".format(it)}
    fun refresh() = open(screen.value.path.ifEmpty { requestedPath })

    fun up() {
        val path = screen.value.path
        if (path.isNotEmpty() && path != "/") open(path.substringBeforeLast('/').ifEmpty { "/" })
    }

    fun mkdir(location: SftpLocation, name: String) = mutate(location, "Creating folder…", "Folder created.") {
        repo.mkdir(location.hostId, location.folder, location.child(name), confirm)
    }

    fun upload(location: SftpLocation, name: () -> String, size: () -> Long?, source: () -> InputStream) {
        val progress = transfer()
        mutate(location, "Uploading…", "Upload complete.", cancelable = true) {
            val (filename, total) = withContext(Dispatchers.IO) { name() to size() }
            screen.value = screen.value.copy(operation = "Uploading $filename…")
            repo.upload(location.hostId, location.folder, location.child(filename), source, confirm, progress(total))
        }
    }

    fun download(location: SftpLocation, file: RemoteFile, destination: () -> OutputStream, cleanup: () -> Unit) {
        val progress = transfer()
        run("Downloading ${file.name}…", cancelable = true) {
            try {
                repo.download(location.hostId, location.child(file.name), destination, confirm, progress(file.sizeBytes))
            } catch (error: Exception) {
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { cleanup() }
                }
                throw error
            }
            "Download complete."
        }
    }

    fun rename(location: SftpLocation, file: RemoteFile, newName: String) =
        mutate(location, "Renaming…", "Renamed to $newName.") {
            repo.rename(location.hostId, location.folder, location.child(file.name), location.child(newName), confirm)
        }

    fun delete(location: SftpLocation, file: RemoteFile) =
        mutate(location, "Deleting ${file.name}…", "Deleted ${file.name}.") {
            repo.delete(location.hostId, location.folder, location.child(file.name), confirm)
        }

    internal fun hasUnsavedFiles(): Boolean {
        val openFiles = listOfNotNull(preview.value) + documents.values
        return openFiles.any {
            val draft = it.position.draft
            draft != null && draft.text != (it.content as? PreviewContent.Text)?.source
        }
    }

    fun openEntry(location: SftpLocation, file: RemoteFile) {
        val path = location.child(file.name)
        val device = repo as? com.shelly.app.data.DeviceShellRepository
        if (file.permissions.startsWith("l") && device != null) {
            run("Resolving link…") {
                val target = device.resolveLink(location.hostId, path, file, confirm)
                if (target.isDir) {
                    val directory = repo.browse(location.hostId, path, confirm)
                    changeFolder()
                    screen.value = screen.value.copy(path = directory.path, files = directory.files)
                } else openPreview(location, target)
                null
            }
        } else if (file.isDir) open(path) else openPreview(location, file)
    }

    fun openPreview(location: SftpLocation, file: RemoteFile, position: PreviewPosition = PreviewPosition()) {
        if (previewing.value?.saving == true || previewing.value?.position?.draft != null) return
        previewJob?.cancel()
        previewing.value = FilePreviewState(location, file, position = position)
        val path=location.child(file.name)
        if(documents.containsKey(path)){resume(path);return}
        recovered=null
        val version = snapshots?.generation ?: 0
        previewJob = viewModelScope.launch {
            val cached = snapshots?.preview(location.hostId, path, file)
            if (cached != null) {
                val hint = withContext(Dispatchers.Default) { decodeText(cached, file.name) }
                if (hint != null && snapshots.generation == version) {
                    previewing.value = FilePreviewState(location, file, content = hint, checking = true, position = position)
                }
            }
            var sample: com.shelly.app.data.FileSample? = null
            val content = try {
                loadPreview(file) { limit ->
                    repo.readSample(location.hostId, path, limit, confirm).also { sample = it }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                PreviewContent.Failed(error.message ?: "Could not read the file.")
            }
            ensureActive()
            snapshots?.rememberText(version, location.hostId, path, file, sample.takeIf { content is PreviewContent.Text })
            val snapshot = previewing.value
            if (snapshot != null && snapshot.file == file && snapshot.position === position) {
                val current = snapshot.copy(content = content, checking = false)
                previewing.value=current
                if(content is PreviewContent.Text && content.editable && repo is com.shelly.app.data.DeviceShellRepository){
                    val key=current.draftKey(endpoint.orEmpty())
                    val store=com.shelly.app.data.storage
                    runCatching {
                        val raw=withContext(Dispatchers.IO) { store.note(key) }
                        if(raw.isNotEmpty()){
                            val saved=org.json.JSONObject(raw)
                            recovered=saved.getString("text")
                            position.largeY = saved.optInt("scroll")
                            position.editorY.scrollTo(position.largeY)
                            position.lines.scrollToItem(saved.optInt("line").coerceIn(0,content.lines.lastIndex.coerceAtLeast(0)))
                            recoveryWarning=if(saved.optString("hash")==digest(content.source)) "Restore your unsaved changes?" else "Remote contents changed. Compare before saving."

                        }
                    }
                    ensureActive()
                    val writes = kotlinx.coroutines.sync.Mutex()
                    var pending: Job? = null
                    position.persist = { value ->
                        pending?.cancel()
                        val offset = if (position.largeEditor) position.largeY else position.editorY.value
                        val line = position.lines.firstVisibleItemIndex
                        val source = (preview.value?.content as? PreviewContent.Text)?.source ?: content.source
                        val account = endpoint
                        pending = viewModelScope.launch {
                            if (value != null) kotlinx.coroutines.delay(850)
                            val snapshot = if (value != null) position.draft else null
                            if (snapshot != null && snapshot.text == source) position.nativeDirty = false
                            try {
                                withContext(NonCancellable + Dispatchers.IO) {
                                    writes.withLock {
                                        val json = if (snapshot == null) "" else org.json.JSONObject()
                                            .put("text", snapshot.text).put("hash", digest(source))
                                            .put("file", file.name).put("folder", location.folder)
                                            .put("scroll", offset).put("line", line)
                                            .put("host", location.hostId).put("endpoint", account).toString()
                                        store.note(key, json)
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                previewing.value?.takeIf { it.position === position }?.let {
                                    previewing.value = it.copy(saveError = "Draft recovery unavailable")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Writes [text] back to the previewed file. Unless [overwrite] is set, the save stops with [FilePreviewState.conflict]
     * when the file changed on the server after it was opened.
     */
    fun saveEdit(text: String, overwrite: Boolean = false) {
        val current = previewing.value ?: return
        val content = current.content as? PreviewContent.Text ?: return
        if (current.saving || current.checking || !content.editable) return
        val location = current.location
        previewing.value = current.copy(saving = true, conflict = false, saveError = null)
        // Not tied to the preview job: closing the preview must never interrupt a write halfway.
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.Default) { content.encode(text) }
                if(repo is com.shelly.app.data.DeviceShellRepository) withContext(Dispatchers.IO) {
                    val key="revision."+current.draftKey(endpoint.orEmpty())
                    val store=com.shelly.app.data.storage
                    val old=runCatching{org.json.JSONArray(store.note(key))}.getOrDefault(org.json.JSONArray())
                    if(old.length()>=5)old.remove(0)
                    old.put(org.json.JSONObject().put("time",java.time.LocalDateTime.now().toString()).put("text",content.source))
                    store.note(key,old.toString())
                }
                val saved = repo.writeFile(location.hostId, location.folder, location.child(current.file.name), bytes,
                    expected = if (overwrite) null else content.version, confirm = confirm)
                val updated = withContext(Dispatchers.Default) { content.edited(text, saved.version) }
                previewing.value?.takeIf { it.location == location && it.file.name == current.file.name }?.let {
                    it.position.draft = null
                    previewing.value = it.copy(file = it.file.copy(sizeBytes = saved.version.size), content = updated,
                        saving = false, saved = it.saved + 1)
                }
                saved.directory.getOrNull()?.let { directory ->
                    if (this@SftpViewModel.location == location) screen.value = screen.value.copy(path = directory.path, files = directory.files)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: RemoteFileChangedException) {
                previewing.value = previewing.value?.copy(saving = false, conflict = true)
            } catch (error: Exception) {
                previewing.value = previewing.value?.copy(saving = false,
                    saveError = "Could not save. ${error.message ?: "The server rejected the write."}")
            }
        }
    }

    fun dismissSaveProblem() {
        previewing.value = previewing.value?.copy(conflict = false, saveError = null)
    }

    fun closePreview() {
        if (previewing.value?.saving == true) return
        previewJob?.cancel()
        previewJob = null
        previewing.value = null
    }

    /** Stops the running transfer. Partial uploads are removed on the server; partial downloads are deleted locally. */
    fun cancelTransfer() {
        if (screen.value.cancelable) canceled.set(true)
    }

    fun dismissMessage() {
        screen.value = screen.value.copy(message = null, failed = false)
    }

    private val canceled = AtomicBoolean(false)

    /** Builds a progress reporter for a transfer of a known size. */
    private fun transfer(): (Long?) -> TransferProgress {
        canceled.set(false)
        return { total ->
            TransferProgress { bytes ->
                if (total != null && total > 0) {
                    screen.value = screen.value.copy(progress = (bytes.toFloat() / total).coerceIn(0f, 1f))
                }
                !canceled.get()
            }
        }
    }

    private fun mutate(
        location: SftpLocation,
        label: String,
        success: String,
        cancelable: Boolean = false,
        action: suspend () -> Result<RemoteDirectory>,
    ) {
        run(label, cancelable) {
            val refreshed = action()
            if (this.location == location) {
                val directory = refreshed.getOrElse { failure ->
                    error("$success Could not refresh the folder. ${failure.message.orEmpty()}")
                }
                screen.value = screen.value.copy(path = directory.path, files = directory.files)
            }
            success
        }
    }

    private fun run(label: String, cancelable: Boolean = false, action: suspend () -> String?) {
        job = viewModelScope.launch {
            screen.value = screen.value.copy(operation = label, progress = null, cancelable = cancelable, message = null, failed = false)
            try {
                val message = action()
                screen.value = screen.value.copy(operation = null, progress = null, cancelable = false, message = message)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val message = if (cancelable && canceled.get()) "Transfer canceled." else error.message ?: "SFTP failed."
                screen.value = screen.value.copy(operation = null, progress = null, cancelable = false,
                    message = message, failed = !(cancelable && canceled.get()))
            }
        }
    }

    fun showError(message: String) {
        screen.value = screen.value.copy(message = message, failed = true)
    }
}


internal fun FilePreviewState.draftKey(endpoint:String) =
    "draft."+java.security.MessageDigest.getInstance("SHA-256")
        .digest(listOf(location.hostId,endpoint,location.child(file.name)).joinToString("\u0000").toByteArray())
        .joinToString(""){"%02x".format(it)}
