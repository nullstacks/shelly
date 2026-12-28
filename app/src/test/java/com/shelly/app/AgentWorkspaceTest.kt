package com.shelly.app

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.shelly.app.data.Host
import com.shelly.app.data.RemoteFile
import com.shelly.app.data.ResultText
import com.shelly.app.data.TmuxView
import com.shelly.app.data.agents.*
import com.shelly.app.ui.agents.*
import com.shelly.app.ui.design.changeMarks
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AgentWorkspaceTest {
    private fun pane(id: Int, tty: String, title: String = "host", folder: String = "/home/dev/web app", command: String = "bash", mark: String = "", full: Int = 0) =
        "P//:42//:%$id//:web-$id//:/dev/$tty//:0//:$command//:box//:$mark//:$full//:$folder//:$title"

    // Finding agents

    @Test fun findsAgentsByProcessNotByFileName() {
        assertEquals(AgentKind.Claude, AgentKind.fromProcess("claude --continue"))
        assertEquals(AgentKind.Claude, AgentKind.fromProcess("node /usr/lib/node_modules/@anthropic-ai/claude-code/cli.js"))
        assertEquals(AgentKind.Codex, AgentKind.fromProcess("/opt/x/bin/codex"))
        assertNull(AgentKind.fromProcess("vim claude.md"))
        assertNull(AgentKind.fromProcess("grep codex"))
    }

    @Test fun knowsEveryAgentByItsProgramAndByItsScript() {
        for (kind in AgentKind.entries) {
            assertEquals(kind, AgentKind.fromProcess(kind.command))
            assertEquals(kind, AgentKind.fromProcess("/home/dev/.local/bin/${kind.command} --flag"))
            assertEquals(kind, AgentKind.fromProcess("node --no-warnings /home/dev/node/bin/${kind.command}"))
            for (part in kind.packages) assertEquals(kind, AgentKind.fromProcess("node /usr/lib/node_modules/$part/dist/index.js"))
        }
        assertEquals(AgentKind.entries.size, AgentKind.entries.map { it.id }.toSet().size)
        assertEquals("qwen", AgentKind.fromProcess("node /usr/lib/node_modules/@qwen-code/qwen-code/cli-entry.js")?.id)
        assertEquals("continue", AgentKind.fromProcess("node /usr/lib/node_modules/@continuedev/cli/dist/cn.js")?.id)
        // Short names only as whole names.
        for (other in listOf("cnc", "ping", "vim pi", "node /srv/amplify/server.js", "node /home/pi/server.js", "bash -c cn", "less amp", "python3 /opt/cnx.py")) assertNull(other, AgentKind.fromProcess(other))
    }

    @Test fun someonesOwnAgentIsKnownByItsMark() {
        val own = AgentKind.own("own-1", " My agent ", "KEY=1 /opt/bin/my-agent --fast ")
        assertEquals("My agent" to "/opt/bin/my-agent", own.label to own.program)
        fun kind(command: String, vararg rows: String, mark: String = "own-1") = parseSnapshot(listOf(pane(1, "pts/1", command = command, mark = mark)) + rows, listOf(own)).panes[0].kind
        assertEquals("under any name", own, kind("python3"))
        assertNull("the shell it left", kind("bash"))
        assertEquals("a shell script", own, kind("bash", "B pts/1"))
        assertNull(kind("bash", "B pts/2"))
        assertEquals("an agent with a chat keeps it", AgentKind.Claude, kind("node", "A pts/1 claude"))
        assertNull("removed from Shelly", kind("python3", mark = "own-2"))
        assertEquals("started by hand", own, kind("my-agent", "A pts/1 /opt/bin/my-agent", mark = ""))
        val name = own.copy(id = "own-1")
        assertTrue("@shelly_agent own-1" in mark("'%1'", name))
        assertEquals("", mark("'%1'", AgentKind.Claude))
    }

    @Test fun ownAgentsAreSavedAndChecked() {
        val notes = mutableMapOf("agents.own" to """[{"id":"own-1","name":"One","command":"one"},{"id":"claude","name":"Fake","command":"x"},{"id":"own-3","name":"Bad","command":"a\nb"}]""")
        val vm = AgentsViewModel("", { error("offline") }, readNote = { notes[it].orEmpty() }, writeNote = { name, value -> notes[name] = value })
        assertEquals(listOf("One"), vm.own.map { it.label })
        vm.keep(AgentKind.own("own-2", "Two", "two --fast"))
        vm.keep(AgentKind.own("own-1", "First", "one -x"))
        assertEquals(listOf("First" to "one -x", "Two" to "two --fast"), readOwn(notes["agents.own"]!!).map { it.label to it.command })
        vm.forget(vm.own[0])
        assertEquals(listOf("Two"), readOwn(notes["agents.own"]!!).map { it.label })
        assertEquals("own-2", vm.kinds.last().id)
        assertTrue(readOwn("nonsense").isEmpty())
        assertNull(AgentKind.problem("A", "a b c"))
        for ((name, command) in listOf("" to "a", "A" to " ", "A" to "a\nrm x", "A" to "KEY=1")) assertNotNull("$name/$command", AgentKind.problem(name, command))
    }

    @Test fun terminalOnlyAgentsAreOpenOrEnded() {
        val rows = listOf("A pts/1 hermes", "E\thermes\tUserPromptSubmit\t42.1\t100\t{}", "Q\thermes\tPermissionRequest\t42.1\t120\t42.1.9\t{\"tool_name\":\"Bash\"}")
        val all = parseSnapshot(listOf(pane(1, "pts/1", command = "hermes", full = 1)) + rows)
        assertEquals("a plugin of an older Shelly may still report", AgentState.Open, all.state(all.panes[0]))
        assertTrue(all.asks(all.panes[0]).isEmpty())
        assertTrue(all.panes[0].fullscreen)
        assertNull(TranscriptReader.of(AgentKind.Hermes))
    }

    @Test fun theTmuxBarIsHiddenOnlyWhereItCanComeBack() {
        val text = TmuxView.clean("%5")
        assertTrue("client-detached[77]" in text && "client-attached[77]" in text)
        assertTrue(text.indexOf("set-hook") < text.indexOf("status off"))
        assertFalse("nobody to detach", "detach-client" in text)
        assertTrue("detach-client" in TmuxView.clean("%5", "123"))
    }

    @Test fun readsASnapshotAndSkipsBrokenRows() {
        val snapshot = parseSnapshot(listOf(pane(1, "pts/1", "a //: b"), "P//:short", "A pts/1 claude", "garbage", "E\tclaude\tStop\t42.1\t100\t{broken",
            "Q\tclaude\tPermissionRequest\t42.1\t120\t42.1.9\t{\"tool_name\":\"Bash\"}", "Q\tclaude\tPermissionRequest\t42.1\t121\t42.1.8\t{broken"))
        assertEquals(1, snapshot.panes.size)
        assertEquals("a //: b", snapshot.panes[0].title)
        assertEquals("/home/dev/web app", snapshot.panes[0].folder)
        assertEquals(AgentKind.Claude, snapshot.panes[0].kind)
        assertEquals(listOf("42.1.9"), snapshot.asks.map { it.id })
        assertEquals(AgentState.NeedsYou, snapshot.state(snapshot.panes[0]))
    }

    @Test fun anAgentHasEndedOnlyWhenAShellIsInFront() {
        fun state(command: String, last: AgentKind? = AgentKind.Pi, vararg rows: String) =
            parseSnapshot(listOf(pane(1, "pts/1", command = command)) + rows).let { all -> all.panes[0].assuming(last).let { all.state(it) to it.other } }
        assertEquals("installed in a way Shelly doesn't know", AgentState.Open to null, state("python3.12"))
        assertEquals(AgentState.Open to null, state("pi"))
        assertEquals(AgentState.Ready to null, state("python", AgentKind.Pi, "E\tpi\tSessionStart\t42.1\t100\t{}"))
        assertEquals(AgentState.Ended to null, state("bash"))
        assertEquals(AgentState.Ended to "vim", state("vim"))
        assertEquals(AgentState.Ended to "python3", state("python3", null))
    }

    @Test fun aScriptAfterTheAgentIsNotTheAgent() {
        val desk = AgentDesk("h", "42.1", AgentLink("h", kotlinx.coroutines.MainScope(), "") { error("offline") }, kotlinx.coroutines.MainScope())
        fun see(command: String, vararg rows: String) = desk.see(parseSnapshot(listOf(pane(1, "pts/1", command = command)) + rows).panes[0])
        see("python3", "A pts/1 hermes")
        assertEquals(AgentKind.Hermes to false, desk.lastKind to desk.left)
        see("python3")
        assertFalse(desk.left)
        see("bash"); see("python3")
        assertTrue(desk.left)
    }

    @Test fun theHostsNameIsNotATitle() {
        val host = com.shelly.app.data.Host("h", "Oracle", "1.2.3.4", 22, "me")
        fun title(name: String) = parseSnapshot(listOf(pane(1, "pts/1", name), "A pts/1 hermes")).let { describe(host, it.panes[0], it, true, null).title }
        assertEquals("web app", title("box"))
        assertEquals("Fix the login", title("Fix the login"))
        assertEquals("Fix the login", title("Fix the login · ~/web app"))
        for (name in listOf("Ready (web app)", "Qwen - web app", "crush ~/web app")) assertEquals(name, "web app", title(name))
        assertEquals("the model alone says little", "web app", title("glm-5.2 · ~/web app"))
    }

    @Test fun stateFollowsTheLastEvent() {
        fun state(vararg rows: String) = parseSnapshot(listOf(pane(1, "pts/1"), "A pts/1 claude") + rows).let { it.state(it.panes[0]) }
        fun event(name: String, at: Int = 100, agent: String = "claude") = "E\t$agent\t$name\t42.1\t$at\t{}"
        assertEquals(AgentState.Open, state())
        assertEquals(AgentState.Working, state(event("UserPromptSubmit")))
        assertEquals(AgentState.Done, state(event("Stop")))
        assertEquals(AgentState.Ready, state(event("Stopped")))
        assertEquals(AgentState.NeedsYou, state(event("PermissionRequest")))
        assertEquals(AgentState.Working, state(event("PermissionRequest"), "T\tclaude\tPostToolUse\t42.1\t101"))
        assertEquals("another agent's old report", AgentState.Open, state(event("Stop", agent = "codex")))
    }

    @Test fun suggestsFilesAndCommandsWhileTyping() {
        val commands = listOf(SlashCommand("compact", ""), SlashCommand("context", ""))
        val files = listOf("README.md", "src/auth/sign-in.ts")
        fun typed(text: String) = suggestions(TextFieldValue(text, TextRange(text.length)), commands, files)
        assertEquals(listOf("src/auth/sign-in.ts"), typed("Look at @sign").second)
        assertEquals(2, typed("/co").first.size)
        assertTrue("a finished command", typed("/compact").first.isEmpty())
        assertTrue(typed("mail me@sign").second.isEmpty())
    }

    // Conversations

    @Test fun declinedStepsAreNotFailures() {
        val call = """{"type":"assistant","message":{"role":"assistant","content":[{"type":"tool_use","id":"t1","name":"Bash","input":{"command":"rm -rf build"}}]}}"""
        fun result(extra: String) = """{"type":"user","message":{"role":"user","content":[{"type":"tool_result","tool_use_id":"t1","is_error":true,"content":"no"}]},$extra}"""
        fun step(extra: String) = claude(call, result(extra)).items.single() as ChatItem.Step
        assertTrue(step(""""toolUseResult":"Error: no","permissionDecision":{"decision":"reject"}""").declined)
        assertTrue(step(""""toolUseResult":"User rejected tool use"""").declined)
        assertFalse(step(""""toolUseResult":"Error: exit 1"""").declined)
    }

    @Test fun onlyRejectedCodexStepsAreDeclined() {
        fun step(output: String) = CodexTranscript().apply {
            add("""{"type":"response_item","payload":{"type":"function_call","name":"exec_command","arguments":"{\"cmd\":\"ls\"}","call_id":"c1"}}""")
            add("""{"type":"response_item","payload":{"type":"function_call_output","call_id":"c1","output":${JSONObject.quote(output)}}}""")
        }.items.single() as ChatItem.Step
        step("Chunk ID: 9b\nWall time: 0.1 seconds\nProcess exited with code 0\nOutput:\nhello\n").let {
            assertFalse(it.declined); assertFalse(it.failed); assertEquals("hello", it.output)
        }
        step("exec_command failed: CreateProcess { message: \"Rejected(\\\"Use yes\\\")\" }").let {
            assertTrue(it.declined); assertEquals("Use yes", it.output)
        }
        step("Wall time: 197.6 seconds\naborted by user").let { assertTrue(it.failed); assertFalse(it.declined) }
    }

    private fun claude(vararg rows: String) = ClaudeTranscript().apply { rows.forEach(::add) }

    @Test fun buildsAClaudeConversation() {
        val reader = claude(
            """{"type":"user","message":{"role":"user","content":"Fix the login"},"gitBranch":"main","permissionMode":"plan"}""",
            """{"type":"assistant","message":{"content":[{"type":"thinking","thinking":""},{"type":"text","text":"On it."},{"type":"tool_use","id":"t1","name":"Edit","input":{"file_path":"/w/src/a b.ts","old_string":"one","new_string":"two"}}]}}""",
            """{"type":"user","message":{"content":[{"type":"tool_result","tool_use_id":"t1","content":"ok"}]},"toolUseResult":{"structuredPatch":[{"oldStart":7,"newStart":7,"lines":[" x","-one","+two"]}]}}""",
            """{"type":"assistant","message":{"content":[{"type":"tool_use","id":"t2","name":"Bash","input":{"command":"bun test"}}]}}""",
            """{"type":"user","message":{"content":[{"type":"tool_result","tool_use_id":"t2","is_error":true,"content":[{"type":"text","text":"1 failed"}]}]}}""",
            """{"type":"user","isSidechain":true,"message":{"content":"subagent prompt"}}""",
            """{"type":"ai-title","aiTitle":"Login fix"}""", """{"type":"brand-new-row","x":1}""", "{half a row",
        )
        assertEquals("Login fix", reader.title)
        assertEquals("main", reader.branch)
        assertEquals("plan", reader.mode)
        assertEquals("Fix the login", (reader.items[0] as ChatItem.Prompt).text)
        val steps = reader.items.filterIsInstance<ChatItem.Step>()
        assertEquals("a b.ts", steps[0].target)
        assertEquals(CodeLine('+', "two", null, 8), steps[0].diff.last())
        assertTrue(steps[1].failed && steps[1].done)
        assertEquals("1 failed", steps[1].output)
        assertEquals(1, reader.items.count { it is ChatItem.Prompt })
    }

    @Test fun claudeCommandsAndInterruptionsReadNaturally() {
        val reader = claude("""{"type":"user","message":{"content":"<command-name>/review</command-name><command-args>src</command-args>"}}""",
            """{"type":"user","message":{"content":[{"type":"text","text":"[Request interrupted by user]"}]}}""")
        assertEquals("/review src", (reader.items[0] as ChatItem.Prompt).text)
        assertTrue(reader.items[1] is ChatItem.Notice)
    }

    @Test fun buildsACodexConversationFromOldAndNewRows() {
        val reader = CodexTranscript()
        listOf(
            """{"type":"event_msg","payload":{"type":"user_message","message":"Old style"}}""",
            """{"type":"event_msg","payload":{"type":"item_completed","item":{"type":"UserMessage","content":[{"type":"text","text":"New style"}]}}}""",
            """{"type":"event_msg","payload":{"type":"item_completed","item":{"type":"AgentMessage","content":[{"type":"Text","text":"twice"}]}}}""",
            """{"type":"response_item","payload":{"type":"message","role":"user","content":[{"type":"input_text","text":"setup text"}]}}""",
            """{"type":"response_item","payload":{"type":"function_call","name":"exec_command","call_id":"c1","arguments":"{\"cmd\":\"ls\"}"}}""",
            """{"type":"response_item","payload":{"type":"function_call_output","call_id":"c1","output":"Chunk ID: a\nProcess exited with code 0\nOutput:\nfile.txt\n"}}""",
            """{"type":"response_item","payload":{"type":"function_call","name":"exec_command","call_id":"c2","arguments":"{\"cmd\":\"touch x\"}"}}""",
            """{"type":"response_item","payload":{"type":"function_call_output","call_id":"c2","output":"exec_command failed: CreateProcess { message: \"Rejected(\\\"Not now.\\\")\" }"}}""",
            """{"type":"response_item","payload":{"type":"custom_tool_call","name":"apply_patch","call_id":"c3","input":"*** Begin Patch\n*** Update File: src/a.kt\n@@\n-old\n+new\n*** End Patch"}}""",
            """{"type":"event_msg","payload":{"type":"task_complete","error":{"message":"{\"error\":{\"message\":\"Rate limited\"}}"}}}""",
        ).forEach(reader::add)
        assertEquals(listOf("Old style", "New style"), reader.items.filterIsInstance<ChatItem.Prompt>().map { it.text })
        val steps = reader.items.filterIsInstance<ChatItem.Step>()
        assertEquals("file.txt", steps[0].output)
        assertFalse(steps[0].failed)
        assertEquals("Not now.", steps[1].output)
        assertTrue(steps[1].failed)
        assertEquals("a.kt", steps[2].target)
        assertEquals(1, steps[2].added)
        assertEquals("Rate limited", (reader.items.last() as ChatItem.Notice).text)
    }

    @Test fun hugeOutputIsShortened() {
        val reader = claude("""{"type":"assistant","message":{"content":[{"type":"tool_use","id":"t","name":"Bash","input":{"command":"cat"}}]}}""",
            JSONObject().put("type", "user").put("message", JSONObject().put("content", JSONArray().put(JSONObject().put("type", "tool_result").put("tool_use_id", "t").put("content", "x".repeat(300_000))))).toString())
        assertTrue((reader.items.single() as ChatItem.Step).output.length < 21_000)
    }

    @Test fun stepsGroupBetweenMessages() {
        fun step(id: String, kind: StepKind, failed: Boolean = false) = ChatItem.Step(id, kind, "", id, id, done = true, failed = failed)
        val blocks = chatBlocks(listOf(ChatItem.Prompt("p", "hi"), step("1", StepKind.Command), ChatItem.Thought("t", ""), step("2", StepKind.Edit), step("3", StepKind.Edit), ChatItem.Reply("r", "ok")))
        assertEquals(listOf(0, 3, 0), blocks.map { it.steps.size })
        assertEquals("Ran 1 command, edited 2 files", summary(blocks[1].steps))
    }

    // Answers

    @Test fun answersKeepTheQuestionsAndUseTheirText() {
        val input = JSONObject("""{"questions":[{"question":"Color?","header":"C","options":[{"label":"Red","description":""}],"multiSelect":false}]}""")
        val sent = JSONObject(answers(input, mapOf("Color?" to "Red"))).getJSONObject("hookSpecificOutput").getJSONObject("decision")
        assertEquals("allow", sent.getString("behavior"))
        assertEquals("Red", sent.getJSONObject("updatedInput").getJSONObject("answers").getString("Color?"))
        assertEquals(1, sent.getJSONObject("updatedInput").getJSONArray("questions").length())
        assertNull(questions(JSONObject("""{"questions":[{"question":"No options?"}]}""")))
    }

    @Test fun codexNeverGetsFieldsItRejects() {
        val sent = JSONObject(decline(AgentKind.Codex, "")).getJSONObject("hookSpecificOutput").getJSONObject("decision")
        assertEquals(setOf("behavior", "message"), sent.keys().asSequence().toSet())
        assertTrue(JSONObject(decline(AgentKind.Claude, "")).getJSONObject("hookSpecificOutput").getJSONObject("decision").getBoolean("interrupt"))
        assertFalse(JSONObject(decline(AgentKind.Claude, "Use bun")).getJSONObject("hookSpecificOutput").getJSONObject("decision").has("interrupt"))
    }

    @Test fun alwaysAllowIsOfferedOnlyWhenItCanBeExplained() {
        assertEquals("npm test:* in this project", ruleText(JSONObject("""{"type":"addRules","behavior":"allow","rules":[{"toolName":"Bash","ruleContent":"npm test:*"}],"destination":"localSettings"}""")))
        assertNull(ruleText(JSONObject("""{"type":"setMode","mode":"bypassPermissions","destination":"session"}""")))
        assertNull(ruleText(JSONObject("""{"type":"addRules","behavior":"allow","rules":[],"destination":"session"}""")))
        assertNull(ruleText(JSONObject("""{"type":"somethingNew","destination":"session"}""")))
    }

    @Test fun alertsOnlyDecidePlainRequests() {
        fun alert(tool: String, command: String, locked: Boolean = false, production: Boolean = false): String? {
            val payload = JSONObject().put("tool_name", tool).put("tool_input", JSONObject().put("command", command))
            val pane = AgentPane("42", "%1", "s", "/dev/pts/1", false, "/w", "", AgentKind.Claude)
            return alertFor(AgentSession(AgentKind.Claude, "h", "home", pane, AgentState.NeedsYou, "", "", 0, null, AgentAsk("42.1.7", "42.1", 0, payload), true), locked, production).askId
        }
        assertEquals("42.1.7", alert("Bash", "npm test"))
        assertNull(alert("Bash", "rm -rf /"))
        assertNull(alert("Bash", "npm test", locked = true))
        assertNull(alert("Bash", "npm test", production = true))
        assertNull(alert("AskUserQuestion", ""))
        assertNull(alert("Bash", "echo ok\nrm x"))
    }

    // Settings

    @Test fun hooksJoinAndLeaveWithoutTouchingOthers() {
        val before = """{
  "model": "opus",
  "url": "https://example.com/a",
  "hooks": {
    "Stop": [
      {
        "hooks": [
          {
            "type": "command",
            "command": "say done"
          }
        ]
      }
    ]
  }
}
"""
        val merged = AgentHelper.merge(AgentKind.Claude, before)
        assertTrue(AgentHelper.installed(AgentKind.Claude, merged))
        assertFalse(AgentHelper.installed(AgentKind.Claude, before))
        assertTrue("say done" in merged && "https://example.com/a" in merged)
        assertEquals(merged, AgentHelper.merge(AgentKind.Claude, merged))
        assertEquals(before, AgentHelper.remove(merged))
        assertEquals("{}\n", AgentHelper.remove(AgentHelper.merge(AgentKind.Codex, null)))
    }

    @Test fun settingsThatWouldLoseSomethingAreLeftAlone() {
        for (text in listOf("{\n// my note\n\"a\": 1}", "{\"a\": 1,}", "{'a': 1}", "{\"a\": 1", "[]", "{\"hooks\": []}", "{\"hooks\": {\"Stop\": {}}}"))
            assertTrue(text, runCatching { AgentHelper.merge(AgentKind.Claude, text) }.isFailure)
        assertTrue(AgentHelper.strictJson("{\"a\": \"// not a comment, }\", \"b\": -1.5e+3, \"c\": null}"))
    }

    // Git

    @Test fun readsStatusWithOddNames() {
        val z = "\u0000"
        val text = listOf("# branch.head main", "# branch.upstream origin/main", "# branch.ab +2 -1",
            "1 .M N... 100644 100644 100644 a a src/näme with space.kt", "1 A. N... 0 1 1 a a new.kt", "2 R. N... 1 1 1 a a R100 to.kt", "from.kt", "? -dash file", "u UU N... 1 1 1 1 a a a clash.kt", "").joinToString(z)
        val status = parseStatus("/w", text, parseNumstat("3\t1\tsrc/näme with space.kt$z-\t-\timage.png$z"), parseNumstat("5\t0\tnew.kt${z}2\t2\t${z}from.kt${z}to.kt$z"))
        assertEquals(listOf(2, 1), listOf(status.ahead, status.behind))
        val byPath = status.files.associateBy { it.path }
        assertEquals(3, byPath.getValue("src/näme with space.kt").added)
        assertEquals("from.kt", byPath.getValue("to.kt").from)
        assertEquals(2, byPath.getValue("to.kt").removed)
        assertEquals(ChangeArea.Untracked, byPath.getValue("-dash file").area)
        assertEquals('U', byPath.getValue("clash.kt").status)
    }

    @Test fun readsDiffsWithNumbersAndGaps() {
        val changes = parseDiff("diff --git a/x b/x\n--- a/x\n+++ b/x\n@@ -3,3 +3,3 @@ fun\n a\n-b\n+c\n@@ -40,2 +40,3 @@\n d\n+--- not a header\n\\ No newline at end of file\n")
        assertEquals(listOf('…', ' ', '-', '+', '…', ' ', '+'), changes.lines.map { it.kind })
        assertEquals("2", changes.lines[0].text)
        assertEquals("35", changes.lines[4].text)
        assertEquals(CodeLine('+', "--- not a header", null, 41), changes.lines.last())
        assertTrue(parseDiff("Binary files a/x and b/x differ").binary)
        assertTrue(parseDiff("").lines.isEmpty())
    }

    @Test fun everyPathIsQuoted() = runBlocking {
        val commands = mutableListOf<String>()
        val repo = GitRepo("/w/it's; rm -rf ~") { command, _ -> commands += command; ResultText("", 0) }
        val file = ChangedFile("a'\$(touch x)", ChangeArea.Unstaged, 'M')
        repo.stage("/w", file); repo.discard("/w", file); repo.unstage("/w", file.copy(area = ChangeArea.Staged)); repo.status()
        assertTrue(commands.take(3).all { "'a'\\''\$(touch x)'" in it })
        assertTrue("'/w/it'\\''s; rm -rf ~'" in commands.last())
        assertTrue(runCatching { repo.commitFiles("/w", "HEAD; ls") }.isFailure)
    }

    @Test fun marksOnlyTheChangedPart() {
        val lines = listOf(CodeLine('-', "val a = 1", 1, null), CodeLine('+', "val a = 2", null, 1), CodeLine('+', "extra", null, 2))
        assertEquals(mapOf(0 to 8..8, 1 to 8..8), changeMarks(lines))
    }

    @Test fun commentsQuoteTheChosenLines() {
        val lines = listOf(CodeLine(' ', "a", 1, 1), CodeLine('-', "b", 2, null), CodeLine('+', "c", null, 2))
        val quote = quoteLines(LinePick("k", "src/x.kt", 2, 0), lines)
        assertEquals("src/x.kt:1–2", quote.label)
        assertEquals("```\n  a\n- b\n+ c\n```", quote.text)
    }

    // Type bar, files, servers

    @Test fun mentionsStartAtAWord() {
        fun at(text: String) = mentionAt(TextFieldValue(text, TextRange(text.length)))
        assertEquals(4 to "src/a", at("see @src/a"))
        assertNull(at("mail me@example"))
        assertEquals(listOf("src/app.kt", "src/deep/map.kt"), matchFiles(listOf("readme.md", "src/deep/map.kt", "src/app.kt"), "ap"))
    }

    @Test fun treeShowsOpenFoldersInOrder() {
        val folders = mapOf("/w" to listOf(RemoteFile("src", true), RemoteFile(".git", true), RemoteFile("a.md", false)), "/w/src" to listOf(RemoteFile("b.kt", false)))
        assertEquals(listOf("/w/src" to 0, "/w/src/b.kt" to 1, "/w/a.md" to 0), treeRows("/w", folders, setOf("/w/src"), false).map { it.path to it.depth })
        assertEquals(3, treeRows("/w", folders, emptySet(), true).size)
    }

    @Test fun projectServersComeFirst() {
        val found = parseServers("S\t22\t\t\nS\t8080\tjava\t/opt\nS\t5173\tnode\t/w/site\nS\t5173\t\t\nnoise\nS\t9000\t\t", "/w")
        assertEquals(listOf(5173, 8080, 9000), found.map { it.port })
        assertEquals("node", found[0].program)
    }

    @Test fun readsTheModeFromTheScreen() {
        assertEquals("plan", modeOnScreen("text\n\n  ⏸ plan mode on (shift+tab to cycle)\n"))
        assertEquals("default", modeOnScreen("  ? for shortcuts"))
        assertNull(modeOnScreen("plan mode on\na\nb\nc\nd"))
    }

    @Test fun sessionTitlesPreferWhatTheAgentSays() {
        val host = Host(id = "h", label = "home", address = "a", username = "u")
        fun title(text: String) = parseSnapshot(listOf(pane(1, "pts/1", text), "A pts/1 claude")).let { describe(host, it.panes[0], it, true, null).title }
        assertEquals("Fix login", title("✳ Fix login"))
        assertEquals("web app", title("✳ Claude Code"))
        assertEquals("web app", title("dev@box: ~/web app"))
    }
}
