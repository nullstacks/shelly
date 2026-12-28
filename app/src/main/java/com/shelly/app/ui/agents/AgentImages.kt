package com.shelly.app.ui.agents

import android.content.Intent
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.shelly.app.data.agents.AgentLink
import com.shelly.app.data.agents.ImageLimit
import com.shelly.app.data.agents.ImageProblem
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.sftp.ImagePreview
import com.shelly.app.ui.sftp.PreviewContent
import com.shelly.app.ui.sftp.PreviewPosition
import com.shelly.app.ui.sftp.decodeImage
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Images of a conversation. Each is fetched when it first comes into view, and kept only in memory. */
internal class Pictures(private val link: AgentLink) {
    private val kept = object : LruCache<String, PreviewContent.Picture>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: PreviewContent.Picture) = value.bitmap.width * value.bitmap.height * 4
    }

    fun ready(file: String, ref: String): PreviewContent.Picture? = kept[key(file, ref)]
    /** Only an image inside the conversation needs its file to be told apart. */
    private fun key(file: String, ref: String) = if (ref.startsWith("@")) file + ref else ref

    suspend fun bytes(file: String, ref: String): ByteArray = if (ref.startsWith("https://")) web(ref) else link.image(file, ref)

    suspend fun load(file: String, ref: String): PreviewContent.Picture = ready(file, ref) ?: withContext(Dispatchers.Default) {
        decodeImage(bytes(file, ref)) ?: throw ImageProblem("Can’t show this kind of image")
    }.also { kept.put(key(file, ref), it) }

    private suspend fun web(address: String): ByteArray = withContext(Dispatchers.IO) {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        try {
            if (connection.responseCode != 200) throw ImageProblem("The site didn’t return this image")
            connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val part = ByteArray(16_384)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(part)
                    if (count < 0) break
                    out.write(part, 0, count)
                    if (out.size() > ImageLimit) throw ImageProblem("Image is larger than 32 MB")
                }
                out.toByteArray()
            }
        } finally { connection.disconnect() }
    }
}

/** The conversation around it: where embedded images are, and the folder that relative paths start from. */
internal class PictureSource(val pictures: Pictures, val file: String, val folder: String)
internal val LocalPictures = compositionLocalOf<PictureSource?> { null }

private val imageName = Regex("^(?:~?/|\\.{0,2}/)?[^\\n]*\\.(?:png|jpe?g|webp|gif|bmp)$", RegexOption.IGNORE_CASE)

/** Splits off lines that are only the path of an image, which is how Shelly attaches one. */
internal fun splitImages(text: String): Pair<String, List<String>> {
    val (paths, rest) = text.lines().partition { it.trim().let { line -> (line.startsWith("/") || line.startsWith("~/")) && imageName.matches(line) } }
    return if (paths.isEmpty()) text to emptyList() else rest.joinToString("\n").trim() to paths.map(String::trim)
}

/** A reply in parts: text, and images that stand on a line of their own as ![label](place). Code blocks stay whole. */
internal fun replyParts(text: String): List<Any> {
    if ("![" !in text) return listOf(text)
    val parts = mutableListOf<Any>()
    val words = StringBuilder()
    var fence: String? = null
    for (line in text.lines()) {
        val mark = Regex("^\\s*(```+|~~~+)").find(line)?.groupValues?.get(1)
        if (mark != null) fence = if (fence == null) mark else if (mark.startsWith(fence)) null else fence
        val image = if (fence == null) Regex("^\\s*!\\[([^]]*)]\\(<?([^)>]+?)>?\\)\\s*$").find(line) else null
        if (image == null) { words.append(line).append('\n'); continue }
        if (words.isNotBlank()) parts += words.toString().trim('\n')
        words.clear()
        parts += ReplyImage(image.groupValues[1], image.groupValues[2].trim())
    }
    if (words.isNotBlank()) parts += words.toString().trim('\n')
    return parts
}

internal data class ReplyImage(val label: String, val place: String) {
    /** Null for a place Shelly doesn't open, such as plain http. */
    fun ref(folder: String): String? = when {
        place.startsWith("https://") || place.startsWith("/") || place.startsWith("~/") -> place
        place.startsWith("file:///") -> android.net.Uri.decode(place.removePrefix("file://"))
        "://" in place -> null
        else -> folder.trimEnd('/') + "/" + place.removePrefix("./")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AgentImages(refs: List<String>, modifier: Modifier = Modifier) {
    if (refs.isEmpty()) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { refs.forEach { AgentImage(it, "Image") } }
}

@Composable
internal fun AgentImage(ref: String, label: String) {
    val source = LocalPictures.current ?: return
    val web = ref.startsWith("https://")
    var wanted by remember(ref) { mutableStateOf(!web) }
    var attempt by remember(ref) { mutableIntStateOf(0) }
    var problem by remember(ref) { mutableStateOf<String?>(null) }
    var picture by remember(ref, source.file) { mutableStateOf(source.pictures.ready(source.file, ref)) }
    var open by remember(ref) { mutableStateOf(false) }
    LaunchedEffect(ref, source.file, wanted, attempt) {
        if (!wanted || picture != null) return@LaunchedEffect
        problem = null
        try { picture = source.pictures.load(source.file, ref) }
        catch (failure: ImageProblem) { problem = failure.message }
        catch (_: Exception) { currentCoroutineContext().ensureActive(); problem = "Couldn’t load the image" }
    }
    val now = picture
    if (now != null) Image(now.bitmap, label.ifBlank { "Image" }, Modifier.heightIn(max = 220.dp).widthIn(min = 48.dp, max = 320.dp).clip(ControlShape)
        .background(ShellColors.Surface).clickable(onClickLabel = "Open image") { open = true }, contentScale = ContentScale.Fit)
    else Row(Modifier.clip(ControlShape).background(ShellColors.Surface).then(if (wanted && problem == null) Modifier else Modifier.clickable { wanted = true; attempt++ })
        .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (wanted && problem == null) ShellyProgress(Modifier.size(16.dp)) else ShellIcon(ShellIcons.Image, null, Modifier.size(18.dp), ShellColors.TextLo)
        // Loading it tells that site this phone's address, so that is a choice.
        Text(problem ?: if (wanted) "Loading image…" else "Show image from ${ref.removePrefix("https://").substringBefore('/')}", color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
    }
    if (open && now != null) ImageViewer(source, ref, label, now) { open = false }
}

@Composable
private fun ImageViewer(source: PictureSource, ref: String, label: String, picture: PreviewContent.Picture, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        DialogBars()
        Surface(Modifier.fillMaxSize(), color = ShellColors.Ink) {
            BannerHost {
                val banner = LocalBanner.current
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        ShellyIconButton(close) { ShellIcon(ShellIcons.Close, "Close") }
                        Text(label.takeIf { it.isNotBlank() && it != "Image" } ?: ref.takeIf { it.startsWith("/") }?.substringAfterLast('/') ?: "Image", Modifier.weight(1f).padding(horizontal = 4.dp),
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        ShellyIconButton({
                            sharing = true
                            scope.launch {
                                try { share(context, source.pictures.bytes(source.file, ref)) }
                                catch (failure: CancellationException) { throw failure }
                                catch (failure: Exception) { banner((failure as? ImageProblem)?.message ?: "Couldn’t share the image.") }
                                finally { sharing = false }
                            }
                        }, enabled = !sharing) { if (sharing) ShellyProgress(Modifier.size(20.dp)) else ShellIcon(ShellIcons.FileUpload, "Share image") }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().clip(androidx.compose.ui.graphics.RectangleShape)) { ImagePreview(picture, remember { PreviewPosition() }) }
                }
            }
        }
    }
}

private suspend fun share(context: android.content.Context, bytes: ByteArray) {
    val type = when { bytes.size > 3 && bytes[0] == 0xFF.toByte() -> "jpeg"; bytes.size > 12 && bytes[8] == 'W'.code.toByte() -> "webp"; bytes.isNotEmpty() && bytes[0] == 'G'.code.toByte() -> "gif"; else -> "png" }
    val file = withContext(Dispatchers.IO) {
        // One at a time: the last shared image is replaced by the next.
        val folder = File(context.cacheDir, "shared").apply { deleteRecursively(); mkdirs() }
        File(folder, "image-${System.currentTimeMillis()}.$type").apply { writeBytes(bytes) }
    }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/$type").putExtra(Intent.EXTRA_STREAM, uri)
        .apply { clipData = android.content.ClipData.newRawUri(null, uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
}
