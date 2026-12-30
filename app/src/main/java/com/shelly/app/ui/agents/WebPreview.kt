@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.shelly.app.ui.agents

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shelly.app.data.agents.LinkState
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch

internal data class DevServer(val port: Int, val program: String, val folder: String)

/** Works with ss, netstat and lsof. Program and folder are known only for the user's own processes. */
internal const val FindServers = """
{ ss -ltnpH 2>/dev/null || netstat -ltnp 2>/dev/null || lsof -nP -iTCP -sTCP:LISTEN 2>/dev/null; } | grep -iE 'listen' | head -n 200 | while read -r row; do
  port=${'$'}(printf '%s\n' "${'$'}row" | sed -nE 's/^[^ ]+ +[0-9]+ +[0-9]+ +[^ ]*:([0-9]+) .*/\1/p')
  pid=${'$'}(printf '%s\n' "${'$'}row" | sed -nE 's/.*pid=([0-9]+).*/\1/p; s/.*LISTEN +([0-9]+)\/.*/\1/p')
  if [ -z "${'$'}port" ]; then
    port=${'$'}(printf '%s\n' "${'$'}row" | sed -nE 's/.*:([0-9]+) \(LISTEN\).*/\1/p')
    pid=${'$'}(printf '%s\n' "${'$'}row" | awk '{print ${'$'}2}')
  fi
  [ -n "${'$'}port" ] || continue
  name=; dir=
  if [ -n "${'$'}pid" ]; then
    name=${'$'}(ps -p "${'$'}pid" -o comm= 2>/dev/null | sed 's|.*/||')
    dir=${'$'}(readlink "/proc/${'$'}pid/cwd" 2>/dev/null)
  fi
  printf 'S\t%s\t%s\t%s\n' "${'$'}port" "${'$'}name" "${'$'}dir"
done
"""

/** Servers started in [project] come first. System services on low ports are left out unless they belong to it. */
internal fun parseServers(text: String, project: String): List<DevServer> = text.lines().mapNotNull { line ->
    val part = line.split('\t')
    if (part.size < 4 || part[0] != "S") null else part[1].toIntOrNull()?.let { DevServer(it, part[2], part[3]) }
}.groupBy { it.port }.map { (_, same) -> same.maxBy { it.folder.length + it.program.length } }
    .filter { it.port >= 1024 || inside(it.folder, project) }.sortedWith(compareBy({ !inside(it.folder, project) }, { it.program.isEmpty() }, { it.port }))

private fun inside(folder: String, project: String) = folder == project || folder.startsWith(project.trimEnd('/') + "/")

@Composable
internal fun WebPreview(desk: AgentDesk, folder: String, host: String, close: () -> Unit) {
    val link = desk.link
    var servers by remember { mutableStateOf<List<DevServer>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }
    var opening by remember { mutableStateOf<Int?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        problem = null
        try { servers = parseServers(link.run(FindServers, 25).output, folder) } catch (failure: CancellationException) { throw failure }
        catch (_: Exception) { problem = "Couldn’t look for servers." }
    }
    opening?.let { return PreviewPage(desk, it, host, close) { opening = null } }
    ShellySheet(close) {
        SheetHeader("Web preview", "Close", close)
        LazyColumn(Modifier.weight(1f, fill = false)) {
            item { Text("Opens a server running on $host through your SSH connection.", Modifier.padding(PageGutter), color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium) }
            val list = servers
            when {
                problem != null -> item { StatusBanner(problem.orEmpty(), true, Modifier.padding(horizontal = PageGutter)) }
                list == null -> item { ShellySkeleton("Looking for servers", SkeletonKind.Rows, Modifier.padding(horizontal = 16.dp)) }
                list.isEmpty() -> item { Text("No servers found. Start one, then look again.", Modifier.padding(PageGutter)) }
            }
            items(list.orEmpty(), key = { it.port }) { server ->
                ShellyListRow("Port ${server.port}", listOf(server.program, server.folder).filter(String::isNotEmpty).joinToString(" · ").ifEmpty { "Another user’s program" },
                    Modifier.clickable { opening = server.port }, leading = { IconTile(ShellIcons.Language, if (inside(server.folder, folder)) ShellColors.Accent else ShellColors.TextLo, RowIcon) }) {
                    ShellIcon(ShellIcons.KeyboardArrowRight, null, Modifier.size(20.dp), ShellColors.TextLo)
                }
            }
            item {
                Row(Modifier.padding(PageGutter), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                    ShellyField(typed, { typed = it.filter(Char::isDigit).take(5) }, Modifier.weight(1f), label = { Text("Other port") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    ShellyButton({ opening = typed.toInt() }, enabled = typed.toIntOrNull() in 1..65535) { Text("Open") }
                }
                ShellyTextButton({ servers = null; attempt++ }, Modifier.padding(horizontal = 6.dp)) { Text("Look again") }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PreviewPage(desk: AgentDesk, port: Int, host: String, added: () -> Unit, close: () -> Unit) {
    val link = desk.link
    val state by link.state.collectAsState()
    var local by remember { mutableStateOf<Int?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var view by remember { mutableStateOf<WebView?>(null) }
    var path by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var canGoBack by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val banner = LocalBanner.current
    val clipboard = LocalClipboardManager.current
    // Where the agent finds the page: on its own machine, not through this phone's tunnel.
    val address = "http://localhost:$port$path"
    fun addToChat() {
        val web = view ?: return
        val picture = if (problem == null && web.width > 0 && web.height > 0) runCatching {
            Bitmap.createBitmap(web.width, web.height, Bitmap.Config.ARGB_8888).also { web.draw(Canvas(it).apply { translate(-web.scrollX.toFloat(), -web.scrollY.toFloat()) }) }
        }.getOrNull() else null
        desk.insert("$address ")
        if (picture != null) desk.attach("preview-$port.png") {
            java.io.ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray().inputStream()
        }
        banner(if (desk.direct) "Typed into the terminal" else "Added to your message")
        added()
    }
    // The tunnel ends with the connection, so open another after reconnecting.
    LaunchedEffect(state == LinkState.Online) {
        if (state != LinkState.Online) { local = null; return@LaunchedEffect }
        try { local = link.forward(port); problem = null } catch (failure: CancellationException) { throw failure } catch (_: Exception) { problem = "Couldn’t open a tunnel to port $port." }
    }
    DisposableEffect(Unit) { onDispose { local?.let { open -> scope.launch(NonCancellable) { link.closeForward(open) } } } }
    val url = local?.let { "http://127.0.0.1:$it/" }
    LaunchedEffect(url, view) { if (url != null) view?.loadUrl(url) }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        DialogBars()
        BackHandler(canGoBack) { view?.goBack() }
        Surface(Modifier.fillMaxSize(), color = ShellColors.Ink) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(Modifier.fillMaxSize()) {
                if (state is LinkState.Offline) StatusBanner("Disconnected. The page comes back when the connection does.", true, Modifier.padding(PageGutter))
                Box(Modifier.fillMaxWidth().weight(1f)) {
                AndroidView({ ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        webViewClient = object : WebViewClient() {
                            // The preview is for this server. Other sites open in the browser.
                            override fun shouldOverrideUrlLoading(web: WebView, request: WebResourceRequest): Boolean {
                                if (request.url.host in setOf("127.0.0.1", "localhost")) return false
                                if (request.isForMainFrame && request.url.scheme in setOf("http", "https")) runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                                return true
                            }
                            override fun doUpdateVisitedHistory(web: WebView, now: String?, reload: Boolean) {
                                canGoBack = web.canGoBack()
                                path = now?.let { Uri.parse(it).encodedPath }.orEmpty().takeIf { it != "/" }.orEmpty()
                            }
                            // An error page also starts and finishes, after the error.
                            private var failed = false
                            override fun onPageStarted(web: WebView, url: String?, favicon: android.graphics.Bitmap?) { loading = true }
                            override fun onPageFinished(web: WebView, now: String?) { loading = false; if (!failed) problem = null; failed = false }
                            override fun onReceivedError(web: WebView, request: WebResourceRequest, error: WebResourceError) {
                                if (!request.isForMainFrame) return
                                failed = true
                                problem = "Check that a web server is still running there. If it is, the host’s SSH settings may not allow tunnels (AllowTcpForwarding)."
                            }
                        }
                        view = this
                    }
                }, Modifier.fillMaxSize(), onRelease = { it.destroy() })
                if (loading && problem == null && state !is LinkState.Offline)
                    ShellySkeleton("Loading web preview", SkeletonKind.Scan)
                // Covers the browser's own error page.
                problem?.let { text ->
                    Column(Modifier.fillMaxSize().background(ShellColors.Ink), Arrangement.Center, Alignment.CenterHorizontally) {
                        WorkspaceEmpty(ShellIcons.Language, "Port $port didn’t answer", text)
                        ShellyButton({ view?.reload() }) { Text("Try again") }
                    }
                }
                }
            }
            PreviewButtons(canGoBack, url != null, { view?.goBack() }, ::addToChat, { view?.reload() },
                { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(view?.url ?: url))) }.onFailure { banner("No browser is available.") } },
                { clipboard.setText(AnnotatedString(address)) }, close, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

/** Dark over every page, because the page's own colors are unknown. */
private val PreviewFill = Color(0xF2131417)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PreviewButtons(canGoBack: Boolean, ready: Boolean, back: () -> Unit, add: () -> Unit, reload: () -> Unit, browser: () -> Unit, copy: () -> Unit, close: () -> Unit, modifier: Modifier = Modifier) {
    var menu by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Surface(shape = CircleShape, color = PreviewFill, shadowElevation = 6.dp) {
            ShellyIconButton(back, Modifier.size(52.dp), enabled = canGoBack) { ShellIcon(ShellIcons.ArrowBack, "Back", Modifier.size(22.dp), Color.White.copy(alpha = if (canGoBack) 1f else .4f)) }
        }
        Surface(shape = CircleShape, color = PreviewFill, shadowElevation = 6.dp) {
            Row(Modifier.height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val ink = Color.White.copy(alpha = if (ready) 1f else .4f)
                ShellyIconButton(add, enabled = ready) { ShellIcon(ShellIcons.NewChat, "Add to chat", Modifier.size(22.dp), ink) }
                ShellyIconButton(reload, enabled = ready) { ShellIcon(ShellIcons.Refresh, "Reload", Modifier.size(22.dp), ink) }
                Box {
                    Box(Modifier.size(48.dp).clip(CircleShape).combinedClickable(enabled = ready, role = Role.Button, onLongClickLabel = "More options", onLongClick = { menu = true }, onClick = browser)
                        .semantics { customActions = listOf(CustomAccessibilityAction("Copy address") { copy(); true }) },
                        contentAlignment = Alignment.Center) { ShellIcon(ShellIcons.Compass, "Open in browser", Modifier.size(22.dp), ink) }
                    ShellyMenu(menu, { menu = false }) {
                        ShellyMenuItem({ Text("Copy address") }, { menu = false; copy() }, leadingIcon = { ShellIcon(ShellIcons.ContentCopy, null) })
                    }
                }
                ShellyIconButton(close) { ShellIcon(ShellIcons.Close, "Close preview", Modifier.size(22.dp), Color.White) }
            }
        }
    }
}
