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
import kotlinx.coroutines.*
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
    @Test fun heldFollowUpsAreEditableUntilSent() {
        val queue = FollowUps()
        assertFalse(queue.save("   "))
        assertFalse(queue.save(" /fork"))
        assertFalse(queue.save("!pwd"))
        assertTrue(queue.save("Run tests"))
        assertTrue(queue.save("Run tests"))
        val (first, second) = queue.entries
        queue.moveUp(second)
        assertSame(second, queue.entries.first())
        assertTrue(queue.save("Run Android tests", second))
        assertFalse(queue.save("Stale change", second))
        assertTrue(queue.remove(first))
        assertEquals("Run Android tests", queue.entries.single().text)
    }

    @Test fun replyPathsAreProjectRelativeAndSkipCodeExamples() {
        val examples = listOf("Generated [report](docs/test%20results.md) and `src/App.kt`.",
            "[again](/project/src/App.kt#L9)", "![photo](media/proof.png)", "[remote](https://example.org/report.md)",
            "[outside](/project2/private.txt)", "[up](src/../../x.txt)", "[network](//other/path.txt)",
            "```sh", "cat `example.kt`", "```").joinToString("\n")
        assertEquals(listOf("/project/docs/test results.md", "/project/src/App.kt"), replyFiles(examples, "/project/"))
        assertTrue(replyFiles(examples, "").isEmpty())
    }

    @Test fun returnSummaryMatchesAcrossReaderRestarts() {
        val original = ChatItem.Prompt("old", "Run the tests")
        val mark = original.marker()!!
        val step = ChatItem.Step("a", StepKind.Edit, "Updated", "screen.kt", done = true)
        val items = listOf(original.copy(id = "another"), step, step.copy(id = "b"),
            step.copy(id = "c", target = "other.kt", failed = true), ChatItem.Reply("d", "Done"))
        assertEquals(CatchUp("a", "1 reply · 3 steps · 1 edited file · 1 failed"), catchUp(items, mark))
        assertNull(catchUp(items.drop(1), mark))
        assertNull(catchUp(items, items.last().marker()!!))
        assertNull(catchUp(items, ""))
    }

    @Test fun chatControlsUseTheAgentsOwnCommands() {
        assertEquals(listOf("model", "fork"), controls(AgentKind.Codex).map { it.name })
        assertEquals(listOf("model", "effort", "branch"), controls(AgentKind.Claude).map { it.name })
        for (kind in listOf(AgentKind.Claude, AgentKind.Codex, AgentKind.Pi, AgentKind.OpenCode)) {
            val commands = SlashCommand.builtIn(kind)
            for (option in controls(kind)) assertTrue(commands.single { it.name == option.name }.opensTerminal)
        }
    }

    private fun pane(id: Int, tty: String, title: String = "host", folder: String = "/home/dev/web app", command: String = "bash", mark: String = "", full: Int = 0) =
        "P//:42//:%$id//:web-$id//:/dev/$tty//:0//:$command//:box//:$mark//:$full//:$folder//:$title"

    @Test fun attachResetsScrollBeforeSelectingThePane() {
        val pane = parseSnapshot(listOf(pane(1, "pts/1", command = "claude"))).panes.single()
        val command = TmuxRuntime.bringUp(pane)
        assertTrue(command.startsWith(TmuxRuntime.unscroll(pane)))
        assertTrue(command.indexOf("-X cancel") in 1 until command.indexOf("select-window"))
        assertTrue(command.endsWith("select-pane -t '%1'"))
        assertEquals("", HerdrRuntime.bringUp(pane))
    }

    @Test fun projectStatusTakesOneRequestFromNestedFolder() = runBlocking {
        var calls = 0
        val repo = GitRepo("/a b/src") { command, _ ->
            calls++
            assertTrue(command.contains("rev-parse") && command.contains("status --porcelain"))
            ResultText("/a b\u0000# branch.head main\u0000? src/new.kt\u0000\n==shelly==\n\n==shelly==", 0)
        }
        val status = requireNotNull(repo.status())
        assertEquals("/a b", status.root)
        assertEquals("main", status.branch)
        assertEquals("src/new.kt", status.files.single().path)
        assertEquals(1, calls)
    }

    @Test fun largeProjectSuggestionsKeepStableRanking() {
        val files = List(10_000) { "pkg/dir$it/readme" } + listOf("pkg/a", "lib/PKG", "src/pkg", "pkg", "myPKG")
        assertEquals(listOf("pkg", "lib/PKG", "src/pkg", "myPKG", "pkg/a"), matchFiles(files, "pkg", 5))
        assertEquals(listOf("pkg", "myPKG", "pkg/a"), matchFiles(files, "", 3))
        assertTrue(matchFiles(files, "missing").isEmpty())
    }

    @Test fun briefWorkspaceSwitchReusesOnlyTheSameTranscript() = runBlocking {
        val subscription = TranscriptSubscription(this, 50)
        var starts = 0
        var stops = 0
        fun open(path: String) = launch(start = CoroutineStart.UNDISPATCHED) {
            subscription.watch(AgentKind.Claude, path) {
                starts++
                try { awaitCancellation() } finally { stops++ }
            }
        }
        val first = open("/one")
        first.cancelAndJoin()
        val again = open("/one")
        assertEquals(1, starts)
        val other = open("/two")
        again.join()
        assertEquals(2, starts)
        assertEquals(1, stops)
        other.cancelAndJoin()
        withTimeout(2_000) { while (stops != 2) delay(10) }
    }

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
        val vm = AgentsViewModel({ "" }, { error("offline") }, readNote = { notes[it].orEmpty() }, writeNote = { name, value -> notes[name] = value })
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

    private fun herdr(vararg panes: String, session: String = "default") = "H//:$session//:{\"id\":\"cli:pane:list\",\"result\":{\"panes\":[${panes.joinToString(",")}],\"type\":\"pane_list\"}}"
    private fun herdrPane(id: String, more: String = "", status: String = "unknown", agent: String? = null) =
        """{${agent?.let { "\"agent\":\"$it\"," }.orEmpty()}"agent_status":"$status","cwd":"/home/dev","foreground_cwd":"/home/dev/web app","pane_id":"$id","terminal_id":"term_${id.filter(Char::isLetterOrDigit)}",$more"workspace_id":"w1"}"""

    @Test fun readsAgentsInHerdr() {
        val own = AgentKind.own("own-1", "Mine", "mine")
        val all = parseSnapshot(listOf("W", herdr(herdrPane("w1:p1", """"terminal_title_stripped":"Fix //: \"it\"",""", "blocked", "claude"), herdrPane("w1:p2"), herdrPane("w1:p3", """"tokens":{"shelly_agent":"own-1"},"""),
            herdrPane("w1:p4", """"label":"My name",""", "sleeping", "devin"), herdrPane("w1:p5"), herdrPane("bad id")), herdr(herdrPane("w1:p1", agent = "codex", status = "done"), session = "work"), "H//:x//:{broken", "H//:y//:{}",
            "I//:default//:w1:p2//:pts/7//:bash", "I//:default//:w1:p3//:pts/8//:python3", "I//:default//:w1:p5//:pts/9//:aider", "A pts/9 python3 /usr/bin/aider", "X"), listOf(own))
        assertEquals(6, all.panes.size)
        assertFalse("Herdr is enough", all.tmuxMissing)
        fun pane(id: String, session: String = "default") = all.panes.first { it.pane == id && it.session == session }
        assertEquals(AgentKind.Claude to "Fix //: \"it\"", pane("w1:p1").let { it.kind to it.title })
        assertEquals(listOf(AgentState.NeedsYou, AgentState.Ended, AgentState.Open, AgentState.Open, AgentState.Open), (1..5).map { all.state(pane("w1:p$it")) })
        assertEquals(listOf(null, own, "Devin", "aider"), listOf(pane("w1:p2").kind, pane("w1:p3").kind, pane("w1:p4").kind?.label, pane("w1:p5").kind?.id))
        assertEquals(AgentState.Done, all.state(pane("w1:p1", "work")))
        assertEquals("herdr-work.w1:p1" to "herdr:work:term_w1p1", pane("w1:p1", "work").let { it.key to it.mux })
        assertEquals(HerdrRuntime, pane("w1:p2").runtime)
        val host = Host("h", "Oracle", "1.2.3.4", 22, "me")
        assertEquals("My name", describe(host, pane("w1:p4"), all, true, null).title)
        assertEquals("/home/dev/web app", pane("w1:p2").folder)
        assertTrue(parseSnapshot(listOf("Y", "X")).let { it.herdrOld && it.tmuxMissing })
    }

    @Test fun anAgentsOwnReportComesBeforeWhatHerdrSees() {
        fun state(status: String, vararg rows: String) = parseSnapshot(listOf(herdr(herdrPane("w1:p1", status = status, agent = "claude"))) + rows).let { it.state(it.panes[0]) }
        fun event(name: String) = "E\tclaude\t$name\therdr-default.w1:p1\t100\t{}"
        assertEquals(AgentState.Ready, state("idle"))
        assertEquals(AgentState.Working, state("working"))
        assertEquals(AgentState.Done, state("idle", event("Stop")))
        assertEquals(AgentState.NeedsYou, state("working", "Q\tclaude\tPermissionRequest\therdr-default.w1:p1\t120\therdr-default.w1:p1.9\t{\"tool_name\":\"Bash\"}"))
    }

    @Test fun herdrCommandsAreQuotedAndChecked() {
        val pane = AgentPane("herdr-default", "w1:p1", "default", "", false, "/w", "", AgentKind.Claude, terminal = "term_1")
        val text = HerdrRuntime.send(pane, "it's \$(rm x)", 0)
        assertTrue("agent prompt 'w1:p1' ${com.shelly.app.data.quote("it's \$(rm x)")}" in text)
        assertTrue("checks the terminal first", text.indexOf("term_1") < text.indexOf("agent prompt"))
        assertTrue("a menu that Herdr doesn't know", text.indexOf("exit 92") < text.indexOf("agent prompt"))
        assertTrue("' -x'" in HerdrRuntime.send(pane, "-x", 0))
        assertEquals(listOf("esc", "shift+tab", "enter", "up"), listOf("Escape", "BTab", "Enter", "Up").map(HerdrRuntime::key))
        assertEquals("herdr --session 'default' terminal attach 'term_1' --takeover", com.shelly.app.data.muxCommand(pane.mux))
        assertTrue(com.shelly.app.data.muxCommand("work").startsWith("tmux "))
        for (bad in listOf("herdr:a b:t", "herdr:a:t'x", "herdr:a", "a:b", "herdr:a:b:c")) { assertFalse(bad, com.shelly.app.data.validMux(bad)); assertTrue(runCatching { com.shelly.app.data.muxCommand(bad) }.isFailure) }
        assertEquals(listOf("Herdr", "Herdr work", "tmux work"), listOf("herdr:default:t", "herdr:work:t", "work").map { com.shelly.app.data.muxLabel(it) })
        assertTrue(nameFits(pane, "Sign-in, part 2") && !nameFits(pane, " ") && !nameFits(pane, "--clear"))
        assertFalse(nameFits(pane.copy(terminal = ""), "a.b"))
    }

    @Test fun aStoppedMessageIsFoundInHerdr() {
        val screen = listOf("> Write a story", "", "────", "❯ Write a story about", "  the sea.", "────", "  ? for shortcuts")
        assertEquals(28, HerdrRuntime.leftOver(screen, "Write a story about the sea."  + " "))
        assertEquals(0, HerdrRuntime.leftOver(screen, "Something else"))
        assertEquals(0, HerdrRuntime.leftOver(screen, "ok"))
    }

    @Test fun picksTheHerdrSessionThatRuns() {
        fun sessions(vararg all: Triple<String, Boolean, Boolean>) = """{"sessions":[${all.joinToString(",") { (name, default, running) -> """{"default":$default,"name":"$name","running":$running}""" }}]}"""
        assertEquals("default" to false, herdrSession(sessions(Triple("default", true, false))))
        assertEquals("work" to true, herdrSession(sessions(Triple("default", true, false), Triple("work", false, true))))
        assertEquals("default" to true, herdrSession(sessions(Triple("work", false, true), Triple("default", true, true))))
        assertNull(herdrSession("error: unknown command"))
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

    @Test fun whatIsInsertedInTheTerminalIsTypedThere() {
        val desk = AgentDesk("h", "42.1", AgentLink("h", kotlinx.coroutines.MainScope(), "") { error("offline") }, kotlinx.coroutines.MainScope())
        desk.insert("for the draft")
        desk.direct = true
        desk.insert("@src/a.kt ")
        desk.insert("said aloud")
        desk.quote(AgentDesk.Quote("a.kt:2", "x\ny"))
        assertEquals("for the draft", desk.draft.text)
        assertEquals(listOf("@src/a.kt ", "said aloud ", "a.kt:2\nx\ny\n"), desk.typing.toList())
        assertTrue(desk.quotes.isEmpty())
        // A file on its way to the terminal has nothing to do with a message in Chat.
        desk.uploads += Upload("a.png", typed = true)
        assertTrue(desk.canSend)
        assertEquals("for the draft", desk.message())
        desk.direct = false
        desk.quote(AgentDesk.Quote("a.kt:2", "x"))
        assertEquals(1, desk.quotes.size)
    }

    @Test fun typedTextCannotPressKeys() {
        assertEquals("a\nb\nc[201~\td", com.shelly.app.ui.terminal.typable("a\r\nb\rc\u001b[201~\td\u0003"))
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
        for (kind in listOf(AgentKind.Claude, AgentKind.Codex)) {
            val updated = AgentHelper.merge(kind, before)
            assertTrue(AgentHelper.persistent(updated))
            val legacy = updated.replace("PermissionRequest persistent", "PermissionRequest").replace("604800", "150")
            assertTrue(AgentHelper.installed(kind, legacy))
            assertFalse(AgentHelper.persistent(legacy))
            assertEquals(updated, AgentHelper.merge(kind, legacy))
        }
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

    private fun commits(vararg rows: String) = rows.map { it.split(' ').let { part -> Commit(part[0], "", 0, "", part.drop(1)) } }

    @Test fun historyLanesFollowBranches() {
        // One line of work stays in one lane.
        assertEquals(listOf(GraphRow(0, listOf(), listOf(0), listOf()), GraphRow(0, listOf(0), listOf(), listOf())), graphLanes(commits("b a", "a")))
        // A merge opens a lane that ends where its branch began.
        val merged = graphLanes(commits("m b s", "s a", "b a", "a"))
        assertEquals(GraphRow(0, listOf(), listOf(0, 1), listOf()), merged[0])
        assertEquals(GraphRow(1, listOf(1), listOf(1), listOf(0)), merged[1])
        assertEquals(GraphRow(0, listOf(0), listOf(0), listOf(1)), merged[2])
        assertEquals(GraphRow(0, listOf(0, 1), listOf(), listOf()), merged[3])
        // Two branches that merged each other, and three parents at once.
        val crossed = graphLanes(commits("x a b", "y b a", "b r", "a r", "r"))
        assertEquals(1, crossed.last().into.size.coerceAtMost(1))
        assertTrue(crossed.last().out.isEmpty())
        assertEquals(3, graphLanes(commits("o a b c", "a", "b", "c"))[0].width)
        // Every line that leaves a row arrives in the next.
        for (rows in listOf(merged, crossed)) rows.zipWithNext().forEach { (one, next) -> assertEquals((one.out + one.past).toSet(), (next.into + next.past).toSet()) }
        assertTrue(graphLanes(emptyList()).isEmpty())
    }

    @Test fun readsBranchesAndTheirDistance() {
        fun row(vararg part: String) = part.joinToString("\u001f")
        val all = parseBranches(listOf(row("refs/heads/main", "origin/main", "ahead 2, behind 12", "100", "", "Say: hi"), row("refs/heads/feat/a'b", "", "", "90", "", ""),
            row("refs/heads/old", "origin/gone", "gone", "80", "", "x"), row("refs/remotes/origin/HEAD", "", "", "100", "refs/remotes/origin/main", "y"),
            row("refs/remotes/origin/main", "", "", "100", "", "y"), row("refs/remotes/origin/fix/keys", "", "", "70", "", "Sync"), "", "garbage").joinToString("\n"))
        assertEquals(listOf("main", "feat/a'b", "old", "origin/main", "origin/fix/keys"), all.map { it.name })
        assertEquals(2 to 12, all[0].ahead to all[0].behind)
        assertEquals(0 to 0, all[2].ahead to all[2].behind)
        assertEquals(listOf("origin/fix/keys"), all.remoteOnly().map { it.name })
        assertEquals("refs/remotes/origin/fix/keys", all.last().ref)
    }

    @Test fun readsPullRequestsFromTheHost() = runBlocking {
        fun row(number: Int, from: String, checks: String, fork: Boolean = false) = """{"number":$number,"title":"T","from":"$from","to":"main","author":"a","url":"https://github.com/a/b/pull/$number","fork":$fork,"checks":$checks}"""
        val pulls = parsePulls(listOf(row(1, "main", """["SUCCESS"]""", true), row(2, "a", """["SKIPPED","SUCCESS"]"""), row(3, "b", """["IN_PROGRESS","SUCCESS"]"""), row(4, "c", """["FAILURE","IN_PROGRESS"]"""), row(5, "d", "[]"), "{broken").joinToString("\n"))
        assertEquals(listOf(Checks.Passed, Checks.Passed, Checks.Running, Checks.Failed, Checks.None), pulls.map { it.checks })
        // A fork's main isn't this project's.
        assertNull(pulls.of(Branch("main", false)))
        assertEquals(2, pulls.of(Branch("local-name", false, "origin/a"))?.number)
        suspend fun answer(exit: Int, text: String) = GitRepo("/w") { _, _ -> ResultText(text, exit) }.pullRequests("/w")
        assertTrue("Install" in answer(93, "").note!!)
        assertTrue("gh auth login" in answer(4, "To get started with GitHub CLI, please run:  gh auth login").note!!)
        assertEquals(PullRequests(), answer(1, "no git remotes found"))
        assertEquals("Couldn’t load pull requests.", answer(1, "timeout").note)
    }

    @Test fun projectBriefsMatchTheirFolders() = runBlocking {
        val folders = listOf("/w/it's", "/plain", "/w/b")
        assertTrue("'/w/it'\\''s'" in briefCommand(folders))
        val text = "\n==shelly-project==\n# branch.oid abc\n# branch.head rel/4\n# branch.upstream origin/rel/4\n# branch.ab +2 -1\n? new\n\n==shelly-project==\n\n==shelly-project==\n# branch.oid abc\n# branch.head main\n"
        assertEquals(mapOf("/w/it's" to ProjectBrief("rel/4", 2, 1, true), "/w/b" to ProjectBrief("main", 0, 0, false)), parseBriefs(folders, text))
        val commands = mutableListOf<String>()
        val repo = GitRepo("/w") { command, _ -> commands += command; ResultText("", 0) }
        repo.log("/w", Branch("a'b", true)); repo.pullRequests("/it's")
        assertTrue("'refs/remotes/a'\\''b' --" in commands[0])
        assertTrue("cd '/it'\\''s'" in commands[1])
    }

    @Test fun sidebarSortsAgentsAndPlacesShells() {
        fun agent(id: String, folder: String, state: AgentState, at: Long) = AgentSession(AgentKind.Claude, "h", "home", AgentPane("42", "%$id", "s", "", false, folder, "", AgentKind.Claude), state, id, "", at, null, null, true)
        val sessions = listOf(agent("1", "/w/api", AgentState.Done, 9), agent("2", "/w/web", AgentState.Working, 5), agent("3", "/w/web", AgentState.NeedsYou, 1), agent("4", "/w/web", AgentState.Working, 7), agent("5", "/w/web", AgentState.Ready, 9))
        val shells = listOf(SidebarShell("a", "h", "/w/web/src", "tests"), SidebarShell("b", "h", "", "zsh"), SidebarShell("c", "h", "/w/website", "zsh"), SidebarShell("d", "k", "/w/web", "other"))
        val groups = sidebarGroups(sessions, shells, { it.title == "5" }) { "host-$it" }
        assertEquals(listOf("api", "web", "host-h", "host-k"), groups.map { it.name })
        assertEquals(listOf("5", "3", "4", "2"), groups[1].agents.map { it.title })
        assertEquals(listOf(listOf(), listOf("a"), listOf("b", "c"), listOf("d")), groups.map { g -> g.shells.map { it.id } })
    }

    @Test fun pinsAreSaved() {
        val notes = mutableMapOf<String, String>()
        fun vm() = AgentsViewModel({ "" }, { error("offline") }, readNote = { notes[it].orEmpty() }, writeNote = { name, value -> notes[name] = value })
        val session = AgentSession(AgentKind.Claude, "h", "home", AgentPane("42", "%1", "s", "", false, "/w", "", AgentKind.Claude), AgentState.Done, "", "", 0, null, null, true)
        vm().pin(session)
        val next = vm()
        assertTrue(next.pinned(session))
        next.pin(session)
        assertFalse(vm().pinned(session))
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
