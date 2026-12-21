package com.shelly.app.data

import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.single
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONException

internal data class AiConfig(
    val enabled: Boolean = false,
    val endpoint: String = "https://api.openai.com/v1",
    val model: String = "",
    val instructions: String = "",
    val stream: Boolean = true,
    val showRun: Boolean = false,
    /** Attach the visible terminal screen when the assistant opens without a selection. */
    val autoAttach: Boolean = true,
)

internal data class AiMessage(val role: String, val text: String)
internal class AiError(message: String) : IOException(message)

internal fun aiErrorMessage(error: Throwable): String = when (error) {
    is AiError -> error.message.orEmpty()
    is SocketTimeoutException -> "The provider timed out. Try again."
    is SSLException -> "Could not verify the provider’s TLS connection."
    is IOException -> "Could not reach the provider. Check your network and endpoint."
    else -> "The provider returned an unexpected response."
}

internal fun aiBaseUrl(value: String): HttpUrl {
    val url = value.trim().toHttpUrlOrNull()
        ?: throw AiError("Enter a valid API base URL.")
    if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null) {
        throw AiError("Remove credentials, query parameters and fragments from the URL.")
    }
    if (!url.isHttps && url.host !in setOf("localhost", "127.0.0.1", "::1")) {
        throw AiError("Use HTTPS. HTTP is allowed only on this device’s localhost.")
    }
    val path = url.encodedPath.trimEnd('/')
        .removeSuffix("/chat/completions").removeSuffix("/models").trimEnd('/')
    val base = if (path.endsWith("/v1")) path else "$path/v1"
    return url.newBuilder().encodedPath(base).build()
}

internal class AiClient(
    private val http: OkHttpClient = sharedHttpClient.newBuilder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(75, TimeUnit.SECONDS)
        .callTimeout(3, TimeUnit.MINUTES).build(),
) {
    // Discovery is idempotent. Never replay a potentially billable chat POST.
    private val discovery by lazy { http.newBuilder().retryOnConnectionFailure(true).build() }

    private fun request(config: AiConfig, key: String, path: String): Request.Builder {
        if (!config.enabled) throw AiError("Enable AI Assistant in Settings first.")
        val url = aiBaseUrl(config.endpoint).newBuilder().addPathSegments(path).build()
        val request = Request.Builder().url(url)
        if (key.isNotBlank()) {
            if (key.any { it.code !in 33..126 }) throw AiError("Check the API key for spaces or invalid characters.")
            request.header("Authorization", "Bearer $key")
        }
        return request
    }

    suspend fun models(config: AiConfig, key: String): List<String> {
        val request = request(config, key, "models").get().build()
        return exchange<List<String>>(request) { response, emit ->
            val data = json(response).getJSONArray("data")
            val models = (0 until data.length()).mapNotNull {
                (data.optJSONObject(it)?.opt("id") as? String)?.takeIf(String::isNotBlank)
            }.distinct().sorted()
            if (models.isEmpty()) throw AiError("No models found. Enter a model ID manually.")
            emit(models)
        }.single()
    }

    fun chat(config: AiConfig, key: String, messages: List<AiMessage>): Flow<String> {
        if (config.model.isBlank()) throw AiError("Choose a model in Settings.")
        val payload = JSONObject().put("model", config.model).put("stream", config.stream)
            .put("messages", JSONArray(messages.map { JSONObject().put("role", it.role).put("content", it.text) }))
        val request = request(config, key, "chat/completions")
            .post(payload.toString().toRequestBody("application/json".toMediaType())).build()
        return exchange(request) { response, emit ->
            var length = 0
            var finished = false
            fun readChoice(obj: JSONObject) {
                if (obj.has("error")) throw AiError("The provider rejected this request. Check the model and account.")
                val choice = obj.optJSONArray("choices")?.optJSONObject(0) ?: return
                when (choice.opt("finish_reason")) {
                    "stop" -> finished = true
                    "length", "content_filter" -> throw AiError("The provider cut the reply short. Try a different question.")
                }
                val part = choice.optJSONObject("delta") ?: choice.optJSONObject("message") ?: return
                fun sendText(text: String) {
                    length += text.length
                    if (length > 128_000) throw AiError("Response too long. Ask for a shorter answer.")
                    if (text.isNotEmpty()) emit(text)
                }
                // Some compatible providers deliver text in parts. Do not display reasoning,
                // tool requests or remote content as an assistant answer.
                when (val content = part.opt("content")) {
                    is String -> sendText(content)
                    is JSONArray -> for (index in 0 until content.length()) {
                        val block = content.optJSONObject(index) ?: continue
                        if (block.optString("type") !in setOf("text", "output_text")) continue
                        (block.opt("text") as? String)?.let(::sendText)
                    }
                }
            }
            val source = response.body!!.source()
            if (response.header("Content-Type").orEmpty().startsWith("text/event-stream", true) ||
                source.rangeEquals(0, "data:".encodeUtf8())) {
                val pending = StringBuilder()
                fun flushEvent() {
                    if (pending.isEmpty()) return
                    val event = try { JSONObject(pending.toString()) }
                    catch (_: JSONException) { throw AiError("Incomplete provider event. Retry or turn off streaming.") }
                    pending.clear()
                    readChoice(event)
                }
                while (!source.exhausted()) {
                    val line = try {
                        source.readUtf8LineStrict(1_048_576)
                    } catch (_: java.io.EOFException) {
                        if (source.buffer.size > 1_048_576) throw AiError("Provider event is too large.")
                        source.readUtf8() // Some providers omit the final newline.
                    }
                    if (line.isEmpty()) { flushEvent(); continue }
                    if (!line.startsWith("data:")) continue
                    val data = line.substring(5).trim()
                    if (data == "[DONE]") {
                        flushEvent()
                        finished = true
                        break
                    }
                    // Accept multi-line data fields and servers with no empty event separators.
                    if (data.isNotEmpty()) {
                        if (pending.isNotEmpty()) pending.append('\n')
                        pending.append(data)
                        if (pending.length > 1_048_576) throw AiError("Provider event is too large.")
                        if (data.endsWith('}')) {
                            val event = try { JSONObject(pending.toString()) } catch (_: JSONException) { null }
                            if (event != null) { pending.clear(); readChoice(event) }
                        }
                    }
                }
                flushEvent()
                if (!finished) throw AiError("The stream ended early. Retry or turn off streaming.")
            } else readChoice(json(response))
            if (length == 0) throw AiError("No text returned. Check your model or turn off streaming.")
        }
    }

    private fun json(response: Response): JSONObject {
        val source = response.body!!.source()
        if (source.request(4_194_305)) throw AiError("Provider response is too large.")
        return JSONObject(source.readUtf8())
    }

    // Tie the underlying socket to the collector, even if a provider is idle between tokens.
    private fun <T> exchange(request: Request, read: (Response, (T) -> Unit) -> Unit): Flow<T> = callbackFlow {
        val call = (if (request.method == "GET") discovery else http).newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { close(e) }
            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (!it.isSuccessful) throw AiError(when (it.code) {
                            401, 403 -> "Access denied. Check your API key and model permissions."
                            404 -> "Endpoint or model not found. Check the base URL and model ID."
                            413 -> "Request too large. Choose less history in Context or shorten the attached text."
                            502, 503, 504 -> "The provider is temporarily unavailable. Try again later."
                            429 -> "Rate limit or quota reached. Check your account or try again later."
                            in 300..399 -> "Redirect blocked. Enter the provider’s final API URL."
                            else -> "Provider returned HTTP " + it.code + ". Check model support and settings."
                        })
                        read(it) { value -> trySendBlocking(value).getOrThrow() }
                    }
                    close()
                } catch (error: Exception) {
                    close(error)
                }
            }
        })
        awaitClose { call.cancel() }
    }
}
