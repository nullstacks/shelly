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
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.shelly.app.data.AppSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

private const val WEBVIEW_BATCH_BYTES = 48 * 1024
private const val TERMINAL_URL = "https://appassets.androidplatform.net/assets/terminal/index.html"
private const val TERMINAL_ASSETS = "https://appassets.androidplatform.net/assets/terminal/"

@Composable
internal fun TerminalSurface(bridge: TerminalBridge, settings: AppSettings, active: Boolean, modifier: Modifier) {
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
    LaunchedEffect(bridge) { bridge.renderOutput() }
    LaunchedEffect(bridge, settings.fontSize, settings.scheme, settings.fontId) {
        bridge.configure(settings.fontSize, terminalPalette(settings.scheme), terminalFont(settings.fontId))
    }
}

internal class TerminalBridge(private val tab: TerminalTab) {
    var modifier by mutableStateOf("")
        private set
    var awayFromBottom by mutableStateOf(false)
        private set
    private val main = Handler(Looper.getMainLooper())
    private val ready = CompletableDeferred<Unit>()
    private val configured = CompletableDeferred<Unit>()
    private var view: WebView? = null
    private var active = false
    private var lastSize: TerminalSize? = null
    private var lastToken = 0
    private var writeAck: CompletableDeferred<Unit>? = null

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
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setSupportMultipleWindows(false)
            settings.javaScriptCanOpenWindowsAutomatically = false
            webViewClient = object : WebViewClient() {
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
        fun configured() { this@TerminalBridge.configured.complete(Unit) }

        @JavascriptInterface
        fun written(token: Int) {
            main.post { if (token == lastToken) writeAck?.complete(Unit) }
        }

        @JavascriptInterface
        fun input(text: String) { main.post { if (view != null) tab.input(text.toByteArray()) } }

        @JavascriptInterface
        fun binary(text: String) { main.post { if (view != null) tab.input(ByteArray(text.length) { text[it].code.toByte() }) } }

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
        fun scrollPosition(away: Boolean) { main.post { if (view != null) awayFromBottom = away } }

        @JavascriptInterface
        fun modifier(value: String) { main.post { modifier = value } }
    }

    fun setActive(value: Boolean) {
        if (active == value) return
        active = value
        if (active) lastSize?.let(tab::resize)
    }

    suspend fun configure(fontSize: Float, palette: TerminalPalette, font: TerminalFont) {
        ready.await()
        val fontFile = font.file?.let(JSONObject::quote) ?: "null"
        view?.evaluateJavascript("shellyConfigure($fontSize, ${palette.webTheme}, $fontFile)", null)
    }

    suspend fun renderOutput() {
        configured.await()
        val feed = tab.attachOutput()
        try {
            replayHistory(feed.history)
            for (first in feed.updates) {
                write(batchOutput(first, feed))
            }
        } finally {
            tab.detachOutput(feed)
        }
    }

    private suspend fun replayHistory(history: List<ByteArray>) {
        if (history.size <= 1) {
            history.firstOrNull()?.let { write(it, replay = true) }
            return
        }
        val batch = ByteArrayOutputStream(WEBVIEW_BATCH_BYTES)
        for (chunk in history) {
            if (batch.size() + chunk.size > WEBVIEW_BATCH_BYTES) {
                write(batch.toByteArray(), replay = true)
                batch.reset()
            }
            batch.write(chunk)
        }
        if (batch.size() > 0) write(batch.toByteArray(), replay = true)
    }

    private fun batchOutput(first: ByteArray, feed: TerminalTab.OutputFeed): ByteArray {
        val next = feed.updates.tryReceive().getOrNull() ?: return first
        val batch = ByteArrayOutputStream(WEBVIEW_BATCH_BYTES + 8192)
        batch.write(first)
        batch.write(next)
        while (batch.size() < WEBVIEW_BATCH_BYTES) {
            val pending = feed.updates.tryReceive().getOrNull() ?: break
            batch.write(pending)
        }
        return batch.toByteArray()
    }

    private suspend fun write(bytes: ByteArray, replay: Boolean = false) {
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val ack = CompletableDeferred<Unit>()
        writeAck = ack
        view?.evaluateJavascript("shellyWrite('$encoded', ${++lastToken}, $replay)", null)
        try {
            withTimeout(15_000) { ack.await() }
        } finally {
            writeAck = null
        }
    }

    fun key(label: String) {
        if (ready.isCompleted) view?.evaluateJavascript("shellyKey(${JSONObject.quote(label)})", null)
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

    fun dispose(webView: WebView) {
        view = null
        webView.removeJavascriptInterface("Shelly")
        webView.stopLoading()
        webView.destroy()
    }
}

