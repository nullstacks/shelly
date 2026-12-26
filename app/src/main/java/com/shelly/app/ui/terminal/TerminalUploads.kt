package com.shelly.app.ui.terminal

import com.shelly.app.ui.design.*

import com.shelly.app.ui.components.ShellIcon
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelly.app.data.*
import com.shelly.app.ui.components.CardBorder
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.sftp.documentName
import com.shelly.app.ui.sftp.documentSize
import com.shelly.app.ui.theme.Mono
import com.shelly.app.ui.theme.ShellColors
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

internal class TerminalUploadDraft(
    val tab: TerminalTab,
    val plan: TemporaryUploadPlan,
    val originalName: String,
    val size: Long?,
    val source: () -> InputStream,
)

internal sealed interface TerminalUploadState {
    val tab: TerminalTab
    data class Review(val draft: TerminalUploadDraft) : TerminalUploadState {
        override val tab get() = draft.tab
    }
    data class Sending(val draft: TerminalUploadDraft, val bytes: Long = 0L, val stopping: Boolean = false) : TerminalUploadState {
        override val tab get() = draft.tab
    }
    data class Complete(override val tab: TerminalTab, val path: String) : TerminalUploadState
    data class Notice(override val tab: TerminalTab, val message: String) : TerminalUploadState
}

internal class TerminalUploads(
    private val scope: CoroutineScope,
    private val repo: ShellRepository,
    private val trust: ConfirmHost,
    private val canUse: (TerminalTab) -> Boolean,
) {
    private val current = MutableStateFlow<TerminalUploadState?>(null)
    val state = current.asStateFlow()
    private var picker: TerminalTab? = null
    private var query: Job? = null
    private var canceled: AtomicBoolean? = null
    private var operation: Job? = null

    fun beginPick(tab: TerminalTab): Boolean {
        if (operation?.isActive == true || !canUse(tab)) return false
        query?.cancel()
        current.value = null
        picker = tab
        return true
    }

    fun pickerFailed() {
        picker?.let { current.value = TerminalUploadState.Notice(it, "Android couldn’t open a file picker.") }
        picker = null
    }

    fun selection(uri: Uri?, resolver: ContentResolver, active: () -> TerminalTab?) {
        val tab = picker ?: return
        picker = null
        if (uri == null || active() !== tab || !canUse(tab)) return
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) {
            current.value = TerminalUploadState.Notice(tab, "Choose a document in Android’s file picker.")
            return
        }
        query = scope.launch {
            try {
                val metadata = withContext(Dispatchers.IO) {
                    val name = resolver.documentName(uri).take(128)
                        .filterNot { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
                        .ifBlank { "upload" }
                    name to resolver.documentSize(uri)?.takeIf { it >= 0 }
                }
                if (active() !== tab || !canUse(tab)) return@launch
                review(tab, metadata.first, metadata.second) {
                    checkNotNull(resolver.openInputStream(uri)) { "Could not open the selected document." }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (active() === tab) current.value = TerminalUploadState.Notice(tab, "Couldn’t read the selected document.")
            }
        }
    }

    fun review(tab: TerminalTab, name: String, length: Long?, source: () -> InputStream) {
        if (!canUse(tab) || operation?.isActive == true) return
        val endpoint = tab.connectedEndpoint ?: return
        val plan = TemporaryUploadPlan.create(tab.hostId, endpoint, name)
        current.value = TerminalUploadState.Review(TerminalUploadDraft(tab, plan, name, length, source))
    }

    fun submit(active: TerminalTab?) {
        val draft = (current.value as? TerminalUploadState.Review)?.draft ?: return
        if (operation?.isActive == true) return
        if (active !== draft.tab || !canUse(draft.tab)) {
            current.value = TerminalUploadState.Notice(draft.tab, "The terminal changed. Choose the file again.")
            return
        }
        val signal = AtomicBoolean(false)
        canceled = signal
        current.value = TerminalUploadState.Sending(draft)
        val task = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val progress = TransferProgress { count ->
                    current.update {
                        if (it is TerminalUploadState.Sending && it.draft === draft && !it.stopping) it.copy(bytes = count)
                        else it
                    }
                    !signal.get()
                }
                val ssh = draft.tab.transport as? SshTerminal
                val path = if (ssh != null && repo is DeviceShellRepository)
                    repo.uploadTemporaryOn(ssh, draft.plan, draft.source, progress)
                else repo.uploadTemporary(draft.plan, draft.source, trust, progress)
                check(path == draft.plan.path) { "The server didn’t confirm the requested location." }
                if (canUse(draft.tab)) current.value = TerminalUploadState.Complete(draft.tab, path)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (canUse(draft.tab)) current.value = TerminalUploadState.Notice(draft.tab, when {
                    failure is TemporaryUploadCleanupFailed -> failure.message.orEmpty()
                    signal.get() -> "Upload canceled."
                    else -> "Couldn’t upload to /tmp. Check that SFTP is enabled and the folder is writable."
                })
            } finally {
                if ((current.value as? TerminalUploadState.Sending)?.draft === draft) current.value = null
                if (operation === coroutineContext.job) { canceled = null; operation = null }
            }
        }
        operation = task
        task.start()
    }

    fun cancel() {
        val sending = current.value as? TerminalUploadState.Sending ?: return
        canceled?.set(true)
        current.update { if (it == sending) sending.copy(stopping = true) else (it as? TerminalUploadState.Sending)?.copy(stopping = true) ?: it }
    }

    fun dismiss() { if (current.value !is TerminalUploadState.Sending) current.value = null }

    fun onClosed(tab: TerminalTab) {
        if (picker === tab) { picker = null; query?.cancel() }
        if (current.value?.tab === tab) {
            cancel()
            current.value = null
        }
    }

    fun closeAll() {
        picker = null
        query?.cancel()
        cancel()
        current.value = null
    }
}

@Composable
internal fun rememberUploadPicker(
    uploads: TerminalUploads,
    tab: TerminalTab?,
    active: () -> TerminalTab?,
): () -> Unit {
    val context = LocalContext.current
    val resolver = context.applicationContext.contentResolver
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uploads.selection(uri, resolver, active)
    }
    return {
        if (tab != null && uploads.beginPick(tab)) {
            try { launcher.launch(arrayOf("*/*")) }
            catch (_: ActivityNotFoundException) { uploads.pickerFailed() }
        }
    }
}

@Composable
internal fun UploadReview(state: TerminalUploadState.Review, host: String, confirm: () -> Unit, dismiss: () -> Unit) {
    ShellyAlert(presentation = Presentation.Action,
        onDismissRequest = dismiss,
        title = { Text("Upload to this server?") },
        icon = { com.shelly.app.ui.components.FileIcon(com.shelly.app.data.RemoteFile(state.draft.originalName, false)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(state.draft.originalName, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("$host · ${state.draft.plan.endpoint}", color = ShellColors.TextLo)
                SelectionContainer { Text(state.draft.plan.path, fontFamily = Mono) }
                Text("Shelly creates a private temporary folder. The file is not run or pasted into the terminal.",
                    color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { ShellyButton(confirm) { Text("Upload file") } },
        dismissButton = { ShellyTextButton(dismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun UploadStatus(state: TerminalUploadState, onCancel: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (state is TerminalUploadState.Review) return
    Surface(
        modifier.widthIn(max = 430.dp).fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = TerminalTrayShape, color = ShellColors.Surface,
        border = BorderStroke(1.dp, CardBorder), shadowElevation = 4.dp,
    ) {
        when (state) {
            is TerminalUploadState.Sending -> Row(Modifier.padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                com.shelly.app.ui.components.FileIcon(com.shelly.app.data.RemoteFile(state.draft.originalName, false), 24.dp)
                val fraction = state.draft.size?.takeIf { it > 0 }?.let { (state.bytes.toDouble()/it).coerceIn(0.0, .99).toFloat() }
                Column(Modifier.weight(1f).padding(vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (state.stopping) "Canceling upload…" else "Uploading ${state.draft.originalName}",
                        style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (fraction == null) ShellyProgress(Modifier.fillMaxWidth())
                    else ShellyProgress(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                }
                if (fraction != null && !state.stopping) Text("${(fraction*100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium, color = ShellColors.TextLo)
                ShellyIconButton(onCancel, enabled = !state.stopping) { ShellIcon(ShellIcons.Close, "Cancel upload") }
            }
            is TerminalUploadState.Complete -> {
                val context = LocalContext.current
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShellIcon(ShellIcons.compact(ShellIcons.CheckCircle), null, Modifier.size(18.dp), tint = ShellColors.Online)
                        Text("Uploaded", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        ShellyIconButton(onDismiss, Modifier.size(36.dp)) { ShellIcon(ShellIcons.Close, "Dismiss upload result") }
                    }
                    SelectionContainer { Text(state.path, fontFamily = Mono, style = MaterialTheme.typography.bodySmall) }
                    ShellyTextButton({
                        context.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("Remote file path", state.path))
                        onDismiss()
                    }, Modifier.align(Alignment.End)) {
                        ShellIcon(ShellIcons.compact(ShellIcons.ContentCopy), null, Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Copy remote path")
                    }
                }
            }
            is TerminalUploadState.Notice -> Row(Modifier.padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(state.message, modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium)
                ShellyIconButton(onDismiss) { ShellIcon(ShellIcons.Close, "Dismiss upload message") }
            }
            is TerminalUploadState.Review -> Unit
        }
    }
}
