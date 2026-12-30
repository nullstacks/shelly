package com.shelly.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shelly.app.data.agents.*
import com.shelly.app.ui.agents.*
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.design.ShellyFloatingTabs
import com.shelly.app.ui.theme.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AgentDesignTest {
    @Test fun markdownReportSwitchesBetweenPreviewAndSource() {
        com.shelly.app.di.ServiceLocator.initialize(compose.activity)
        val file = com.shelly.app.data.RemoteFile("report.md", false)
        val sample = com.shelly.app.data.FileSample("# Results\n\nBuild passed".toByteArray(), false)
        val state = com.shelly.app.ui.sftp.FilePreviewState(
            com.shelly.app.ui.sftp.SftpLocation("h", "/project"), file,
            com.shelly.app.ui.sftp.decodeText(sample, file.name))
        show("Dim") {
            com.shelly.app.ui.sftp.FilePreviewScreen(state, {}, {}, { _, _ -> }, {}, null, {}, {})
        }
        compose.onNodeWithContentDescription("Switch to terminal").assertDoesNotExist()
        compose.onNodeWithContentDescription("File actions").performClick()
        compose.onNodeWithText("Preview Markdown").performClick()
        compose.onNodeWithText("Results", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("File actions").performClick()
        compose.onNodeWithText("Show source").performClick()
        compose.onNodeWithText("# Results", substring = true).assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w320dp-h740dp-xhdpi") fun heldMessageControlsFitLargeText() {
        val session = session("1", "Build", AgentState.Ready, AgentKind.Codex)
        val desk = vm().desk("h", "42.1")
        desk.draft = androidx.compose.ui.text.input.TextFieldValue("Run tests")
        show("Dim", 1.3f) { ChatControls(desk, session, {}, {}) }
        compose.onNodeWithText("Hold current draft").performClick()
        compose.onNodeWithText("Run tests").assertIsDisplayed()
        compose.onNodeWithText("Run tests").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Run unit tests")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Run unit tests").assertIsDisplayed()
        compose.onNodeWithText("Fork conversation").performScrollTo().performClick()
        compose.onNodeWithText("Create fork").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Follow-up actions").performScrollTo().performClick()
        compose.onNodeWithText("Remove follow-up").performClick()
        compose.runOnIdle { assertTrue(desk.followUps.entries.isEmpty()); assertTrue(desk.draft.text.isEmpty()) }
    }

    @Test fun queueMenuMovesOnlyTheChosenMessage() {
        val desk = vm().desk("h", "42.1")
        desk.followUps.save("Review changes")
        desk.followUps.save("Run tests")
        val session = session("1", "Build", AgentState.Working, AgentKind.Codex)
        show("Light") { ChatControls(desk, session, {}, {}) }
        compose.onAllNodesWithContentDescription("Follow-up actions")[1].performClick()
        compose.onNodeWithText("Move up").performClick()
        compose.runOnIdle { assertEquals(listOf("Run tests", "Review changes"), desk.followUps.entries.map { it.text }) }
        compose.onAllNodesWithContentDescription("Follow-up actions")[0].performClick()
        compose.onNodeWithText("Edit follow-up").performClick()
        compose.onNode(hasSetTextAction()).assertTextContains("Run tests")
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(2, desk.followUps.entries.size) }
    }

    @Test fun replyFileOpensOnlyWhenTapped() {
        var opened: String? = null
        show("Light") { Column { ReplyFiles("[Report](docs/check.md)", "/work") { opened = it } } }
        compose.onNodeWithText("check.md", useUnmergedTree = true).assertIsDisplayed()
        assertNull(opened)
        compose.onNodeWithText("check.md").performClick()
        assertEquals("/work/docs/check.md", opened)
    }

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @org.junit.After fun releaseRepository() {
        com.shelly.app.di.ServiceLocator::class.java.getDeclaredField("repo").apply { isAccessible = true }.set(null, null)
    }
    private val now = System.currentTimeMillis() / 1000
    private fun vm() = AgentsViewModel({ "" }, { error("offline") }, readNote = { "" }, writeNote = { _, _ -> })

    private fun session(id: String, title: String, state: AgentState, kind: AgentKind = AgentKind.Claude, folder: String = "/w/moshi", ask: JSONObject? = null, activity: String = "", age: Long = 200, model: String? = null) =
        AgentSession(kind, "h", "studio", AgentPane("42", "%$id", "s$id", "", false, folder, "", kind), state, title, activity, now - age, null, ask?.let { AgentAsk("42.$id.7", "42.$id", 0, it) }, true, model)
    private fun bash(command: String) = JSONObject().put("tool_name", "Bash").put("tool_input", JSONObject().put("command", command).put("description", "Bash wants to run the test suite in watch mode"))

    private fun show(look: String, scale: Float = 1f, content: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
            ShellyTheme("Mint", look) { androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = ShellColors.Ink) { content() } }
        }
    }

    private fun capture(name: String) {
        val folder = System.getenv("SHELLY_SCREENSHOTS") ?: return
        val bitmap = compose.runOnIdle { compose.activity.window.decorView.let { v ->
            android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
        } }
        java.io.File(folder, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun cards(name: String, look: String, scale: Float = 1f) {
        // Without saved hosts every host counts as production.
        com.shelly.app.di.ServiceLocator.initialize(compose.activity)
        val opened = mutableListOf<String>()
        val vm = vm()
        val list = listOf(
            session("1", "Tests", AgentState.NeedsYou, ask = bash("bun test --watch"), activity = "Run bun test --watch", age = 12, model = "claude-opus-5-5"),
            session("2", "Refactor the session engine", AgentState.Working, AgentKind.Codex, "/w/app-ios", activity = "Split the parser from the view", model = "gpt-5.5"),
            session("3", "Clean", AgentState.NeedsYou, ask = bash("rm -rf /"), activity = "Run rm -rf /"),
            session("4", "Trim KV writes", AgentState.Done, AgentKind.OpenCode, "/w/api", age = 1500))
        show(look, scale) {
            LazyColumn(Modifier.padding(PageGutter), verticalArrangement = Arrangement.spacedBy(ListGap)) {
                items(list.size) { AgentCard(vm, list[it], { opened += list[it].title }, {}) }
            }
        }
        compose.onNodeWithText("bun test --watch").assertIsDisplayed()
        compose.onNodeWithText("Tests").assertIsDisplayed()
        compose.onAllNodesWithText("tmux", useUnmergedTree = true).onFirst().assertExists()
        capture(name)
        if (scale > 1f) return
        // Only the plain request can be answered here.
        compose.onAllNodesWithText("Approve").assertCountEquals(1)
        compose.onAllNodesWithText("Deny").assertCountEquals(1)
        compose.onNodeWithText("Review").performClick()
        compose.runOnIdle { assertEquals(listOf("Clean"), opened) }
        compose.onNodeWithText("Refactor the session engine").performTouchInput { longClick() }
        compose.onNodeWithText("Pin").performClick()
        compose.runOnIdle { assertTrue(vm.pinned(list[1])) }
        compose.onNodeWithContentDescription("Pinned", useUnmergedTree = true).assertExists()
    }
    @Test fun cardsDark() = cards("agent-cards-dark", "Dark")
    @Test fun cardsLight() = cards("agent-cards-light", "Light")
    @Test @Config(qualifiers = "w320dp-h740dp-xhdpi") fun cardsNarrowLargeText() = cards("agent-cards-narrow", "Dim", 1.3f)

    private fun sidebar(name: String, look: String, scale: Float = 1f) {
        val vm = vm()
        val sessions = listOf(session("1", "Build the sidebar preview", AgentState.Working), session("2", "Review the settings diff", AgentState.NeedsYou, AgentKind.Codex, age = 5),
            session("3", "Trim KV writes", AgentState.Done, AgentKind.OpenCode, "/w/api", age = 1500))
        val shells = listOf(SidebarShell("a", "h", "/w/moshi", "tests"), SidebarShell("b", "h", "", "zsh"))
        val opened = mutableListOf<String>()
        vm.showBriefs("h", mapOf("/w/moshi" to ProjectBrief("rel/4.0.0", 2, 0, true), "/w/api" to ProjectBrief("main", 0, 0, false)))
        show(look, scale) { Box(Modifier.width(300.dp)) { SidebarList(vm, sessions, shells, "h/42.1", { opened += it.title }, { opened += it }, {}) } }
        compose.onNodeWithText("Workspaces").assertIsDisplayed()
        compose.onNodeWithText("Build the sidebar preview").assertIsSelected()
        compose.onNodeWithText("rel/4.0.0", useUnmergedTree = true).assertExists()
        capture(name)
        compose.onNodeWithText("tests").performClick()
        compose.onNodeWithText("Trim KV writes").performClick()
        compose.runOnIdle { assertEquals(listOf("a", "Trim KV writes"), opened) }
        compose.onNodeWithText("moshi", substring = true).performClick()
        compose.onNodeWithText("tests").assertDoesNotExist()
        compose.onNodeWithText("Trim KV writes").assertExists()
        // A search looks inside closed projects too.
        compose.onNode(hasSetTextAction()).performTextInput("settings")
        compose.onNodeWithText("Review the settings diff").assertExists()
        compose.onNodeWithText("Trim KV writes").assertDoesNotExist()
    }
    @Test fun sidebarDark() = sidebar("agent-sidebar-dark", "Dark")
    @Test fun sidebarLight() = sidebar("agent-sidebar-light", "Light")
    @Test @Config(qualifiers = "w320dp-h740dp-xhdpi") fun sidebarLargeText() = sidebar("agent-sidebar-large", "Dim", 1.3f)

    private val pages = listOf(ShellIcons.FileTree to "Files", ShellIcons.FileDiff to "Changes", ShellIcons.History to "History", ShellIcons.GitBranch to "Branches")

    private fun panel(look: String, start: Int, scale: Float = 1f, content: @Composable () -> Unit): () -> Int {
        var page by mutableIntStateOf(start)
        show(look, scale) {
            Box(Modifier.background(ShellColors.Surface).fillMaxSize()) {
                content()
                ShellyFloatingTabs(pages, page, Modifier.align(Alignment.BottomCenter).padding(PageGutter)) { page = it }
            }
        }
        return { page }
    }

    private fun history(name: String, look: String, scale: Float = 1f) {
        val chosen = mutableListOf<String>()
        fun commit(id: String, subject: String, age: Long, vararg parents: String) = Commit(id.repeat(7), "Sam", now - age * 60, subject, parents.map { it.repeat(7) })
        val commits = listOf(commit("a", "Preview Chat View in its settings", 35, "b"), commit("b", "Keep the sidebar preview a fixed height", 50, "c"), commit("c", "Merge branch 'feat/code-panel'", 180, "e", "d"),
            commit("d", "Show Files as an expandable tree", 240, "1"), commit("e", "Preview the sidebar in Sidebar settings", 300, "f"), commit("f", "Note 4.0.0 changes in What's New", 420, "1"),
            commit("1", "Mute the usage card's runs-out line", 1500, "2"), commit("2", "Reorganize settings around Agents", 2900))
        val page = panel(look, 2, scale) { LazyColumn { historyRows(commits, true, { chosen += "changes" }) { chosen += it.id } } }
        compose.onNodeWithText("Uncommitted changes").performClick()
        compose.onNodeWithContentDescription("Show Files as an expandable tree, by Sam, 4h, ddddddd").performClick()
        compose.runOnIdle { assertEquals(listOf("changes", "ddddddd"), chosen) }
        capture(name)
        compose.onNodeWithContentDescription("History").assertHeightIsAtLeast(22.dp)
        compose.onNodeWithContentDescription("Branches").performClick()
        compose.runOnIdle { assertEquals(3, page()) }
    }
    @Test fun historyDark() = history("agent-history-dark", "Dark")
    @Test fun historyLight() = history("agent-history-light", "Light")
    @Test @Config(qualifiers = "w320dp-h740dp-xhdpi") fun historyLargeText() = history("agent-history-large", "Dim", 1.3f)

    private fun branches(name: String, look: String, scale: Float = 1f, pulls: PullRequests?) {
        val shown = mutableListOf<String>()
        val all = listOf(Branch("feat/discover", false, "origin/feat/discover", 5, 1, now, "Build Discover preview"), Branch("rel/4.0.0", false, "origin/rel/4.0.0", 2, 0, now, "Preview Chat View in its settings"),
            Branch("main", false, "origin/main", 0, 12, now, "Show when usage runs out on the usage card"), Branch("origin/main", true), Branch("origin/fix/keys", true, at = now - 6 * 86_400, subject = "Sync SSH keys by fingerprint"))
        panel(look, 3, scale) { BranchList(all, "rel/4.0.0", pulls) { shown += it.ref } }
        compose.onNodeWithContentDescription("Current branch", useUnmergedTree = true).assertExists()
        capture(name)
        compose.onNodeWithText("rel/4.0.0").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("origin/fix/keys"))
        compose.onNodeWithText("origin/fix/keys").performClick()
        compose.runOnIdle { assertEquals(listOf("refs/heads/rel/4.0.0", "refs/remotes/origin/fix/keys"), shown) }
        compose.onNodeWithText("origin/main").assertDoesNotExist()
        if (pulls?.note != null) { compose.onNode(hasScrollAction()).performScrollToNode(hasText(pulls.note!!)); compose.onNodeWithText("Pull requests").assertDoesNotExist() }
    }
    private val open = PullRequests(listOf(PullRequest(612, "Release", "rel/4.0.0", "main", "sam", "https://github.com/a/b/pull/612", false, Checks.Passed),
        PullRequest(618, "Discover", "feat/discover", "main", "sam", "https://github.com/a/b/pull/618", false, Checks.Running),
        PullRequest(605, "Fix Korean IME underline in the composer", "ime-underline", "main", "contributor", "https://github.com/a/b/pull/605", true, Checks.Failed)))
    @Test fun branchesDark() = branches("agent-branches-dark", "Dark", pulls = open)
    @Test fun branchesLight() = branches("agent-branches-light", "Light", pulls = open)
    @Test @Config(qualifiers = "w320dp-h740dp-xhdpi") fun branchesLargeText() = branches("agent-branches-large", "Dim", 1.3f, open)
    @Test fun branchesWithoutGitHub() = branches("agent-branches-plain", "Dark", pulls = PullRequests(note = "Install GitHub’s gh tool on this host to see pull requests here."))

    /** The arrow in a panel lines up with the panel's close button above it. */
    @Test fun commitBackIsPlainInThePanel() {
        var back = 0
        val vm = vm()
        show("Dim") {
            Column(Modifier.background(ShellColors.Surface)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    com.shelly.app.ui.design.ShellyIconButton({}) { com.shelly.app.ui.components.ShellIcon(ShellIcons.Close, "Close project") }
                    androidx.compose.material3.Text("new-project")
                }
                CommitPage(vm.desk("h", "42.1"), GitStatus("/w/moshi", "main", null, 0, 0, emptyList()), Commit("9be82d0", "Sam", now, "Add project README", emptyList()), {}, null) { back++ }
            }
        }
        capture("agent-commit")
        val close = compose.onNodeWithContentDescription("Close project", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val arrow = compose.onNodeWithContentDescription("Back", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(close.left.value, arrow.left.value, .5f)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, back)
    }

    @Test fun previewButtonsFloatOverThePage() {
        val done = mutableListOf<String>()
        var back by mutableStateOf(false)
        show("Light") {
            Box(Modifier.fillMaxSize().background(Color(0xFFF5F5F2))) {
                PreviewButtons(back, true, { done += "back" }, { done += "add" }, { done += "reload" }, { done += "browser" }, { done += "copy" }, { done += "close" }, Modifier.align(Alignment.BottomCenter))
            }
        }
        capture("agent-preview")
        compose.onNode(hasClickAction() and hasAnyDescendant(hasContentDescription("Back")) or hasContentDescription("Back")).assertIsNotEnabled()
        compose.runOnIdle { back = true }
        for (label in listOf("Back", "Add to chat", "Reload", "Open in browser", "Close preview")) compose.onNodeWithContentDescription(label).performClick()
        compose.onNodeWithContentDescription("Open in browser").performTouchInput { longClick() }
        compose.onNodeWithText("Copy address").performClick()
        compose.runOnIdle { assertEquals(listOf("back", "add", "reload", "browser", "close", "copy"), done) }
    }
}
