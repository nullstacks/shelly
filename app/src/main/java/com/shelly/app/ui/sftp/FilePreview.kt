package com.shelly.app.ui.sftp

import com.shelly.app.ui.design.*

import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.components.ShellyMenu
import com.shelly.app.ui.components.ShellyMenuItem
import com.shelly.app.ui.components.ShellIcons
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.platform.testTag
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
import java.nio.charset.CharacterCodingException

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
        private val fileName: String = "",
    ) : PreviewContent {
        // Built alongside UTF-8 decoding on Dispatchers.Default, including after saves.
        internal val comments = commentStarts(lines, Syntax.forFile(fileName))
        internal val longest = lines.maxOfOrNull(String::length) ?: 0
        fun encode(text: String): ByteArray =
            (if (crlf) text.replace("\r\n", "\n").replace("\n", "\r\n") else text).toByteArray(Charsets.UTF_8)
        fun edited(text: String, version: FileVersion): Text =
            textContent(text, crlf, truncated = false, shownBytes = encode(text).size, valid = true, version = version, fileName = fileName)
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
            withContext(Dispatchers.Default) { decodeText(sample, file.name) }
                ?: PreviewContent.Unavailable("This looks like a binary file", "Shelly can preview text files and images. Download it to open it in another app.")
        }
    }
}

internal fun decodeImage(bytes: ByteArray): PreviewContent.Picture? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MaxImageSide) sample *= 2
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return null
    return PreviewContent.Picture(bitmap.asImageBitmap(), bounds.outWidth, bounds.outHeight)
}

internal fun decodeText(sample: FileSample, fileName: String): PreviewContent.Text? {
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
    if (sample.truncated && end > 0) {
        var start = end - 1
        while (start > 0 && end - start < 4 && (bytes[start].toInt() and 0xc0) == 0x80) start--
        val lead = bytes[start].toInt() and 0xff
        val length = when { lead >= 0xf0 -> 4; lead >= 0xe0 -> 3; lead >= 0xc0 -> 2; else -> 1 }
        if (end - start < length) end = start
    }
    var valid = true
    val text = try {
        bytes.decodeToString(endIndex = end, throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
        valid = false
        val preview = bytes.decodeToString(endIndex = end)
        if (preview.count { it == '\uFFFD' } * 20 > preview.length) return null
        preview
    }
    val crlf = text.contains("\r\n")
    return textContent(if (crlf) text.replace("\r\n", "\n") else text, crlf, sample.truncated, end, valid, sample.version, fileName)
}

private fun textContent(
    source: String, crlf: Boolean, truncated: Boolean, shownBytes: Int, valid: Boolean, version: FileVersion?, fileName: String,
): PreviewContent.Text {
    val lines = source.split('\n').map { it.removeSuffix("\r").replace("\t", "    ") }
    return PreviewContent.Text(
        source, if (lines.size > 1 && lines.last().isEmpty()) lines.dropLast(1) else lines, truncated, shownBytes, crlf,
        editable = valid && !truncated && shownBytes <= EditableBytes, version = version, fileName = fileName,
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
    onTerminal: (() -> Unit)?,
    onMinimize: () -> Unit,
    onReload: () -> Unit,
    assistant:com.shelly.app.ui.ai.AssistantViewModel?=null,
    onStash:()->Unit={},
) {
    val file = preview.file
    val syntax = remember(file.name) { Syntax.forFile(file.name) }
    val content = preview.content
    val context = LocalContext.current
    var aiEdit by remember(preview.position){mutableStateOf(false)}
    val canAsk=remember(assistant, assistant?.config, preview.location.hostId) { assistant?.forHost(preview.location.hostId)?.enabled==true }
    val protectedHost=remember(preview.location.hostId) { com.shelly.app.ui.library.production(preview.location.hostId) }
    if(aiEdit&&canAsk&&assistant!=null&&preview.position.seed!=null)com.shelly.app.ui.ai.AiEdit(preview,assistant){aiEdit=false}
    val position = preview.position
    var wrap by position::wrap
    val editing by remember(position) { derivedStateOf { position.seed != null } }
    var more by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val text = content as? PreviewContent.Text
    var formatted by remember(position) { mutableStateOf(false) }
    // The prose renderer lays out the whole document. Large files retain the lazy source viewer.
    val markdown = text != null && !text.truncated && text.source.length <= 32_000 &&
        text.lines.size <= 600 && file.extension() in setOf("md", "markdown")
    val dirty by remember(position, text) {
        derivedStateOf { position.nativeDirty || (position.seed?.text?.let { it != text?.source } == true) }
    }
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
            snackbarHost = { ShellySnackbarHost(snackbars) },
            topBar = {
                Box {
                    TopAppBar(
                        modifier = Modifier.testTag("file-toolbar"),
                        expandedHeight = maxOf(48.dp, with(LocalDensity.current) { 33.sp.toDp() + 8.dp }),
                        navigationIcon = {
                            ShellyIconButton(::back, enabled = !preview.saving) {
                                ShellIcon(ShellIcons.Close, if (editing) "Stop editing" else "Close preview", Modifier.size(21.dp))
                            }
                        },
                        title = {
                            Column {
                                Text((if (protectedHost) "PROD · " else "") + file.name,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleMedium.copy(lineHeight = 19.sp))
                                val meta = when {
                                    preview.checking -> listOf("Cached · Checking server…")
                                    editing -> listOf(if (preview.saving) "Saving…" else if (dirty) "Edited" else "Editing")
                                    content is PreviewContent.Text -> listOf(
                                        (if (content.truncated) "First " else "") + countLines(content.lines.size), file.sizeBytes.readableSize())
                                    content is PreviewContent.Picture -> listOf("${content.width} × ${content.height}", file.sizeBytes.readableSize())
                                    else -> listOf(file.sizeBytes.readableSize(), file.modified)
                                }.filter(String::isNotBlank).joinToString("  ·  ")
                                Text(meta, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = if (editing && dirty) ShellColors.Amber else ShellColors.TextLo,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 15.sp))
                            }
                        },
                        actions = {
                            if (onTerminal != null) ShellyIconButton(onTerminal, enabled = !preview.saving) {
                                ShellIcon(ShellIcons.Terminal, "Switch to terminal", Modifier.size(21.dp))
                            }
                            if (editing) {
                                if (preview.saving) {
                                    com.shelly.app.ui.design.ShellyProgress(Modifier.padding(horizontal = 16.dp).size(22.dp))
                                } else ShellyTextButton({ position.draft?.let { onSave(it.text, false) } }, enabled = dirty) { Text("Save") }
                            } else {
                                if (text?.editable == true && !preview.checking) {
                                    ShellyIconButton({ position.draft = TextFieldValue(text.source) }) {
                                        ShellIcon(ShellIcons.Edit, "Edit file", Modifier.size(20.dp))
                                    }
                                }
                            }
                            Box {
                                ShellyIconButton({ more = true }, enabled = !preview.saving && !preview.checking) { ShellIcon(ShellIcons.MoreHoriz, "File actions", Modifier.size(20.dp)) }
                                ShellyMenu(more, { more = false }) {
                                    ShellyMenuItem({ Text("Minimize to Connections") }, { more = false; onMinimize() },
                                        leadingIcon = { ShellIcon(ShellIcons.KeyboardArrowDown, null) })
                                    if(canAsk&&editing) ShellyMenuItem({Text("Edit selection with AI")},{more=false;aiEdit=true})
                                    ShellyMenuItem({Text("Keep open in file tabs")},{more=false;onStash()},enabled=!preview.saving)
                                    if (markdown && !editing) {
                                        ShellyMenuItem({ Text(if (formatted) "Show source" else "Preview Markdown") },
                                            { more = false; formatted = !formatted },
                                            leadingIcon = { ShellIcon(if (formatted) ShellIcons.Code else ShellIcons.Description, null) })
                                    }
                                    if (text != null && (!formatted || editing || !markdown)) {
                                        ShellyMenuItem({ Text(if (wrap) "Turn off line wrapping" else "Wrap long lines") },
                                            { more = false; wrap = !wrap },
                                            leadingIcon = { ShellIcon(ShellIcons.WrapText, null) })
                                    }
                                    if (text != null && !editing) {
                                        if (text.source.length <= MaxCopyChars) {
                                            ShellyMenuItem({ Text("Copy text") }, {
                                                more = false
                                                context.getSystemService(ClipboardManager::class.java)
                                                    .setPrimaryClip(ClipData.newPlainText((if(protectedHost)"PROD · " else "")+file.name, text.source))
                                                scope.launch { snackbars.showSnackbar(if (text.truncated) "Copied the previewed part." else "Text copied.") }
                                            }, leadingIcon = { ShellIcon(ShellIcons.ContentCopy, null) })
                                        }
                                        if ((!markdown || !formatted) && (text.lines.size > 1 || text.lines.first().isNotEmpty())) {
                                            ShellyMenuItem({ Text("Jump to bottom") }, {
                                                more = false
                                                scope.launch {
                                                    position.lines.scrollToItem(text.lines.size + if (text.truncated) 1 else 0)
                                                }
                                            }, leadingIcon = { ShellIcon(ShellIcons.VerticalAlignBottom, null) })
                                            ShellyMenuItem({ Text("Jump to top") }, {
                                                more = false
                                                scope.launch { position.lines.scrollToItem(0) }
                                            }, leadingIcon = { ShellIcon(ShellIcons.VerticalAlignTop, null) })
                                        }
                                        HorizontalDivider()
                                    }
                                    if (!editing) {
                                        ShellyMenuItem({ Text("Reload from server") }, { more = false; onReload() },
                                            leadingIcon = { ShellIcon(ShellIcons.Refresh, null) })
                                        ShellyMenuItem({ Text("Download") }, { more = false; onDownload() },
                                            leadingIcon = { ShellIcon(ShellIcons.FileDownload, null) })
                                    }
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = ShellColors.Ink),
                    )
                    HorizontalDivider(Modifier.align(Alignment.BottomCenter), thickness = androidx.compose.ui.unit.Dp.Hairline, color = ShellColors.Outline)
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when {
                    content == null -> com.shelly.app.ui.design.ShellySkeleton(
                        "Loading preview…", com.shelly.app.ui.design.SkeletonKind.Reply, Modifier.padding(16.dp))
                    editing && text != null -> DraftEditor(preview, text, syntax, wrap, onDismissProblem)
                    markdown && formatted && text != null -> Column(
                        Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        com.shelly.app.ui.ai.Answer(text.source, false, {}, null, null) {}
                    }
                    content is PreviewContent.Text -> TextPreview(syntax, content, wrap, position)
                    content is PreviewContent.Picture -> ImagePreview(content, position)
                    content is PreviewContent.Unavailable -> PreviewMessage(ShellIcons.VisibilityOff, content.title, content.reason, onDownload)
                    content is PreviewContent.Failed -> PreviewMessage(ShellIcons.ErrorOutline, "Couldn't load the preview", content.message, onDownload)
                }
            }
        }
        if (confirmDiscard) {
            ShellyAlert(presentation = Presentation.Destructive,
                onDismissRequest = { confirmDiscard = false },
                title = { Text("Discard your changes?") },
                text = { Text("Your edits to ${file.name} haven't been saved.") },
                confirmButton = {
                    ShellyTextButton({ confirmDiscard = false; position.draft = null }) { Text("Discard") }
                },
                dismissButton = { ShellyTextButton({ confirmDiscard = false }) { Text("Keep editing") } },
            )
        }
        if (preview.conflict && editing) {
            ShellyAlert(presentation = Presentation.Destructive,
                onDismissRequest = onDismissProblem,
                icon = { ShellIcon(ShellIcons.Warning, null, tint = ShellColors.Amber) },
                title = { Text("File changed on the server") },
                text = { Text("${file.name} was modified after you opened it. Saving now replaces those changes with yours.") },
                confirmButton = {
                    ShellyTextButton({ position.draft?.let { onSave(it.text, true) } }) { Text("Save anyway") }
                },
                dismissButton = { ShellyTextButton(onDismissProblem) { Text("Keep editing") } },
            )
        }
    }
}

@Composable
private fun DraftEditor(preview: FilePreviewState, content: PreviewContent.Text, syntax: Syntax,
                        wrap: Boolean, dismiss: () -> Unit) {
    val position = preview.position
    val draft = position.seed ?: return
    Column {
        if (!preview.saving) EditTools(preview, content.source)
        TextEditor(syntax, draft, { position.draft = position.undo.input(draft, it) },
            position, wrap, !preview.saving, preview.saveError, dismiss)
    }
}

@Composable
private fun TextEditor(
    syntax: Syntax,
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
    if (!scroll.largeEditor) LaunchedEffect(Unit) { focus.requestFocus() }
    val palette = ShellColors
    val transformation = remember(palette, syntax) { codeColors(palette, syntax) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val starts = remember(value.text, scroll.largeEditor) {
        if (scroll.largeEditor) intArrayOf(0) else lineStarts(value.text)
    }
    val cursor = value.selection.end
    val current = starts.lineIndex(cursor)
    val position = "Ln ${current + 1}, Col ${cursor - starts[current] + 1}   ·   ${syntax.label}"
    val measurer = rememberTextMeasurer()
    val gutter = with(LocalDensity.current) {
        measurer.measure("0".repeat(starts.size.toString().length.coerceAtLeast(2)), style).size.width.toDp() + 18.dp
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        if (error != null) {
            Row(Modifier.fillMaxWidth().background(ShellColors.Surface).padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ShellIcon(ShellIcons.ErrorOutline, null, Modifier.size(20.dp), tint = ShellColors.Danger)
                Text(error, Modifier.weight(1f).padding(horizontal = 12.dp), color = ShellColors.Danger,
                    style = MaterialTheme.typography.bodySmall)
                ShellyIconButton(onDismissError) { ShellIcon(ShellIcons.Close, "Dismiss error", tint = ShellColors.TextLo) }
            }
        }
        if (scroll.largeEditor) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { LargeFileEditor(it) },
                onRelease = { scroll.detach(it) },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                update = { field ->
                    scroll.seed?.let { field.bind(scroll, it, syntax, palette, wrap, enabled) }
                },
            )
        } else BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val viewportWidth = (maxWidth - gutter).coerceAtLeast(1.dp)
            val viewportHeight = maxHeight
            val vertical = scroll.editorY
            val horizontal = scroll.editorX
            Box(Modifier.fillMaxSize().padding(start = gutter).verticalScroll(vertical).then(if (wrap) Modifier else Modifier.horizontalScroll(horizontal))) {
                BasicTextField(
                    value, onValueChange,
                    Modifier.focusRequester(focus).then(if (wrap) Modifier.fillMaxWidth() else Modifier.widthIn(min = viewportWidth))
                        .heightIn(min = viewportHeight),
                    enabled = enabled, textStyle = style, cursorBrush = SolidColor(ShellColors.Accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Text),
                    visualTransformation = transformation,
                    onTextLayout = { layout = it },
                    decorationBox = { field -> Box(Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) { field() } },
                )
            }
            LineNumbers({ layout }, starts, value.text, current, vertical, Modifier.width(gutter).fillMaxHeight())
        }
        HorizontalDivider(color = ShellColors.Outline)
        CursorStatus(scroll, position, syntax)
    }
}

@Composable
private fun CursorStatus(scroll: PreviewPosition, position: String, syntax: Syntax) {
    val label = if (scroll.largeEditor && scroll.cursorLabel.isNotEmpty()) "${scroll.cursorLabel}   ·   ${syntax.label}" else position
    Text(label, Modifier.fillMaxWidth().background(ShellColors.Surface).padding(horizontal = 16.dp, vertical = 6.dp),
            color = ShellColors.TextLo, style = MaterialTheme.typography.labelSmall.copy(fontFamily = Mono))
}

internal fun lineStarts(text: String): IntArray {
    val offsets = IntArray(1 + text.count { it == '\n' })
    var line = 0
    text.forEachIndexed { index, c -> if (c == '\n') offsets[++line] = index + 1 }
    return offsets
}

internal fun IntArray.lineIndex(offset: Int): Int = binarySearch(offset).let { if (it < 0) -it - 2 else it }

// Layout offsets include expanded tabs. Only paint a number at the first visual row of a logical line.
@Composable
private fun LineNumbers(layoutResult: () -> TextLayoutResult?, original: IntArray, source: String, current: Int, scroll: androidx.compose.foundation.ScrollState, modifier: Modifier) {
    val palette = ShellColors
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }
    }
    val starts = remember(source) {
        if ('\t' in source) lineStarts(source.replace("\t", "    ")) else original
    }
    Canvas(modifier.clipToBounds().background(palette.Surface)) {
        val layout = layoutResult() ?: return@Canvas
        val text = layout.layoutInput.text.text
        paint.textSize = 12.sp.toPx()
        val top = 12.dp.roundToPx() - scroll.value
        val first = layout.getLineForVerticalPosition(-top.toFloat())
        val last = layout.getLineForVerticalPosition(size.height - top)
        var number = starts.binarySearch(layout.getLineStart(first)).let { if (it < 0) -it - 1 else it }
        for (row in first..last) {
            val start = layout.getLineStart(row)
            if (start > 0 && text[start - 1] != '\n') continue
            paint.color = (if (number == current) palette.Accent else palette.Offline).toArgb()
            paint.isFakeBoldText = number == current
            drawContext.canvas.nativeCanvas.drawText((number + 1).toString(), size.width - 8.dp.toPx(),
                top + layout.getLineBaseline(row), paint)
            number++
        }
    }
}

@Composable
private fun BoxScope.PreviewMessage(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, onDownload: () -> Unit) {
    EmptyState(icon, title, text, Modifier.align(Alignment.Center)) {
        Spacer(Modifier.height(20.dp))
        ShellySecondaryButton(onDownload, shape = ControlShape) {
            ShellIcon(ShellIcons.compact(ShellIcons.FileDownload), null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Download")
        }
    }
}

private fun countLines(count: Int) = "$count line" + if (count == 1) "" else "s"

@Composable
private fun TextPreview(syntax: Syntax, content: PreviewContent.Text, wrap: Boolean, position: PreviewPosition) {
    val palette = ShellColors
    val comments = content.comments
    val style = TextStyle(fontFamily = Mono, fontSize = 12.5.sp, lineHeight = 18.sp, color = ShellColors.TextHi)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val charWidth = remember(measurer, density) { with(density) { measurer.measure("0000000000", style).size.width.toDp() / 10 } }
    val gutter = charWidth * content.lines.size.toString().length + 20.dp
    // Without wrapping, every line shares the width of the longest one so the whole file scrolls sideways together.
    val longest = content.longest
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
                    val block = comments?.get(index) == true
                    val styled = remember(line, palette, syntax, block) { highlight(line, syntax, palette, block) }
                    Row {
                        Text((index + 1).toString(), Modifier.width(gutter).padding(end = 12.dp), style = style.copy(color = ShellColors.Offline),
                            textAlign = TextAlign.End)
                        if (wrap) Text(styled, Modifier.weight(1f).padding(end = 12.dp), style = style)
                        else Box(Modifier.weight(1f).horizontalScroll(horizontal)) {
                            Text(styled, Modifier.width(lineWidth).padding(end = 12.dp), style = style, softWrap = false, maxLines = 1)
                        }
                    }
                }
                if (content.truncated) {
                    item {
                        Surface(color = ShellColors.Surface, shape = ControlShape,
                            modifier = Modifier.padding(16.dp).widthIn(max = 480.dp)) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                ShellIcon(ShellIcons.Info, null, tint = ShellColors.Accent)
                                Text("Showing the first ${content.shownBytes.toLong().readableSize()}. Download the file to see all of it.",
                                    color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                // A real end target also handles a wrapped final line taller than the screen.
                item { Spacer(Modifier.height(1.dp)) }
        }
        PreviewScrollbar(position.lines, Modifier.align(Alignment.CenterEnd))
    }
}

/** Use fractions of visible rows so wrapped lines move the thumb continuously. */
private fun LazyListState.window(): Pair<Float, Float> {
    val info = layoutInfo
    val first = info.visibleItemsInfo.firstOrNull() ?: return 0f to 1f
    val last = info.visibleItemsInfo.last()
    val start = first.index + ((info.viewportStartOffset - first.offset).toFloat() / first.size.coerceAtLeast(1)).coerceIn(0f, 1f)
    val end = last.index + ((info.viewportEndOffset - last.offset).toFloat() / last.size.coerceAtLeast(1)).coerceIn(0f, 1f)
    val visible = (end - start) / info.totalItemsCount
    val progress = when {
        !canScrollBackward -> 0f
        !canScrollForward -> 1f
        else -> start / (info.totalItemsCount - end + start).coerceAtLeast(.001f)
    }
    return progress.coerceIn(0f, 1f) to visible.coerceIn(0f, 1f)
}

@Composable
private fun PreviewScrollbar(state: LazyListState, modifier: Modifier) {
    if (!state.canScrollForward && !state.canScrollBackward) return
    val tint = ShellColors.Accent
    var dragging by remember(state) { mutableStateOf(false) }
    Canvas(modifier.fillMaxHeight().width(24.dp).padding(vertical = 8.dp)
        .testTag("PreviewScrollbar").semantics { contentDescription = "File scrollbar" }
        .pointerInput(state) {
            var grab = 0f
            var thumb = 0f
            var visible = 0f
            fun seek(y: Float) {
                val progress = ((y - grab) / (size.height - thumb).coerceAtLeast(1f)).coerceIn(0f, 1f)
                val count = state.layoutInfo.totalItemsCount
                if (count == 0) return
                val target = if (progress >= .999f) count - 1f else progress * (count - visible)
                val index = target.toInt().coerceIn(0, count - 1)
                val row = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                state.requestScrollToItem(index, ((target - index) * (row?.size ?: 0)).toInt())
            }
            detectVerticalDragGestures(
                onDragStart = { point ->
                    dragging = true
                    val (progress, span) = state.window()
                    visible = span * state.layoutInfo.totalItemsCount
                    thumb = (span * size.height).coerceIn(32.dp.toPx().coerceAtMost(size.height * .8f), size.height * .8f)
                    val distance = point.y - (size.height - thumb) * progress
                    grab = if (distance in 0f..thumb) distance else thumb / 2
                    seek(point.y)
                },
                onDragEnd = { dragging = false }, onDragCancel = { dragging = false }
            ) { change, _ -> change.consume(); seek(change.position.y) }
        }) {
        val (progress, span) = state.window()
        val thumb = (span * size.height).coerceIn(32.dp.toPx().coerceAtMost(size.height * .8f), size.height * .8f)
        val y = progress * (size.height - thumb)
        val x = size.width - 7.dp.toPx()
        drawLine(tint.copy(alpha = .12f), Offset(x, 0f), Offset(x, size.height), 3.dp.toPx(), StrokeCap.Round)
        drawLine(tint.copy(alpha = if (dragging || state.isScrollInProgress) 1f else .65f),
            Offset(x, y), Offset(x, y + thumb), (if (dragging) 7.dp else 4.dp).toPx(), StrokeCap.Round)
    }
}

@Composable
internal fun ImagePreview(content: PreviewContent.Picture, position: PreviewPosition) {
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
