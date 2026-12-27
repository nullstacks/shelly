package com.shelly.app

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.shelly.app.data.*
import com.shelly.app.ui.ai.*
import com.shelly.app.ui.ai.agent.*
import com.shelly.app.ui.terminal.TerminalTab
import java.io.File
import java.util.UUID
import javax.crypto.KeyGenerator
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChatHistoryTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val secret = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val server = MockWebServer()
    private val folder get() = File(context.noBackupFilesDir, "chats")
    private lateinit var store: LocalShellStore
    private val hosts = mutableMapOf("one" to Host("one", "Lab", "lab.example.org", username = "alex"), "two" to Host("two", "Web", "web.example.org", username = "alex"))
    private fun model() = AssistantViewModel(store, hostOf = { hosts[it] })
    private fun config() = AiConfig(true, server.url("/v1").toString(), "m", stream = false, agent = true)

    @Before fun start() {
        folder.deleteRecursively()
        store = LocalShellStore(context) { secret }
        store.saveAi(config(), null)
    }
    @After fun end() = server.shutdown()

    private fun reply(text: String) = server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":${JSONObject.quote(text)}}}]}"""))
    private fun hang() = server.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.NO_RESPONSE))
    private fun await(check: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!check()) { assertTrue("Timed out", System.currentTimeMillis() < end); shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
    }
    private fun ask(chat: Conversation, question: String, answer: String) {
        reply(answer)
        chat.draft = question
        chat.send()
        await { !chat.busy }
        assertNull(chat.error)
    }
    private fun work(chat: Conversation, task: String, answer: String) {
        reply(answer)
        chat.agentOn = true
        chat.draft = task
        assertTrue(chat.sendToAgent())
        await { !chat.agent!!.busy }
        assertNull(chat.agent!!.error)
    }
    private fun sent() = generateSequence { server.takeRequest(50, java.util.concurrent.TimeUnit.MILLISECONDS) }.last().body.readUtf8()
    private fun summary(id: String, time: Long, host: String? = null) = ChatSummary(id, "Chat", host, "", false, time, "e", "m")

    @Test fun onlyTheNewestTwentyAreKeptButNeverAnOpenOne() = runBlocking {
        val ids = List(24) { UUID.randomUUID().toString() }
        ids.forEachIndexed { i, id -> store.chats.save(summary(id, 1_000_000L + i * 10_000), setOf(ids[0])) { JSONObject() } }
        val kept = store.chats.list().map { it.id }
        assertEquals(ids.takeLast(19).reversed() + ids[0], kept)
    }

    @Test fun filesAreEncryptedMaskedAndBoundToTheirId() = runBlocking {
        val vm = model()
        ask(vm.libraryChat(), "Why TOKEN=abcdef99 fails on zebra", "Use password=hunter22 for zebra")
        val chat = vm.history().single()
        assertEquals("Why [redacted] fails on zebra", chat.title)
        val file = folder.listFiles()!!.single()
        assertFalse(file.readBytes().decodeToString().contains("zebra"))
        val body = store.chats.read(chat.id)!!.second.toString()
        assertTrue(body.contains("zebra"))
        assertFalse(body.contains("abcdef99") || body.contains("hunter22"))
        val other = UUID.randomUUID().toString()
        file.copyTo(File(folder, other))
        File(folder, UUID.randomUUID().toString()).writeText("broken")
        assertEquals(listOf(chat.id), store.chats.list().map { it.id })
        assertFalse(vm.open(other))
        assertFalse(store.export(true, true, true).decodeToString().contains(chat.id))
    }

    @Test fun aRestoredChatContinuesWithItsEarlierMessages() = runBlocking {
        val first = model()
        val tab = TerminalTab("t", "one")
        first.conversation(tab).attachment = "private screen line"
        ask(first.conversation(tab), "What is this?", "A log.")
        first.retainSessions(emptyList())
        val saved = first.history().single()
        assertEquals("Lab" to false, saved.hostLabel to saved.agent)

        val vm = model()
        assertTrue(vm.open(saved.id))
        val chat = vm.libraryChat()
        assertEquals("one", vm.monitorHost)
        assertEquals(listOf("What is this?" to "A log."), chat.turns.map { it.question to it.answer })
        assertTrue(chat.turns.single().attached && chat.turns.single().attachment.isEmpty())
        assertNull(chat.notice)
        ask(chat, "And now?", "Still a log.")
        val request = sent()
        assertTrue(request.contains("What is this?") && !request.contains("private screen line"))
        assertEquals(saved.id, vm.history().single().id)
        assertEquals("What is this?", vm.history().single().title)
    }

    @Test fun aRestoredAgentKeepsStepsAndValidCallsButNeverResumesAlone() = runBlocking {
        val steps = listOf(AgentItem.Question("Fix it", false),
            AgentItem.Step(AgentStep("edit_file", "a.txt", StepState.Done, "", diff = fileDiff("a\n", "b\n"), undo = Undo("a.txt", "SECRETFILE".toByteArray(), byteArrayOf()))),
            AgentItem.Step(AgentStep("run_command", "make", StepState.Running)))
        val calls = listOf(ToolCall("1", "edit_file", """{"new_text":"password=hunter22"}"""), ToolCall("2", "run_command", """{"command":"make"}"""))
        val content = ChatContent(emptyList(), steps, listOf(AiMessage("user", "Fix it"), AiMessage("assistant", "", calls), AiMessage("tool", "ok", callId = "1")))
        val id = UUID.randomUUID().toString()
        val json = content.toJson()
        assertFalse(json.toString().contains("SECRETFILE") || json.toString().contains("hunter22"))
        store.chats.save(ChatSummary(id, "Fix it", "one", "Lab", true, System.currentTimeMillis(), config().endpoint, "m"), emptySet()) { json }

        val vm = model()
        assertTrue(vm.open(id))
        val run = vm.libraryChat().agent!!
        assertTrue(vm.libraryChat().agentOn && run.canContinue && !run.busy)
        assertEquals(0, server.requestCount)
        assertEquals(AgentLevel.Ask, run.level)
        val restored = run.items.filterIsInstance<AgentItem.Step>().map { it.step }
        assertEquals(listOf(StepState.Done, StepState.Stopped), restored.map { it.state })
        assertEquals(1 to 1, restored[0].diff!!.let { it.added to it.removed })
        assertNull(restored[0].undo)
        reply("Done.")
        run.resume()
        await { !run.busy }
        val messages = JSONObject(sent()).getJSONArray("messages").let { list -> List(list.length()) { list.getJSONObject(it) } }
        assertEquals(listOf("1", "2"), messages.filter { it.getString("role") == "tool" }.map { it.getString("tool_call_id") })
        assertEquals("Done.", (run.items.last() as AgentItem.Reply).text)
    }

    @Test fun newChatSavesTheOldOneAndStopsWorkInProgress() = runBlocking {
        val vm = model()
        val tab = TerminalTab("t", "one")
        work(vm.conversation(tab), "Look around", "All fine.")
        vm.conversation(tab).agent!!.chosen = AgentLevel.Auto
        assertFalse(vm.wouldStop(tab))
        val old = vm.conversation(tab)
        vm.newChat(tab)
        val next = vm.conversation(tab)
        assertNotSame(old, next)
        assertTrue(next.empty && next.agentOn)
        assertEquals(AgentLevel.Ask, next.agent!!.level)
        hang()
        next.draft = "Slow job"
        next.sendToAgent()
        assertTrue(vm.wouldStop(tab))
        vm.newChat(tab)
        assertFalse(next.agent!!.busy)
        assertEquals(listOf("Slow job", "Look around"), vm.history().map { it.title })
        hang()
        vm.conversation(tab).apply { agentOn = false; draft = "Slow reply"; send() }
        assertTrue(vm.wouldStop(tab))
        vm.newChat(tab)
        assertEquals("Slow reply", vm.history().first().title)
        assertEquals(3, vm.history("one").size)
        assertEquals(0, vm.history("two").size)
    }

    @Test fun anOpenTerminalChatIsSharedAndSurvivesItsTab() = runBlocking {
        val vm = model()
        val tab = TerminalTab("t", "one")
        val live = vm.conversation(tab)
        ask(live, "Shared", "Yes")
        vm.monitorHost = "two"
        ask(vm.libraryChat(), "Other host", "Ok")
        val other = vm.libraryChat().id
        assertTrue(vm.open(live.id))
        assertSame(live, vm.libraryChat())
        assertFalse(vm.open(other, tab))
        assertSame(live, vm.conversation(tab))
        vm.retainSessions(emptyList())
        assertSame(live, vm.libraryChat())
        assertEquals(1, live.turns.size)
        // Leaving and coming back finds it in the host's own slot.
        vm.monitorHost = null
        vm.monitorHost = "one"
        assertSame(live, vm.libraryChat())
        // A new chat in Library leaves a terminal's chat alone.
        val second = TerminalTab("u", "two")
        val kept = vm.conversation(second)
        ask(kept, "Terminal", "Ok")
        vm.open(kept.id)
        vm.newChat()
        assertTrue(vm.libraryChat().empty)
        assertSame(kept, vm.conversation(second))
        assertEquals(1, kept.turns.size)
        // The other host's earlier chat made way, but it is still saved.
        assertTrue(vm.history().any { it.id == other })
    }

    @Test fun switchingModeNeverHidesAConversation() = runBlocking {
        val vm = model()
        val tab = TerminalTab("t", "one")
        work(vm.conversation(tab), "Check health", "Fine.")
        val old = vm.conversation(tab)
        old.draft = "Next idea"
        vm.switchMode(tab, false)
        val next = vm.conversation(tab)
        assertTrue(next !== old && next.empty && !next.agentOn)
        assertEquals("Next idea", next.draft)
        val saved = vm.history().single()
        assertTrue(saved.agent)
        // A live chat left on its empty side opens on the side that has messages.
        vm.open(saved.id, tab)
        vm.conversation(tab).agentOn = false
        vm.open(saved.id)
        assertTrue(vm.libraryChat().agentOn)
        assertEquals("Fine.", (vm.libraryChat().agent!!.items.last() as AgentItem.Reply).text)
        vm.newChat(tab)
        vm.switchMode(tab, false)
        assertEquals(1, vm.history().size)
    }

    @Test fun deletedChatsStayDeleted() = runBlocking {
        val vm = model()
        val tab = TerminalTab("t", "one")
        val chat = vm.conversation(tab)
        ask(chat, "First", "Ok")
        vm.delete(chat.id)
        assertTrue(chat.empty)
        vm.retainSessions(emptyList())
        assertTrue(vm.history().isEmpty())
        hang()
        val before = server.requestCount
        vm.libraryChat().apply { draft = "Running"; send() }
        await { server.requestCount > before }
        assertEquals(1, vm.history().size)
        vm.deleteHistory()
        assertTrue(vm.history().isEmpty() && vm.libraryChat().empty && !vm.libraryChat().busy)
        ask(vm.libraryChat(), "After", "Ok")
        vm.clearAll()
        assertEquals(listOf("After"), vm.history().map { it.title })
    }

    @Test fun historyCanBeTurnedOffAndIdleChatsExpire() = runBlocking {
        val vm = model()
        vm.keepHistory(false)
        ask(vm.libraryChat(), "Unsaved", "Ok")
        assertTrue(vm.history().isEmpty())
        assertFalse(model().keepsHistory)
        vm.keepHistory(true)
        assertEquals("Unsaved", vm.history().single().title)
        store.note("expiry", "15")
        val old = UUID.randomUUID().toString()
        store.chats.save(summary(old, System.currentTimeMillis() - 16 * 60_000), emptySet()) { JSONObject() }
        assertEquals(listOf("Unsaved"), vm.history().map { it.title })
        val timed = model().libraryChat()
        ask(timed, "Timed", "Ok")
        assertEquals(2, vm.history().size)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(16))
        assertTrue(timed.empty)
        assertFalse(vm.history().any { it.title == "Timed" })
    }

    @Test fun lockedChatsCanBeReadButNotContinued() = runBlocking {
        val vm = model()
        val tab = TerminalTab("t", "one")
        work(vm.conversation(tab), "Check", "Fine.")
        val id = vm.conversation(tab).id
        vm.clearAll()
        fun reopened() = model().also { runBlocking { assertTrue(it.open(id)) } }.libraryChat()
        store.saveAi(config().copy(agent = false), null)
        reopened().let {
            assertTrue(it.locked!!.contains("Agent mode") && it.agentOn && it.agent!!.items.size == 2)
            it.draft = "More"
            assertFalse(it.sendToAgent())
        }
        store.saveAi(config(), null)
        store.note("policy.one", "Off")
        assertTrue(reopened().locked!!.contains("off for this host"))
        store.note("policy.one", "")
        assertNull(reopened().locked)
        store.saveAi(config().copy(endpoint = "https://other.example/v1", model = "n"), null)
        assertTrue(reopened().notice!!.contains("n at other.example"))
        hosts.remove("one")
        val gone = model()
        assertTrue(gone.open(id))
        assertTrue(gone.libraryChat().locked!!.contains("no longer available"))
        gone.newChat()
        assertNull(gone.monitorHost)
        assertNull(gone.libraryChat().locked)
    }

    @Test fun deletingAHostDeletesItsChatsForGood() = runBlocking {
        val vm = model()
        val tab = TerminalTab("t", "one")
        ask(vm.conversation(tab), "Mine", "Ok")
        ask(vm.libraryChat(), "General", "Ok")
        hosts.remove("one")
        store.chats.deleteHost("one")
        vm.retainSessions(emptyList())
        assertEquals(listOf("General"), vm.history().map { it.title })
    }

    @Test fun savedChatsHaveASizeLimit() {
        val turns = List(32) { Exchange("q$it", "", "a".repeat(40_000), true) }
        val messages = buildList {
            add(AiMessage("user", "Task"))
            repeat(60) { add(AiMessage("assistant", "", listOf(ToolCall("$it", "read_file", "{}")))); add(AiMessage("tool", "x".repeat(9_000), callId = "$it")) }
        }
        val items = List(400) { AgentItem.Step(AgentStep("run_command", "ls", StepState.Done, "y".repeat(9_000))) }
        val json = ChatContent(turns, items, messages).toJson()
        assertTrue(json.toString().length < 450_000)
        val back = chatContent(JSONObject(json.toString()))
        assertEquals("q31", back.turns.last().question)
        assertEquals(back.messages.flatMap { it.calls }.map { it.id }, back.messages.mapNotNull { it.callId })
    }
}
