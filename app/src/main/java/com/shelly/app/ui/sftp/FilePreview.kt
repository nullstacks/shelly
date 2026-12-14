package com.shelly.app.ui.sftp

import com.shelly.app.ui.components.ShellMenu
import com.shelly.app.ui.components.ShellMenuItem
import com.shelly.app.ui.components.ShellIcons
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import com.shelly.app.data.FileSample
import com.shelly.app.data.FileVersion
import com.shelly.app.data.RemoteFile
import com.shelly.app.data.readableSize
import com.shelly.app.ui.components.EmptyState
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** What the preview shows once the file has been read. */
sealed interface PreviewContent {
    /**
     * [source] is the file's text with line endings normalized to `\n`; [crlf] records whether the file used `\r\n`
     * so a save writes them back. [lines] is the display form, with tabs expanded.
     */
    class Text(
        val source: String,
        val lines: List<String>,
        val truncated: Boolean,
        val shownBytes: Int,
        val crlf: Boolean,
        /** Only complete, valid UTF-8 files of a moderate size can be edited, so saving never loses data. */
        val editable: Boolean,
        val version: FileVersion?,
    ) : PreviewContent {
        fun encode(text: String): ByteArray = (if (crlf) text.replace("\n", "\r\n") else text).toByteArray(Charsets.UTF_8)
        fun edited(text: String, version: FileVersion): Text =
            textContent(text, crlf, truncated = false, shownBytes = encode(text).size, valid = true, version = version)
    }
    class Picture(val bitmap: ImageBitmap, val width: Int, val height: Int) : PreviewContent
    data class Unavailable(val title: String, val reason: String) : PreviewContent
    data class Failed(val message: String) : PreviewContent
}

private const val TextPreviewBytes = 512 * 1024
private const val ImagePreviewBytes = 20 * 1024 * 1024
private const val MaxImageSide = 2048
private const val MaxCopyChars = 100_000
private const val EditableBytes = 256 * 1024

private val imageTypes = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
private val binaryTypes = setOf(
    "gz", "zip", "tar", "xz", "7z", "bz2", "tgz", "zst", "rar", "jar", "apk", "deb", "rpm", "iso", "img",
    "mp4", "mkv", "mov", "webm", "avi", "mp3", "wav", "flac", "ogg", "m4a", "pdf", "doc", "docx", "xls", "xlsx",
    "ppt", "pptx", "so", "o", "a", "exe", "dll", "class", "pyc", "bin", "dat", "db", "sqlite", "heic", "ico", "woff", "woff2", "ttf", "otf",
)

private fun RemoteFile.extension() = name.substringAfterLast('.', "").lowercase()

/** Reads as much of [file] as its preview needs. [read] fetches at most the given number of bytes. */
internal suspend fun loadPreview(file: RemoteFile, read: suspend (Int) -> FileSample): PreviewContent {
    val type = file.extension()
    return when {
        type in imageTypes -> {
            if (file.sizeBytes > ImagePreviewBytes) {
                PreviewContent.Unavailable("Image too large to preview",
                    "Images up to ${ImagePreviewBytes.toLong().readableSize()} can be previewed. Download it to view it.")
            } else withContext(Dispatchers.Default) { decodeImage(read(ImagePreviewBytes).bytes) }
                ?: PreviewContent.Unavailable("Can't show this image", "Android could not decode it. Download it to open it in another app.")
        }
        type in binaryTypes -> PreviewContent.Unavailable("No preview for this file type",
            "Download the file to open it in another app.")
        else -> {
            val sample = read(TextPreviewBytes)
            withContext(Dispatchers.Default) { decodeText(sample) }
                ?: PreviewContent.Unavailable("This looks like a binary file", "Shelly can preview text files and images. Download it to open it in another app.")
        }
    }
}

private fun decodeImage(bytes: ByteArray): PreviewContent.Picture? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MaxImageSide) sample *= 2
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return null
    return PreviewContent.Picture(bitmap.asImageBitmap(), bounds.outWidth, bounds.outHeight)
}

private fun decodeText(sample: FileSample): PreviewContent.Text? {
    val bytes = sample.bytes
    val head = minOf(bytes.size, 8192)
    var control = 0
    for (index in 0 until head) {
        val value = bytes[index].toInt() and 0xff
        if (value == 0) return null
        if (value < 0x20 && value != 0x09 && value != 0x0a && value != 0x0d && value != 0x0c && value != 0x1b) control++
    }
    if (head > 0 && control * 10 > head) return null
    // A cut-off file may end partway through a character; drop that partial sequence instead of showing a replacement mark.
    var end = bytes.size
    if (sample.truncated) {
        var start = end - 1
        while (start > 0 && end - start < 4 && (bytes[start].toInt() and 0xc0) == 0x80) start--
        val lead = bytes[start].toInt() and 0xff
        val length = when { lead >= 0xf0 -> 4; lead >= 0xe0 -> 3; lead >= 0xc0 -> 2; else -> 1 }
        if (end - start < length) end = start
    }
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE)
    val text = decoder.decode(ByteBuffer.wrap(bytes, 0, end)).toString()
    val invalid = text.count { it == '�' }
    if (text.isNotEmpty() && invalid * 20 > text.length) return null
    val crlf = text.contains("\r\n")
    return textContent(if (crlf) text.replace("\r\n", "\n") else text, crlf, sample.truncated, end, invalid == 0, sample.version)
}

private fun textContent(
    source: String, crlf: Boolean, truncated: Boolean, shownBytes: Int, valid: Boolean, version: FileVersion?,
): PreviewContent.Text {
    val lines = source.split('\n').map { it.removeSuffix("\r").replace("\t", "    ") }
    return PreviewContent.Text(
        source, if (lines.size > 1 && lines.last().isEmpty()) lines.dropLast(1) else lines, truncated, shownBytes, crlf,
        editable = valid && !truncated && shownBytes <= EditableBytes, version = version,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilePreviewScreen(
    preview: FilePreviewState,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onSave: (text: String, overwrite: Boolean) -> Unit,
    onDismissProblem: () -> Unit,
    onTerminal: () -> Unit,
    onMinimize: () -> Unit,
    onReload: () -> Unit,
    assistant:com.shelly.app.ui.ai.AssistantViewModel?=null,
    onStash:()->Unit={},
) {
    val file = preview.file
    val content = preview.content
    val context = LocalContext.current
    var aiEdit by remember(preview.position){mutableStateOf(false)}
    val canAsk=remember(assistant, assistant?.config, preview.location.hostId) { assistant?.forHost(preview.location.hostId)?.enabled==true }
    val protectedHost=remember(preview.location.hostId) { com.shelly.app.ui.library.production(preview.location.hostId) }
    if(aiEdit&&canAsk&&assistant!=null&&preview.position.draft!=null)com.shelly.app.ui.ai.AiEdit(preview,assistant){aiEdit=false}
    val position = preview.position
    var wrap by position::wrap
    val draft = position.draft
    val editing = draft != null
    var more by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val text = content as? PreviewContent.Text
    val dirty = draft != null && text != null && draft.text != text.source
    val snackbars = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(preview.saved) {
        if (preview.saved > position.notifiedSave) {
            position.notifiedSave = preview.saved
            snackbars.showSnackbar("Saved ${file.name}.")
        }
    }


    fun back() {
        when {
            preview.saving -> Unit
            dirty -> confirmDiscard = true
            editing -> position.draft = null
            else -> onDismiss()
        }
    }

    BackHandler { back() }
    // Draw in the activity window so navigation, cutout and keyboard insets stay accurate.
    Box(Modifier.fillMaxSize().background(ShellColors.Ink)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) {
        Scaffold(
            containerColor = ShellColors.Ink, contentWindowInsets = WindowInsets(0),
            snackbarHost = { SnackbarHost(snackbars) },
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(::back, enabled = !preview.saving) {
                            Icon(ShellIcons.Close, if (editing) "Stop editing" else "Close preview")
                        }
                    },
                    title = {
                        Column {
                            Text((if(protectedHost)"PROD · " else "")+file.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            val meta = when {
                                editing -> listOf(if (preview.saving) "Saving…" else if (dirty) "Edited" else "Editing")
                                content is PreviewContent.Text -> listOf(
                                    (if (content.truncated) "First " else "") + countLines(content.lines.size), file.sizeBytes.readableSize())
                                content is PreviewContent.Picture -> listOf("${content.width} × ${content.height}", file.sizeBytes.readableSize())
                                else -> listOf(file.sizeBytes.readableSize(), file.modified)
                            }.filter(String::isNotBlank).joinToString("  ·  ")
                            Text(meta, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (editing && dirty) ShellColors.Amber else ShellColors.TextLo,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    actions = {
                        IconButton(onTerminal, enabled = !preview.saving) {
                            Icon(ShellIcons.Terminal, "Switch to terminal", tint = ShellColors.Accent)
                        }
                        if (draft != null) {
                            if (preview.saving) {
                                CircularProgressIndicator(Modifier.padding(horizontal = 16.dp).size(22.dp), strokeWidth = 2.5.dp)
                            } else TextButton({ onSave(draft.text, false) }, enabled = dirty) { Text("Save") }
                        } else {
                            if (text?.editable == true) {
                                IconButton({ position.draft = TextFieldValue(text.source) }) {
                                    Icon(ShellIcons.Edit, "Edit file")
                                }
                            }
                        }
                        Box {
                            IconButton({ more = true }, enabled = !preview.saving) { Icon(ShellIcons.MoreVert, "File actions") }
                            ShellMenu(more, { more = false }) {
                                ShellMenuItem({ Text("Minimize to Connections") }, { more = false; onMinimize() },
                                    leadingIcon = { Icon(ShellIcons.KeyboardArrowDown, null) })
                                if(canAsk&&editing) ShellMenuItem({Text("Edit selection with AI")},{more=false;aiEdit=true})
                                ShellMenuItem({Text("Keep open in file tabs")},{more=false;onStash()},enabled=!preview.saving)
                                if (text != null) {
                                    ShellMenuItem({ Text(if (wrap) "Turn off line wrapping" else "Wrap long lines") },
                                        { more = false; wrap = !wrap },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.WrapText, null) })
                                }
                                if (text != null && !editing) {
                                    if (text.source.length <= MaxCopyChars) {
                                        ShellMenuItem({ Text("Copy text") }, {
                                            more = false
                                            context.getSystemService(ClipboardManager::class.java)
                                                .setPrimaryClip(ClipData.newPlainText((if(protectedHost)"PROD · " else "")+file.name, text.source))
                                            scope.launch { snackbars.showSnackbar(if (text.truncated) "Copied the previewed part." else "Text copied.") }
                                        }, leadingIcon = { Icon(ShellIcons.ContentCopy, null) })
                                    }
                                    if (text.lines.size > 1 || text.lines.first().isNotEmpty()) {
                                        ShellMenuItem({ Text("Jump to bottom") }, {
                                            more = false
                                            scope.launch {
                                                position.lines.scrollToItem(text.lines.size + if (text.truncated) 1 else 0)
                                            }
                                        }, leadingIcon = { Icon(ShellIcons.VerticalAlignBottom, null) })
                                        ShellMenuItem({ Text("Jump to top") }, {
                                            more = false
                                            scope.launch { position.lines.scrollToItem(0) }
                                        }, leadingIcon = { Icon(ShellIcons.VerticalAlignTop, null) })
                                    }
                                    HorizontalDivider()
                                }
                                if (!editing) {
                                    ShellMenuItem({ Text("Reload from server") }, { more = false; onReload() },
                                        leadingIcon = { Icon(ShellIcons.Refresh, null) })
                                    ShellMenuItem({ Text("Download") }, { more = false; onDownload() },
                                        leadingIcon = { Icon(ShellIcons.FileDownload, null) })
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = ShellColors.Surface),
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when {
                    content == null -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = ShellColors.Accent)
                        Spacer(Modifier.height(16.dp))
                        Text("Loading preview…", color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
                    }
                    draft != null && text != null -> Column{
                        if(!preview.saving) EditTools(preview,text.source)
                        TextEditor(draft, { position.draft = position.undo.input(draft,it) }, position, wrap, !preview.saving, preview.saveError, onDismissProblem)
                    }
                    content is PreviewContent.Text -> TextPreview(content, wrap, position)
                    content is PreviewContent.Picture -> ImagePreview(content, position)
                    content is PreviewContent.Unavailable -> PreviewMessage(ShellIcons.VisibilityOff, content.title, content.reason, onDownload)
                    content is PreviewContent.Failed -> PreviewMessage(ShellIcons.ErrorOutline, "Couldn't load the preview", content.message, onDownload)
                }
            }
        }
        if (confirmDiscard) {
            AlertDialog(
                onDismissRequest = { confirmDiscard = false },
                title = { Text("Discard your changes?") },
                text = { Text("Your edits to ${file.name} haven't been saved.") },
                confirmButton = {
                    TextButton({ confirmDiscard = false; position.draft = null }) { Text("Discard", color = ShellColors.Danger) }
                },
                dismissButton = { TextButton({ confirmDiscard = false }) { Text("Keep editing") } },
            )
        }
        if (preview.conflict && draft != null) {
            AlertDialog(
                onDismissRequest = onDismissProblem,
                icon = { Icon(ShellIcons.Warning, null, tint = ShellColors.Amber) },
                title = { Text("File changed on the server") },
                text = { Text("${file.name} was modified after you opened it. Saving now replaces those changes with yours.") },
                confirmButton = {
                    TextButton({ onSave(draft.text, true) }) { Text("Save anyway", color = ShellColors.Danger) }
                },
                dismissButton = { TextButton(onDismissProblem) { Text("Keep editing") } },
            )
        }
    }
}

@Composable
private fun TextEditor(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    scroll: PreviewPosition,
    wrap: Boolean,
    enabled: Boolean,
    error: String?,
    onDismissError: () -> Unit,
) {
    val style = TextStyle(fontFamily = Mono, fontSize = 13.sp, lineHeight = 19.sp, color = ShellColors.TextHi)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val position = remember(value.text, value.selection.start) {
        val cursor = value.selection.start.coerceIn(0, value.text.length)
        val lineStart = value.text.lastIndexOf('\n', cursor - 1) + 1
        val line = value.text.substring(0, cursor).count { it == '\n' } + 1
        "Ln $line, Col ${cursor - lineStart + 1}"
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        if (error != null) {
            Row(Modifier.fillMaxWidth().background(ShellColors.Surface).padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(ShellIcons.ErrorOutline, null, Modifier.size(20.dp), tint = ShellColors.Danger)
                Text(error, Modifier.weight(1f).padding(horizontal = 12.dp), color = ShellColors.Danger,
                    style = MaterialTheme.typography.bodySmall)
                IconButton(onDismissError) { Icon(ShellIcons.Close, "Dismiss error", tint = ShellColors.TextLo) }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val viewportWidth = maxWidth
            val viewportHeight = maxHeight
            val vertical = scroll.editorY
            val horizontal = scroll.editorX
            Box(Modifier.fillMaxSize().verticalScroll(vertical).then(if (wrap) Modifier else Modifier.horizontalScroll(horizontal))) {
                BasicTextField(
                    value, onValueChange,
                    Modifier.focusRequester(focus).then(if (wrap) Modifier.fillMaxWidth() else Modifier.widthIn(min = viewportWidth))
                        .heightIn(min = viewportHeight),
                    enabled = enabled, textStyle = style, cursorBrush = SolidColor(ShellColors.Accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Text),
                    visualTransformation = codeColors(ShellColors),
                    decorationBox = { field -> Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) { field() } },
                )
            }
        }
        HorizontalDivider(color = ShellColors.Outline)
        Text(position, Modifier.fillMaxWidth().background(ShellColors.Surface).padding(horizontal = 16.dp, vertical = 6.dp),
            color = ShellColors.TextLo, style = MaterialTheme.typography.labelSmall.copy(fontFamily = Mono))
    }
}

@Composable
private fun BoxScope.PreviewMessage(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, onDownload: () -> Unit) {
    EmptyState(icon, title, text, Modifier.align(Alignment.Center)) {
        Spacer(Modifier.height(20.dp))
        FilledTonalButton(onDownload, shape = ControlShape) {
            Icon(ShellIcons.FileDownload, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Download")
        }
    }
}

private fun countLines(count: Int) = "$count line" + if (count == 1) "" else "s"

@Composable
private fun TextPreview(content: PreviewContent.Text, wrap: Boolean, position: PreviewPosition) {
    val style = TextStyle(fontFamily = Mono, fontSize = 12.5.sp, lineHeight = 18.sp, color = ShellColors.TextHi)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val charWidth = remember(measurer, density) { with(density) { measurer.measure("0000000000", style).size.width.toDp() / 10 } }
    val gutter = charWidth * content.lines.size.toString().length + 20.dp
    // Without wrapping, every line shares the width of the longest one so the whole file scrolls sideways together.
    val longest = remember(content) { content.lines.maxOfOrNull(String::length) ?: 0 }
    val horizontal = position.horizontal
    if (content.lines.size == 1 && content.lines[0].isEmpty()) {
        Text("This file is empty.", Modifier.fillMaxWidth().padding(32.dp), color = ShellColors.TextLo, textAlign = TextAlign.Center)
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Every line scrolls sideways with one shared state while the line numbers stay put.
        // Avoid impossible Compose constraints for minified files at high display density.
        val cap = with(density) { 30000.toDp() }
        val lineWidth = maxOf(maxWidth - gutter, minOf(cap, charWidth * minOf(longest, 4000) + 24.dp))
        LazyColumn(Modifier.fillMaxSize(), state = position.lines, contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)) {
                itemsIndexed(content.lines, contentType = { _, _ -> "line" }) { index, line ->
                    Row {
                        Text((index + 1).toString(), Modifier.width(gutter).padding(end = 12.dp), style = style.copy(color = ShellColors.Offline),
                            textAlign = TextAlign.End)
                        if (wrap) Text(line, Modifier.weight(1f).padding(end = 12.dp), style = style)
                        else Box(Modifier.weight(1f).horizontalScroll(horizontal)) {
                            Text(line, Modifier.width(lineWidth).padding(end = 12.dp), style = style, softWrap = false, maxLines = 1)
                        }
                    }
                }
                if (content.truncated) {
                    item {
                        Surface(color = ShellColors.Surface, shape = ControlShape,
                            modifier = Modifier.padding(16.dp).widthIn(max = 480.dp)) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(ShellIcons.Info, null, tint = ShellColors.Accent)
                                Text("Showing the first ${content.shownBytes.toLong().readableSize()}. Download the file to see all of it.",
                                    color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                // A real end target also handles a wrapped final line taller than the screen.
                item { Spacer(Modifier.height(1.dp)) }
        }
    }
}

@Composable
private fun ImagePreview(content: PreviewContent.Picture, position: PreviewPosition) {
    var scale by position::zoom
    var offset by position::pan
    Box(
        Modifier.fillMaxSize().background(ShellColors.Ink)
            .pointerInput(content) {
                detectTapGestures(onDoubleTap = { tap ->
                    if (scale > 1f) { scale = 1f; offset = Offset.Zero }
                    else {
                        scale = 2.5f
                        offset = (Offset(size.width / 2f, size.height / 2f) - tap) * 2.5f
                    }
                })
            }
            .pointerInput(content) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 8f)
                    offset = if (scale == 1f) Offset.Zero else offset + pan
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            content.bitmap, "Image preview", Modifier.fillMaxSize().padding(8.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
            contentScale = ContentScale.Fit,
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        if (scale == 1f) Text("Pinch or double-tap to zoom", Modifier.padding(16.dp)
            .background(ShellColors.Surface.copy(alpha = .85f), ControlShape).padding(horizontal = 12.dp, vertical = 6.dp),
            color = ShellColors.TextLo, style = MaterialTheme.typography.labelMedium)
    }
}

/** Shows each tab as four spaces, matching the preview, while the file keeps its real tab characters. */
internal object TabsAsSpaces : VisualTransformation {
    private const val Width = 4

    override fun filter(text: AnnotatedString): TransformedText {
        val source = text.text
        if ('\t' !in source) return TransformedText(text, OffsetMapping.Identity)
        // starts[i] is where original character i begins in the shown text.
        val starts = IntArray(source.length + 1)
        val shown = StringBuilder(source.length + 16)
        source.forEachIndexed { index, char ->
            starts[index] = shown.length
            if (char == '\t') repeat(Width) { shown.append(' ') } else shown.append(char)
        }
        starts[source.length] = shown.length
        return TransformedText(AnnotatedString(shown.toString()), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = starts[offset.coerceIn(0, source.length)]
            override fun transformedToOriginal(offset: Int): Int {
                val found = starts.binarySearch(offset.coerceIn(0, shown.length))
                return if (found >= 0) found else (-found - 2).coerceAtLeast(0)
            }
        })
    }
}
