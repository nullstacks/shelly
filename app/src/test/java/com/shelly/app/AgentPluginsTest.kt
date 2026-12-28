package com.shelly.app

import com.shelly.app.data.agents.*
import com.shelly.app.ui.agents.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Pi and OpenCode, and the parts of a conversation that all agents share. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AgentPluginsTest {
    private fun <T : TranscriptReader> T.read(vararg rows: String) = apply { rows.forEach(::add) }
    private fun TranscriptReader.steps() = items.filterIsInstance<ChatItem.Step>()
    private fun TranscriptReader.texts() = items.mapNotNull { (it as? ChatItem.Prompt)?.text ?: (it as? ChatItem.Reply)?.text }

    // Finding them

    @Test fun findsTheNewAgents() {
        assertEquals(AgentKind.Hermes, AgentKind.fromProcess("/home/dev/hv/bin/python3.12 /home/dev/hv/bin/hermes --continue"))
        assertEquals(AgentKind.Hermes, AgentKind.fromProcess("python3 -m hermes_cli.main"))
        assertEquals("its own name", AgentKind.Hermes, AgentKind.fromProcess("hermes"))
        assertNull("the shared background process", AgentKind.fromProcess("python3 -m hermes_cli.main gateway run"))
        assertEquals(AgentKind.Pi, AgentKind.fromProcess("pi"))
        assertEquals(AgentKind.OpenCode, AgentKind.fromProcess("/home/dev/bin/opencode"))
        assertNull(AgentKind.fromProcess("vim hermes.md"))
    }

    @Test fun ignoresAQuestionLeftByAnotherAgent() {
        fun rows(agent: String) = parseSnapshot(listOf("P//:42//:%1//:s//:/dev/pts/1//:0//:pi//:box//://:0//:/w//:t", "A pts/1 pi", "Q\t$agent\tPermissionRequest\t42.1\t120\t42.1.9.1\t{\"tool_name\":\"Confirm\"}"))
        rows("pi").let { assertEquals(AgentState.NeedsYou, it.state(it.panes[0])) }
        rows("opencode").let { assertEquals(AgentState.Open, it.state(it.panes[0])) }
    }

    // Pi

    private fun entry(id: String, parent: String?, message: String) = """{"type":"message","id":"$id","parentId":${parent?.let { "\"$it\"" }},"message":$message}"""
    private fun said(role: String, text: String) = """{"role":"$role","content":[{"type":"text","text":"$text"}]}"""

    @Test fun buildsAPiConversation() {
        val reader = PiTranscript().read("""{"type":"session","version":3,"id":"s"}""",
            entry("a", null, said("user", "Fix it")),
            entry("b", "a", """{"role":"assistant","model":"glm-5.2","stopReason":"toolUse","content":[{"type":"thinking","thinking":"Hm"},{"type":"toolCall","id":"c1","name":"edit","arguments":{"path":"/w/a.kt","edits":[{"oldText":"x","newText":"y"}]}},{"type":"toolCall","id":"c2","name":"bash","arguments":{"command":"make"}}]}"""),
            entry("c", "b", """{"role":"toolResult","toolCallId":"c1","toolName":"edit","isError":false,"content":[{"type":"text","text":"ok"}],"details":{"patch":"--- a/a.kt\n+++ b/a.kt\n@@ -7,2 +7,2 @@\n q\n-x\n+y\n"}}"""),
            entry("d", "c", """{"role":"toolResult","toolCallId":"c2","toolName":"bash","isError":true,"content":[{"type":"text","text":"no rule"},{"type":"image","data":"@B64:4:1","mimeType":"image/png"}]}"""),
            entry("e", "d", """{"role":"bashExecution","command":"ls","output":"a.kt\n","exitCode":0}"""),
            entry("f", "e", """{"role":"assistant","stopReason":"aborted","content":[]}"""),
            """{"type":"session_info","id":"g","parentId":"f","name":"Repair"}""", """{"type":"something_new","id":"h","parentId":"g"}""", "{broken")
        assertEquals("Repair", reader.title)
        assertEquals("glm-5.2", reader.model)
        val (edit, run) = reader.steps()
        assertEquals("a.kt", edit.target)
        assertEquals(CodeLine('+', "y", null, 8), edit.diff.last())
        assertTrue(run.failed && run.done)
        assertEquals(listOf("@B64:4:1"), run.images)
        assertEquals(ChatItem.Shell("e", "ls", "a.kt", true, false), reader.items.first { it is ChatItem.Shell })
        assertEquals("Stopped", (reader.items.last() as ChatItem.Notice).text)
    }

    @Test fun showsOnlyTheBranchPiIsOn() {
        val reader = PiTranscript().read(entry("a", null, said("user", "one")), entry("b", "a", said("assistant", "two")), entry("c", "b", said("user", "left behind")))
        reader.read(entry("d", "b", said("user", "instead")))
        assertEquals(listOf("one", "two", "instead"), reader.texts())
        reader.read(entry("e", "c", said("assistant", "back again")))
        assertEquals(listOf("one", "two", "left behind", "back again"), reader.texts())
        // The start of the file was too far back to read.
        reader.read(entry("x", "unknown", said("user", "elsewhere")))
        assertEquals(listOf("elsewhere"), reader.texts())
    }

    @Test fun readsWhatPiExtensionsRecord() {
        val reader = PiTranscript().read(
            entry("a", null, """{"role":"assistant","content":[{"type":"toolCall","id":"t1","name":"TaskCreate","arguments":{"subject":"Look"}},{"type":"toolCall","id":"s1","name":"Agent","arguments":{"description":"Count files","prompt":"Count"}}]}"""),
            entry("b", "a", """{"role":"toolResult","toolCallId":"t1","content":[{"type":"text","text":"Task #1 created successfully: Look"}]}"""),
            entry("c", "b", """{"role":"toolResult","toolCallId":"s1","content":[{"type":"text","text":"started"}],"details":{"agentId":"q9","status":"background"}}"""),
            """{"type":"custom","id":"d","parentId":"c","customType":"plan-mode","data":{"active":true}}""")
        assertEquals("plan", reader.mode)
        assertEquals(listOf(TaskLine("1", "Look", TaskState.Waiting)), (reader.items.last() as ChatItem.Tasks).lines)
        assertEquals(SubAgent("agent:q9", "Count files", true), reader.steps().single().agents.single())
        reader.read("""{"type":"custom","id":"e","parentId":"d","customType":"subagents:record","data":{"id":"q9","status":"completed","sessionFile":"/s/q9.jsonl"}}""")
        assertEquals(SubAgent("/s/q9.jsonl", "Count files", false), reader.steps().single().agents.single())
    }

    // The copies of OpenCode's conversations

    @Test fun laterRowsReplaceEarlierOnes() {
        val reader = SharedTranscript().read("""{"id":"meta","k":"meta","title":null,"model":"glm"}""", """{"id":"1","k":"prompt","text":"Hi","images":["/s/a.png"]}""",
            """{"id":"2","k":"step","tool":"terminal","input":{"command":"ls"},"output":"","state":"running"}""", """{"id":"3","k":"reply","text":"Do"}""",
            """{"id":"2","k":"step","tool":"terminal","input":{"command":"ls"},"output":"a\n","state":"done"}""", """{"id":"3","k":"reply","text":"Done"}""", """{"k":"reply","text":"no id"}""", """{"id":"9","k":"later"}""")
        assertNull(reader.title)
        assertEquals("glm", reader.model)
        assertEquals(listOf("Hi", "Done"), reader.texts())
        assertEquals(listOf("/s/a.png"), (reader.items[0] as ChatItem.Prompt).images)
        reader.steps().single().let { assertTrue(it.done); assertEquals("a", it.output); assertEquals(StepKind.Command, it.kind) }
    }

    @Test fun opensOpenCodeSubagentsAndTasks() {
        val reader = SharedTranscript().read("""{"id":"1","k":"step","tool":"subagent","input":{"agent":"explore","description":"Count files","prompt":"p"},"output":"","state":"done","child":"/c/x.jsonl","childRunning":true}""",
            """{"id":"2","k":"step","tool":"todowrite","input":{"todos":[{"content":"A","status":"completed"},{"content":"B","status":"in_progress"},{"content":"C","status":"cancelled"}]},"state":"done"}""")
        assertEquals(listOf(SubAgent("/c/x.jsonl", "Count files", true)), subagents(reader.items))
        assertEquals(listOf(TaskState.Done, TaskState.Current, TaskState.Skipped), (reader.items.last() as ChatItem.Tasks).lines.map { it.state })
        assertEquals("2 of 3 done", progress((reader.items.last() as ChatItem.Tasks).lines))
    }

    @Test fun knowsToolsByAllTheirNames() {
        fun step(name: String, input: String) = toolStep("", name, JSONObject(input))
        assertEquals(StepKind.Command to "ls", step("shell", """{"command":"ls"}""").let { it.kind to it.target })
        assertEquals(1, step("edit", """{"path":"/a","oldString":"x","newString":"y"}""").added)
        assertEquals("a.kt", step("patch", """{"patchText":"*** Begin Patch\n*** Update File: src/a.kt\n@@\n-x\n+y\n*** End Patch"}""").target)
        assertEquals("Read" to "b.kt", step("read_file", """{"path":"/w/b.kt"}""").let { it.verb to it.target })
        assertEquals("Mcp · do it", step("mcp__do_it", "{}").verb)
    }

    @Test fun readsPatchesOfSeveralFiles() {
        val lines = patchDiff("--- a/x\n+++ b/x\n@@ -1,1 +1,1 @@\n-a\n+b\n--- a/y\n+++ b/y\n@@ -1,1 +1,2 @@\n c\n+d\n")
        assertEquals("-+… +", lines.map { it.kind }.joinToString(""))
        assertTrue(patchDiff("not a patch").isEmpty())
    }

    // Claude Code and Codex

    private fun claude(vararg rows: String) = ClaudeTranscript().read(*rows)

    @Test fun rewindHidesWhatWasAbandoned() {
        val reader = claude("""{"type":"user","uuid":"1","parentUuid":null,"message":{"content":"one"}}""", """{"type":"assistant","uuid":"2","parentUuid":"1","message":{"content":[{"type":"text","text":"two"}]}}""",
            """{"type":"user","uuid":"3","parentUuid":"2","message":{"content":"wrong"}}""", """{"type":"assistant","uuid":"4","parentUuid":"3","message":{"content":[{"type":"text","text":"oops"}]}}""",
            """{"type":"user","uuid":"5","parentUuid":"2","message":{"content":"right"}}""")
        assertEquals(listOf("one", "two", "right"), reader.texts())
    }

    @Test fun parallelStepsAreNotABranch() {
        fun use(id: String, parent: String) = """{"type":"assistant","uuid":"$id","parentUuid":"$parent","message":{"content":[{"type":"tool_use","id":"t$id","name":"Read","input":{"file_path":"/$id"}}]}}"""
        fun result(id: String, of: String) = """{"type":"user","uuid":"$id","parentUuid":"$of","message":{"content":[{"type":"tool_result","tool_use_id":"t$of","content":"ok"}]}}"""
        val reader = claude("""{"type":"user","uuid":"1","message":{"content":"go"}}""", use("2", "1"), use("3", "2"), result("4", "2"), result("5", "3"), """{"type":"user","uuid":"6","parentUuid":"5","message":{"content":"next"}}""")
        assertEquals(2, reader.steps().count { it.done })
        assertEquals(listOf("go", "next"), reader.texts())
    }

    @Test fun joinsClaudeTasksIntoOneList() {
        fun use(id: String, name: String, input: String) = """{"type":"assistant","message":{"content":[{"type":"tool_use","id":"$id","name":"$name","input":$input}]}}"""
        fun result(id: String, text: String) = """{"type":"user","message":{"content":[{"type":"tool_result","tool_use_id":"$id","content":"$text"}]}}"""
        val reader = claude(use("a", "TaskCreate", """{"subject":"One"}"""), use("b", "TaskCreate", """{"subject":"Two"}"""), result("a", "Task #1 created successfully: One"), result("b", "Task #2 created successfully: Two"),
            use("c", "TaskUpdate", """{"taskId":"1","status":"completed"}"""))
        assertEquals(listOf(TaskState.Done, TaskState.Waiting), (reader.items.last() as ChatItem.Tasks).lines.map { it.state })
        val blocks = chatBlocks(reader.items)
        assertEquals("one card, and one step for what came before", listOf(1, 0), blocks.map { it.steps.size })
        assertEquals("0 of 2 done", blocks[0].steps.single().target)
    }

    @Test fun followsClaudeSubagents() {
        val reader = claude("""{"type":"assistant","message":{"content":[{"type":"tool_use","id":"tu","name":"Agent","input":{"description":"Look around","prompt":"p"}}]}}""")
        assertEquals(SubAgent("tool:tu", "Look around", true), reader.steps().single().agents.single())
        reader.read("""{"type":"user","message":{"content":[{"type":"tool_result","tool_use_id":"tu","content":"started"}]},"toolUseResult":{"status":"async_launched","agentId":"a1"}}""")
        assertEquals(SubAgent("agent:a1", "Look around", true), reader.steps().single().agents.single())
        reader.read("""{"type":"user","message":{"content":"<task-notification><task-id>a1</task-id><status>completed</status></task-notification>"}}""")
        assertFalse(reader.steps().single().agents.single().running)
        val inner = ClaudeTranscript().apply { inside = true }.read("""{"type":"user","isSidechain":true,"message":{"content":"p"}}""")
        assertEquals(listOf("p"), inner.texts())
    }

    @Test fun showsClaudeImagesCommandsAndMarkers() {
        val reader = claude("""{"type":"user","message":{"content":[{"type":"text","text":"[Image #1] See"},{"type":"image","source":{"type":"base64","media_type":"image/png","data":"@B64:12:1"}}]}}""",
            """{"type":"user","message":{"content":"<bash-input>git status</bash-input>"}}""", """{"type":"user","message":{"content":"<bash-stdout>clean</bash-stdout><bash-stderr></bash-stderr>"}}""",
            """{"type":"system","subtype":"turn_duration","durationMs":528064}""", """{"type":"system","subtype":"turn_duration","durationMs":4000}""",
            """{"type":"system","subtype":"compact_boundary"}""", """{"type":"user","isCompactSummary":true,"message":{"content":"long summary"}}""")
        assertEquals(ChatItem.Prompt("i0", "See", listOf("@B64:12:1")), reader.items[0])
        (reader.items[1] as ChatItem.Shell).let { assertEquals("git status" to "clean", it.command to it.output) }
        assertEquals(listOf("Worked for 8m 48s", "Conversation compacted"), reader.items.filterIsInstance<ChatItem.Notice>().map { it.text })
        assertEquals(4, reader.items.size)
    }

    @Test fun showsCodexPlansTasksAndImages() {
        val reader = CodexTranscript().read("""{"type":"turn_context","payload":{"model":"gpt-6.3"}}""",
            """{"type":"event_msg","payload":{"type":"user_message","message":"Look","images":["data:image/png;base64,@B64:2:1"],"local_images":["/tmp/a b.png"]}}""",
            """{"type":"response_item","payload":{"type":"function_call","name":"update_plan","call_id":"c","arguments":"{\"plan\":[{\"step\":\"A\",\"status\":\"completed\"},{\"step\":\"B\",\"status\":\"in_progress\"}]}"}}""",
            """{"type":"response_item","payload":{"type":"function_call_output","call_id":"c","output":"Plan updated"}}""",
            """{"type":"response_item","payload":{"type":"message","role":"assistant","content":[{"type":"output_text","text":"Here:\n<proposed_plan>\n# Plan\n</proposed_plan>"}]}}""",
            """{"type":"event_msg","payload":{"type":"item_completed","item":{"type":"CommandExecution","id":"x","source":"user_shell","command":["bash","-lc","ls"],"aggregated_output":"a\n","exit_code":0}}}""",
            """{"type":"event_msg","payload":{"type":"item_completed","item":{"type":"CommandExecution","id":"y","source":"unified_exec_startup","command":["ls"],"exit_code":0}}}""")
        assertEquals("gpt-6.3", reader.model)
        assertEquals(listOf("@B64:2:1", "/tmp/a b.png"), (reader.items[0] as ChatItem.Prompt).images)
        assertEquals(2, (reader.items[1] as ChatItem.Tasks).lines.size)
        assertEquals("Here:", (reader.items[2] as ChatItem.Reply).text)
        assertEquals("# Plan", (reader.items[3] as ChatItem.Plan).text)
        assertEquals("ls", (reader.items[4] as ChatItem.Shell).command)
        assertEquals(5, reader.items.size)
    }

    // Images

    @Test fun findsImagesInReplies() {
        val parts = replyParts("Before\n![A chart](out/a.png)\n```\n![not this](b.png)\n```\nand ![inline](c.png) too\n![web](https://x.org/d.png)\n![no](http://x.org/e.png)")
        assertEquals(listOf("A chart", "web", "no"), parts.filterIsInstance<ReplyImage>().map { it.label })
        assertEquals(listOf("/w/out/a.png", "https://x.org/d.png", null), parts.filterIsInstance<ReplyImage>().map { it.ref("/w/") })
        assertEquals("Look at this" to listOf("/tmp/x/photo 1.JPG"), splitImages("Look at this\n\n/tmp/x/photo 1.JPG"))
        assertEquals("/usr/bin/env" to emptyList<String>(), splitImages("/usr/bin/env"))
        assertNull(imageRef("http://x.org/a.png"))
    }

    // Answers

    @Test fun pluginsGetSimpleAnswers() {
        assertEquals("once", JSONObject(allowOnce(AgentKind.Pi)).getString("choice"))
        assertTrue(JSONObject(allowOnce(AgentKind.Claude)).has("hookSpecificOutput"))
        assertEquals("deny" to "Use bun", JSONObject(decline(AgentKind.OpenCode, " Use bun ")).let { it.getString("choice") to it.getString("note") })
        val sent = JSONObject(replies(listOf(Reply(listOf(0, 2), ""), Reply(emptyList(), "Grün")))).getJSONArray("answers")
        assertEquals("[0,2]", sent.getJSONObject(0).getJSONArray("picked").toString())
        assertEquals("Grün", sent.getJSONObject(1).getString("text"))
    }

    @Test fun questionsMayHaveOnlyAField() {
        val asked = questions(JSONObject("""{"questions":[{"question":"Name?","options":[],"custom":true,"placeholder":"Ada"},{"question":"Pick","options":[{"label":"A"},{"label":"A"}],"custom":false,"multiSelect":true}]}"""))!!
        assertEquals("Ada", asked[0].placeholder)
        assertFalse(asked[1].custom)
        assertNull(questions(JSONObject("""{"questions":[{"question":"No way to answer","options":[],"custom":false}]}""")))
        assertEquals("A, B, mine", spoken(AgentQuestion("", "", listOf("A" to "", "B" to ""), true), Reply(listOf(0, 1), "mine")))
        assertEquals("mine", spoken(AgentQuestion("", "", listOf("A" to ""), false), Reply(listOf(0), "mine")))
    }

    @Test fun readsTheOpenCodeAgentFromTheScreen() {
        assertEquals("build", agentOnScreen("  ┃\n  ┃  Build · glm lab\n  ╹▀▀▀\n  ~/proj   ctrl+p commands"))
        assertNull(agentOnScreen("Build · glm"))
    }

    // The plugins themselves

    @Test fun checksumMatchesTheHostsCommand() {
        assertEquals("930766865 9", AgentPlugin.checksum("123456789".toByteArray()))
        assertEquals("4294967295 0", AgentPlugin.checksum(ByteArray(0)))
    }

    @Test fun everyPluginFileShips() {
        val assets = File("src/main/assets/agents")
        for (kind in AgentKind.entries.filter { it.plugin }) {
            val files = AgentPlugin.files(kind)
            assertTrue(kind.label, files.isNotEmpty())
            for (source in files.values) File(assets, source).let { file ->
                assertTrue(source, file.isFile)
                assertFalse("$source must reach the host with plain line ends", '\r' in file.readText().replace("\r\n", "\n"))
            }
        }
    }

    @Test fun aStoppedMessageLeftInTheInputBoxIsCleared() {
        val box = listOf("25 1", "  Build", "  ┃  Write a 900 word story", "  esc")
        assertEquals(22, leftOver(listOf("27 1") + box.drop(1), "Write a 900 word story"))
        assertEquals(0, leftOver(listOf("27 1") + box.drop(1), "Something else"))
        assertEquals(0, leftOver(listOf("5 1") + box.drop(1), "Write a 900 word story")) // the cursor is elsewhere
        assertEquals(0, leftOver(listOf("2 0", "> "), "Write a 900 word story"))
        assertEquals(27, leftOver(listOf("8 1", "> one long message that", "  wraps"), "one long message that\nwraps"))
        assertEquals(0, leftOver(emptyList(), "x"))
    }
}
