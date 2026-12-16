package com.shelly.app

import com.shelly.app.data.*
import com.shelly.app.ui.ai.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.toList
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class AiClientTest {
    private val client = AiClient()

    @Test fun compatibleBaseUrls() {
        for (url in listOf("https://example.test/api", "https://example.test/api/v1/",
            "https://example.test/api/v1/chat/completions", "https://example.test/api/v1/models")) {
            assertEquals("https://example.test/api/v1", aiBaseUrl(url).toString())
        }
        assertEquals("http://127.0.0.1:1234/v1", aiBaseUrl("http://127.0.0.1:1234").toString())
        for (url in listOf("http://192.168.1.2:1234", "http://localhost.example.test", "ftp://example.test",
            "https://user:secret@example.test", "https://example.test/?key=private")) {
            assertThrows(AiError::class.java) { aiBaseUrl(url) }
        }
    }

    @Test fun modelDiscoveryAndStreaming() = runBlocking {
        MockWebServer().use { server ->
            val config = AiConfig(true, server.url("/gateway/v1/").toString(), "local-model")
            server.enqueue(MockResponse().setBody("""{"data":[{"id":"two"},{"id":"one"},{"id":"one"}]}"""))
            assertEquals(listOf("one", "two"), client.models(config, "test-key"))
            val list = server.takeRequest()
            assertEquals("GET", list.method)
            assertEquals("/gateway/v1/models", list.path)
            assertEquals("Bearer test-key", list.getHeader("Authorization"))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream; charset=utf-8")
                .setChunkedBody("""
                    : comment
                    data: {"choices":[{"delta":{"role":"assistant"}}]}

                    data: {"choices":[{"delta":{"content":"Hello "}}]}

                    data: {"choices":[{"delta":{"content":"世界"}}]}

                    data: [DONE]

                """.trimIndent(), 3))
            val reply = client.chat(config, "", listOf(AiMessage("user", "Hi"))).toList()
            assertEquals(listOf("Hello ", "世界"), reply)
            val chat = server.takeRequest()
            assertEquals("/gateway/v1/chat/completions", chat.path)
            assertNull(chat.getHeader("Authorization"))
            val payload = JSONObject(chat.body.readUtf8())
            assertEquals("local-model", payload.getString("model"))
            assertTrue(payload.getBoolean("stream"))
            assertEquals("Hi", payload.getJSONArray("messages").getJSONObject(0).getString("content"))
        }
    }

    @Test fun disabledRedirectAndErrors() = runBlocking {
        MockWebServer().use { server ->
            val config = AiConfig(true, server.url("/").toString(), "local")
            suspend fun failure(cfg: AiConfig): String {
                val e = runCatching { client.models(cfg, "test-key") }.exceptionOrNull()
                assertNotNull(e)
                return aiErrorMessage(e!!)
            }
            assertTrue(failure(config.copy(enabled = false)).contains("Enable"))
            assertEquals(0, server.requestCount)
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/other")))
            assertTrue(failure(config).contains("Redirect"))
            assertEquals(1, server.requestCount)
            for (status in listOf(401, 404, 429, 500)) {
                server.enqueue(MockResponse().setResponseCode(status).setBody("sensitive provider error"))
                val error = failure(config)
                assertFalse("test-key" in error || "sensitive" in error)
            }
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"OK"}}]}"""))
            assertEquals(listOf("OK"), client.chat(config.copy(stream = false), "", listOf(AiMessage("user", "Test"))).toList())
        }
    }

    @Test fun truncatedRepliesCannotComplete() = runBlocking {
        MockWebServer().use { server ->
            val config = AiConfig(true, server.url("/").toString(), "local")
            val chunk = """data: {"choices":[{"delta":{"content":"partial"}}]}"""
            server.enqueue(MockResponse().setBody(chunk))
            server.enqueue(MockResponse().setBody(chunk + "\n\ndata: [DONE]"))
            val prompt = listOf(AiMessage("user", "test"))
            val error = runCatching { client.chat(config, "", prompt).toList() }.exceptionOrNull()
            assertTrue(error is AiError)
            assertEquals(listOf("partial"), client.chat(config, "", prompt).toList())
        }
    }

    @Test fun cancelIdleRequest() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val config = AiConfig(true, server.url("/").toString(), "local")
            val job = launch(Dispatchers.IO) { client.chat(config, "", listOf(AiMessage("user", "test"))).toList() }
            assertNotNull(server.takeRequest(10, TimeUnit.SECONDS))
            withTimeout(5000) { job.cancelAndJoin() }
            assertTrue(job.isCancelled)
        }
    }

    @Test fun followUpsExcludeOriginalAttachmentsAndStopCancelsRequests() = runBlocking {
        val prompts = mutableListOf<List<AiMessage>>()
        var stopped = false
        val chat = Conversation(this) { messages, receive ->
            prompts.add(messages)
            if (messages.last().text == "wait") {
                try { awaitCancellation() } finally { stopped = true }
            }
            receive("reply")
        }
        chat.draft = "first"
        chat.attachment = "explicit attachment"
        chat.send()
        yield()
        chat.retry()
        yield()
        chat.draft = "follow-up"
        chat.send()
        yield()
        assertTrue(prompts[0].single().text.contains("explicit attachment"))
        assertEquals(prompts[0], prompts[1])
        assertEquals(listOf("first", "reply", "follow-up"), prompts[2].map { it.text })
        chat.draft = "wait"
        chat.send()
        yield()
        assertTrue(chat.busy)
        chat.clear()
        yield()
        assertTrue(stopped)
        assertTrue(chat.turns.isEmpty())
        assertFalse(chat.busy)
    }

    @Test fun onlyCompleteSingleLinesCanBeInserted() {
        val blocks = answerBlocks("Try this:\n```sh\nls -la\n```\nThen:\n```sh\necho a\necho b\n```")
        assertEquals(4, blocks.size)
        assertTrue(blocks[1].closed && canInsert(blocks[1].text))
        assertFalse(canInsert(blocks[3].text))
        assertFalse(answerBlocks("```sh\npwd").single().closed)
        for (unsafe in listOf("\r", "\n", "\t", "\u001b", "\u0000", "\u2028", "\u202e")) {
            assertFalse(canInsert("pwd" + unsafe))
        }
    }

    @Test fun textPartsAndMultilineStreamsIgnoreProviderActions() = runBlocking {
        MockWebServer().use { server ->
            val config = AiConfig(true, server.url("/").toString(), "local")
            val input = listOf(AiMessage("user", "Explain"))
            val chunks = """[{"type":"text","text":"First "},{"type":"tool_call","text":"not displayed"},{"type":"reasoning","text":"hidden"},{"type":"output_text","text":"part."}]"""
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":$chunks}}]}"""))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream")
                .setChunkedBody("data: {\"choices\":[\ndata: {\"delta\":{\"content\":$chunks}}]}\n\ndata: [DONE]", 7))
            repeat(2) {
                assertEquals("First part.", client.chat(config, "", input).toList().joinToString(""))
            }
            server.enqueue(MockResponse().setResponseCode(413).setBody("secret provider message"))
            val error = runCatching { client.chat(config, "", input).toList() }.exceptionOrNull()!!
            assertTrue(aiErrorMessage(error).contains("Context"))
            assertFalse(aiErrorMessage(error).contains("secret"))
            assertEquals(3, server.requestCount)
        }
    }
}
