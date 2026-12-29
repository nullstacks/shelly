package com.shelly.app.ui.terminal

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.View
import android.view.ViewOutlineProvider
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.RenderProcessGoneDetail
import kotlinx.coroutines.TimeoutCancellationException
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.shelly.app.data.ShiftTab
import com.shelly.app.data.AppSettings
import com.shelly.app.data.CommandSource
import com.shelly.app.data.MinTerminalFont
import com.shelly.app.data.MaxTerminalFont
import com.shelly.app.data.terminalFontSize
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

private const val WEBVIEW_BATCH_BYTES = 48 * 1024
private const val TERMINAL_URL = "https://appassets.androidplatform.net/assets/terminal/index.html"
private const val TERMINAL_ASSETS = "https://appassets.androidplatform.net/assets/terminal/"

private class OutputBatch : ByteArrayOutputStream(1024) {
    fun encode(): String = Base64.encodeToString(buf, 0, count, Base64.NO_WRAP)
}

@Composable
internal fun TerminalSurface(bridge: TerminalBridge, settings: AppSettings, active: Boolean, modifier: Modifier) {
    val banner = com.shelly.app.ui.design.LocalBanner.current
    DisposableEffect(bridge, banner) {
        bridge.banner = banner
        onDispose { bridge.banner = {} }
    }
    AndroidView(
        factory = bridge::create,
        modifier = modifier,
        onReset = null,
        onRelease = bridge::dispose,
        update = { view ->
            if (!active && view.hasFocus()) {
                view.clearFocus()
                view.context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(view.windowToken, 0)
            }
            view.visibility = if (active) View.VISIBLE else View.INVISIBLE
            bridge.setActive(active)
        },
    )
    LaunchedEffect(bridge) {
        try {
            bridge.renderOutput()
        } catch (_: TimeoutCancellationException) {
            bridge.fail()
        }
    }
    LaunchedEffect(bridge, settings.fontSize, settings.scheme, settings.fontId, settings.workspace.sessionPreviews, settings.appMotion) {
        bridge.configure(settings.fontSize, terminalPalette(settings.scheme), terminalFont(settings.fontId),
            settings.workspace.sessionPreviews, settings.appMotion.scale > 0f)
    }
}

/** What the terminal or a tap sends on its own. Nobody typed it. */
private val TerminalReport = Regex("^\u001b(\\[[\\d;?>]*[Rcn]|\\[[IOM<]|\\]|P)")

/** Without control characters, which could end the paste or press a key. */
internal fun typable(text: String) = text.replace("\r\n", "\n").replace('\r', '\n').filter { it == '\n' || it == '\t' || !it.isISOControl() }.take(60_000)

internal class TerminalBridge(
    private val tab: TerminalTab,
    private val allowSessionPreview: () -> Boolean = { false },
    private val onPinchSize: (Int) -> Unit = {},
) {
    var modifier by mutableStateOf("")
        private set
    var hasSelection by mutableStateOf(false)
        private set
    var awayFromBottom by mutableStateOf(false)
        private set
    /** A program such as tmux has taken over the whole terminal. */
    var alternate by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    fun fail() {
        active = false
        failed = true
    }
    private val main = Handler(Looper.getMainLooper())
    private val ready = CompletableDeferred<Unit>()
    private val configured = CompletableDeferred<Unit>()
    private var view: WebView? = null
    private var active = false
    private var lastSize: TerminalSize? = null
    private var lastToken = 0
    private var writeAck: CompletableDeferred<Unit>? = null
    /** Runs before the first key after a swipe, and calls back when typing may go on. tmux takes keys for itself while it is scrolled up. */
    var beforeTyping: ((() -> Unit) -> Unit)? = null
    /** Runs whenever a person types, or text is typed for them. What programs ask the terminal for doesn't count. */
    var onTyping: (() -> Unit)? = null
    private var swiped = false
    private var waiting: java.io.ByteArrayOutputStream? = null

    private fun typed(text: String) {
        val bytes = text.toByteArray()
        val report = TerminalReport.containsMatchIn(text)
        if (!report) onTyping?.invoke()
        waiting?.let { it.write(bytes); return }
        val prepare = beforeTyping
        if (!swiped || prepare == null || report) return tab.input(bytes)
        swiped = false
        val held = java.io.ByteArrayOutputStream().apply { write(bytes) }
        waiting = held
        prepare {
            if (waiting === held) {
                waiting = null
                if (view != null) tab.input(held.toByteArray())
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun create(context: Context): WebView {
        val assets = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
        return WebView(context).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            outlineProvider = ViewOutlineProvider.BOUNDS
            clipToOutline = true
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            // The hidden xterm input would otherwise show Android's paste-only menu.
            setOnLongClickListener { true }
            settings.javaScriptEnabled = true
            // The terminal has its own text size. System scaling enlarges glyphs but not the cells they sit in.
            settings.textZoom = 100
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setSupportMultipleWindows(false)
            settings.javaScriptCanOpenWindowsAutomatically = false
            webViewClient = object : WebViewClient() {
                // Returning false lets Android terminate the app when a renderer dies.
                override fun onRenderProcessGone(web: WebView, detail: RenderProcessGoneDetail): Boolean {
                    if (this@TerminalBridge.view === web) {
                        this@TerminalBridge.view = null
                        fail()
                    }
                    // Compose removes the AndroidView and calls dispose on the next frame.
                    return true
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                    val url = request.url
                    if (request.method == "GET" && url.toString().startsWith(TERMINAL_ASSETS)) {
                        assets.shouldInterceptRequest(url)?.let { return it }
                    }
                    return WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(byteArrayOf()))
                }
            }
            addJavascriptInterface(Callbacks(), "Shelly")
            this@TerminalBridge.view = this
            loadUrl(TERMINAL_URL)
        }
    }

    inner class Callbacks {
        @JavascriptInterface
        fun ready() { this@TerminalBridge.ready.complete(Unit) }

        @JavascriptInterface
        fun configured() {
            this@TerminalBridge.configured.complete(Unit)
            main.post { if (keyboardLocked) view?.evaluateJavascript("shellyLockKeyboard(true)", null) }
        }

        @JavascriptInterface
        fun written(token: Int) {
            main.post { if (token == lastToken) writeAck?.complete(Unit) }
        }

        @JavascriptInterface
        fun input(text: String) { main.post { if (active && view != null) typed(text) } }

        @JavascriptInterface
        fun binary(text: String) { main.post { if (active && view != null) { swiped = true; tab.input(ByteArray(text.length) { text[it].code.toByte() }) } } }

        @JavascriptInterface
        fun resize(columns: Int, rows: Int, width: Int, height: Int) {
            if (columns in 2..1000 && rows in 1..1000) {
                val size = TerminalSize(columns, rows, width, height)
                main.post {
                    if (view != null) {
                        lastSize = size
                        if (active) tab.resize(size)
                    }
                }
            }
        }

        @JavascriptInterface
        fun fontSize(size: Int) {
            if (size !in MinTerminalFont.toInt()..MaxTerminalFont.toInt()) return
            main.post {
                if (view != null && active && !failed) onPinchSize(size)
            }
        }

        @JavascriptInterface
        fun sessionPreview(text: String) {
            if (text.length > SessionPreviewMaxChars) return
            main.post {
                if (view != null && active && !failed && allowSessionPreview()) tab.preview(text)
            }
        }

        @JavascriptInterface
        fun scrollPosition(away: Boolean) { main.post { if (view != null) awayFromBottom = away } }

        @JavascriptInterface
        fun alternate(on: Boolean) { main.post { if (view != null) alternate = on } }

        @JavascriptInterface
        fun directory(path:String) {
            if(path.startsWith("/")&&path.length<=4096&&path.none{it.isISOControl()})main.post{if(active)tab.cwd=path}
        }
        @JavascriptInterface
        fun copyShortcut(){main.post{if(active && hasSelection)copySelection()}}
        @JavascriptInterface
        fun selection(selected: Boolean) {
            main.post { if (view != null) hasSelection = selected }
        }

        @JavascriptInterface
        fun modifier(value: String) { main.post { modifier = value } }

        @JavascriptInterface
        fun command(text: String) { main.post { if (active && view != null) tab.recordCommand(text, CommandSource.TYPED) } }
    }

    fun find(query: String, direction: Int, receive: (SearchHits?) -> Unit) {
        val terminal = view
        if (terminal == null || !active || !configured.isCompleted) return receive(null)
        terminal.evaluateJavascript("shellyFind(${JSONObject.quote(query)},$direction)") { raw ->
            if (active && terminal === view) {
                receive(runCatching {
                    val counts = org.json.JSONArray(raw)
                    SearchHits(counts.getInt(0), counts.getInt(1))
                }.getOrNull())
            }
        }
    }
    fun lastOutput(){ view?.evaluateJavascript("shellyLast()",null) }
    fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        if (active) lastSize?.let(tab::resize)
    }

    suspend fun configure(fontSize: Float, palette: TerminalPalette, font: TerminalFont, sessionPreviews: Boolean, blink: Boolean) {
        ready.await()
        val fontFile = font.file?.let(JSONObject::quote) ?: "null"
        view?.evaluateJavascript("shellyConfigure(${terminalFontSize(fontSize)}, ${palette.webTheme}, $fontFile, $MinTerminalFont, $MaxTerminalFont, $sessionPreviews, $blink)", null)
    }

    suspend fun renderOutput() {
        withTimeout(30_000) { configured.await() }
        val feed = tab.attachOutput()
        val batch = OutputBatch()
        try {
            replayHistory(feed.history, batch)
            view?.evaluateJavascript("shellySessionPreview()", null)
            for (first in feed.updates) {
                write(batchOutput(first, feed, batch))
            }
        } finally {
            tab.detachOutput(feed)
        }
    }

    private suspend fun replayHistory(history: List<ByteArray>, batch: OutputBatch) {
        if (history.size <= 1) {
            history.firstOrNull()?.let { write(Base64.encodeToString(it, Base64.NO_WRAP), replay = true) }
            return
        }
        for (chunk in history) {
            if (batch.size() > 0 && batch.size() + chunk.size > WEBVIEW_BATCH_BYTES) {
                write(batch.encode(), replay = true)
                batch.reset()
            }
            batch.write(chunk)
        }
        if (batch.size() > 0) {
            write(batch.encode(), replay = true)
            batch.reset()
        }
    }

    private fun batchOutput(first: ByteArray, feed: TerminalTab.OutputFeed, batch: OutputBatch): String {
        val next = feed.updates.tryReceive().getOrNull() ?: return Base64.encodeToString(first, Base64.NO_WRAP)
        batch.write(first)
        batch.write(next)
        while (batch.size() < WEBVIEW_BATCH_BYTES) {
            val pending = feed.updates.tryReceive().getOrNull() ?: break
            batch.write(pending)
        }
        return batch.encode().also { batch.reset() }
    }

    private suspend fun write(encoded: String, replay: Boolean = false) {
        val ack = CompletableDeferred<Unit>()
        writeAck = ack
        view?.evaluateJavascript("shellyWrite('$encoded', ${++lastToken}, $replay)", null)
        try {
            withTimeout(15_000) { ack.await() }
        } finally {
            writeAck = null
        }
    }

    fun chord(value: String) {
        if (active && configured.isCompleted) view?.evaluateJavascript("shellyChord(${JSONObject.quote(value)})", null)
    }

    fun key(name: String) {
        val label = if (name == ShiftTab) "\u001b[Z" else name
        if (ready.isCompleted) view?.evaluateJavascript("shellyKey(${JSONObject.quote(label)})", null)
    }

    /** Read a snapshot only after a user chooses the attachment source. */
    fun readOutput(selected: Boolean, receive: (String) -> Unit) {
        val terminal = view
        if (terminal == null || !active || !configured.isCompleted) return receive("")
        terminal.evaluateJavascript("shellyReadOutput($selected)") { result ->
            if (active && terminal === view) {
                val text = runCatching { org.json.JSONTokener(result).nextValue() as? String }.getOrNull()
                receive(text.orEmpty())
            }
        }
    }

    fun paste(text: String): Boolean {
        val terminal = view ?: return false
        if (!active || !configured.isCompleted) return false
        terminal.evaluateJavascript("shellyPaste(${JSONObject.quote(text)})", null)
        return true
    }

    /** Types [text] without Enter. Unless it may go in as one [block], line breaks become spaces, because each could send or run what is there so far. */
    fun type(text: String, block: Boolean): Boolean {
        val terminal = view ?: return false
        if (!active || !configured.isCompleted) return false
        terminal.evaluateJavascript("shellyType(${JSONObject.quote(typable(text))}, $block)", null)
        return true
    }

    fun selectVisible() {
        if (configured.isCompleted) view?.evaluateJavascript("shellySelectVisible()", null)
    }

    fun clearSelection() {
        if (configured.isCompleted) view?.evaluateJavascript("shellyClearSelection()", null)
    }

    var banner: (String) -> Unit = {}

    fun copySelection() {
        val terminal = view ?: return
        if (!active || !hasSelection) return
        terminal.evaluateJavascript("shellyCopySelection()") { result ->
            if (!active || terminal !== view) return@evaluateJavascript
            val text = runCatching { org.json.JSONTokener(result).nextValue() as? String }.getOrNull()
            val context = terminal.context
            val message = when {
                text == null -> "Select less text to copy."
                text.isEmpty() -> "No text selected."
                else -> {
                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                    if (text.length > 100_000 || runCatching {
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Terminal", text))
                    }.isFailure) {
                        banner("Select less text to copy.")
                        return@evaluateJavascript
                    }
                    clearSelection()
                    if (android.os.Build.VERSION.SDK_INT >= 33) return@evaluateJavascript
                    "Copied to clipboard."
                }
            }
            banner(message)
        }
    }

    fun latestOutput() {
        if (ready.isCompleted) view?.evaluateJavascript("shellyLatestOutput()", null)
    }

    fun keyboard() {
        val terminal = view ?: return
        terminal.requestFocus()
        terminal.evaluateJavascript("shellyFocus()", null)
        terminal.post {
            if (view === terminal) terminal.context.getSystemService(InputMethodManager::class.java)
                .showSoftInput(terminal, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    /** Free-hand mode: tapping the terminal no longer opens the on-screen keyboard. */
    var keyboardLocked = false
        private set

    fun lockKeyboard(locked: Boolean) {
        keyboardLocked = locked
        if (locked) hideKeyboard()
        if (configured.isCompleted) view?.evaluateJavascript("shellyLockKeyboard($locked)", null)
    }

    fun hideKeyboard() {
        val terminal = view ?: return
        terminal.context.getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(terminal.windowToken, 0)
    }

    fun dispose(webView: WebView) {
        active = false
        if (view === webView) {
            view = null
            webView.removeJavascriptInterface("Shelly")
            webView.stopLoading()
        }
        webView.destroy()
    }
}

