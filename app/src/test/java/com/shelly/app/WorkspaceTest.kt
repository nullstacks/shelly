package com.shelly.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import com.shelly.app.data.*
import com.shelly.app.ui.sftp.FileSessions
import com.shelly.app.ui.ai.*
import com.shelly.app.ui.navigation.DockScaffold
import kotlinx.coroutines.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.shelly.app.data.Host
import com.shelly.app.data.LocalShellStore
import com.shelly.app.data.OsType
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.connections.ConnectionsScreen
import com.shelly.app.ui.navigation.AppNav
import com.shelly.app.ui.navigation.Tab
import com.shelly.app.ui.terminal.TerminalStatus
import com.shelly.app.ui.terminal.AssistantSheet
import com.shelly.app.ui.terminal.TerminalTab
import com.shelly.app.ui.theme.ShellyTheme
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorkspaceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    // Robolectric replaces the application and preferences between tests, but Kotlin objects survive.
    @After fun releaseRepository() {
        ServiceLocator::class.java.getDeclaredField("repo").apply { isAccessible = true }.set(null, null)
    }

    private fun launchApp() {
        ServiceLocator.initialize(compose.activity)
        compose.setContent {
            val settings by ServiceLocator.repo.settings.collectAsState()
            ShellyTheme(settings.accent, settings.appearance) { AppNav {} }
        }
    }

    @Test fun appearanceFollowsUserAndPreservesTerminalColors() {
        val store = LocalShellStore(compose.activity)
        val original = store.settings()
        launchApp()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("System").assertIsSelected()
        compose.onNodeWithContentDescription("Wallpaper").assertIsSelected()
        compose.onNodeWithText("Dark").performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Violet").performClick().assertIsSelected()
        assertEquals(original.copy(appearance = "Dark", accent = "Violet"), store.settings())
        capture("settings-dark")
        compose.onNodeWithText("Library").performClick()
        capture("library-dark")
        compose.onNodeWithText("Home").performClick()
        capture("welcome-dark")
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Light").performClick().assertIsSelected()
        assertEquals(original.copy(appearance = "Light", accent = "Violet"), store.settings())
    }

    @Test fun previousSettingsKeepTheirAppearance() {
        val store = LocalShellStore(compose.activity)
        store.prefs.edit().putString("settings", """{"accent":"Mint","fontSize":18}""").commit()
        assertEquals("Dark", store.settings().appearance)
        assertEquals("Mint", store.settings().accent)
        assertEquals(18f, store.settings().fontSize)
    }

    @Test fun accentContrastOnBothThemes() {
        for (dark in listOf(true, false)) {
            for (accent in com.shelly.app.ui.theme.AppAccent.entries) {
                val p = com.shelly.app.ui.theme.ShellPalette(dark, accent)
                for (fg in listOf(p.Accent, p.TextHi, p.TextLo, p.Online, p.Sky, p.Amber, p.Danger)) {
                    for (bg in listOf(p.Ink, p.Surface)) {
                        val ratio = androidx.core.graphics.ColorUtils.calculateContrast(fg.toArgb(), bg.toArgb())
                        assertTrue("Contrast $ratio for $accent with dark=$dark", ratio >= 4.5)
                    }
                }
            }
        }
    }

    @Test @Config(qualifiers = "w320dp-h740dp-xhdpi")
    fun accessibilityScaleKeepsEveryDestinationAvailable() {
        ServiceLocator.initialize(compose.activity)
        compose.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f)
            ) {
                ShellyTheme { AppNav {} }
            }
        }
        for (label in listOf("Home", "Sessions", "Monitor", "Library", "Settings")) {
            compose.onNode(hasText(label) and hasClickAction()).assertIsDisplayed()
        }
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Appearance").assertIsDisplayed()
        capture("large-type")
    }

    @Test fun allWorkspaceSymbolsLoad() {
        val symbols = com.shelly.app.ui.components.ShellIcons
        val getters = symbols.javaClass.declaredMethods.filter {
            it.parameterCount == 0 && it.returnType == androidx.compose.ui.graphics.vector.ImageVector::class.java
        }
        assertTrue(getters.size >= 80)
        for (getter in getters) {
            val icon = getter.invoke(symbols) as androidx.compose.ui.graphics.vector.ImageVector
            assertTrue(icon.name, icon.root.size > 0)
        }
    }

    @Test fun newTools(){
        launchApp()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Automation").performScrollTo().performClick()
        compose.onNodeWithText("Disk usage").performClick()
        compose.onNodeWithText("Command library").assertExists()
        capture("automation")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Access & tunnels").performScrollTo().performClick()
        compose.onNodeWithText("OpenSSH config").assertExists()
        capture("access")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Backup & restore").performScrollTo().performClick()
        compose.onNodeWithText("Encrypted archive").assertExists()
        capture("backup")
    }
    @Test fun automationReviewAndCancel() {
        LocalShellStore(compose.activity).saveHosts(listOf(Host("one","Build server","build.test",username="dev")))
        launchApp()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Automation").performScrollTo().performClick()
        compose.onNodeWithText("Disk usage").performClick()
        compose.onNodeWithText("Directory size").performClick()
        compose.onNodeWithText("Step 2").assertIsSelected()
        compose.onNodeWithText("folder path").performScrollTo().performTextInput("/tmp/app logs")
        compose.onNodeWithText("$ du -sh -- '/tmp/app logs'").assertExists()
        compose.onNodeWithText("Step 1").performScrollTo().performClick()
        compose.onNodeWithText("Ungrouped").performScrollTo().performClick()
        compose.onNodeWithText("Targets · 1").assertExists()
        compose.onNodeWithText("Review step 1").performScrollTo().performClick()
        compose.onNodeWithText("dev@build.test:22\n\ndf -h").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Review step 1").assertExists()
    }

    @Test fun healthSummary() {
        val sample = "Mem: 4096 1024 100 0 0 3072\n/dev/vda 50G 20G 30G 40% /"
        val metrics=com.shelly.app.ui.navigation.resources(sample)
        assertEquals(listOf(25,40),metrics.map{it.percent})
        assertTrue(com.shelly.app.ui.navigation.resources("Mem: 0 -1").isEmpty())
        compose.setContent {
            ShellyTheme {
                com.shelly.app.ui.navigation.Page("Monitor") {
                    com.shelly.app.ui.navigation.HostSelector(listOf(),null){}
                    com.shelly.app.ui.navigation.Overview(sample,List(60){i->(25+14*kotlin.math.sin(i.toDouble()/3)+i%8*4).toFloat()})
                }
            }
        }
        compose.onNodeWithText("40%").assertIsDisplayed()
        capture("health-summary")
    }

    @Test fun openTwoShellsAndReturn() {
        filesFixture()
        launchApp()
        compose.onNodeWithText("Dev box").performClick()
        compose.onNodeWithContentDescription("New terminal tab").performClick()
        // The active tab and the picker share the host label. Only the picker lists the endpoint.
        compose.onNode(hasText("Dev box") and hasText("root@dev.test:22")).performClick()
        compose.onNodeWithText("Dev box #2").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Sessions").performClick()
        compose.onAllNodesWithContentDescription("Session options").assertCountEquals(2)
        capture("two-shells")
    }

    @Test fun sections(){
        launchApp()
        compose.onNodeWithText("Sessions").performClick()
        compose.onNodeWithText("Auto reconnect").assertExists()
        capture("sessions")
        compose.onNodeWithText("Monitor").performClick()
        compose.onNodeWithText("Monitor a server").assertExists()
        capture("monitor")
    }
    @Test fun navigateAndPersistAccent() {
        launchApp()
        compose.onNodeWithText("Quick connect").assertIsDisplayed()
        capture("welcome")
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Known hosts").assertIsDisplayed()
        capture("library")
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithContentDescription("Mint").performClick().assertIsSelected()
        assertEquals("Mint", LocalShellStore(compose.activity).settings().accent)
        capture("settings")
    }

    @Test @Config(qualifiers = "w840dp-h680dp-land-xhdpi")
    fun tabletRailSwitchesSections() {
        launchApp()
        capture("tablet")
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("SSH keys").assertIsDisplayed()
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Quick connect").assertIsDisplayed()
    }

    @Test fun setupKeepsHostDraftAcrossKeyManagement() {
        launchApp()
        compose.onNode(hasSetTextAction()).performTextInput("ssh alex@box.test -p 2222")
        compose.onNodeWithContentDescription("Set up host").performClick()
        compose.onNodeWithText("2222").assertExists()
        compose.onNodeWithText("Add an SSH key").performScrollTo().performClick()
        compose.onNodeWithText("Add key").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("alex").assertExists()
        compose.onNodeWithText("2222").assertExists()
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun narrowScreenShowsFiltersAndSearchMatchesGroup() {
        LocalShellStore(compose.activity).saveHosts(listOf(
            Host("host1", "Database", "db.test", group = "Staging", favorite = true, tags = listOf("postgres")),
            Host("host2", "Home lab", "pi.test", group = "Personal"),
        ))
        launchApp()
        capture("narrow")
        compose.onNodeWithText("Hosts").performClick()
        capture("hosts")
        compose.onNodeWithText("Pinned", substring = true).performClick()
        compose.onNodeWithText("Database").assertIsDisplayed()
        compose.onNodeWithText("Home lab").assertDoesNotExist()
        compose.onNodeWithContentDescription("Search hosts").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("staging")
        compose.onNodeWithText("Database").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("postgres")
        compose.onNodeWithText("Database").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("personal")
        compose.onNodeWithText("Show all hosts").performClick()
        compose.onNodeWithText("Home lab").assertIsDisplayed()
    }

    @Test fun invalidTargetStaysOnConnections() {
        launchApp()
        compose.onNode(hasSetTextAction()).performTextInput("ssh user@box -p 70000")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.onNodeWithText("Enter user@host", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Clear connection input").performClick()
        compose.onNodeWithText("Quick connect").assertIsDisplayed()
    }

    @Test fun hostActionsAndDisconnectConfirmation() {
        val hosts = listOf(
            Host("1", "Dev box", "dev.example.org", username = "alex", online = true),
            Host("2", "Production", "192.0.2.16", username = "deploy", favorite = true, os = OsType.UBUNTU),
            Host("3", "Home lab", "pi.local", username = "pi", os = OsType.RASPI, lastConnected = "Today"),
        )
        val tab = TerminalTab("1").apply { status(TerminalStatus(connected = true, connecting = false)) }
        var opened: String? = null
        var files: String? = null
        var closed: String? = null
        compose.setContent {
            ShellyTheme {
                DockScaffold(Tab.Connections, 1, false, {}) {
                    Box(Modifier.weight(1f)) {
                        ConnectionsScreen(hosts, listOf(tab), { opened = it }, { closed = it }, {}, { files = it },
                            {}, {}, {}, {}, { _, _ -> })
                    }
                }
            }
        }
        capture("connections")
        compose.onNode(hasSetTextAction()).performTextInput("Production")
        compose.onNodeWithText("Saved matches").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performImeAction()
        assertEquals("2", opened)
        compose.onNodeWithText("Open sessions").assertIsDisplayed()
        compose.onNodeWithContentDescription("Options for Production").performClick()
        compose.onNodeWithText("Browse files").performClick()
        assertEquals("2", files)
        compose.onNodeWithContentDescription("Close session for Dev box").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(null, closed)
        compose.onNodeWithContentDescription("Close session for Dev box").performClick()
        compose.onNodeWithText("Disconnect").performClick()
        assertEquals("1", closed)
    }

    @Test fun assistantSetupDiscoveryAndChat() {
        MockWebServer().use { server ->
            launchApp()
            compose.onNodeWithText("Library").performClick()
            compose.onNodeWithText("AI Assistant").assertDoesNotExist()
            compose.onNodeWithText("Settings").performClick()
            compose.onNodeWithText("AI Assistant").performClick()
            compose.onNodeWithText("Enable AI Assistant").performClick()
            compose.onNodeWithText("API base URL").performTextReplacement(server.url("/v1").toString())
            server.enqueue(MockResponse().setBody("""{"data":[{"id":"shelly-test"},{"id":"second"}]}"""))
            compose.onNodeWithText("Fetch models").performScrollTo().performClick()
            awaitText("shelly-test")
            compose.onNodeWithText("shelly-test").performClick()
            assertEquals("/v1/models", server.takeRequest().path)
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"OK"}}]}"""))
            compose.onNodeWithText("Test connection").performScrollTo().performClick()
            awaitText("Connected to shelly-test")
            assertEquals("/v1/chat/completions", server.takeRequest().path)
            compose.onNodeWithText("Save").performClick()
            compose.onNodeWithText("Library").performClick()
            compose.onNodeWithText("AI Assistant").performClick()
            compose.onNodeWithText("How can I help?").assertIsDisplayed()
            capture("assistant")
            val answer = "Use **pwd** to print your working directory.\n```sh\npwd\n```"
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":${JSONObject.quote(answer)}}}]}"""))
            compose.onNode(hasSetTextAction()).performTextInput("Which directory am I in?")
            compose.onNodeWithContentDescription("Send question").performClick()
            awaitText("pwd")
            compose.onNodeWithContentDescription("Copy code").assertExists()
            compose.onNodeWithText("Insert").assertDoesNotExist()
            val body = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("shelly-test", body.getString("model"))
            assertEquals(2, body.getJSONArray("messages").length())
            capture("answer")
            compose.onNodeWithText("Clear chat").performClick()
            compose.onNodeWithText("Clear").performClick()
            compose.onNodeWithText("How can I help?").assertExists()
            compose.onNodeWithContentDescription("Assistant settings").performClick()
            compose.onNodeWithText("Enable AI Assistant").performClick()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.waitForIdle()
            compose.onNodeWithText("AI Assistant").assertDoesNotExist()
            assertEquals(3, server.requestCount)
        }
    }

    private fun awaitText(text: String) {
        compose.waitUntil(15000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    @Test fun settingsAndDockRemainAccessible() {
        LocalShellStore(compose.activity).saveAi(AiConfig(enabled = true, model = "gpt-4o-mini"), null)
        launchApp()
        compose.onNodeWithText("Settings").performClick()
        // Scrolling content extends under the pill and the final card can clear it.
        val dock = compose.onNode(hasText("Settings") and hasClickAction()).getUnclippedBoundsInRoot()
        val list = compose.onNode(hasScrollToIndexAction()).getUnclippedBoundsInRoot()
        assertTrue(list.bottom > dock.top)
        compose.onNodeWithText("AI Assistant").performClick()
        compose.onNodeWithText("Test connection").assertIsDisplayed()
        capture("provider")
        // Scroll to the actual end. performScrollTo stops at the edge of the full viewport.
        compose.onRoot().performTouchInput { swipeUp(startY = height * .82f, endY = height * .12f) }
        compose.onNodeWithText("Clear conversations").assertIsDisplayed()
        capture("bottom")
        assertTrue(compose.onNodeWithText("Clear conversations").getUnclippedBoundsInRoot().bottom <= dock.top)
    }

    @Test fun attachmentsNeedReviewAndCommandsNeedConfirmation() {
        val chat = Conversation(CoroutineScope(Dispatchers.Main.immediate)) { messages, receive ->
            assertTrue(messages.last().text.contains("reviewed text"))
            assertFalse(messages.last().text.contains("private text"))
            receive("```sh\npwd\n```")
        }
        var inserted: String? = null
        lateinit var returnOutput: (String) -> Unit
        compose.setContent {
            ShellyTheme {
                androidx.compose.material3.Surface(color = com.shelly.app.ui.theme.ShellColors.Ink) {
                    Chat(chat, "Dev box", { _, callback -> returnOutput = callback }, { inserted = it; true })
                }
            }
        }
        compose.onNodeWithContentDescription("Attach terminal output").performClick()
        compose.onNodeWithText("Visible output").performClick()
        // evaluateJavascript delivers output asynchronously, after the chooser is dismissed.
        compose.runOnIdle { returnOutput("private text") }
        compose.onNodeWithText("Review output").assertIsDisplayed()
        compose.onNodeWithText("private text").performTextReplacement("reviewed text")
        compose.onNodeWithText("Attach").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("What does this mean?")
        compose.onNodeWithContentDescription("Send question").performClick()
        compose.onNodeWithText("Insert").performClick()
        assertEquals(null, inserted)
        compose.onNodeWithText("Insert command").performClick()
        assertEquals("pwd", inserted)
    }

    @Test fun credentialsAreEncryptedAndBoundToOneEndpoint() {
        val secret = javax.crypto.KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val store = LocalShellStore(compose.activity) { secret }
        val config = AiConfig(enabled = true, model = "local")
        val other = config.copy(endpoint = "https://other.test/v1")
        store.saveAi(config, "example-token")
        val prefs = compose.activity.getSharedPreferences("shelly", 0)
        assertFalse(prefs.all.values.any { it.toString().contains("example-token") })
        assertEquals("example-token", store.aiKey(config.endpoint))
        assertEquals("", store.aiKey(other.endpoint))
        store.saveAi(config.copy(enabled = false), null)
        assertEquals("", store.aiKey(config.endpoint))
        store.saveAi(config, null)
        assertEquals("example-token", store.aiKey(config.endpoint))
        store.saveAi(other, null)
        assertFalse(store.hasAiKey())
        store.saveAi(other, "new-token")
        store.saveAi(other, "")
        assertFalse(store.hasAiKey())
    }

    @Test fun sessionIdentityAndDisableClearConversations() {
        val store = LocalShellStore(compose.activity)
        val vm = AssistantViewModel(store)
        vm.enable(true)
        val original = TerminalTab("same-host")
        val replacement = TerminalTab("same-host")
        val first = vm.conversation(original)
        first.draft = "private"
        assertEquals("", vm.conversation(replacement).draft)
        vm.retainSessions(listOf(replacement))
        assertEquals("", first.draft)
        vm.conversation().draft = "standalone"
        vm.enable(false)
        assertEquals("", vm.conversation().draft)
        assertFalse(store.aiConfig().enabled)
    }

    private fun filesFixture(): Pair<ShellRepository, MutableList<String>> {
        val names = listOf(Host("a", "Dev box", "dev.test"), Host("b", "Lab", "lab.test"))
        LocalShellStore(compose.activity).saveHosts(names)
        ServiceLocator.initialize(compose.activity)
        val reads = mutableListOf<String>()
        val fake = object : ShellRepository by ServiceLocator.repo {
            override val settings = kotlinx.coroutines.flow.MutableStateFlow(AppSettings(backgroundSessions = false))
            override suspend fun browse(hostId: String, path: String, confirm: ConfirmHost) =
                RemoteDirectory(path.ifBlank { "/home/user" }, listOf(RemoteFile("server.py", false, 8170)))
            override suspend fun readSample(hostId: String, path: String, maxBytes: Int, confirm: ConfirmHost): FileSample {
                reads.add(hostId + path)
                val lines = (1..236).map {
                    if (it % 6 == 0) "print('Long line $it on $hostId to exercise wrapping on a narrow phone screen')"
                    else "print('Line $it on $hostId')"
                } + "print('Final line $hostId')"
                return FileSample(lines.joinToString("\n").toByteArray(), false)
            }
            override suspend fun openTerminal(hostId: String, confirm: ConfirmHost): SshTerminal =
                error("Offline test shell")
        }
        ServiceLocator::class.java.getDeclaredField("repo").apply { isAccessible = true }.set(null, fake)
        return fake to reads
    }

    @Test fun previewBottomAndSwitchingPreservePositionAndDraft() {
        val (_, reads) = filesFixture()
        launchApp()
        compose.onNodeWithText("Files").performClick()
        compose.onNodeWithText("Select a host").performClick()
        compose.onNodeWithText("Dev box").performClick()
        compose.onNodeWithText("server.py").performClick()
        awaitText("1")
        compose.onNodeWithContentDescription("File actions").performClick()
        compose.onNodeWithText("Wrap long lines").performClick()
        compose.onNodeWithContentDescription("File actions").performClick()
        compose.onNodeWithText("Jump to bottom").performClick()
        val last = "print('Final line a')"
        compose.onNodeWithText(last).assertIsDisplayed()
        val end = compose.onNodeWithText(last).getUnclippedBoundsInRoot()
        assertTrue(end.bottom < compose.onRoot().getUnclippedBoundsInRoot().bottom)
        capture("file-bottom")
        compose.onNodeWithContentDescription("Switch to terminal").performClick()
        compose.onNodeWithContentDescription("Switch to files").performClick()
        compose.onNodeWithText(last).assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit file").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("unsaved draft")
        compose.onNodeWithContentDescription("Switch to terminal").performClick()
        compose.onNodeWithContentDescription("Switch to files").performClick()
        compose.onNodeWithText("unsaved draft").assertExists()
        compose.onNodeWithContentDescription("File actions").performClick()
        compose.onNodeWithText("Minimize to Connections").performClick()
        compose.onNodeWithText("Open files").assertIsDisplayed()
        capture("open-files")
        compose.onNodeWithContentDescription("Close files for Dev box").performClick()
        compose.onNodeWithText("Keep open").performClick()
        compose.onNodeWithText("server.py").performClick()
        compose.onNodeWithText("unsaved draft").assertExists()
        assertEquals(listOf("a/home/user/server.py"), reads)
        compose.onNodeWithContentDescription("Stop editing").performClick()
        compose.onNodeWithText("Discard").performClick()
        compose.onNodeWithContentDescription("Close preview").performClick()
        compose.onNodeWithText("server.py").assertIsDisplayed()
        capture("files")
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Open files").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close files for Dev box").performClick()
        compose.onNodeWithText("Open files").assertDoesNotExist()
    }

    @Test fun separateFileSessionsAndHostRemoval() {
        val (repo, reads) = filesFixture()
        val sessions = FileSessions(repo) { true }
        compose.runOnIdle {
            sessions.select("a")
            val a = sessions.active
            a.open("/first")
            a.filter = "server"
            a.openPreview(a.location!!, a.state.value.files.single())
            sessions.select("b")
            val b = sessions.active
            assertTrue(a !== b)
            assertEquals("", b.filter)
            assertEquals(null, b.preview.value)
            b.openPreview(b.location!!, b.state.value.files.single())
            sessions.select("a")
            assertTrue(sessions.active === a)
            assertEquals("/first", a.location!!.folder)
            assertEquals("server", a.filter)
            assertEquals(listOf("a/first/server.py", "b/home/user/server.py"), reads)
            sessions.retain(repo.hosts.value.filter { it.id == "b" })
            assertEquals(setOf("b"), sessions.open.keys)
            sessions.retain(listOf(repo.hosts.value.last { it.id == "b" }.copy(address = "replacement.test")))
            assertTrue(sessions.open.isEmpty())
        }
    }

    @Test fun showRunDefaultsOffAndPersistsWithoutClearingChat() {
        val store = LocalShellStore(compose.activity)
        assertFalse(store.aiConfig().showRun)
        store.saveAi(AiConfig(enabled = true, model = "test"), null)
        val vm = AssistantViewModel(store)
        val chat = vm.conversation()
        chat.draft = "keep me"
        chat.turns.add(Exchange("Question", "", "Answer", true))
        compose.setContent { ShellyTheme { AiSettingsScreen(vm) {} } }
        compose.onNodeWithText("Show Run button").performScrollTo().performClick()
        compose.onNodeWithText("Save").performClick()
        assertTrue(AssistantViewModel(LocalShellStore(compose.activity)).config.showRun)
        assertEquals("keep me", chat.draft)
        assertEquals("Answer", chat.turns.single().answer)
        compose.onNodeWithText("Show Run button").performClick()
        compose.onNodeWithText("Save").performClick()
        assertFalse(LocalShellStore(compose.activity).aiConfig().showRun)
        assertEquals("Answer", chat.turns.single().answer)
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun runIsOptInAndSendsJustOneEnter() {
        val tab = TerminalTab("test").apply { status(TerminalStatus(connected = true, connecting = false)) }
        val records = mutableListOf<Pair<String, CommandSource>>()
        tab.recorder = { command, source -> records.add(command to source) }
        val sheet = AssistantSheet()
        sheet.open({ _, receive -> receive("") }, { true }, {})
        val chat = Conversation(CoroutineScope(Dispatchers.Main.immediate)) { _, _ -> }
        val answer = "Use this command to print your current directory.\n```sh\npwd\n```\n\n" +
            "To display it with a label, use two lines.\n```sh\necho 'Folder'\npwd\n```"
        chat.turns.add(Exchange("Which directory am I in?", "", answer, true))
        var enabled by mutableStateOf(false)
        val submit: (String) -> Boolean = { code ->
            sheet.submit(code, tab, tab) { tab.run(it, CommandSource.AI) }
        }
        compose.setContent {
            ShellyTheme {
                androidx.compose.material3.Surface(color = com.shelly.app.ui.theme.ShellColors.Ink) {
                    if (sheet.visible) Chat(chat, "Dev box", insert = { error("Insert should be independent") },
                        onRun = if (enabled) submit else null)
                }
            }
        }
        compose.onNodeWithText("Insert").assertIsDisplayed()
        compose.onNodeWithText("Run").assertDoesNotExist()
        compose.runOnIdle {
            enabled = true
            chat.turns[0] = chat.turns[0].copy(complete = false)
        }
        compose.onNodeWithText("Run").assertDoesNotExist()
        compose.runOnIdle { chat.turns[0] = chat.turns[0].copy(complete = true) }
        compose.onNodeWithText("Run").assertIsDisplayed()
        val insert = compose.onNodeWithText("Insert").getUnclippedBoundsInRoot()
        val run = compose.onNodeWithText("Run").getUnclippedBoundsInRoot()
        assertTrue(insert.right <= run.left && insert.bottom > run.top)
        capture("run-command")
        compose.onNodeWithText("Run").performClick()
        assertFalse(sheet.visible)
        assertFalse(submit("pwd"))
        val event = tab.commands.tryReceive().getOrThrow() as TerminalTab.Command.Input
        assertEquals("pwd\r", event.bytes.decodeToString())
        assertTrue(tab.commands.tryReceive().isFailure)
        assertEquals(listOf("pwd" to CommandSource.AI), records)
    }

    @Test fun invalidCommandOrChangedTabCannotRun() {
        val tab = TerminalTab("same-host").apply { status(TerminalStatus(connected = true, connecting = false)) }
        val other = TerminalTab("same-host").apply { status(TerminalStatus(connected = true, connecting = false)) }
        val sheet = AssistantSheet()
        sheet.open({ _, receive -> receive("") }, { true }, {})
        val submit: (String) -> Boolean = { tab.run(it, CommandSource.AI) }
        assertFalse(sheet.submit("pwd", tab, other, submit))
        assertFalse(sheet.submit("pwd", tab, null, submit))
        listOf(" ", "pwd\nls", "echo\r", "pwd\u001b", "pwd\u202e").forEach {
            assertFalse(sheet.submit(it, tab, tab, submit))
        }
        tab.status(TerminalStatus(connected = false))
        assertFalse(sheet.submit("pwd", tab, tab, submit))
        assertTrue(tab.commands.tryReceive().isFailure)
        tab.status(TerminalStatus(connected = true))
        tab.commands.close()
        tab.recorder = { _, _ -> error("Unsent commands must not be recorded") }
        assertFalse(sheet.submit("pwd", tab, tab, submit))
        assertTrue(sheet.visible)
    }

    @Test fun selectionIsReviewedBeforeAttachmentEvenIfKeyboardResizeClearsIt() {
        val sheet = AssistantSheet()
        var current = "Build failed on line 42.\nToken: private"
        lateinit var captureSelection: (String) -> Unit
        sheet.open({ selected, receive -> assertTrue(selected); captureSelection = receive }, { true }) {
            current = ""
        }
        assertFalse(sheet.visible)
        assertTrue(current.isNotEmpty())
        captureSelection(current)
        assertEquals("", current)
        assertTrue(sheet.visible)
        val messages = mutableListOf<AiMessage>()
        val chat = Conversation(CoroutineScope(Dispatchers.Main.immediate)) { sent, reply ->
            messages.addAll(sent)
            reply("OK")
        }
        chat.draft = "What happened?"
        var expanded by mutableStateOf(false)
        compose.setContent {
            ShellyTheme {
                androidx.compose.material3.Surface(Modifier.fillMaxHeight(if (expanded) 1f else .76f),
                    color = com.shelly.app.ui.theme.ShellColors.Ink) {
                    Chat(chat, "Dev box", { _, receive -> receive(current) }, outputReview = sheet.outputReview)
                }
            }
        }
        compose.onNodeWithText("Review output").assertIsDisplayed()
        compose.onNodeWithText("Token: private", substring = true).performTextReplacement("Build failed on line 42.")
        compose.runOnIdle { expanded = true }
        compose.onNodeWithText("Build failed on line 42.").assertIsDisplayed()
        capture("selection-review")
        assertEquals("", chat.attachment)
        compose.onNodeWithText("Attach").performClick()
        assertTrue(messages.isEmpty())
        assertEquals(null, sheet.outputReview.value)
        assertEquals("Build failed on line 42.", chat.attachment)
        compose.onNodeWithContentDescription("Send question").performClick()
        assertTrue(messages.single().text.contains("Build failed on line 42."))
        assertFalse(messages.single().text.contains("private"))
    }

    @Test fun closingOrSwitchingDuringReadDropsSelection() {
        val sheet = AssistantSheet()
        lateinit var result: (String) -> Unit
        sheet.open({ _, receive -> result = receive }, { false }) { error("stale tab") }
        result("stale")
        assertFalse(sheet.visible)
        assertEquals(null, sheet.outputReview.value)
        sheet.open({ _, receive -> result = receive }, { true }) { error("already dismissed") }
        sheet.dismiss()
        result("discard")
        assertFalse(sheet.visible)
        assertEquals(null, sheet.outputReview.value)
        sheet.open({ _, receive -> receive("x".repeat(13000)) }, { true }, {})
        assertEquals(12000, sheet.outputReview.value?.length)
        sheet.dismiss()
        assertEquals(null, sheet.outputReview.value)
        sheet.open({ _, receive -> receive("") }, { true }, {})
        assertTrue(sheet.visible)
        assertEquals(null, sheet.outputReview.value)
    }

    private fun capture(name: String) {
        val directory = System.getenv("SHELLY_SCREENSHOTS") ?: return
        compose.waitForIdle()
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            java.io.File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
