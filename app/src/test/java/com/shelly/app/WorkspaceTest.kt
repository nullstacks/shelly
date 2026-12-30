package com.shelly.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import com.shelly.app.data.*
import com.shelly.app.ui.sftp.FileSessions
import com.shelly.app.ui.sftp.Transfer
import com.shelly.app.ui.sftp.TransferCard
import com.shelly.app.ui.sftp.TransferKind
import com.shelly.app.ui.ai.*
import com.shelly.app.ui.navigation.DockScaffold
import kotlinx.coroutines.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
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
import com.shelly.app.ui.navigation.ShellyWelcome
import com.shelly.app.ui.navigation.ShellyWelcomeState
import com.shelly.app.ui.navigation.Tab
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.terminal.TerminalChrome
import com.shelly.app.ui.terminal.TerminalBridge
import com.shelly.app.ui.terminal.TerminalKeyBar
import com.shelly.app.ui.terminal.TerminalStatus
import com.shelly.app.ui.terminal.AssistantSheet
import com.shelly.app.ui.terminal.TerminalTab
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.components.HostChoice
import com.shelly.app.ui.components.Pose
import com.shelly.app.ui.components.ShellBuddy
import com.shelly.app.ui.theme.*
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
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

    private fun launchApp(onSessionPreview: (Boolean) -> Unit = {}) {
        ServiceLocator.initialize(compose.activity)
        compose.setContent {
            val settings by ServiceLocator.repo.settings.collectAsState()
            ShellyTheme(settings.accent, settings.appearance, settings.reduceTransparency) { AppNav(onSessionPreview) {} }
        }
    }

    @Test fun welcomeOpensHomeOnce() {
        ServiceLocator.initialize(compose.activity)
        val welcome = ShellyWelcomeState(compose.activity)
        var appearance by mutableStateOf("Light")
        compose.setContent {
            ShellyTheme(appearance = appearance) {
                if (welcome.visible) ShellyWelcome(welcome::finish) else AppNav {}
            }
        }
        compose.onNodeWithText("Welcome to Shelly").assertIsDisplayed()
        capture("welcome-light")
        compose.runOnIdle { appearance = "Dark" }
        capture("welcome-dark")
        compose.onNodeWithText("Get started").performClick()
        compose.onNodeWithText("Welcome to Shelly").assertDoesNotExist()
        compose.onNodeWithText("Add your first host").assertIsDisplayed()
        assertFalse(ShellyWelcomeState(compose.activity).visible)
    }

    @Test fun welcomeSkipsExistingWorkspaces() {
        LocalShellStore(compose.activity).saveHosts(listOf(Host("host1", "Database", "db.test")))
        assertFalse(ShellyWelcomeState(compose.activity).visible)
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun welcomeFitsLargeText() {
        compose.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f)
            ) {
                ShellyTheme { ShellyWelcome {} }
            }
        }
        compose.onNodeWithText("Get started").assertIsDisplayed()
        compose.onNodeWithText("Check server health").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Get started").assertIsDisplayed()
        capture("welcome-large")
    }

    @Test fun mascotVariantsFitTheirSlots() {
        var appearance by mutableStateOf("Dark")
        compose.setContent {
            ShellyTheme(appearance = appearance) {
                Column(Modifier.fillMaxSize().background(ShellColors.Ink).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                    for (group in Pose.entries.chunked(4)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (pose in group) {
                                Column(
                                    Modifier.weight(1f).background(ShellColors.Surface,
                                        androidx.compose.material3.MaterialTheme.shapes.medium).padding(vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(Modifier.height(88.dp), contentAlignment = Alignment.Center) {
                                        val slot = when {
                                            pose == Pose.Connecting -> Modifier.size(30.dp)
                                            pose.compact -> Modifier.size(28.dp)
                                            pose in listOf(Pose.Snippets, Pose.Commands, Pose.Recent, Pose.Paused) ->
                                                Modifier.size(84.dp, 76.dp)
                                            else -> Modifier.size(96.dp, 88.dp)
                                        }
                                        ShellBuddy(slot.testTag(pose.name), pose)
                                    }
                                    androidx.compose.material3.Text(pose.name, color = ShellColors.TextHi,
                                        style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
        for (theme in listOf("Dark", "Light")) {
            compose.runOnIdle { appearance = theme }
            for (pose in Pose.entries) {
                compose.onNodeWithTag(pose.name).assertIsDisplayed()
            }
            capture("mascots-" + theme.lowercase())
        }
    }

    @Test fun skeletonDoesNotDelayContentOrFlashOnFastLoads() {
        var loading by mutableStateOf(true)
        var kind by mutableStateOf(com.shelly.app.ui.design.SkeletonKind.Health)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ShellyTheme("Sky", "Dim") {
                Box(Modifier.fillMaxSize().background(com.shelly.app.ui.theme.ShellColors.Ink).padding(16.dp)) {
                    if (loading) com.shelly.app.ui.design.ShellySkeleton("Checking", kind)
                    else androidx.compose.material3.Text("Ready", Modifier.fillMaxSize())
                }
            }
        }
        compose.mainClock.advanceTimeBy(80)
        compose.onNodeWithContentDescription("Checking").assertDoesNotExist()
        val beforeReady = compose.mainClock.currentTime
        compose.runOnIdle { loading = false }
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Ready").assertIsDisplayed()
        assertTrue(compose.mainClock.currentTime - beforeReady < 180)
        compose.runOnIdle { loading = true }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(300)
        for (next in com.shelly.app.ui.design.SkeletonKind.entries) {
            compose.runOnIdle { kind = next }
            compose.mainClock.advanceTimeBy(80)
            compose.onNodeWithContentDescription("Checking").assertExists().assertIsDisplayed()
            capture("skeleton-" + next.name)
        }
        compose.runOnIdle { loading = false }
        compose.onNodeWithContentDescription("Checking").assertDoesNotExist()
        compose.onNodeWithText("Ready").assertIsDisplayed()
    }

    @Test fun terminalRainReleasesCancelBeforeFading() {
        var current by mutableStateOf(TerminalStatus())
        var canceled = false
        val palette = com.shelly.app.ui.terminal.terminalPalette("Midnight")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ShellyTheme("Sky", "Dim") {
                Box(Modifier.fillMaxSize().background(palette.background), contentAlignment = Alignment.Center) {
                    com.shelly.app.ui.terminal.ShellyConnectionRain(current, palette) { canceled = true }
                }
            }
        }
        compose.mainClock.advanceTimeBy(120)
        compose.onNodeWithTag("connection-rain").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(200)
        compose.onNodeWithTag("connection-rain").assertIsDisplayed()
        capture("connection-rain")
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle {
            assertTrue(canceled)
            current = TerminalStatus(message = "Retrying in 2 s")
        }
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Retrying in 2 s").assertIsDisplayed()
        capture("connection-retry")
        compose.runOnIdle { current = TerminalStatus(connected = true, connecting = false) }
        compose.mainClock.advanceTimeBy(32)
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        compose.onNodeWithTag("connection-rain").assertExists()
        compose.mainClock.advanceTimeBy(200)
        compose.onNodeWithTag("connection-rain").assertDoesNotExist()
    }

    @Test fun mascotFollowsConnectionStateWithoutBlockingActions() {
        var current by mutableStateOf(TerminalStatus())
        var actions = 0
        compose.setContent {
            ShellyTheme {
                com.shelly.app.ui.terminal.ConnectionBanner(current) { actions++ }
            }
        }
        compose.onNodeWithTag("connecting-shell").assertIsDisplayed()
        capture("connecting-shell")
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { current = TerminalStatus(connecting = false, message = "Disconnected") }
        compose.onNodeWithTag("connecting-shell").assertDoesNotExist()
        compose.onNodeWithText("Reconnect").performClick()
        compose.runOnIdle {
            assertEquals(2, actions)
            current = TerminalStatus()
        }
        compose.onNodeWithTag("connecting-shell").assertIsDisplayed()
        compose.runOnIdle { current = TerminalStatus(connected = true, connecting = false) }
        compose.onNodeWithTag("connecting-shell").assertDoesNotExist()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        compose.onNodeWithText("Reconnect").assertDoesNotExist()
    }

    @Test fun homeKeepsItsActionsWithHiddenShortcutsAndRtl() {
        val hidden = setOf(Feature.HomeHosts, Feature.HomeFiles, Feature.HomeSnippets, Feature.HomeHistory)
        LocalShellStore(compose.activity).saveSettings(AppSettings(workspace = WorkspaceSettings(hidden = hidden)))
        ServiceLocator.initialize(compose.activity)
        var accent by mutableStateOf("Mint")
        compose.setContent {
            CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl
            ) {
                ShellyTheme(accent, "Light") { AppNav {} }
            }
        }
        for (choice in com.shelly.app.ui.theme.AppAccent.entries) {
            compose.runOnIdle { accent = choice.name }
            compose.onNodeWithText("Quick connect").assertIsDisplayed()
            compose.onNodeWithText("Snippets").assertDoesNotExist()
            compose.onNodeWithText("Add a host").assertIsDisplayed()
            capture("home-rtl-" + choice.name)
        }
        compose.onNodeWithText("Add a host").performClick()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
        capture("host-rtl")
    }

    @Test fun appearanceFollowsUserAndPreservesTerminalColors() {
        val store = LocalShellStore(compose.activity)
        val original = store.settings()
        launchApp()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("System").assertIsSelected()
        compose.onNodeWithContentDescription("Sky").assertIsSelected()
        compose.onNodeWithText("Dim").performClick().assertIsSelected()
        assertEquals(original.copy(appearance = "Dim"), store.settings())
        capture("settings-dim")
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

    private fun features() {
        compose.onNode(hasText("Settings") and hasClickAction()).performClick()
        compose.onNodeWithText("Features & navigation").performClick()
    }

    @Test fun featureTabsUpdateLiveAndResetWithoutChangingAppearance() {
        val store = LocalShellStore(compose.activity)
        store.saveSettings(AppSettings(appearance = "Dark", accent = "Peach", recordHistory = false))
        launchApp()
        features()
        compose.onNodeWithText("Monitor tab").performClick().assertIsOff()
        compose.onNodeWithText("Monitor").assertDoesNotExist()
        capture("features")
        compose.onNodeWithText("Sessions tab").performClick()
        compose.onNodeWithText("Library tab").performClick()
        compose.onNodeWithText("Library").assertDoesNotExist()
        compose.onNodeWithText("Session count").assertDoesNotExist()
        assertEquals(setOf(Feature.Monitor, Feature.Sessions, Feature.Library), store.settings().workspace.hidden)
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Hosts").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Quick connect").assertIsDisplayed()
        features()
        compose.onNodeWithContentDescription("Reset feature settings").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Monitor").assertDoesNotExist()
        compose.onNodeWithContentDescription("Reset feature settings").performClick()
        compose.onNodeWithText("Confirm").performClick()
        compose.onNodeWithText("Monitor").assertIsDisplayed()
        assertEquals(AppSettings(appearance = "Dark", accent = "Peach", recordHistory = false), store.settings())
    }

    @Test @Config(qualifiers = "w840dp-h680dp-land-xhdpi")
    fun featureRailAndToolVisibility() {
        val store = LocalShellStore(compose.activity)
        store.saveHosts(listOf(Host("one", "Studio", "edge.example.org", username = "alex")))
        launchApp()
        features()
        compose.onNodeWithText("Monitor tab").performClick()
        compose.onNodeWithText("Monitor").assertDoesNotExist()
        compose.onNodeWithText("Automation").performScrollTo().performClick()
        compose.onNodeWithText("SSH tunnels").performScrollTo().performClick()
        compose.onNodeWithText("Recent connections").performScrollTo().performClick()
        capture("features-tablet")
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Automation").assertDoesNotExist()
        compose.onNodeWithText("Recent connections").assertDoesNotExist()
        compose.onNodeWithText("SSH access").performScrollTo().performClick()
        compose.onNodeWithText("Tunnels").assertDoesNotExist()
        compose.onNodeWithText("New tunnel").assertDoesNotExist()
        compose.onNodeWithText("Import & keys").performClick()
        compose.onNodeWithText("OpenSSH config").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        features()
        compose.onNodeWithText("SSH tunnels").performScrollTo().performClick()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Access & tunnels").performScrollTo().performClick()
        compose.onNodeWithText("Tunnels").performClick()
        compose.onNodeWithText("New tunnel").assertExists()
    }

    @Test fun featureShortcutsAndAbout() {
        launchApp()
        features()
        compose.onNodeWithText("Shortcuts").performClick()
        compose.onNodeWithText("History").performClick()
        capture("shortcuts")
        for (label in listOf("Hosts", "Files", "Snippets")) compose.onNodeWithText(label).performClick()
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Quick connect").assertIsDisplayed()
        for (label in listOf("Hosts", "Files", "Snippets", "History")) compose.onNodeWithText(label).assertDoesNotExist()
        compose.onNodeWithText("Settings").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("About"))
        compose.onNodeWithText("About Shelly").performScrollTo().performClick()
        compose.onNodeWithText("Shelly").assertIsDisplayed()
        compose.onNodeWithText("Check for updates").assertIsDisplayed()
        capture("about")
        for (label in listOf("Download Update", "Guide", "Changelog", "Privacy Policy", "Terms of Use"))
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("About Shelly").assertExists()
    }

    @Test fun featureDefaultsApplyToTools() {
        val store = LocalShellStore(compose.activity)
        store.saveHosts(listOf(Host("one", "Studio", "edge.example.org", username = "alex")))
        launchApp()
        features()
        compose.onNodeWithText("Defaults").performClick()
        compose.onNodeWithText("5s").performClick()
        compose.onNodeWithText("15s").performClick()
        compose.onNodeWithText("Start paused").performClick()
        compose.onNodeWithText("Read-only Monitor").performClick()
        compose.onNodeWithText("Container views").performClick()
        capture("tool-defaults")
        compose.onNodeWithText("Parallel runs").performScrollTo().performClick()
        compose.onNodeWithText("Stop on error").performScrollTo().performClick()
        compose.onNodeWithText("30s").performScrollTo().performClick()
        compose.onNodeWithText("60s").performClick()
        compose.onNodeWithText("Local").performScrollTo().performClick()
        compose.onNodeWithText("SOCKS").performClick()
        compose.onNodeWithText("Confirm before starting").performScrollTo().performClick()
        assertEquals(WorkspaceSettings(setOf(Feature.Containers), 15, true, true, false, false, 60, "SOCKS", true),
            store.settings().workspace)
        compose.onNodeWithText("Monitor").performClick()
        compose.onNodeWithText("Paused").assertIsDisplayed()
        compose.onNodeWithText("15s").assertIsDisplayed()
        compose.onNodeWithText("Docker").assertDoesNotExist()
        compose.onNodeWithText("Podman").assertDoesNotExist()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Automation").performClick()
        compose.onNodeWithText("Targets").performClick()
        compose.onNodeWithText("Sequential · 60s timeout").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Access & tunnels").performScrollTo().performClick()
        compose.onNodeWithText("Tunnels").performClick()
        compose.onNodeWithText("New tunnel").performScrollTo().performClick()
        compose.onNodeWithText("SOCKS").assertIsSelected()
        compose.onNodeWithText("Destination").assertDoesNotExist()
        compose.onNodeWithText("Local").performClick()
        compose.onNodeWithText("Destination").assertExists()
        capture("tunnel-editor")
    }

    @Test fun featureSettingsHandleMissingAndInvalidData() {
        val store = LocalShellStore(compose.activity)
        store.prefs.edit().putString("settings", """{"fontSize":16}""").commit()
        assertEquals(WorkspaceSettings(), store.settings().workspace)
        store.prefs.edit().putString("settings", """{"workspace":{"hidden":["Home","Unknown","Monitor"],
            "refreshSeconds":-1,"timeoutSeconds":0,"tunnelType":"Unknown"}}""").commit()
        assertEquals(WorkspaceSettings(hidden = setOf(Feature.Monitor)), store.settings().workspace)
    }

    @Test fun featureReadOnlyMonitorKeepsLogs() {
        val row = checkNotNull(com.shelly.app.ui.navigation.parseMonitorRow("Services", "ssh.service loaded active running SSH"))
        compose.setContent {
            ShellyTheme {
                DockScaffold(Tab.MonitorTab, 0, false, {}, WorkspaceSettings(readOnlyMonitor = true)) {
                    com.shelly.app.ui.navigation.MonitorCard(row, false, { error("Action requested") }) {}
                }
            }
        }
        compose.onNodeWithText("Logs").assertIsDisplayed()
        compose.onNodeWithContentDescription("Actions for ${row.name}").assertDoesNotExist()
    }

    @Test fun featureActiveTunnelsKeepStopControlsReachable() {
        val job = Job()
        try {
            Tunnels.jobs["Saved tunnel"] = job
            launchApp()
            features()
            compose.onNodeWithText("Library tab").assertIsNotEnabled()
            compose.onNodeWithText("SSH tunnels").assertIsNotEnabled()
            compose.runOnIdle { Tunnels.jobs.remove("Saved tunnel") }
            compose.onNodeWithText("SSH tunnels").assertIsEnabled()
            compose.onNodeWithText("Library tab").assertIsEnabled()
        } finally {
            Tunnels.jobs.remove("Saved tunnel")
            job.cancel()
        }
    }

    @Test fun featureTunnelReviewAndSavedProfileSurviveHiding() {
        val store = LocalShellStore(compose.activity)
        store.saveHosts(listOf(Host("one", "Studio", "edge.example.org", username = "alex")))
        store.saveSettings(AppSettings(workspace = WorkspaceSettings(confirmTunnel = true)))
        ServiceLocator.initialize(compose.activity)
        val aes = javax.crypto.KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        LocalShellStore::class.java.getDeclaredField("encryptionKey").apply {
            isAccessible = true
            set(storage, { aes })
        }
        val forward = Forward("Web", "one", "Local", 8080, "127.0.0.1", 80)
        storage.note("tunnels", org.json.JSONArray(listOf(forward.encode())).toString())
        launchApp()
        features()
        compose.onNodeWithText("SSH tunnels").performScrollTo().performClick()
        assertEquals(forward, forwards().single())
        compose.onNodeWithText("SSH tunnels").performClick()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Access & tunnels").performScrollTo().performClick()
        capture("access")
        compose.onNodeWithText("Tunnels").performClick()
        capture("tunnels")
        compose.onNodeWithContentDescription("Manage Web").performScrollTo().performClick()
        compose.onNodeWithText("Duplicate").performClick()
        compose.onNodeWithText("Web copy").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Start").performScrollTo().performClick()
        compose.onNodeWithText("Start Web?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(Tunnels.jobs.isEmpty())
    }

    @Test fun backgroundPickerPersistsAllSixStylesAndPreviews() {
        val store = LocalShellStore(compose.activity)
        val base = AppSettings(appearance = "Dark", accent = "Peach", scheme = "Midnight")
        store.saveSettings(base)
        launchApp()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("App background").performClick()
        compose.onNodeWithText("Default").assertIsSelected()
        compose.onNodeWithText("Intensity").assertDoesNotExist()
        assertEquals(6, AppBackground.entries.size)
        for (style in AppBackground.entries.drop(1)) {
            compose.onNodeWithText(style.label).performScrollTo().performClick().assertIsSelected()
            assertEquals(base.copy(background = style, backgroundColor = BackgroundColor.Theme), store.settings())
            if (style == AppBackground.AmbientMesh) capture("background-picker")
            compose.onNodeWithContentDescription("Preview background").performClick()
            awaitDarkArtwork()
            capture("background-" + style.id)
            compose.onNodeWithText("Close preview").performClick()
        }
        compose.onNodeWithContentDescription("Background intensity").performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(42f) }
        compose.onNodeWithText("42%").assertIsDisplayed()
        assertEquals(42, store.settings().backgroundIntensity)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Circuit pattern · Match theme").assertIsDisplayed()
        compose.onNodeWithText("Light").performClick()
        compose.onNodeWithText("App background").performClick()
        compose.onNodeWithText("Circuit pattern").assertIsSelected()
        capture("background-picker-light")
        compose.onNodeWithText("Default").performScrollTo().performClick().assertIsSelected()
        assertEquals(base.copy(appearance = "Light", backgroundIntensity = 42, backgroundColor = BackgroundColor.Theme), store.settings())
        compose.onNodeWithText("Reset adjustments").performScrollTo().performClick()
        assertEquals(base.copy(appearance = "Light"), store.settings())
    }

    @Test fun openSessionsAreSavedInOrder() {
        val saved = java.util.concurrent.CopyOnWriteArrayList<String>()
        val host = Host("dev", "Dev box", "dev.example.org")
        var tabs by mutableStateOf(emptyList<TerminalTab>())
        compose.setContent { com.shelly.app.ui.navigation.SaveSessions(tabs, listOf(host)) { Thread.sleep(20); saved += it } }
        compose.waitForIdle()
        assertTrue("Opening the app must not erase the previous workspace", saved.isEmpty())
        val tab = TerminalTab("one", host.id, "work", "First")
        compose.runOnIdle { tabs = listOf(tab) }
        fun await(expected: (String) -> Boolean) = compose.waitUntil(5_000) {
            compose.waitForIdle()
            saved.lastOrNull()?.let(expected) == true
        }
        await { it.contains("\"mux\":\"work\"") }
        compose.runOnIdle { for (length in 1..20) tab.title = "x".repeat(length) }
        await { it.contains("x".repeat(20)) }
        compose.runOnIdle { tabs = emptyList() }
        await { it == "[]" }
    }

    @Test fun batchStopsAtFailureAndRetriesOnlyTheRest() = runBlocking {
        val left = mutableListOf("a", "b", "c")
        val ran = mutableListOf<String>()
        val failure = runCatching {
            com.shelly.app.ui.sftp.runBatch(left) { if (it == "b") error("Denied."); ran += it }
        }.exceptionOrNull()
        assertEquals("Stopped at b. Denied. Finished: a.", failure?.message)
        assertEquals(listOf("b", "c"), left)
        com.shelly.app.ui.sftp.runBatch(left) { ran += it }
        assertEquals(listOf("a", "b", "c"), ran)
        assertTrue(left.isEmpty())
    }

    @Test fun fileDestinationsAndModesAreChecked() {
        val here = com.shelly.app.ui.sftp.SftpLocation("dev", "/home/alex")
        val files = listOf(RemoteFile("site", true), RemoteFile("notes.txt", false))
        fun problem(path: String) = com.shelly.app.ui.sftp.destinationProblem(path, here, files)
        assertEquals(null, problem("/srv"))
        assertEquals(null, problem("/home/alex/site-old/"))
        for (path in listOf("", "srv", "/home/alex/", "/home/alex/site", "/home/alex/site/deep")) assertTrue(path, problem(path) != null)
        assertEquals("Owner: read, write\nGroup: read\nEveryone else: no access", com.shelly.app.ui.sftp.describeMode("640"))
        for (mode in listOf("", "64", "888", "6444")) assertEquals(null, com.shelly.app.ui.sftp.describeMode(mode))
        assertEquals("a, b, c and 2 more", com.shelly.app.ui.sftp.summarize(listOf("a", "b", "c", "d", "e")))
    }

    @Test fun backgroundColorAndPatternSize() {
        val store = LocalShellStore(compose.activity)
        store.prefs.edit().putString("settings", """{"appearance":"Dim","accent":"Sky","background":"dots"}""").commit()
        assertEquals(BackgroundColor.Original, store.settings().backgroundColor)
        launchApp()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("App background").performClick()
        compose.onNodeWithContentDescription("Original").performScrollTo().assertIsSelected()
        compose.onNodeWithContentDescription("Mint").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Large").performScrollTo().performClick().assertIsSelected()
        assertEquals(BackgroundColor.Mint, store.settings().backgroundColor)
        assertEquals(PatternSize.Large, store.settings().patternSize)
        capture("background-colors")
        compose.onNodeWithText("Reset adjustments").performScrollTo().performClick()
        assertEquals(BackgroundColor.Theme, store.settings().backgroundColor)
        assertEquals(PatternSize.Medium, store.settings().patternSize)
        assertEquals(AppBackground.DottedGrid, store.settings().background)
        compose.onNodeWithText("Aurora glow").performScrollTo().performClick()
        compose.onNodeWithText("Pattern size").assertDoesNotExist()
        store.prefs.edit().putString("settings", """{"backgroundColor":"future","patternSize":"future"}""").commit()
        assertEquals(BackgroundColor.Original, store.settings().backgroundColor)
        assertEquals(PatternSize.Medium, store.settings().patternSize)
    }

    @Test fun themedGradientsKeepTextReadable() {
        for (accent in AppAccent.entries) for ((dark, dim) in listOf(false to false, true to false, true to true)) {
            val palette = ShellPalette(dark, accent, dim = dim)
            for (style in listOf(AppBackground.AmbientMesh, AppBackground.AuroraGlow)) {
                val art = artColors(style, dark, palette.Ink, palette.Accent)
                for (color in art.base + art.stops) {
                    val behind = color.copy(alpha = gradientLimit(dark))
                        .let { androidx.core.graphics.ColorUtils.compositeColors(it.toArgb(), palette.Ink.toArgb()) }
                    val contrast = androidx.core.graphics.ColorUtils.calculateContrast(palette.TextHi.toArgb(), behind)
                    assertTrue("$accent $style dark=$dark dim=$dim: $contrast", contrast >= 4.5)
                }
            }
        }
    }

    @Test fun systemUsesDimAtNight() {
        var ink = androidx.compose.ui.graphics.Color.Unspecified
        var night by mutableStateOf(true)
        var appearance by mutableStateOf("System")
        compose.setContent {
            val configuration = android.content.res.Configuration(androidx.compose.ui.platform.LocalConfiguration.current).apply {
                uiMode = if (night) android.content.res.Configuration.UI_MODE_NIGHT_YES else android.content.res.Configuration.UI_MODE_NIGHT_NO
            }
            CompositionLocalProvider(androidx.compose.ui.platform.LocalConfiguration provides configuration) {
                ShellyTheme(appearance = appearance) { ink = ShellColors.Ink }
            }
        }
        compose.runOnIdle { assertEquals(androidx.compose.ui.graphics.Color(0xFF111318), ink); appearance = "Dark" }
        compose.runOnIdle { assertEquals(androidx.compose.ui.graphics.Color.Black, ink); appearance = "System"; night = false }
        compose.runOnIdle { assertEquals(androidx.compose.ui.graphics.Color(0xFFF2F2F7), ink) }
    }

    @Test fun backgroundOldAndUnknownPreferencesStaySafe() {
        val store = LocalShellStore(compose.activity)
        store.prefs.edit().putString("settings", """{"appearance":"Light"}""").commit()
        assertEquals(AppBackground.Default, store.settings().background)
        assertEquals(AppBackground.InitialIntensity, store.settings().backgroundIntensity)
        store.prefs.edit().putString("settings", """{"background":"future","backgroundIntensity":400}""").commit()
        assertEquals(AppBackground.Default, store.settings().background)
        assertEquals(100, store.settings().backgroundIntensity)
        for (style in AppBackground.entries) {
            val prefs = AppSettings(background = style, backgroundIntensity = 28, recordHistory = false)
            store.saveSettings(prefs)
            assertEquals(prefs, store.settings())
        }
    }

    @Test fun backgroundWorkspaceChangesWithoutRestart() {
        val store = LocalShellStore(compose.activity)
        store.saveSettings(AppSettings(appearance = "Dark", accent = "Violet"))
        launchApp()
        val repo = ServiceLocator.repo
        val seen = mutableSetOf<Int>()
        for (style in AppBackground.entries) {
            compose.runOnIdle { repo.updateSettings(repo.settings.value.copy(background = style, backgroundIntensity = 100)) }
            compose.onNodeWithText("Quick connect").assertIsDisplayed()
            if (style != AppBackground.Default) awaitDarkArtwork()
            capture("home-" + style.id)
            compose.runOnIdle {
                val view = compose.activity.window.decorView
                val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(bitmap))
                var hash = 1
                for (x in 0 until bitmap.width step 5) for (y in 0 until bitmap.height step 7)
                    hash = hash * 31 + bitmap.getPixel(x, y)
                bitmap.recycle()
                assertTrue("No visual change for ${style.label}", seen.add(hash))
            }
        }
    }

    @Test @Config(qualifiers = "w840dp-h680dp-land-xhdpi")
    fun backgroundTabletLandscape() {
        val store = LocalShellStore(compose.activity)
        store.saveSettings(AppSettings(background = AppBackground.TopographicLines, appearance = "Light"))
        launchApp()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("App background").performScrollTo().performClick()
        compose.onNodeWithText("Topographic lines").assertIsSelected()
        compose.onNodeWithText("Aurora glow").performClick()
        capture("background-tablet")
        compose.onNodeWithContentDescription("Preview background").performClick()
        compose.onNodeWithText("Close preview").performClick()
        assertEquals(AppBackground.AuroraGlow, store.settings().background)
    }

    @Test fun revisionShortcutValidationAndReset(){
        val defaults=ShortcutLayout.defaults()
        val custom=Shortcut("custom:demo","Logs",KeyKind.Insert,"tail -f ",KeyArea.Menu,KeySymbol.Bolt,KeyAccent.Mint)
        for(value in listOf("a\nb","a\rb","x\u001b","x\u0000","a\u2028b","a\u007f"))assertFalse(custom.copy(value=value).valid())
        assertFalse(custom.copy(kind=KeyKind.Combo,value="Shift+F3").valid())
        assertFalse(custom.copy(kind=KeyKind.Special,value="Enter").valid())
        assertTrue(custom.copy(kind=KeyKind.Special,value="F12").valid())
        assertTrue(custom.copy(kind=KeyKind.Snippet,value="snippet-id").valid())
        val edited=defaults.place(custom,KeyArea.Menu,0).place(custom,KeyArea.Bar,1)
        assertEquals(custom.id,edited.inArea(KeyArea.Bar)[1].id)
        assertEquals(edited,ShortcutLayout.decode(edited.encode()))
        assertEquals(custom.id,edited.reset().inArea(KeyArea.Available).single { it.kind != KeyKind.Action }.id)
        assertTrue(runCatching{ShortcutLayout.decode(edited.encode().replace("tail -f ","\\n"))}.isFailure)
        assertTrue(runCatching{ShortcutLayout(edited.items+custom)}.isFailure)
    }

    @Test fun pinnedKeysMigrateAndStayLimited() {
        val custom = Shortcut("custom:demo", "Logs", KeyKind.Insert, "tail -f ", KeyArea.Bar)
        val before = ShortcutLayout.defaults().place(custom, KeyArea.Bar, 0)
        val json = org.json.JSONObject(before.encode())
        val old = org.json.JSONArray()
        val rows = json.getJSONArray("items")
        for (i in 0 until rows.length()) if (rows.getJSONObject(i).getString("kind") != "Action") old.put(rows.getJSONObject(i))
        val saved = org.json.JSONObject().put("version", 1).put("items", old).toString()
        val restored = ShortcutLayout.decode(saved)
        assertEquals(before, restored)
        assertEquals(listOf(KeyAction.Lock, KeyAction.Upload, KeyAction.Keyboard), restored.inArea(KeyArea.Pinned).map { it.action })
        assertTrue(runCatching { ShortcutLayout.decode(saved.replace("\"version\":1", "\"version\":2")) }.isFailure)
        assertTrue(runCatching { ShortcutLayout.decode(saved.replace("\"version\":1", "\"version\":3")) }.isFailure)

        val esc = restored.items.first { it.label == "Esc" }
        val pinned = restored.place(esc, KeyArea.Pinned)
        assertFalse(pinned.fits(custom, KeyArea.Pinned))
        assertTrue(pinned.fits(pinned.inArea(KeyArea.Pinned).last(), KeyArea.Pinned))
        assertTrue(runCatching { pinned.place(custom, KeyArea.Pinned) }.isFailure)
        assertEquals(pinned, ShortcutLayout.decode(pinned.encode()))
        assertEquals(3, pinned.reset().inArea(KeyArea.Pinned).size)

        // A backup made before pinned keys still restores.
        initializeEncryptedKeys()
        val field = "extra." + ShortcutNote
        val raw = org.json.JSONObject().put(field, android.util.Base64.encodeToString(saved.toByteArray(), android.util.Base64.NO_WRAP))
        assertTrue(storage.prepareBackup(raw.toString().toByteArray()).containsKey(field))
    }

    @Test fun pinnedKeysCanBeCustomized() {
        LocalShellStore(compose.activity).saveSettings(AppSettings(appearance = "Dark", accent = "Peach"))
        initializeEncryptedKeys()
        launchApp()
        compose.onNodeWithText("Sessions").performClick()
        compose.onNodeWithText("Customize shortcut keys").performScrollTo().performClick()
        val list = compose.onNodeWithTag("shortcut-list")
        list.performScrollToNode(hasContentDescription("Manage Esc"))
        compose.onNodeWithContentDescription("Manage Esc").performClick()
        compose.onNodeWithText("Move to Pinned keys").performClick()
        list.performScrollToNode(hasText("4 of 4"))
        capture("pinned-editor")
        // Full: the menu and the form no longer offer it, and a drop is refused with a reason.
        compose.onNodeWithContentDescription("Manage →").performClick()
        compose.onNodeWithText("Move to Pinned keys").assertDoesNotExist()
        compose.onNodeWithText("Move earlier").performClick()
        compose.onNodeWithText("New shortcut").performClick()
        compose.onNodeWithText("More keys").performScrollTo().assertExists()
        compose.onNodeWithText("Pinned keys").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        val from = compose.onNodeWithTag("shortcut-key:↓").fetchSemanticsNode().boundsInRoot
        val to = compose.onNodeWithTag("shortcut-action:Upload").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("shortcut-key:↓").performTouchInput {
            down(center)
            moveTo(center, 800)
            repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, (to.center.y - from.center.y) / 10), 20) }
            up()
        }
        compose.onNodeWithText("Pinned keys is full", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Manage Upload file").performClick()
        compose.onNodeWithText("Edit").assertDoesNotExist()
        compose.onNodeWithText("Delete").assertDoesNotExist()
        compose.onNodeWithText("Move to Available").performClick()
        compose.onNodeWithText("Pinned keys is full", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        assertEquals(listOf("Lock keyboard", "Keyboard", "Esc"), storage.shortcuts().inArea(KeyArea.Pinned).map { it.label })
        assertEquals(KeyArea.Bar, storage.shortcuts().items.first { it.label == "↓" }.area)
    }

    private fun pinnedBars(name: String, dark: Boolean, scale: Float = 1f) {
        val defaults = ShortcutLayout.defaults()
        fun ShortcutLayout.move(id: String, area: KeyArea) = place(items.first { it.id == id }, area)
        val custom = Shortcut("custom:demo", "Restart nginx", KeyKind.Insert, "x", KeyArea.Pinned, KeySymbol.Bolt)
        val layout = defaults.move("action:Upload", KeyArea.Available).move("action:Lock", KeyArea.Bar)
            .move("key:Ctrl", KeyArea.Pinned).place(custom, KeyArea.Pinned).move("action:Assistant", KeyArea.Pinned)
            .let { it.place(it.items.first { key -> key.action == KeyAction.Paste }, KeyArea.Menu, 0) }
        val actions = mutableListOf<KeyAction>()
        val keys = mutableListOf<String>()
        var ai by mutableStateOf(true)
        compose.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(density.density, scale)) {
                ShellyTheme("Peach", if (dark) "Dark" else "Light") {
                    Column(Modifier.fillMaxSize().background(com.shelly.app.ui.theme.ShellColors.Ink),
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        com.shelly.app.ui.terminal.FilesConnectionBar(
                            listOf(com.shelly.app.ui.terminal.WorkspaceDockItem("1", "Production web",
                                com.shelly.app.ui.terminal.WorkspaceTabType.Files)), "Files:1", {}, true, {}, {}, {})
                        TerminalKeyBar("", false, { actions += it }, defaults, {}, { true }) {}
                        TerminalKeyBar("Ctrl", false, { actions += it }, layout, {},
                            { it.action != KeyAction.Paste }, shown = { it != KeyAction.Assistant || ai }) { keys += it.label }
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("AI Assistant").assertIsDisplayed().performClick()
        compose.onAllNodesWithContentDescription("Show keyboard")[1].assertIsDisplayed().performClick()
        assertEquals(listOf(KeyAction.Assistant, KeyAction.Keyboard), actions)
        compose.onNodeWithContentDescription("Restart nginx").assertIsDisplayed().performClick()
        compose.onAllNodesWithContentDescription("Ctrl")[1].assertIsOn().performClick()
        assertEquals(listOf("Restart nginx", "Ctrl"), keys)
        // An armed pinned key is already visible, so More keys keeps its own icon.
        compose.onAllNodesWithContentDescription("More keys").assertCountEquals(2)
        val rail = compose.onAllNodesWithTag("pinned-keys")[1].getUnclippedBoundsInRoot()
        assertTrue("$rail", rail.right - rail.left <= 230.dp)
        capture(name)
        compose.onAllNodesWithContentDescription("More keys")[1].performClick()
        compose.onNodeWithContentDescription("Paste from clipboard").assertIsNotEnabled()
        capture("$name-tray")
        compose.runOnIdle { ai = false }
        compose.onNodeWithContentDescription("AI Assistant").assertDoesNotExist()
    }

    private fun agentBar(name: String, dark: Boolean, scale: Float = 1f) {
        val layout = ShortcutLayout.defaults().let { it.place(it.items.first { key -> key.action == KeyAction.Paste }, KeyArea.Pinned) }
        val done = mutableListOf<String>()
        val kind = com.shelly.app.data.agents.AgentKind.Pi
        var session by mutableStateOf(com.shelly.app.ui.agents.AgentSession(kind, "h", "Pi", com.shelly.app.data.agents.AgentPane("42", "%1", "main", "pts/1", false, "/srv/app", "", kind),
            com.shelly.app.data.agents.AgentState.Ready, "app", "", 0, null, null, true))
        var chat by mutableStateOf(false)
        val choices = listOf(com.shelly.app.ui.agents.AttachChoice("File", com.shelly.app.ui.components.ShellIcons.AttachFile) { done += "File" })
        compose.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, scale)) {
                ShellyTheme("Sky", if (dark) "Dark" else "Light") {
                    Column(Modifier.fillMaxSize().background(com.shelly.app.ui.theme.ShellColors.Ink), verticalArrangement = Arrangement.Bottom) {
                        TerminalKeyBar("", false, { done += it.name }, layout, {}, { true }, shown = { it == KeyAction.Keyboard || it == KeyAction.Paste },
                            leading = { com.shelly.app.ui.agents.AgentBarStart(session, { done += "Chat"; Unit }.takeIf { chat }, choices) },
                            trailing = { keys -> com.shelly.app.ui.agents.AgentBarEnd(session, { done += "Mic" }, keys, { done += "Stop" }) { done += "Enter" } }) { done += it.label }
                    }
                }
            }
        }
        // Everything that must always be there fits, whatever is pinned.
        for (label in listOf("Attach", "More keys", "Tab", "Dictate", "Show keyboard", "Press Enter")) {
            compose.onNodeWithContentDescription(label).assertIsDisplayed()
            val box = compose.onNodeWithContentDescription(label).getUnclippedBoundsInRoot()
            assertTrue("$label $box", box.left >= 0.dp && box.right <= compose.onRoot().getUnclippedBoundsInRoot().right)
        }
        capture(name)
        for (label in listOf("Dictate", "Show keyboard", "Press Enter", "Paste from clipboard", "Attach")) compose.onNodeWithContentDescription(label).performClick()
        compose.onNodeWithText("File").performClick()
        assertEquals(listOf("Mic", "Keyboard", "Enter", "Paste", "File"), done)
        done.clear()
        compose.runOnIdle { chat = true; session = session.copy(state = com.shelly.app.data.agents.AgentState.Working) }
        compose.onNodeWithContentDescription("Press Enter").assertDoesNotExist()
        compose.onNodeWithContentDescription("Stop Pi").performClick()
        compose.onNodeWithContentDescription("Show chat").performClick()
        assertEquals(listOf("Stop", "Chat"), done)
        capture("$name-working")
        compose.runOnIdle { session = session.copy(online = false) }
        for (label in listOf("Stop Pi", "Dictate")) compose.onNodeWithContentDescription(label).assertIsNotEnabled()
    }

    @Test @Config(qualifiers = "w320dp-h740dp-xhdpi") fun agentBarNarrowLargeText() = agentBar("agent-bar-narrow", true, 2f)
    @Test @Config(qualifiers = "w360dp-h740dp-xhdpi") fun agentBarDark() = agentBar("agent-bar-dark", true)
    @Test fun agentBarLight() = agentBar("agent-bar-light", false)
    @Test @Config(qualifiers = "w1000dp-h700dp-xhdpi") fun agentBarTablet() = agentBar("agent-bar-tablet", true)

    @Test @Config(qualifiers = "w320dp-h740dp-xhdpi") fun pinnedBarsNarrow() = pinnedBars("pinned-narrow", true)
    @Test fun pinnedBarsLight() = pinnedBars("pinned-light", false)
    @Test fun pinnedBarsLargeText() = pinnedBars("pinned-large", true, 1.3f)
    @Test @Config(qualifiers = "w1000dp-h700dp-xhdpi") fun pinnedBarsTablet() = pinnedBars("pinned-tablet", true)

    private fun initializeEncryptedKeys(){
        ServiceLocator.initialize(compose.activity)
        val aes=javax.crypto.KeyGenerator.getInstance("AES").apply{init(256)}.generateKey()
        LocalShellStore::class.java.getDeclaredField("encryptionKey").apply{isAccessible=true;set(storage,{aes})}
    }

    @Test fun agentsKeepTheirOwnKeys() {
        LocalShellStore(compose.activity).saveSettings(AppSettings(appearance = "Dark", accent = "Peach"))
        initializeEncryptedKeys()
        // Until agents have their own keys, they follow the shell's, without what only a shell can do.
        val tab = ShortcutLayout.defaults().let { it.place(it.items.first { key -> key.label == "Tab" }, KeyArea.Menu) }
        storage.note(ShortcutNote, tab.encode())
        assertEquals("Ctrl", storage.agentShortcuts().inArea(KeyArea.Bar).first().label)
        assertEquals(listOf(KeyAction.Keyboard), storage.agentShortcuts().inArea(KeyArea.Pinned).map { it.action })
        launchApp()
        features()
        compose.onNodeWithText("Shortcuts").performClick()
        capture("agent-keys-row")
        compose.onNodeWithText("Customize agent keys").performClick()
        compose.onNodeWithText("Agent keys").assertIsDisplayed()
        capture("agent-keys-editor")
        val list = compose.onNodeWithTag("shortcut-list")
        list.performScrollToNode(hasContentDescription("Manage Esc"))
        compose.onNodeWithContentDescription("Manage Esc").performClick()
        compose.onNodeWithText("Move to Shortcut bar").performClick()
        compose.onNodeWithText("New shortcut").performClick()
        compose.onNodeWithText("Label").performTextInput("Mode")
        compose.onNodeWithText("Special key").performScrollTo().performClick()
        compose.onNodeWithText("Esc").performScrollTo().performClick()
        compose.onNodeWithText("Shift+Tab").performScrollTo().performClick()
        compose.onNodeWithText("Shortcut bar").performScrollTo().performClick()
        compose.onNodeWithText("Add shortcut").performScrollTo().performClick()
        list.performScrollToNode(hasContentDescription("Manage Paste"))
        for (shellOnly in listOf("Lock keyboard", "Upload file", "Find output")) compose.onNodeWithContentDescription("Manage $shellOnly").assertDoesNotExist()
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        assertEquals(listOf("Esc", "Shift+Tab"), storage.agentShortcuts().inArea(KeyArea.Bar).takeLast(2).map { it.value })
        assertEquals(tab, storage.shortcuts())

        val backup = storage.export(false, false, false)
        assertTrue(storage.prepareBackup(backup).containsKey("extra.$AgentShortcutNote"))
        val bad = org.json.JSONObject().put("extra.$AgentShortcutNote", android.util.Base64.encodeToString("{}".toByteArray(), android.util.Base64.NO_WRAP))
        assertTrue(runCatching { storage.prepareBackup(bad.toString().toByteArray()) }.isFailure)
    }

    @Test fun agentTerminalOpensItsKeyEditor() {
        initializeEncryptedKeys()
        val vm = com.shelly.app.ui.terminal.TerminalViewModel(ServiceLocator.repo, { false })
        val tab = com.shelly.app.ui.terminal.TerminalTab("t", "host")
        compose.setContent {
            ShellyTheme("Sky", "Dark") {
                com.shelly.app.ui.agents.TerminalPane(vm, tab, AppSettings(), emptyList(), Modifier.fillMaxSize(), mutableListOf(), true, false, null) {}
            }
        }
        compose.onNodeWithContentDescription("Esc").assertDoesNotExist()
        compose.onNodeWithContentDescription("More keys").performClick()
        compose.onNodeWithText("Customize shortcut keys").performClick()
        compose.onNodeWithText("Agent keys").assertIsDisplayed()
        compose.onNodeWithTag("shortcut-list").performScrollToNode(hasContentDescription("Manage Esc"))
        compose.onNodeWithContentDescription("Manage Esc").performClick()
        compose.onNodeWithText("Move to Pinned keys").performClick()
        compose.onNodeWithText("Save").performClick()
        // The open terminal has the new key at once.
        compose.onNodeWithContentDescription("Esc").assertIsDisplayed()
        assertTrue(storage.note(ShortcutNote).isEmpty())
    }

    @Test fun revisionShortcutDragAndCreate(){
        LocalShellStore(compose.activity).saveSettings(AppSettings(appearance="Dark",accent="Peach"))
        initializeEncryptedKeys()
        launchApp()
        features()
        compose.onNodeWithText("Shortcuts").performClick()
        compose.onNodeWithText("Customize shortcut keys").performClick()
        capture("shortcut-editor")
        compose.onNodeWithTag("shortcut-key:Tab").performTouchInput{
            down(center)
            moveTo(center,800)
            repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f,height*.145f),20) }
            up()
        }
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        assertEquals("Ctrl",storage.shortcuts().inArea(KeyArea.Bar).first().label)
        compose.onNodeWithText("Customize shortcut keys").performClick()
        compose.onNodeWithContentDescription("Manage Tab").performClick()
        compose.onNodeWithText("Move to More keys").performClick()
        compose.onNodeWithText("New shortcut").performClick()
        compose.onNodeWithText("Label").performTextInput("Interrupt")
        compose.onNodeWithText("Snippet").assertExists()
        capture("new-shortcut")
        compose.onNodeWithText("Add shortcut").performScrollTo().performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        val menu=storage.shortcuts().inArea(KeyArea.Menu)
        assertTrue(menu.any{it.label=="Tab"})
        assertEquals("Ctrl+C",menu.last().value)
        assertEquals("Interrupt",menu.last().label)
    }

    @Test fun revisionDragBetweenSectionsAndReset(){
        initializeEncryptedKeys()
        launchApp()
        compose.onNodeWithText("Sessions").performClick()
        compose.onNodeWithText("Customize shortcut keys").performScrollTo().performClick()
        compose.onNodeWithTag("shortcut-list").performScrollToNode(hasContentDescription("Manage ↓"))
        val start=compose.onNodeWithTag("shortcut-key:→").fetchSemanticsNode().boundsInRoot.center.y
        val end=compose.onNodeWithTag("shortcut-action:Lock").fetchSemanticsNode().boundsInRoot.let{it.top+it.height/4}
        compose.onNodeWithTag("shortcut-key:→").performTouchInput {
            down(center)
            moveTo(center,800)
            repeat(10){moveBy(androidx.compose.ui.geometry.Offset(0f,(end-start)/10),20)}
            up()
        }
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        assertEquals("→",storage.shortcuts().inArea(KeyArea.Pinned).first().label)
        compose.onNodeWithText("Customize shortcut keys").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Reset shortcut keys").performClick()
        compose.onNodeWithText("Confirm").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        assertEquals(ShortcutLayout.defaults(),storage.shortcuts())
    }

    @Test fun revisionProductionReviewRequiresSecondTap(){
        LocalShellStore(compose.activity).saveHosts(listOf(Host("prod","Production host","edge.example.org",username="ops")))
        initializeEncryptedKeys()
        storage.note("prod.prod","yes")
        launchApp()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Automation").performScrollTo().performClick()
        compose.onNodeWithText("Disk usage").performClick()
        compose.onNodeWithText("Targets").performClick()
        compose.onNodeWithText("Ungrouped").performScrollTo().performClick()
        compose.onNodeWithText("Targets · 0").assertExists()
        compose.onNode(isToggleable()).performScrollTo().performClick()
        compose.onNodeWithText("Review step").performScrollTo().performClick()
        compose.onNodeWithText("Review production").performClick()
        compose.onNodeWithText("Confirm production action").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Results").performClick()
        compose.onNodeWithText("No runs yet").assertExists()
    }

    @Test fun revisionTerminalMenu(){
        val extra=Shortcut("custom:demo","Inspect",KeyKind.Snippet,"id",KeyArea.Menu)
        val keys=ShortcutLayout.defaults()
        val layout=keys.place(extra,KeyArea.Menu,0)
        var hit:Shortcut?=null
        var opened=false
        compose.setContent {
            ShellyTheme {
                com.shelly.app.ui.terminal.TerminalKeyBar("",false,{},layout,{opened=true},{true}){hit=it}
            }
        }
        compose.onNodeWithContentDescription("More keys").performClick()
        compose.onNodeWithText("Inspect").performClick()
        assertEquals(extra,hit)
        compose.onNodeWithContentDescription("More keys").performClick()
        compose.onNodeWithText("Customize shortcut keys").performClick()
        assertTrue(opened)
    }

    @Test fun partialSettingsUseCurrentDefaults() {
        val store = LocalShellStore(compose.activity)
        store.prefs.edit().putString("settings", """{"accent":"Mint","fontSize":18}""").commit()
        assertEquals("System", store.settings().appearance)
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

    @Test
    @Config(sdk = [26, 31], qualifiers = "w360dp-h740dp-xhdpi")
    fun navigationAcrossAndroidVersions() {
        launchApp()
        compose.onNodeWithText("Quick connect").assertIsDisplayed()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("SSH keys").assertIsDisplayed()
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithContentDescription("New host").assertIsDisplayed()
    }

    @Test fun solidControlsPersistAndKeepTheDockInteractive() {
        val store = LocalShellStore(compose.activity)
        val initial = store.settings()
        launchApp()
        compose.onNodeWithText("Settings").performClick()
        // Scroll General to the top so a physical tap clears the floating navigation.
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        compose.onNodeWithText("Reduce transparency").assertIsOff().performClick().assertIsOn()
        assertEquals(initial.copy(reduceTransparency = true), LocalShellStore(compose.activity).settings())
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithContentDescription("New host").assertIsDisplayed()
        compose.onNodeWithText("Settings").performClick()
        // Scroll General to the top so a physical tap clears the floating navigation.
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        compose.onNodeWithText("Reduce transparency").assertIsOn().performClick()
        assertEquals(initial, store.settings())
    }

    @Test fun nativeIconCatalog() {
        var dark by mutableStateOf(false)
        var files by mutableStateOf(false)
        val samples = listOf(".ssh", "Downloads", "src", ".git", "node_modules", "Documents",
            "app.py", "config.yml", "Dockerfile", "readme.md", "app.kt", "build.js",
            "id_rsa", "photo.png", "app.apk", "init.sh", "run.log", "data.zip",
            "site.html", "server.go", "local.db", "image.svg", "app.json", "logo.tsx")
        compose.setContent {
            ShellyTheme("Blue", if (dark) "Dark" else "Light") {
                Column(Modifier.fillMaxSize().background(ShellColors.Ink).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    androidx.compose.material3.Text(if (files) "Files" else "Operating systems",
                        style = androidx.compose.material3.MaterialTheme.typography.headlineSmall)
                    if (files) {
                        samples.chunked(4).forEachIndexed { i, line ->
                            Row(Modifier.fillMaxWidth()) {
                                for (item in line) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    com.shelly.app.ui.components.FileIcon(RemoteFile(item, i == 0 || item == "node_modules" || item == "Documents"), 44.dp)
                                    androidx.compose.material3.Text(item, style = androidx.compose.material3.MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    } else {
                        OsType.entries.chunked(3).forEach { line ->
                            Row(Modifier.fillMaxWidth()) {
                                for (os in line) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    com.shelly.app.ui.components.OsIcon(os, 44.dp)
                                    androidx.compose.material3.Text(os.label, style = androidx.compose.material3.MaterialTheme.typography.labelSmall)
                                }
                                repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
        for (showFiles in listOf(false, true)) for (night in listOf(false, true)) {
            compose.runOnIdle { files = showFiles; dark = night }
            capture((if (showFiles) "file-art" else "systems") + (if (night) "-dark" else "-light"))
        }
        for (kind in com.shelly.app.ui.components.FileKind.entries)
            assertTrue(kind.name, kind.glyph()?.root?.size?.let { it > 0 } ?: (kind == com.shelly.app.ui.components.FileKind.Folder))
    }

    @Test fun searchableSystemOverrideAndReset() {
        var host by mutableStateOf(Host("demo", "Demo", "example.org", detectedOs = OsType.DEBIAN))
        compose.setContent { ShellyTheme { com.shelly.app.ui.components.SystemPicker(host) {
            host = host.copy(os = it, detectedOs = null)
        } } }
        compose.onNodeWithContentDescription("Choose operating system").performClick()
        captureOverlay("system-picker", isDialog())
        compose.onNode(hasSetTextAction()).performTextInput("ubun")
        compose.onNodeWithText("Ubuntu").performClick()
        assertEquals(OsType.UBUNTU, host.displayOs)
        compose.onNodeWithContentDescription("Choose operating system").performClick()
        compose.onNodeWithText("Automatic").performClick()
        assertEquals(OsType.UNKNOWN, host.displayOs)
    }

    @Test fun allWorkspaceSymbolsLoad() {
        val symbols = com.shelly.app.ui.components.ShellIcons
        val getters = symbols.javaClass.declaredMethods.filter {
            it.parameterCount == 0 && it.returnType == androidx.compose.ui.graphics.vector.ImageVector::class.java
        }
        assertTrue(getters.size >= 80)
        for (getter in getters) {
            getter.isAccessible = true // Include private compact-size variants.
            val icon = getter.invoke(symbols) as androidx.compose.ui.graphics.vector.ImageVector
            assertTrue(icon.name, icon.root.size > 0)
        }
    }

    @Test fun networkHistoryShowsBothDirections() {
        val traffic = List(24) { index ->
            com.shelly.app.ui.navigation.NetworkRate(1024L * (index % 5 + 1), 16L * index)
        }
        compose.setContent {
            ShellyTheme(appearance = "Dark") {
                DockScaffold(Tab.MonitorTab, 1, false, {}) {
                    Box(Modifier.weight(1f)) {
                        com.shelly.app.ui.navigation.Page("Monitor") {
                            com.shelly.app.ui.navigation.HistoryCard(traffic.mapIndexed { index, rate ->
                                com.shelly.app.ui.navigation.HealthSample(1_700_000_000_000L + index * 5_000L, network = rate)
                            }, 5)
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Network").performClick().assertIsSelected()
        compose.onAllNodesWithText("Received").onFirst().assertIsDisplayed()
        compose.onAllNodesWithText("Sent").onFirst().assertIsDisplayed()
        compose.onNodeWithText("Peak 368 B/s", substring = true).assertExists()
        capture("network")
    }

    @Test fun monitorControlsAndWorkloads() {
        val host = Host("one", "Studio", "edge.example.org", username = "alex")
        val raw = healthRaw
        var requested = ""
        var reviewed = ""
        var refreshes = 0
        compose.setContent {
            var mode by remember { mutableStateOf("Health") }
            var target by remember { mutableStateOf("") }
            var paused by remember { mutableStateOf(false) }
            var seconds by remember { mutableIntStateOf(5) }
            var order by remember { mutableStateOf("CPU") }
            val output = when (mode) {
                "Health" -> raw
                "Processes" -> "PID USER %CPU %MEM ELAPSED COMMAND\n781 alex 32.8 5.7 02:05 node\n323 root 14.1 8.0 01:01 worker pool\n877 dev 3.7 2.2 00:24 redis"
                "Services" -> "nginx.service loaded active running Web server\n● cache.service loaded failed failed Cache service"
                "Docker", "Podman" -> "a12cdf studio-api Up 3 hours\nf8dc12 database Exited (0) 4 hours ago"
                else -> "19:15:02  Starting listener\n19:15:03  Server is ready\n19:16:43  WARN Slow request\n19:16:54  Worker started"
            }
            ShellyTheme("Peach") {
                DockScaffold(Tab.MonitorTab, 1, false, {}) {
                    Box(Modifier.weight(1f)) {
                        com.shelly.app.ui.navigation.MonitorView(
                            listOf(host), host, mode, target,
                            com.shelly.app.ui.navigation.MonitorReading(output, "19:17:53", paused = paused, interval = seconds, order = order,
                                health = com.shelly.app.ui.navigation.parseHealth(raw), cores = listOf(5.4f, 3.5f), history = healthSamples()),
                            {}, { section, name -> mode = section; target = name }, { paused = !paused },
                            { seconds = it }, { refreshes++ }, { order = it }, { reviewed = it }, false, "", false,
                        ) { requested = it }
                    }
                }
            }
        }
        compose.onNodeWithText("40.2 %").assertIsDisplayed()
        capture("monitor-health")
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.onNodeWithContentDescription("Refresh").performClick()
        assertEquals(1, refreshes)
        compose.onNodeWithText("Paused").assertIsDisplayed()
        compose.onNodeWithContentDescription("Refresh interval").performClick()
        compose.onNodeWithText("15s").performClick()
        compose.onNodeWithText("15s").assertIsDisplayed()
        compose.onNodeWithContentDescription("Resume").performClick()
        compose.onNode(hasText("Processes") and isSelectable()).performClick()
        compose.onNodeWithText("node").assertIsDisplayed()
        capture("monitor-processes")
        compose.onNodeWithContentDescription("Sort processes").performClick()
        compose.onNodeWithText("Memory").performClick()
        compose.onNodeWithText("Memory").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("worker")
        compose.onNodeWithText("node").assertDoesNotExist()
        compose.onNodeWithText("Review with AI").performClick()
        assertTrue(reviewed.contains("worker pool") && !reviewed.contains("node"))
        compose.onNodeWithContentDescription("Actions for worker pool").performClick()
        assertEquals("", requested)
        compose.onNodeWithText("Terminate").performClick()
        assertTrue(requested.contains("'worker pool'") && requested.endsWith("kill -TERM 323"))
        compose.onNodeWithText("Services").performClick()
        compose.onNodeWithText("nginx").assertIsDisplayed()
        capture("monitor-services")
        compose.onAllNodesWithText("Logs").onFirst().performClick()
        compose.onNodeWithText("nginx.service").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back to Services").performClick()
        compose.onNodeWithText("Docker").performScrollTo().performClick()
        capture("monitor-containers")
        compose.onAllNodesWithText("Logs").onFirst().performClick()
        compose.onNodeWithText("Docker logs").assertExists()
        compose.onNodeWithText("Podman").performScrollTo().performClick()
        compose.onNodeWithText("studio-api").assertIsDisplayed()
        compose.onNodeWithText("Journal").performScrollTo().performClick()
        capture("monitor-journal")
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun sharedHostPickerWithDuplicatesAndOptionalSelection() {
        val hosts = listOf(Host("a", "Lab", "a.local", username = "alex"),
            Host("b", "Lab", "b.local", username = "sam", favorite = true),
            Host("c", "Archive", "archive.net"))
        var chosen: Host? by mutableStateOf(hosts.first())
        compose.setContent {
            ShellyTheme("Sky", "Dark") {
                com.shelly.app.ui.components.HostSelector(hosts, chosen, title = "Jump host",
                    clear = { chosen = null }) { chosen = it }
            }
        }
        compose.onNodeWithContentDescription("Change host").performClick()
        compose.onNodeWithText("Pinned").assertIsDisplayed()
        captureOverlay("jump-host-picker", isDialog())
        compose.onNode(hasSetTextAction()).performTextInput("missing")
        compose.onNodeWithText("No matching hosts").assertIsDisplayed()
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.onNode(hasSetTextAction()).performTextInput(" SAM ")
        compose.onNodeWithText("sam@b.local:22").performClick()
        assertEquals("b", chosen?.id)
        compose.onNodeWithContentDescription("Change host").performClick()
        compose.onNodeWithText("None").performClick()
        assertEquals(null, chosen)
        compose.onNodeWithContentDescription("Change host").performClick()
        compose.onNodeWithContentDescription("Close host picker").performClick()
        assertEquals(null, chosen)
    }

    @Test fun deletedHostIsOnlyAHistoryFilter() {
        var selected: String? by mutableStateOf(null)
        val entries = listOf(HostChoice("old", "Old server", null), HostChoice(Host("new", "New server", "new.local")))
        compose.setContent {
            ShellyTheme {
                com.shelly.app.ui.components.HostChoiceList(entries, selected, {}, "Filter by host", "All hosts",
                    { selected = null }) { selected = it.id }
            }
        }
        compose.onNodeWithText("Removed host").performClick()
        compose.onNodeWithText("Old server").assertIsSelected()
        assertEquals("old", selected)
        compose.onNodeWithText("All hosts").performClick()
        assertEquals(null, selected)
    }

    @Test fun largePickerFiltersToLastHostAndUpdatesWhenListChanges() {
        var hosts by mutableStateOf(List(1000) { Host("id$it", "Server $it", "node$it.example") })
        compose.setContent {
            ShellyTheme {
                com.shelly.app.ui.components.ShellyHostPicker(hosts, null, {}) { error("Unexpected selection") }
            }
        }
        compose.onNodeWithText("Server 999").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextInput("NODE999")
        compose.onNodeWithText("Server 999").assertIsDisplayed()
        compose.runOnIdle { hosts = emptyList() }
        compose.onNodeWithText("No available hosts").assertIsDisplayed()
    }

    @Test fun commandPickerKeepsHistoryOrderAndSearchesDetails() {
        var result = ""
        compose.setContent {
            ShellyTheme {
                com.shelly.app.ui.components.ShellyTextPicker("Run from history", "Search commands",
                    listOf("whoami", "date"), { it }, { it }, { if (it == "date") "Yesterday" else "Today" },
                    {}, { result = it }, sorted = false, monospaceTitle = true)
            }
        }
        val newest = compose.onNodeWithText("whoami").fetchSemanticsNode().boundsInRoot.top
        assertTrue(newest < compose.onNodeWithText("date").fetchSemanticsNode().boundsInRoot.top)
        captureOverlay("command-picker", isDialog())
        compose.onNode(hasSetTextAction()).performTextInput("yesterday")
        compose.onNodeWithText("whoami").assertDoesNotExist()
        compose.onNodeWithText("date").performClick()
        assertEquals("date", result)
    }

    @Test @Config(qualifiers = "w640dp-h320dp-land-xhdpi")
    fun hostFilterSurvivesStateRestoreInShortWindow() {
        val restore = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        val hosts = listOf(Host("1", "Studio", "edge.dev"), Host("2", "Lab", "pi.local"))
        var selected = ""
        var keyboard by mutableStateOf(false)
        restore.setContent {
            ShellyTheme("Mint", "Light") {
                Box(Modifier.fillMaxWidth().height(if (keyboard) 226.dp else 310.dp)) {
                    com.shelly.app.ui.components.HostChoices(hosts, null, {}) { selected = it.id }
                }
            }
        }
        compose.onNode(hasSetTextAction()).performTextInput("pi.local")
        compose.runOnIdle { keyboard = true }
        compose.onNodeWithText("Lab").performScrollTo().assertIsDisplayed()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Studio").assertDoesNotExist()
        compose.onNodeWithText("Lab").performScrollTo().performClick()
        assertEquals("2", selected)
    }

    @Test fun hostPickerFilteringAndSelection() {
        var selected = ""
        val hosts = listOf(Host("1", "Studio", "edge.example.org", username = "alex", favorite = true),
            Host("2", "Home lab", "pi.local", username = "dev", os = OsType.RASPI))
        compose.setContent {
            ShellyTheme("Peach") {
                androidx.compose.material3.Surface(color = com.shelly.app.ui.theme.ShellColors.Surface) {
                    com.shelly.app.ui.components.HostChoices(hosts, "1", {}) { selected = it.id }
                }
            }
        }
        compose.onNodeWithText("Studio").assertIsSelected()
        capture("host-picker")
        compose.onNode(hasSetTextAction()).performTextInput("pi.local")
        compose.onNodeWithText("Studio").assertDoesNotExist()
        compose.onNodeWithText("Home lab").performClick()
        assertEquals("2", selected)
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun findOutputInCompactToolbar() {
        var closed = false
        val moves = mutableListOf<Int>()
        compose.setContent {
            var query by remember { mutableStateOf("sysdash") }
            ShellyTheme("Peach") {
                androidx.compose.material3.Surface(color = com.shelly.app.ui.theme.ShellColors.Surface) {
                    com.shelly.app.ui.terminal.FindOutput(query, { query = it }, { _, dir, reply ->
                        moves.add(dir)
                        reply(com.shelly.app.ui.terminal.SearchHits(2 + dir, 4))
                    }) { closed = true }
                }
            }
        }
        compose.mainClock.advanceTimeBy(240)
        compose.onNodeWithContentDescription("Match 2 of 4").assertIsDisplayed()
        capture("find-output")
        compose.onNodeWithContentDescription("Previous match").performClick()
        compose.onNodeWithContentDescription("Match 1 of 4").assertIsDisplayed()
        compose.onNodeWithContentDescription("Next match").performClick()
        compose.onNodeWithContentDescription("Match 3 of 4").assertIsDisplayed()
        assertEquals(listOf(0, -1, 1), moves)
        compose.onNodeWithContentDescription("Close search").performClick()
        assertTrue(closed)
    }

    @Test @Config(qualifiers = "w320dp-h720dp-xhdpi")
    fun compactMonitorAndActionMenu() {
        val host = Host("one", "Home lab", "home.example.org", username = "pi")
        compose.setContent {
            ShellyTheme("Sky", "Light") {
                DockScaffold(Tab.MonitorTab, 0, false, {}) {
                    Box(Modifier.weight(1f)) {
                        com.shelly.app.ui.navigation.MonitorView(
                            listOf(host), host, "Processes", "",
                            com.shelly.app.ui.navigation.MonitorReading(
                                "1941 dev 122.7 8.3 1-13:43:55 renderer",
                                stamp = "10:34:00", paused = true, order = "Memory",
                            ),
                            {}, { _, _ -> }, {}, {}, {}, {}, null, false, "", false, {},
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("Processes").assertIsSelected()
        capture("monitor-compact")
        compose.onNodeWithText("Podman").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Actions for renderer").performScrollTo().performClick()
        compose.onNodeWithText("Terminate").assertIsDisplayed()
    }

    @Test fun monitorRowsIgnoreHeadersAndProtectProcessNames() {
        assertEquals(null, com.shelly.app.ui.navigation.parseMonitorRow("Processes", "PID USER %CPU %MEM ELAPSED COMMAND"))
        assertEquals(null, com.shelly.app.ui.navigation.parseMonitorRow("Processes", "1 root 0 0 00:01 init"))
        assertEquals(null, com.shelly.app.ui.navigation.parseMonitorRow("Services", "access denied"))
        val item = checkNotNull(com.shelly.app.ui.navigation.parseMonitorRow("Processes", "45 dev 0.1 2.2 02:18 worker's pool"))
        assertEquals("worker's pool", item.name)
        assertTrue(item.command("Terminate").contains(com.shelly.app.data.quote(item.name)))
        assertTrue(runCatching { item.command("stop") }.isFailure)
    }

    @Test fun newTools(){
        launchApp()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Automation").performScrollTo().performClick()
        compose.onNodeWithText("Disk usage").performClick()
        compose.onNodeWithText("Command library").assertExists()
        capture("automation")
        compose.onNodeWithContentDescription("How Automation works").performClick()
        compose.onNodeWithText("Read the results").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Got it").performScrollTo().performClick()
        compose.onNodeWithText("Results").performClick()
        compose.onNodeWithText("No runs yet").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Access & tunnels").performScrollTo().performClick()
        compose.onNodeWithText("Import & keys").performClick()
        compose.onNodeWithText("OpenSSH config").assertExists()
        capture("import-keys")
        compose.onNodeWithText("Access").performClick()
        capture("access-empty")
        compose.onNodeWithContentDescription("How Access & tunnels works").performClick()
        compose.onNodeWithText("Local forwarding").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Got it").performScrollTo().performClick()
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
        compose.onNodeWithText("Targets").performClick()
        compose.onNodeWithText("Ungrouped").performScrollTo().performClick()
        compose.onNodeWithText("Targets · 1").assertExists()
        capture("automation-targets")
        compose.onNodeWithText("Review step 1").performScrollTo().performClick()
        compose.onNodeWithText("dev@build.test:22\n\ndf -h").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Review step 1").assertExists()
    }

    private val healthRaw = """
· Memory and swap
               total        used        free      shared  buff/cache   available
Mem:           11980        5680         800          40        5500        6246
Swap:           2048         459        1589
· Host
free-arm-server
Linux 6.8.0-1062-oracle
aarch64
· Clock
2505420.12 4801234.50
0.11 0.13 0.09 1/229 41231
· Process count
229
· Physical cores
2
· Root disk (KiB)
/dev/sda1 101397299 40789606 60591309 41% /
· Services running and failed
2 0
· CPU counters
cpu 20 0 30 50 0 0 0 0
cpu0 10 0 15 25 0 0 0 0
cpu1 10 0 15 25 0 0 0 0
· Interfaces
lo: 99 0 0 0 0 0 0 0 99
eth0: 144632946688 0 0 0 0 0 0 0 59914793779
""".trim()

    private fun healthSamples() = List(60) {
        com.shelly.app.ui.navigation.HealthSample(1_700_000_000_000L + it * 5_000L,
            if (it == 20) 73f else (5 + 2 * kotlin.math.sin(it / 2.5) + it % 7 * .4).toFloat(), 47.4f, 40.2f,
            com.shelly.app.ui.navigation.NetworkRate(1024L * (20 + it % 9 * 4), 1024L * (60 + it % 5 * 9)))
    }

    private fun healthPage(appearance: String, cores: List<Float> = listOf(5.4f, 3.5f)) {
        val host = Host("one", "Oracle", "edge.example.org", username = "alex")
        compose.setContent {
            ShellyTheme("Sky", appearance) {
                DockScaffold(Tab.MonitorTab, 0, false, {}) {
                    Box(Modifier.weight(1f)) {
                        com.shelly.app.ui.navigation.MonitorView(listOf(host), host, "Health", "",
                            com.shelly.app.ui.navigation.MonitorReading(healthRaw, "19:17:53",
                                health = com.shelly.app.ui.navigation.parseHealth(healthRaw), cores = cores, history = healthSamples()),
                            {}, { _, _ -> }, {}, {}, {}, {}, {}, false, "", false, {})
                    }
                }
            }
        }
    }

    private fun healthScroll(text: String) = compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(text))

    private fun captureHealth(name: String) {
        capture("$name-top")
        healthScroll("System details")
        capture("$name-history")
        healthScroll("CPU cores")
        capture("$name-system")
        healthScroll("Review with AI")
        capture("$name-cores")
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun healthDashboard() {
        healthPage("Dark", List(12) { it * 8f })
        compose.onNodeWithText("47.4 %").assertIsDisplayed()
        healthScroll("System details")
        compose.onNodeWithText("Peak 73%").assertExists()
        for (removed in listOf("2m", "15m", "1h")) compose.onNodeWithText(removed).assertDoesNotExist()
        healthScroll("CPU cores")
        compose.onNodeWithText("28d 23h 57m").assertExists()
        compose.onNodeWithText("Core 9").assertDoesNotExist()
        compose.onNodeWithText("Capacity & traffic").assertDoesNotExist()
        healthScroll("Review with AI") // Clear of the dock.
        compose.onNodeWithText("Show all 12 cores").performClick()
        compose.onNodeWithText("Core 12").performScrollTo().assertIsDisplayed()
        healthScroll("System details")
        compose.onNodeWithText("View all").performScrollTo().performClick()
        compose.onNodeWithText("All readings").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun healthDark() { healthPage("Dark"); captureHealth("health-dark") }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun healthLight() { healthPage("Light"); captureHealth("health-light") }

    @Test @Config(qualifiers = "w320dp-h690dp-xhdpi")
    fun healthNarrowDim() { healthPage("Dim"); captureHealth("health-narrow") }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi", fontScale = 1.3f)
    fun healthLargeText() { healthPage("Dark"); captureHealth("health-large") }

    @Test @Config(qualifiers = "w840dp-h1000dp-xhdpi")
    fun healthTablet() { healthPage("Light"); captureHealth("health-tablet") }

    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun terminalBarsAreSlim() {
        compose.setContent {
            ShellyTheme("Sky", "Dim") {
                androidx.compose.foundation.layout.Column {
                    Box(Modifier.testTag("slim-tabs")) {
                        com.shelly.app.ui.terminal.FilesConnectionBar(
                            listOf(com.shelly.app.ui.terminal.WorkspaceDockItem("a", "Oracle", com.shelly.app.ui.terminal.WorkspaceTabType.Terminal, connected = true)),
                            "Terminal:a", {}, true, {}, {}, {})
                    }
                    Box(Modifier.testTag("slim-find")) {
                        com.shelly.app.ui.terminal.FindOutput("disk", {}, { _, _, _ -> }) {}
                    }
                    val kind = com.shelly.app.data.agents.AgentKind.Claude
                    val agent = com.shelly.app.ui.agents.AgentSession(kind, "h", "Oracle", com.shelly.app.data.agents.AgentPane("42", "%1", "main", "pts/1", false, "/srv/app", "", kind),
                        com.shelly.app.data.agents.AgentState.Working, "Fix the login flow", "", 0, null, null, true)
                    Box(Modifier.testTag("slim-agent-keys")) {
                        TerminalKeyBar("", false, {}, ShortcutLayout.defaults(), {}, { true }, shown = { it == KeyAction.Keyboard },
                            leading = { com.shelly.app.ui.agents.AgentBarStart(agent, {}, emptyList()) },
                            trailing = { keys -> com.shelly.app.ui.agents.AgentBarEnd(agent, {}, keys, {}) {} }) {}
                    }
                    Box(Modifier.testTag("slim-keys")) {
                        TerminalKeyBar("", false, {}, ShortcutLayout.defaults(), {}, { true }) {}
                    }
                }
            }
        }
        compose.onNodeWithTag("slim-agent-keys").assertHeightIsEqualTo(46.dp)
        compose.onNodeWithTag("slim-tabs").assertHeightIsEqualTo(46.dp)
        compose.onNodeWithTag("slim-find").assertHeightIsEqualTo(40.dp)
        compose.onNodeWithTag("slim-keys").assertHeightIsEqualTo(46.dp)
        capture("terminal-bars")
        compose.onAllNodesWithTag("shortcut-rail").onLast().performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(-120f, 0f)); up() }
        capture("terminal-bars-middle")
        compose.onAllNodesWithTag("shortcut-rail").onLast().performScrollToIndex(
            ShortcutLayout.defaults().inArea(KeyArea.Bar).lastIndex)
        capture("terminal-bars-end")
    }

    @Test fun openTwoShellsAndReturn() {
        filesFixture()
        launchApp()
        compose.onNodeWithText("Dev box").performClick()
        compose.onNodeWithContentDescription("Open new tab").performClick()
        compose.onNodeWithText("New terminal").performClick()
        // The active tab and the picker share the host label. Only the picker lists the endpoint.
        compose.onNode(hasText("Dev box") and hasText("root@dev.test:22")).performClick()
        compose.onNodeWithText("Dev box #2").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Sessions").performClick()
        compose.onAllNodesWithContentDescription("Session options").assertCountEquals(2)
        capture("two-shells")
        compose.onAllNodesWithContentDescription("Session options")[0].performClick()
        compose.onNodeWithText("Close session").performClick()
        compose.onNodeWithText("Disconnect").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
        checkBottomActions("Disconnect")
        captureOverlay("session-disconnect", isDialog())
        compose.onNodeWithText("Cancel").performClick()
        compose.onAllNodesWithContentDescription("Session options").assertCountEquals(2)
        compose.onAllNodesWithContentDescription("Session options")[0].performClick()
        compose.onNodeWithText("Close session").performClick()
        compose.onNodeWithText("Disconnect").performClick()
        compose.onAllNodesWithContentDescription("Session options").assertCountEquals(1)
    }

    @Test @Config(qualifiers = "w360dp-h780dp-port-xhdpi")
    fun compactAccentRowAndSettingsTransition() {
        LocalShellStore(compose.activity).saveSettings(AppSettings(
            appearance = "Dark", accent = "Sky", background = AppBackground.DottedGrid))
        launchApp()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithContentDescription("Sky").assertIsSelected()
        val rows = com.shelly.app.ui.theme.AppAccent.entries.map {
            compose.onNodeWithContentDescription(it.name).fetchSemanticsNode().boundsInRoot.center.y
        }
        assertEquals(1, rows.distinct().size)
        capture("compact-sky")
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("Features & navigation").performClick()
            compose.mainClock.advanceTimeBy(128)
            capture("features-slide")
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithText("Monitor tab").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("App accent").assertIsDisplayed()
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
        compose.onNodeWithText("Home").assertIsSelected()
        compose.onNode(hasText("Settings") and isSelectable()).assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("SSH keys").assertIsDisplayed()
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Quick connect").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w700dp-h900dp-xhdpi")
    fun compactRailInMediumWindow() {
        wideMonitor("Light")
        compose.onNodeWithText("Settings").assertIsDisplayed()
        capture("monitor-rail")
    }

    @Test @Config(qualifiers = "w840dp-h680dp-land-xhdpi")
    fun monitorBesideExpandedSidebar() {
        wideMonitor("Dark")
        compose.onNodeWithText("Podman").assertIsDisplayed()
        capture("monitor-tablet-dark")
    }

    @Test @Config(qualifiers = "w900dp-h360dp-land-xhdpi")
    fun railScrollsInShortWindow() {
        wideMonitor("Light")
        capture("monitor-short")
        compose.onNodeWithText("Settings").performScrollTo().assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi", fontScale = 1.3f)
    fun monitorWithLargeText() {
        wideMonitor("Dark", wide = false)
        compose.onNodeWithText("node").assertIsDisplayed()
        capture("monitor-large-text")
    }

    private fun wideMonitor(appearance: String, wide: Boolean = true) {
        val host = Host("one", "Studio", "edge.example.org", username = "alex")
        val output = "781 alex 32.8 5.7 02:05 node\n323 root 14.1 8.0 01:01 worker pool\n877 dev 3.7 2.2 1-00:24:10 redis"
        compose.setContent {
            ShellyTheme("Sky", appearance) {
                DockScaffold(Tab.MonitorTab, 2, wide, {}) {
                    Box(Modifier.weight(1f)) {
                        com.shelly.app.ui.navigation.MonitorView(
                            listOf(host), host, "Processes", "",
                            com.shelly.app.ui.navigation.MonitorReading(output, stamp = "19:17:53"),
                            {}, { _, _ -> }, {}, {}, {}, {}, {}, false, "", false, {},
                        )
                    }
                }
            }
        }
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

    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun disconnectRespectsOffsetActivityAndGestureStrip() {
        var shown by mutableStateOf(true)
        compose.setContent {
            Box(Modifier.fillMaxSize().padding(top = 48.dp, bottom = 24.dp)) {
                ShellyTheme("Sky", "Dark") {
                    if (shown) com.shelly.app.ui.design.ShellyConfirmation(
                        "Close Alpine Linux?", "This will disconnect the shell. Running commands may stop.",
                        { shown = false }, "Disconnect", com.shelly.app.ui.design.Presentation.Disconnect,
                    ) { error("Cancel must not disconnect") }
                }
            }
        }
        checkBottomActions("Disconnect")
        val cancel = compose.onNodeWithText("Cancel")
        assertTrue(cancel.fetchSemanticsNode().boundsInRoot.bottom <=
            compose.activity.window.decorView.height - with(compose.density) { 54.dp.toPx() })
        cancel.performTouchInput { click() }
        compose.onNodeWithText("Cancel").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w320dp-h740dp-xhdpi", fontScale = 1.5f)
    fun narrowHomeKeepsLongHostActionsInline() {
        val host = Host("1", "web-api-staging", "staging.example.org", port = 2222, username = "long-demo-username")
        var files = ""
        var opened = false
        compose.setContent {
            ShellyTheme {
                ConnectionsScreen(listOf(host), emptyList(), { opened = true }, {}, {}, { files = it.orEmpty() },
                    {}, {}, {}, {}, { _, _ -> })
            }
        }
        val address = compose.onNodeWithText(host.endpoint, useUnmergedTree = true).performScrollTo()
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        address.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(results) }
        assertEquals(1, results.single().lineCount)
        assertTrue(results.single().isLineEllipsized(0))
        val filesButton = compose.onNodeWithContentDescription("Files on web-api-staging")
        val options = compose.onNodeWithContentDescription("Options for web-api-staging")
        val text = address.getUnclippedBoundsInRoot()
        for (action in listOf(filesButton, options)) {
            val bounds = action.assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(bounds.left >= text.right)
            assertTrue(bounds.top < text.bottom && bounds.bottom > text.top)
        }
        capture("home-inline-actions")
        filesButton.performClick()
        assertEquals(host.id, files)
        assertFalse(opened)
    }

    @Test fun lockedKeyboardActionExplainsUnlock() {
        compose.setContent {
            ShellyTheme {
                TerminalKeyBar("", false, {}, ShortcutLayout.defaults(), {}, { true }, keyboardLocked = true) {}
            }
        }
        compose.onNodeWithContentDescription("Unlock and show keyboard").assertIsDisplayed()
    }

    @Test fun recentActivityIsCenteredWithItsHeading() {
        val host = Host("1", "Dev box", "dev.example.org", username = "alex", lastConnected = "Today")
        compose.setContent {
            ShellyTheme(appearance = "Light") {
                ConnectionsScreen(listOf(host), emptyList(), {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, onRecent = {})
            }
        }
        fun center(label: String) = compose.onNodeWithText(label, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.center.y
        assertEquals(center("Recent hosts"), center("Recent connections"), 1f)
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
        var appearance by mutableStateOf("Light")
        compose.setContent {
            ShellyTheme(appearance = appearance) {
                DockScaffold(Tab.Connections, 1, false, {}) {
                    Box(Modifier.weight(1f)) {
                        ConnectionsScreen(hosts, listOf(tab), { opened = it }, { closed = it }, {}, { files = it },
                            {}, {}, {}, {}, { _, _ -> })
                    }
                }
            }
        }
        capture("connections-light")
        compose.runOnIdle { appearance = "Dark" }
        capture("connections")
        compose.onNodeWithText("Production").performTouchInput { longClick() }
        captureOverlay("host-menu", isPopup())
        compose.onNodeWithText("Browse files").performClick()
        assertEquals("2", files)
        files = null
        compose.onNode(hasSetTextAction()).performTextInput("Production")
        compose.onNodeWithText("Saved matches").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performImeAction()
        assertEquals("2", opened)
        compose.onNodeWithText("Open sessions").assertIsDisplayed()
        compose.onNodeWithContentDescription("Options for Production").performClick()
        compose.onNodeWithText("Browse files").performClick()
        assertEquals("2", files)
        compose.onNodeWithContentDescription("Close session for Dev box").performClick()
        checkBottomActions("Disconnect")
        captureOverlay("disconnect", isDialog())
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
            compose.onNodeWithContentDescription("Chat options").performClick()
            compose.onNodeWithText("Delete chat").performClick()
            compose.onNodeWithText("Delete").performClick()
            compose.onNodeWithText("How can I help?").assertExists()
            compose.onNodeWithContentDescription("Chat options").performClick()
            compose.onNodeWithText("Assistant settings").performClick()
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

    private fun filesFixture(sample: String? = null): Pair<ShellRepository, MutableList<String>> {
        val names = listOf(Host("a", "Dev box", "dev.test"), Host("b", "Lab", "lab.test"))
        LocalShellStore(compose.activity).saveHosts(names)
        ServiceLocator.initialize(compose.activity)
        val reads = mutableListOf<String>()
        val fake = object : ShellRepository by ServiceLocator.repo {
            override val settings = kotlinx.coroutines.flow.MutableStateFlow(AppSettings(backgroundSessions = false))
            override suspend fun browse(hostId: String, path: String, confirm: ConfirmHost) =
                RemoteDirectory(path.ifBlank { "/home/user" }, listOf(RemoteFile("server.py", false, sample?.length?.toLong() ?: 8170L)))
            override suspend fun readSample(hostId: String, path: String, maxBytes: Int, confirm: ConfirmHost): FileSample {
                reads.add(hostId + path)
                if (sample != null) return FileSample(sample.toByteArray(), false)
                val lines = listOf(
                    "from pathlib import Path", "", "# Read the newest reports",
                    "def recent(folder, limit=12):",
                    "    files = Path(folder).glob('*.json')",
                    "    return sorted(files)[:limit]", "",
                    "for item in recent('reports'):",
                    "    print(item.name)", "",
                ) + (1..120).map {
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

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun shortcutLetterGridSelectsLastKey() {
        var letter by mutableStateOf('C')
        compose.setContent {
            ShellyTheme("Sky", "Dark") {
                com.shelly.app.ui.terminal.ShortcutLetter(letter) { letter = it }
            }
        }
        compose.onNodeWithContentDescription("Letter").performClick()
        compose.onNodeWithText("Choose letter").assertIsDisplayed()
        compose.onNode(hasText("C") and hasAnyAncestor(isDialog())).assertIsSelected()
        captureOverlay("letters", isDialog())
        compose.onNodeWithText("Z").performScrollTo().performClick()
        compose.onNodeWithText("Choose letter").assertDoesNotExist()
        assertEquals('Z', letter)
    }

    @Test fun transferProgressAndPause() {
        val upload = Transfer("Shelly-Preview11-source.zip", TransferKind.Upload) {}
        val download = Transfer("logs.tar.gz", TransferKind.Download) {}
        upload.active = true
        download.active = true
        upload.progress(10000000).onBytes(6200000)
        download.progress(0).onBytes(4096)
        download.paused = true
        compose.setContent {
            ShellyTheme(appearance = "Dark") {
                Column(Modifier.fillMaxSize().background(ShellColors.Ink).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransferCard(upload)
                    TransferCard(download)
                }
            }
        }
        compose.onNodeWithText("Uploading · 62%").assertIsDisplayed()
        compose.onNodeWithText("Paused").assertIsDisplayed()
        capture("transfer-cards")
        compose.onNodeWithContentDescription("Resume").performClick()
        compose.onNodeWithText("Downloading").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Pause")[0].performClick()
        compose.onNodeWithText("Paused · 62%").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Cancel")[1].performClick()
        compose.runOnIdle { assertTrue(download.canceled) }
    }

    @Test @Config(qualifiers = "w320dp-h740dp-xhdpi")
    fun tmuxUnavailableAndEmptyStates() {
        var attempts = 0
        compose.setContent {
            ShellyTheme {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    com.shelly.app.ui.navigation.ShellActions(Host("dev", "Dev box", "dev.example.org"), true, {
                        when (++attempts) {
                            1 -> ResultText("", 127)
                            2 -> ResultText("no server running on /tmp/tmux-1000/default", 1)
                            else -> ResultText("unexpected error", 1)
                        }
                    }) {}
                }
            }
        }
        compose.onNodeWithText("tmux").performClick()
        compose.onNodeWithText("tmux is not installed on this host.").assertIsDisplayed()
        compose.onNodeWithText("New session").assertDoesNotExist()
        compose.onNodeWithContentDescription("Refresh tmux sessions").performClick()
        compose.onNodeWithText("No sessions yet", substring = true).assertIsDisplayed()
        compose.onNodeWithText("New session").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("bad name")
        compose.onNodeWithText("Create or attach").assertIsNotEnabled()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithContentDescription("Refresh tmux sessions").performClick()
        compose.onNodeWithText("Refresh to try again.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("tmux").performClick()
        compose.onNodeWithContentDescription("Refresh tmux sessions").assertDoesNotExist()
    }
    @Test fun recentActivityFiltersAndRemovalPreserveHosts() {
        val store = LocalShellStore(compose.activity)
        val noon = java.time.LocalDate.now().atTime(12, 0).atZone(java.time.ZoneId.systemDefault())
        fun at(hours: Long) = noon.minusHours(hours).toInstant().toEpochMilli()
        store.saveHosts(listOf(
            Host("dev", "Dev box", "dev.example.org", username = "alex", os = OsType.UBUNTU,
                lastConnected = "Today", lastConnectedAt = at(1), favorite = true, tags = listOf("staging")),
            Host("lab", "Home lab", "pi.local", username = "pi", os = OsType.RASPI,
                lastConnected = "Today", lastConnectedAt = at(3)),
            Host("db", "Database", "db.example.org", username = "admin", os = OsType.DEBIAN,
                lastConnected = "Yesterday", lastConnectedAt = at(21)),
            Host("unused", "Unused", "other.example.org"),
        ))
        ServiceLocator.initialize(compose.activity)
        val repo = ServiceLocator.repo
        var dark by mutableStateOf(false)
        var action = ""
        compose.setContent {
            val hosts by repo.hosts.collectAsState()
            ShellyTheme(appearance = if (dark) "Dark" else "Light") {
                Box(Modifier.fillMaxSize().background(ShellColors.Ink)) {
                    com.shelly.app.ui.library.RecentActivityScreen(hosts, repo, { action = "shell:$it" },
                        { action = "files:$it" }, { action = "history:$it" }, {})
                }
            }
        }
        compose.onNodeWithText("Yesterday").assertIsDisplayed()
        compose.onNodeWithText("Unused").assertDoesNotExist()
        capture("recent-light")
        compose.runOnIdle { dark = true }
        capture("recent-dark")
        compose.onNodeWithText("Pinned").performClick()
        compose.onNodeWithText("Home lab").assertDoesNotExist()
        compose.onNodeWithText("All").performClick()
        compose.onNodeWithText("Home lab").performClick()
        assertEquals("shell:lab", action)
        compose.onNodeWithContentDescription("Files on Dev box").performClick()
        assertEquals("files:dev", action)
        compose.onNodeWithContentDescription("Options for Dev box").performClick()
        compose.onNodeWithText("Command history").performClick()
        assertEquals("history:dev", action)
        compose.onNode(hasSetTextAction()).performTextInput("staging")
        compose.onNodeWithText("Database").assertDoesNotExist()
        compose.onNodeWithContentDescription("Options for Dev box").performClick()
        compose.onNodeWithText("Remove from recents").performClick()
        compose.onNodeWithText("Remove").performClick()
        compose.onNodeWithText("Reset filters").performClick()
        compose.onNodeWithText("Dev box").assertDoesNotExist()
        compose.onNodeWithText("Home lab").assertIsDisplayed()
        compose.onNodeWithContentDescription("Activity options").performClick()
        compose.onNodeWithText("Clear all recents").performClick()
        compose.onNodeWithText("Clear all").performClick()
        compose.onNodeWithText("No connections yet").assertIsDisplayed()
        val saved = store.hosts()
        assertEquals(4, saved.size)
        assertTrue(saved.single { it.id == "dev" }.favorite)
        assertTrue(saved.all { it.lastConnectedAt == 0L && it.lastConnected == null })
    }
    @Test fun tmuxSessionActions() {
        var opened: String? = null
        var killed = false
        var dark by mutableStateOf(false)
        val host = Host("dev", "Dev box", "dev.example.org", username = "alex", os = OsType.UBUNTU)
        compose.setContent {
            ShellyTheme(appearance = if (dark) "Dark" else "Light") {
                Column(Modifier.fillMaxSize().background(ShellColors.Ink).padding(16.dp)) {
                    com.shelly.app.ui.navigation.Panel(host.label, host.endpoint, system = host.displayOs) {
                        com.shelly.app.ui.navigation.ShellActions(host, true, { command ->
                            if (command.contains("tmux kill-session")) {
                                assertTrue(command.contains("=test"))
                                killed = true
                                ResultText("", 0)
                            } else {
                                assertFalse("tmux sanitizes tabs", command.contains('\t'))
                                ResultText("Welcome!\n1:0:0" + if (killed) "" else "\n3:1:test", 0)
                            }
                        }) { opened = it }
                    }
                }
            }
        }
        compose.onNodeWithText("tmux").performClick()
        compose.onNodeWithText("1 window · Detached").assertIsDisplayed()
        compose.onNodeWithText("3 windows · Attached").assertIsDisplayed()
        capture("tmux-light")
        compose.runOnIdle { dark = true }
        capture("tmux-dark")
        compose.onNodeWithText("test").performClick()
        assertEquals("test", opened)
        compose.onNodeWithContentDescription("Actions for test").performClick()
        compose.onNodeWithText("Terminate").performClick()
        assertFalse(killed)
        capture("tmux-end")
        compose.onNodeWithText("Terminate").performClick()
        compose.onNodeWithText("test").assertDoesNotExist()
        assertTrue(killed)
        compose.onNodeWithText("New session").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("build")
        compose.onNodeWithText("Create or attach").performClick()
        assertEquals("build", opened)
    }
    @Test fun appMotionPersists() {
        launchApp()
        compose.onNodeWithText("Settings").performClick()
        for (motion in listOf(AppMotion.Fast, AppMotion.Off, AppMotion.Relaxed, AppMotion.Smooth)) {
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
            compose.onNodeWithText("Animation speed").performClick()
            compose.onNode(hasText(motion.name) and hasClickAction() and isSelectable()).performClick()
            compose.runOnIdle { assertEquals(motion, LocalShellStore(compose.activity).settings().appMotion) }
            if (motion == AppMotion.Fast) capture("app-motion")
            compose.onNodeWithText("Done").performClick()
            compose.onNodeWithText("Home").performClick()
            compose.onNodeWithText("Settings").performClick()
        }
    }

    @Test fun libraryScreenshots() {
        ServiceLocator.initialize(compose.activity)
        val fake = object : ShellRepository by ServiceLocator.repo {
            override val snippets = kotlinx.coroutines.flow.MutableStateFlow(listOf(
                Snippet("disk", "Disk usage", "df -h"),
                Snippet("memory", "Memory usage", "free -h"),
                Snippet("logs", "Recent logs", "journalctl -n 50")
            ))
            override val history = kotlinx.coroutines.flow.MutableStateFlow(snippets.value.mapIndexed { index, entry ->
                CommandRecord(entry.id, "dev", "Dev box", entry.command, System.currentTimeMillis() - index * 60000L,
                    listOf(CommandSource.TYPED, CommandSource.SNIPPET, CommandSource.PASTE)[index])
            })
            override suspend fun deleteCommands(ids: Set<String>) {
                history.value = history.value.filterNot { it.id in ids }
            }
        }
        ServiceLocator::class.java.getDeclaredField("repo").apply { isAccessible = true }.set(null, fake)
        launchApp()
        compose.onNodeWithText("History").performClick()
        capture("history")
        compose.onNodeWithText("All sources").performClick()
        compose.onNode(hasText("Snippet") and hasAnyAncestor(isPopup())).performClick()
        compose.onNodeWithText("df -h").assertDoesNotExist()
        compose.onNodeWithText("free -h").assertIsDisplayed()
        compose.onNodeWithContentDescription("Copy command").performClick()
        compose.onNodeWithContentDescription("Clear displayed commands").performClick()
        compose.onNodeWithText("Delete 1 command?").assertIsDisplayed()
        compose.onNodeWithText("Clear").performClick()
        compose.onNodeWithText("Reset filters").performClick()
        compose.onNodeWithText("df -h").assertIsDisplayed()
        compose.onNodeWithText("free -h").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextInput("Dev box")
        compose.onNodeWithText("2 commands").assertExists()
        compose.onNode(hasSetTextAction()).performTextClearance()
        compose.onNodeWithText("Home").performClick()
        compose.onNodeWithText("Snippets").performClick()
        capture("snippets")
    }

    @Test fun largeEditorColorsOnlyViewportAndKeepsUndo() {
        val sample = (1..10000).joinToString("\n") { "print('Record $it')" }
        filesFixture(sample)
        launchApp()
        compose.onNodeWithText("Files").performClick()
        compose.onNodeWithText("Select a host").performClick()
        compose.onNodeWithText("Dev box").performClick()
        compose.onNodeWithText("server.py").performClick()
        awaitText("1")
        compose.onNodeWithContentDescription("Edit file").performClick()
        fun editor(view: android.view.View): com.shelly.app.ui.sftp.LargeFileEditor? {
            if (view is com.shelly.app.ui.sftp.LargeFileEditor) return view
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) {
                editor(view.getChildAt(i))?.let { return it }
            }
            return null
        }
        val field = compose.runOnIdle { requireNotNull(editor(compose.activity.window.decorView)) }
        compose.runOnIdle {
            field.setSelection(sample.length)
            field.text.insert(sample.length, "\n# end")
            field.bringPointIntoView(field.length())
        }
        compose.onNode(hasText("Ln 10001, Col 6", substring = true)).assertIsDisplayed()
        capture("large-file")
        compose.runOnIdle {
            // Robolectric may skip drawing when screenshot capture is disabled.
            val bitmap = android.graphics.Bitmap.createBitmap(field.width, field.height, android.graphics.Bitmap.Config.ARGB_8888)
            try { field.draw(android.graphics.Canvas(bitmap)) } finally { bitmap.recycle() }
            assertTrue(field.lastPaintedCharacters in 1..4096)
            assertTrue(field.scrollY > 0)
            assertEquals(sample + "\n# end", field.text.toString())
        }
        compose.onNodeWithText("Undo").performClick()
        compose.runOnIdle { assertEquals(sample, field.text.toString()) }
        compose.onNodeWithText("Redo").performClick()
        val editable = compose.runOnIdle { field.text }
        compose.runOnIdle {
            assertEquals(sample + "\n# end", field.text.toString())
            field.setSelection(0)
            for (c in "if ready:") field.text.insert(field.selectionStart, c.toString())
            field.text.insert(field.selectionStart, "\n")
        }
        compose.runOnIdle {
            assertEquals("if ready:\n    " + sample + "\n# end", field.text.toString())
            assertEquals(14, field.selectionStart)
            assertTrue(editable === field.text)
        }
        compose.onNodeWithContentDescription("File actions").performClick()
        compose.onNodeWithText("Wrap long lines").performClick()
        compose.onNode(hasText("Ln 2, Col 5", substring = true)).assertIsDisplayed()
    }

    @Test fun previewBottomAndSwitchingPreservePositionAndDraft() {
        val (_, reads) = filesFixture()
        launchApp()
        compose.onNodeWithText("Files").performClick()
        compose.onNodeWithText("Select a host").performClick()
        compose.onNodeWithText("Dev box").performClick()
        compose.onNodeWithText("server.py").performClick()
        awaitText("1")
        val toolbar = compose.onNodeWithTag("file-toolbar")
        toolbar.assertHeightIsEqualTo(48.dp)
        compose.onNodeWithContentDescription("Edit file").assertTouchHeightIsEqualTo(48.dp)
        capture("code-preview")
        compose.onNodeWithTag("PreviewScrollbar").performTouchInput {
            swipe(androidx.compose.ui.geometry.Offset(centerX, 4f), androidx.compose.ui.geometry.Offset(centerX, bottom - 1f))
        }
        compose.onNodeWithText("print('Final line a')").assertIsDisplayed()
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
        compose.onNode(hasContentDescription("Files tab, Dev box", substring = true)).performClick()
        compose.onNodeWithText(last).assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit file").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement(
            "from pathlib import Path\n\n# Read the newest reports\ndef recent(folder, limit=12):\n" +
                "    files = Path(folder).glob('*.json')\n    return sorted(files)[:limit]\n\n" +
                "for item in recent('reports'):\n\tprint(item.name)\n")
        toolbar.assertHeightIsEqualTo(48.dp)
        capture("code-edit")
        compose.onNodeWithText("Find").performScrollTo().performClick()
        captureOverlay("editor-find", isDialog())
        val search = compose.onNode(hasSetTextAction() and hasText("Search")).fetchSemanticsNode().boundsInRoot
        val replace = compose.onNode(hasSetTextAction() and hasText("Replace with")).fetchSemanticsNode().boundsInRoot
        assertEquals(search.width, replace.width, 1f)
        assertEquals(with(compose.density) { 12.dp.toPx() }, replace.top - search.bottom, 1.5f)
        compose.onNodeWithText("Close").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("unsaved draft")
        compose.onNodeWithContentDescription("Switch to terminal").performClick()
        compose.onNode(hasContentDescription("Files tab, Dev box", substring = true)).performClick()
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

    @Test fun folderReturnAndTransferKeepVisibleEntry() {
        val (base, _) = filesFixture()
        var inserted = false
        val repo = object : ShellRepository by base {
            override suspend fun browse(hostId: String, path: String, confirm: ConfirmHost): RemoteDirectory {
                val files = if (path.endsWith("/child")) listOf(RemoteFile("inside.txt", false))
                else (if (inserted) 0 else 1).rangeTo(100).map { RemoteFile("item-$it", false) }
                return RemoteDirectory(path.ifBlank { "/home" }, files)
            }
        }
        val sessions = FileSessions(repo) { true }
        compose.runOnIdle { sessions.select("a") }
        val browser = sessions.active
        compose.setContent {
            ShellyTheme {
                com.shelly.app.ui.sftp.SftpScreen(browser, {}, {}, onHosts = {}, onMinimize = {}, onBack = {})
            }
        }
        compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("item-1"))).performScrollToKey("entry:item-51")
        compose.onNodeWithText("item-51").assertIsDisplayed()
        compose.runOnIdle { browser.open("/home/child") }
        compose.onNodeWithText("inside.txt").assertIsDisplayed()
        inserted = true
        compose.onNodeWithContentDescription("Up one folder").assertDoesNotExist()
        compose.onNodeWithText("Parent folder").performClick()
        compose.waitForIdle()
        fun firstEntry() = compose.runOnIdle { browser.folderScroll.layoutInfo.visibleItemsInfo.first().key }
        assertEquals("entry:item-51", firstEntry())
        val transfer = Transfer("sample", TransferKind.Upload) {}
        val queue = com.shelly.app.ui.sftp.Transfers.items
        try {
            compose.runOnIdle { queue.add(transfer) }
            compose.waitForIdle()
            assertEquals("entry:item-51", firstEntry())
        } finally {
            compose.runOnIdle { queue.remove(transfer) }
        }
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
        compose.onNodeWithText("Token: private", substring = true).assertDoesNotExist()
        compose.onNodeWithText("[redacted]", substring = true).performTextReplacement("Build failed on line 42.")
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


    @Test fun assistantReviewUsesExactlyTheSelectedContext() {
        MockWebServer().use { server ->
            val store = LocalShellStore(compose.activity)
            store.saveSettings(store.settings().copy(appearance = "Dark", accent = "Mint"))
            store.saveAi(AiConfig(true, server.url("/v1").toString(), "local-model"), null)
            launchApp()
            compose.onNodeWithText("Library").performClick()
            compose.onNodeWithText("AI Assistant").performClick()
            capture("assistant-dark")
            compose.onNodeWithText("Try a sample log").performScrollTo().performClick()
            compose.onNodeWithText("On-device clue").assertIsDisplayed()
            compose.onNodeWithText("example-only", substring = true).assertDoesNotExist()
            capture("sample-dark")
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithText("Ask").assertDoesNotExist()
            assertEquals(0, server.requestCount)
            compose.onNodeWithText("Why did this fail?").performClick()
            compose.onNode(hasSetTextAction()).assertTextContains("What does this error tell us", substring = true)
            compose.onNode(hasSetTextAction()).performTextReplacement("Why did my backup fail?\nNo space left on device\nTOKEN=dummy-private-data")
            compose.onNodeWithContentDescription("Send question").performClick()
            compose.onNodeWithText("Request preview").assertIsDisplayed()
            compose.onNodeWithText("dummy-private-data", substring = true).assertDoesNotExist()
            compose.onNodeWithText("[redacted]", substring = true).assertExists()
            assertEquals(0, server.requestCount)
            capture("context-dark")
            compose.onNodeWithText("System instructions").performClick()
            compose.onNodeWithText("likely cause", substring = true).assertExists()
            compose.onNodeWithText("System instructions").performClick()
            val answer = "## Evidence\nThe backup reported **No space left on device**.\n\n" +
                "## Likely cause\nThe destination may be full. It could also be out of file entries (inodes).\n\n" +
                "## Next check\nCompare free space and inode usage for the backup folder. Neither check changes files."
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":${JSONObject.quote(answer)}}}]}"""))
            compose.onNodeWithText("Send").performClick()
            awaitText("Verify it")
            val payload = JSONObject(server.takeRequest().body.readUtf8())
            val messages = payload.getJSONArray("messages")
            assertEquals(2, messages.length())
            assertFalse(payload.toString().contains("dummy-private-data"))
            assertEquals("Why did my backup fail?\nNo space left on device\n[redacted]", messages.getJSONObject(1).getString("content"))
            capture("diagnosis-dark")
            compose.onNodeWithText("Verify it").performScrollTo().performClick()
            assertEquals(1, server.requestCount)
            compose.onNodeWithText("Context").performClick()
            compose.onNodeWithText("Earlier question").assertExists()
            compose.onNodeWithText("None").performClick()
            compose.onNodeWithText("Earlier question").assertDoesNotExist()
            compose.onNodeWithText("Earlier reply").assertDoesNotExist()
            compose.onNodeWithText("Edit").performClick()
            compose.onNode(hasSetTextAction()).performTextReplacement("What does an inode represent?")
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"A file record."}}]}"""))
            compose.onNodeWithContentDescription("Send question").performClick()
            awaitText("A file record.")
            val next = JSONObject(server.takeRequest().body.readUtf8()).getJSONArray("messages")
            assertEquals(2, next.length())
            assertEquals("What does an inode represent?", next.getJSONObject(1).getString("content"))
            assertFalse(next.toString().contains("backup"))
        }
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun assistantNarrowOutputReviewAndUndoAreLocal() {
        val requests = mutableListOf<List<AiMessage>>()
        val terminalLog = listOf("scheduled job", "TOKEN=example-private", "preparing archive", "copying report",
            "ERROR: no space left", "stopping copy", "job finished", "normal system activity").joinToString("\n")
        val chat = Conversation(CoroutineScope(Dispatchers.Main.immediate),
            provider = AiConfig(true, "https://example.test/v1", "sample-model")) { messages, receive ->
            requests += messages; receive("Reviewed.")
        }
        compose.setContent {
            ShellyTheme("Violet", "Light") {
                androidx.compose.material3.Surface(Modifier.fillMaxSize(),
                    color = com.shelly.app.ui.theme.ShellColors.Ink) {
                    Chat(chat, "Demo", { _, callback -> callback(terminalLog) })
                }
            }
        }
        compose.onNodeWithText("Is this safe to run?").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Attach terminal output").performClick()
        compose.onNodeWithText("Visible output").performClick()
        compose.onNodeWithText("example-private", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Focus errors").assertIsDisplayed()
        capture("focus-narrow")
        compose.onNodeWithText("Focus errors").performClick()
        compose.onNodeWithText("scheduled job", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Restore lines").performClick()
        compose.onNodeWithText("scheduled job", substring = true).assertExists()
        compose.onNodeWithText("Focus errors").performClick()
        compose.onNodeWithText("Attach").performClick()
        assertTrue(requests.isEmpty())
        compose.onNode(hasSetTextAction()).performTextReplacement("Check for side effects")
        compose.onNodeWithContentDescription("Context").performClick()
        compose.onNodeWithText("Send").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(1, requests.size)
        val body = requests.single().last().text
        assertTrue(body.contains("ERROR: no space left"))
        assertFalse(body.contains("example-private") || body.contains("scheduled job"))
    }


    private fun agentChat(wide: Boolean = false, appearance: String = "Light"): Pair<Conversation, FakeAgentHost> {
        val host = FakeAgentHost(mutableMapOf("/srv/app/app.conf" to "port = 80\nworkers = 1\nlog = info\n"))
        var turn = 0
        val agent = com.shelly.app.ui.ai.agent.AgentRun(CoroutineScope(Dispatchers.Main.immediate), host) { _, _, emit ->
            fun call(name: String, vararg input: Pair<String, String>) = com.shelly.app.data.AgentEvent.Calls(
                listOf(com.shelly.app.data.ToolCall("c", name, JSONObject(input.toMap()).toString())))
            emit(when (turn++) {
                0 -> call("run_command", "command" to "systemctl status web --no-pager")
                1 -> call("read_file", "path" to "app.conf")
                2 -> call("edit_file", "path" to "app.conf", "old_text" to "workers = 1", "new_text" to "workers = 4")
                3 -> call("run_command", "command" to "sudo -n rm -rf /srv/app/cache")
                else -> com.shelly.app.data.AgentEvent.Text("The web service was short of workers. I raised it from **1** to **4**.")
            })
        }
        val chat = Conversation(CoroutineScope(Dispatchers.Main.immediate), provider = AiConfig(true, model = "sample", agent = true),
            agent = agent) { _, _ -> error("Chat must not be used") }
        compose.setContent {
            ShellyTheme("Sky", appearance) {
                androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = com.shelly.app.ui.theme.ShellColors.Ink) {
                    if (wide) com.shelly.app.ui.components.ConstrainedContent { Chat(chat, "Lab") } else Chat(chat, "Lab")
                }
            }
        }
        return chat to host
    }

    private fun agentJourney(name: String, wide: Boolean = false, appearance: String = "Light") {
        val (chat, host) = agentChat(wide, appearance)
        compose.onNodeWithText("Check this server’s health").performScrollTo().performClick()
        assertTrue(chat.agentOn && chat.draft.contains("Don’t change anything"))
        capture("agent-start-$name")
        compose.onNodeWithContentDescription("Start agent").performClick()
        compose.onNodeWithText("Save this edit?").assertIsDisplayed()
        compose.onNodeWithText("Allow once").assertIsDisplayed()
        capture("agent-edit-$name")
        assertTrue(host.files.values.single().contains("workers = 1"))
        compose.onNodeWithText("Allow once").performClick()
        assertTrue(host.files.values.single().contains("workers = 4"))
        compose.onNodeWithText("Run this command?").assertIsDisplayed()
        compose.onNodeWithText("Decline with a note").performScrollTo().performClick()
        compose.onNodeWithText("Note for the agent").performScrollTo().performTextInput("Keep the cache")
        capture("agent-danger-$name")
        compose.onNodeWithText("Decline").assertIsDisplayed().performClick()
        assertEquals(1, host.ran.size)
        compose.onNodeWithText("Ran 1 command, edited 1 file, looked at 1 source, 1 not run").performScrollTo().performClick()
        capture("agent-done-$name")
        compose.onNodeWithText("+1 −1").performScrollTo().performClick()
        compose.onNodeWithText("Revert this edit").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(host.files.values.single().contains("workers = 1"))
        compose.onNodeWithText("Reverted").assertExists()
    }

    @Test fun agentAsksShowsStepsAndReverts() = agentJourney("light")

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun agentOnNarrowScreen() = agentJourney("narrow")

    @Test @Config(qualifiers = "w840dp-h680dp-land-xhdpi")
    fun agentOnTablet() = agentJourney("tablet", wide = true, appearance = "Dark")

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi", fontScale = 1.3f)
    fun agentWithLargeText() = agentJourney("large", appearance = "Dark")

    private fun historyJourney(name: String, appearance: String = "Light", empty: Boolean = false) {
        val secret = javax.crypto.KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val store = LocalShellStore(compose.activity) { secret }
        val lab = Host("one", "Lab server", "lab.example.org", username = "alex")
        store.saveAi(AiConfig(true, model = "sample", agent = true), null)
        val now = System.currentTimeMillis()
        runBlocking { store.chats.deleteAll(); store.chats.list() }
        if (!empty) listOf(Triple("Why is the backup failing on the storage server tonight?", null, false),
            Triple("Check this server’s health", "one", true), Triple("Explain this nginx rule", "one", false)).forEachIndexed { i, (title, host, agent) ->
            store.chats.save(com.shelly.app.data.ChatSummary(java.util.UUID.randomUUID().toString(), title, host, if (host == null) "" else lab.label, agent,
                now - i * 3_600_000L, AiConfig().endpoint, "sample"), emptySet()) {
                com.shelly.app.ui.ai.ChatContent(if (agent) emptyList() else listOf(Exchange(title, "", "Saved answer", true)),
                    if (agent) listOf(com.shelly.app.ui.ai.agent.AgentItem.Question(title, false), com.shelly.app.ui.ai.agent.AgentItem.Reply("Healthy.")) else emptyList(),
                    emptyList()).toJson()
            }
        }
        val vm = AssistantViewModel(store, hostOf = { id -> lab.takeIf { it.id == id } })
        compose.setContent {
            ShellyTheme("Sky", appearance) {
                androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = com.shelly.app.ui.theme.ShellColors.Ink) {
                    com.shelly.app.ui.ai.LibraryAssistant(vm, listOf(lab), {}) {}
                }
            }
        }
        compose.onNodeWithContentDescription("New chat").assertIsNotEnabled()
        capture("chat-welcome-$name")
        compose.onNodeWithContentDescription("Chat history").performClick()
        awaitText(if (empty) "No saved chats yet" else "Check this server’s health")
        capture("chat-history-$name")
        if (empty) return
        compose.onNodeWithText("Check this server’s health").performClick()
        awaitText("Healthy.")
        assertEquals("one", vm.monitorHost)
        capture("chat-restored-$name")
        compose.onNodeWithContentDescription("New chat").assertIsEnabled().performClick()
        compose.onNodeWithText("What should I do?").assertIsDisplayed()
        compose.onNodeWithContentDescription("Chat history").performClick()
        awaitText("Explain this nginx rule")
        compose.onNodeWithContentDescription("Delete Explain this nginx rule").performScrollTo().performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Explain this nginx rule").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription("Delete all chats").performClick()
        compose.onNodeWithText("Delete all").performClick()
        awaitText("No saved chats yet")
    }

    @Test fun chatHistoryOpensDeletesAndStartsNew() = historyJourney("light")

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun chatHistoryOnNarrowScreen() = historyJourney("narrow", "Dark")

    @Test @Config(qualifiers = "w840dp-h680dp-land-xhdpi")
    fun chatHistoryOnTablet() = historyJourney("tablet", "Dark")

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi", fontScale = 1.3f)
    fun chatHistoryWithLargeText() = historyJourney("large")

    @Test fun chatHistoryEmptyState() = historyJourney("empty", empty = true)

    @Test fun terminalSheetListsOnlyItsHost() {
        val secret = javax.crypto.KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val store = LocalShellStore(compose.activity) { secret }
        store.saveAi(AiConfig(true, model = "sample", agent = true), null)
        runBlocking { store.chats.deleteAll(); store.chats.list() }
        for ((title, host) in listOf("Mine" to "one", "Elsewhere" to "two")) store.chats.save(com.shelly.app.data.ChatSummary(
            java.util.UUID.randomUUID().toString(), title, host, host, false, System.currentTimeMillis(), AiConfig().endpoint, "sample"), emptySet()) {
            com.shelly.app.ui.ai.ChatContent(listOf(Exchange(title, "", "Answer for $title", true)), emptyList(), emptyList()).toJson()
        }
        val vm = AssistantViewModel(store, hostOf = { Host(it, it, "$it.example.org", username = "alex") })
        val tab = TerminalTab("t", "one")
        compose.setContent {
            ShellyTheme { com.shelly.app.ui.ai.TerminalAssistant(vm, tab, "sample", "one", { _, receive -> receive("") }, { true }, null,
                androidx.compose.runtime.remember { mutableStateOf(null) }) {} }
        }
        compose.onNodeWithContentDescription("Chat options").performClick()
        compose.onNodeWithText("Chat history").performClick()
        awaitText("Mine")
        compose.onNodeWithText("Elsewhere").assertDoesNotExist()
        compose.onNodeWithText("Mine").performClick()
        awaitText("Answer for Mine")
        assertEquals("Mine", vm.conversation(tab).turns.single().question)
    }

    @Test fun assistantIconSitsWithItsNeighbours() {
        var theme by mutableStateOf("Light")
        compose.setContent {
            ShellyTheme(appearance = theme) {
                    Column(Modifier.testTag("icons").background(ShellColors.Surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (size in listOf(16, 18, 24, 40)) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            for (icon in listOf(ShellIcons.Terminal, ShellIcons.Assistant, ShellIcons.NewChat, ShellIcons.Folder, ShellIcons.Search, ShellIcons.History))
                                com.shelly.app.ui.components.ShellIcon(if (size <= 18) ShellIcons.compact(icon) else icon, null, Modifier.size(size.dp), ShellColors.Accent)
                        }
                    }
            }
        }
        for (next in listOf("Light", "Dark")) {
            compose.runOnIdle { theme = next }
            compose.onNodeWithTag("icons").assertIsDisplayed()
            capture("assistant-icons-" + next.lowercase())
        }
    }

    private fun richReply(name: String, appearance: String) {
        val reply = """**Mostly healthy**, but last night’s backup failed. Nothing was changed.

✅ **Load** 0.3 on 4 cores
✅ **Services** all running
⚠️ **Disk** 91% used
❌ **Backup** failed last night

## Usage
| Resource | Used |
|---|---|
| Memory | 45% |
| Disk | ⚠️ 91% |
| Uptime | 12 days |

## Busiest programs
| Program | CPU | Memory | Port |
|---|---|---|---|
| nginx | 6% | 120 MB | 443 |
| `node app.js` | 3% | 240 MB | 3000 |

> [!WARNING]
> The next backup needs about 20 GB of free space.

1. See what fills the disk
2. Clear old archives, then run the backup again

```sh
sudo -n du -xh --max-depth=2 /var | sort -h | tail
```"""
        val chat = Conversation(CoroutineScope(Dispatchers.Main.immediate), provider = AiConfig(true, model = "sample")) { _, _ -> }
        chat.turns.add(Exchange("Check this server", "", reply, true))
        compose.setContent {
            ShellyTheme("Sky", appearance) {
                androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = com.shelly.app.ui.theme.ShellColors.Ink) { Chat(chat, "Lab") }
            }
        }
        compose.onNodeWithText("Load 0.3 on 4 cores").assertExists()
        compose.onNodeWithContentDescription("Problem").assertExists()
        capture("reply-top-$name")
        compose.onNodeWithText("Verify it").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Warning").assertExists()
        capture("reply-end-$name")
    }

    @Test fun repliesUseComponents() = richReply("light", "Light")
    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun repliesOnNarrowScreen() = richReply("narrow", "Dark")
    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi", fontScale = 1.3f) fun repliesWithLargeText() = richReply("large", "Dim")

    @Test fun agentLevelMenuAndModeSwitch() {
        val (chat, _) = agentChat()
        compose.onNodeWithText("Ask").performClick()
        compose.onNodeWithText("Agent").performClick()
        compose.onNodeWithContentDescription("Approval level: Ask for changes", useUnmergedTree = true).performClick()
        capture("agent-levels")
        compose.onNodeWithText("Auto").performClick()
        assertEquals(com.shelly.app.ui.ai.agent.AgentLevel.Auto, chat.agent!!.level)
        chat.clear()
        compose.waitForIdle()
        assertFalse(chat.agentOn)
        assertEquals(com.shelly.app.ui.ai.agent.AgentLevel.Ask, chat.agent!!.level)
    }

    @Test fun agentIsOffByDefaultAndLimitedByHostSettings() {
        val store = LocalShellStore(compose.activity)
        store.saveHosts(listOf(Host("one", "Studio", "edge.example.org", username = "alex")))
        store.saveAi(AiConfig(enabled = true, model = "test"), null)
        ServiceLocator.initialize(compose.activity)
        val secret = javax.crypto.KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val shared = LocalShellStore(compose.activity) { secret }
        val vm = AssistantViewModel(shared)
        assertEquals(null, vm.conversation(TerminalTab("t", "one")).agent)
        compose.setContent { ShellyTheme { AiSettingsScreen(vm) {} } }
        compose.onNodeWithText("Agent mode").performScrollTo().performClick()
        capture("agent-settings")
        compose.onNodeWithText("Save").performClick()
        assertTrue(LocalShellStore(compose.activity).aiConfig().agent)
        assertEquals(null, vm.conversation().agent)
        val tab = TerminalTab("t", "one")
        val agent = vm.conversation(tab).agent!!
        agent.chosen = com.shelly.app.ui.ai.agent.AgentLevel.Auto
        assertEquals(com.shelly.app.ui.ai.agent.AgentLevel.Auto, agent.level)
        shared.note("prod.one", "yes")
        assertEquals(com.shelly.app.ui.ai.agent.AgentLevel.Ask, agent.level)
        shared.note("policy.one", "Review only")
        assertEquals(com.shelly.app.ui.ai.agent.AgentLevel.ReadOnly, agent.level)
        shared.note("policy.one", "Off")
        assertEquals(null, vm.conversation(TerminalTab("u", "one")).agent)
        shared.note("policy.one", "")
        shared.note("prod.one", "")
    }

    @Test fun terminalAppearanceSavesPositionAcrossReloadsWithoutChangingPalette() {
        val store = LocalShellStore(compose.activity)
        store.saveSettings(AppSettings(scheme = "Paper", workspace = WorkspaceSettings(
            hidden = setOf(Feature.TerminalFiles), connectionBarPosition = ConnectionBarPosition.Bottom)))
        launchApp()
        compose.onNodeWithText("Settings").performClick()
        compose.onNode(hasText("Terminal appearance") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("Connection bar position").assertIsDisplayed()
        compose.onNodeWithText("Bottom").assertIsSelected()
        capture("terminal-placement-settings")
        compose.onNodeWithText("Top").performClick().assertIsSelected()
        val saved = LocalShellStore(compose.activity).settings()
        assertEquals(ConnectionBarPosition.Top, saved.workspace.connectionBarPosition)
        assertEquals("Paper", saved.scheme)
        assertFalse(saved.workspace.shows(Feature.TerminalFiles))
        val invalid = JSONObject("""{"connectionBar":"left"}""")
        assertEquals(ConnectionBarPosition.Top, WorkspaceSettings.decode(invalid).connectionBarPosition)
        assertEquals(ConnectionBarPosition.Top, WorkspaceSettings.decode(JSONObject()).connectionBarPosition)
    }

    @Test fun savedBarPlacementDoesNotReplaceWebViewOrTransport() {
        val store = LocalShellStore(compose.activity)
        val host = Host("demo", "Demo server", "demo.example", favorite = true)
        store.saveHosts(listOf(host))
        store.saveSettings(AppSettings(appearance = "Dark", accent = "Mint", backgroundSessions = false))
        initializeEncryptedKeys()
        val original = ServiceLocator.repo
        val opens = java.util.concurrent.atomic.AtomicInteger()
        val closes = java.util.concurrent.atomic.AtomicInteger()
        val pipe = java.io.PipedInputStream()
        val output = java.io.PipedOutputStream(pipe)
        val transport = object : TerminalTransport {
            override val input: java.io.InputStream = pipe
            override val lost: Boolean = false
            override fun send(bytes: ByteArray) = Unit
            override fun resize(columns: Int, rows: Int, width: Int, height: Int) = Unit
            override fun close() { closes.incrementAndGet(); pipe.close() }
        }
        val fake = object : ShellRepository by original {
            override suspend fun openTerminal(hostId: String, confirm: ConfirmHost): TerminalTransport {
                assertEquals(host.id, hostId)
                check(opens.incrementAndGet() == 1)
                return transport
            }
        }
        ServiceLocator::class.java.getDeclaredField("repo").apply { isAccessible = true }.set(null, fake)

        fun webView(root: android.view.View): android.webkit.WebView? {
            if (root is android.webkit.WebView) return root
            if (root is android.view.ViewGroup) for (i in 0 until root.childCount) {
                webView(root.getChildAt(i))?.let { return it }
            }
            return null
        }
        fun chrome(tag: String) = compose.onNodeWithTag("terminal-$tag").getUnclippedBoundsInRoot()
        try {
            launchApp()
            compose.onNode(hasText(host.label) and hasClickAction()).performScrollTo().performClick()
            compose.waitUntil(8000) { opens.get() == 1 && compose.onAllNodesWithTag("terminal-viewport").fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            output.write("DEMO_TRANSCRIPT_PRIVATE".toByteArray())
            output.flush()
            val before = compose.runOnIdle { requireNotNull(webView(compose.activity.window.decorView)) }
            assertTrue(chrome("connection-bar").bottom <= chrome("viewport").top)
            val header = chrome("connection-bar")
            val rail = chrome("shortcuts")
            assertEquals(header.bottom - header.top, rail.bottom - rail.top)
            // Back, new tab and actions take 38dp each, so the session tabs get the rest.
            val strip = compose.onNodeWithTag("connection-tabs").getUnclippedBoundsInRoot()
            assertTrue((header.right - header.left) - (strip.right - strip.left) <= 130.dp)
            capture("terminal-top")
            compose.onNodeWithContentDescription("Switch to files").assertDoesNotExist()
            compose.runOnIdle {
                val state = fake.settings.value
                fake.updateSettings(state.copy(workspace = state.workspace.copy(connectionBarPosition = ConnectionBarPosition.Bottom)))
            }
            compose.waitForIdle()
            assertTrue(chrome("viewport").bottom <= chrome("connection-bar").top)
            assertTrue(chrome("connection-bar").bottom <= chrome("shortcuts").top)
            assertEquals(ConnectionBarPosition.Bottom, LocalShellStore(compose.activity).settings().workspace.connectionBarPosition)
            assertTrue(compose.runOnIdle { webView(compose.activity.window.decorView) === before })
            assertEquals(1, opens.get())
            assertEquals(0, closes.get())
            capture("terminal-bottom")

            compose.onNodeWithContentDescription("More keys").performClick()
            compose.onNodeWithTag("more-keys-tray").assertIsDisplayed()
            compose.onNodeWithText("Customize shortcut keys").assertIsDisplayed()
            compose.onNodeWithText("F12").assertIsDisplayed()
            compose.onNodeWithText("End").assertIsDisplayed()
            compose.onNodeWithText("PgUp").assertIsNotDisplayed()
            val tray = compose.onNodeWithTag("more-keys-tray").getUnclippedBoundsInRoot()
            assertTrue(tray.right - tray.left <= 284.dp)
            capture("terminal-more-keys")
            compose.onNodeWithContentDescription("Next shortcut page").assertDoesNotExist()
            compose.onNodeWithContentDescription("Previous shortcut page").assertDoesNotExist()
            compose.onNodeWithTag("extra-shortcut-scroll").performTouchInput { swipeUp() }
            compose.onNodeWithText("PgUp").assertIsDisplayed()
            capture("terminal-more-keys-scrolled")
            compose.onNodeWithTag("extra-shortcut-scroll").performScrollToIndex(0)
            compose.onNodeWithText("F1").assertIsDisplayed()
            compose.onNodeWithText("Customize shortcut keys").performClick()
            compose.onNodeWithTag("shortcut-preview").assertIsDisplayed()
            capture("terminal-shortcut-editor")
            compose.onNodeWithTag("shortcut-list").performScrollToNode(hasContentDescription("Manage Lock keyboard"))
            compose.onNodeWithContentDescription("Manage Lock keyboard").performClick()
            compose.onNodeWithText("Move to Available").performClick()
            compose.onNodeWithText("Save").performClick()
            compose.onNodeWithContentDescription("Lock keyboard").assertDoesNotExist()
            compose.onNodeWithContentDescription("Terminal actions").performClick()
            compose.onNodeWithText("Upload file to server").assertDoesNotExist()
            compose.onNodeWithText("Lock keyboard").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Terminal actions").performClick()
            compose.onNodeWithText("Unlock keyboard").performScrollTo().performClick()
            compose.runOnIdle {
                val state = fake.settings.value
                fake.updateSettings(state.copy(workspace = state.workspace.copy(connectionBarPosition = ConnectionBarPosition.Top)))
            }
            assertTrue(chrome("connection-bar").bottom <= chrome("viewport").top)
            assertTrue(compose.runOnIdle { webView(compose.activity.window.decorView) === before })
            assertEquals(0, closes.get())
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("SSH").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("DEMO_TRANSCRIPT_PRIVATE", substring = true).assertDoesNotExist()
            assertEquals(0, closes.get())
            capture("terminal-session-cards")
        } finally { output.close() }
    }

    @Test @Config(qualifiers = "w320dp-h690dp-xhdpi")
    fun terminalTrayRemainsReachableInAShortViewportWithKeyboard() {
        var ime by mutableStateOf(false)
        var position by mutableStateOf(ConnectionBarPosition.Top)
        var released = 0
        var attached = 0
        var chosen: Shortcut? = null
        compose.setContent {
            ShellyTheme("Mint", "Dark") {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    TerminalChrome(position, Modifier.fillMaxWidth().height(if (ime) maxHeight - 340.dp else maxHeight),
                        connectionBar = { androidx.compose.material3.Text("Existing session", Modifier.height(54.dp)) },
                        viewport = {
                            DisposableEffect(Unit) {
                                attached++
                                onDispose { released++ }
                            }
                        },
                        shortcuts = {
                            TerminalKeyBar("", ime, { if (it == KeyAction.Keyboard) ime = !ime }, ShortcutLayout.defaults(),
                                {}, { true }) { key -> chosen = key }
                        })
                }
            }
        }
        val first = compose.onNodeWithContentDescription("Tab").getUnclippedBoundsInRoot()
        val second = compose.onNodeWithContentDescription("Ctrl").getUnclippedBoundsInRoot()
        assertEquals(first.right - first.left, second.right - second.left)
        assertTrue(second.left > first.right)
        compose.onNodeWithContentDescription("Show keyboard").performClick()
        compose.runOnIdle { position = ConnectionBarPosition.Bottom }
        compose.onNodeWithContentDescription("Hide keyboard").assertIsDisplayed()
        val viewport = compose.onNodeWithTag("terminal-viewport").getUnclippedBoundsInRoot()
        val connection = compose.onNodeWithTag("terminal-connection-bar").getUnclippedBoundsInRoot()
        assertTrue(viewport.bottom - viewport.top > 120.dp)
        assertTrue(viewport.bottom <= connection.top)
        compose.onNodeWithContentDescription("More keys").performClick()
        compose.onNodeWithText("Customize shortcut keys").assertIsDisplayed()
        compose.onNodeWithText("F1").performClick()
        assertEquals("F1", chosen?.label)
        compose.onNodeWithContentDescription("Hide keyboard").performClick()
        assertEquals(1, attached)
        assertEquals(0, released)
    }


    @Test fun plusOpensIndependentFilesTabsAndNewTerminal() {
        val store = LocalShellStore(compose.activity)
        val host = Host("demo", "Demo host", "demo.example", favorite = true)
        store.saveHosts(listOf(host))
        store.saveSettings(AppSettings(appearance = "Dim", accent = "Sky", background = AppBackground.DottedGrid, backgroundSessions = false))
        ServiceLocator.initialize(compose.activity)
        val original = ServiceLocator.repo
        val opens = java.util.concurrent.atomic.AtomicInteger()
        val pipes = java.util.concurrent.CopyOnWriteArrayList<java.io.PipedOutputStream>()
        val fake = object : ShellRepository by original {
            override suspend fun openTerminal(hostId: String, confirm: ConfirmHost): TerminalTransport {
                opens.incrementAndGet()
                val pipe = java.io.PipedInputStream()
                pipes.add(java.io.PipedOutputStream(pipe))
                return object : TerminalTransport {
                    override val input = pipe
                    override val lost = false
                    override fun send(bytes: ByteArray) = Unit
                    override fun resize(columns: Int, rows: Int, width: Int, height: Int) = Unit
                    override fun close() { pipe.close() }
                }
            }
            override suspend fun browse(hostId: String, path: String, confirm: ConfirmHost) = when (path) {
                "/home/demo/logs" -> RemoteDirectory(path, listOf(RemoteFile("log-only.txt", false)))
                "/home/demo/reports" -> RemoteDirectory(path, listOf(RemoteFile("report-only.txt", false)))
                else -> RemoteDirectory("/home/demo", listOf(RemoteFile("logs", true), RemoteFile("reports", true),
                    RemoteFile("sites", true), RemoteFile("main.py", false), RemoteFile("server.json", false),
                    RemoteFile("assets.zip", false), RemoteFile("notes.md", false), RemoteFile("logo.svg", false)))
            }
        }
        ServiceLocator::class.java.getDeclaredField("repo").apply { isAccessible = true }.set(null, fake)
        fun add(label: String) {
            compose.onNodeWithContentDescription("Open new tab").performClick()
            if (label == "New files tab" && opens.get() == 1) capture("workspace-plus-menu")
            compose.onNodeWithText(label).performClick()
            compose.onNode(hasText(host.label) and hasAnyAncestor(isDialog())).performClick()
        }
        try {
            launchApp()
            compose.onNode(hasText(host.label) and hasClickAction()).performScrollTo().performClick()
            compose.waitUntil(8000) { opens.get() == 1 }
            add("New files tab")
            awaitText("logs")
            compose.onNode(hasContentDescription("View options:", substring = true)).performClick()
            compose.onNodeWithText("Grid view").performClick()
            compose.onNodeWithContentDescription("More actions for reports").assertIsDisplayed()
            compose.onNodeWithContentDescription("Up one folder").assertDoesNotExist()
            capture("files-grid")
            compose.onNodeWithText("File tools").performClick()
            compose.onNodeWithText("Done").assertIsDisplayed()
            captureOverlay("file-tools", isDialog())
            compose.onNode(hasText("New folder") and hasAnyAncestor(isDialog())).assertIsDisplayed()
            compose.onNodeWithText("Name, absolute folder or mode").assertDoesNotExist()
            compose.onNodeWithText("Select files").performClick()
            compose.onNodeWithText("Done").assertDoesNotExist()
            compose.onNodeWithText("Select files").assertIsDisplayed()
            compose.onNodeWithText("Download").assertIsNotEnabled()
            compose.onNodeWithText("Select all").performClick()
            compose.onNodeWithText("selected", substring = true).assertIsDisplayed()
            capture("files-selecting")
            compose.onNodeWithText("Clear").performClick()
            compose.onNodeWithText("logs").performClick()
            compose.onNodeWithText("1 selected").assertIsDisplayed()
            compose.onNodeWithText("Copy").performClick()
            compose.onNodeWithText("Copy 1 item").assertIsDisplayed()
            compose.onNode(hasText("Copy") and hasAnyAncestor(isDialog())).assertIsNotEnabled()
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithText("More").performClick()
            compose.onNodeWithText("Delete").performClick()
            compose.onNodeWithText("Delete 1 item?").assertIsDisplayed()
            captureOverlay("files-delete", isDialog())
            compose.onNodeWithText("Cancel").performClick()
            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("1 selected").assertDoesNotExist()
            compose.onNodeWithText("File tools").assertIsDisplayed()
            compose.onNodeWithText("logs").performTouchInput { longClick() }
            compose.onNodeWithText("1 selected").assertIsDisplayed()
            compose.onNodeWithContentDescription("Stop selecting").performClick()
            val tile = compose.onNodeWithText("logs")
            val menu = compose.onNodeWithContentDescription("More actions for logs")
            val bounds = tile.getUnclippedBoundsInRoot()
            val button = menu.getUnclippedBoundsInRoot()
            assertTrue(button.top < bounds.top + 12.dp && button.right >= bounds.right - 10.dp)
            assertTrue(bounds.bottom - bounds.top < 120.dp)
            tile.performTouchInput { click() }
            awaitText("log-only.txt")
            add("New files tab")
            awaitText("log-only.txt")
            compose.onNodeWithText("demo").performClick()
            awaitText("reports")
            compose.onNodeWithContentDescription("More actions for reports").performTouchInput { click() }
            compose.onNodeWithText("Open").performClick()
            awaitText("report-only.txt")

            compose.onNodeWithTag("connection-tabs").performScrollToNode(hasContentDescription("Files tab, Demo host · logs, /home/demo/logs"))
            compose.onNodeWithContentDescription("Files tab, Demo host · logs, /home/demo/logs").performClick()
            awaitText("log-only.txt")
            compose.onNodeWithText("report-only.txt").assertDoesNotExist()
            compose.onNodeWithTag("connection-tabs").performScrollToNode(hasContentDescription("Files tab, Demo host · reports, /home/demo/reports"))
            compose.onNodeWithContentDescription("Files tab, Demo host · reports, /home/demo/reports").performClick()
            awaitText("report-only.txt")
            capture("parallel-files-tabs")
            assertEquals(1, opens.get())
            add("New terminal")
            compose.waitUntil(8000) { opens.get() == 2 }
            compose.onNodeWithTag("terminal-viewport").assertIsDisplayed()
        } finally { pipes.forEach { it.close() } }
    }

    @Test fun terminalUploadFromPickerShowsProgressAndCopiesPathWithoutTyping() {
        val store = LocalShellStore(compose.activity)
        val host = Host("upload-host", "Upload demo", "fixture.example", favorite = true)
        store.saveHosts(listOf(host))
        store.saveSettings(AppSettings(appearance = "Dark", accent = "Mint", backgroundSessions = false))
        ServiceLocator.initialize(compose.activity)
        val original = ServiceLocator.repo
        val terminalInput = java.io.PipedInputStream()
        val pipe = java.io.PipedOutputStream(terminalInput)
        val sent = java.util.concurrent.atomic.AtomicInteger(0)
        val finish = CompletableDeferred<Unit>()
        val names = mutableListOf<String>()
        val content = "Hello".toByteArray()
        val provider = object : android.content.ContentProvider() {
            override fun onCreate() = true
            override fun query(uri: android.net.Uri, projection: Array<out String>?, selection: String?,
                selectionArgs: Array<out String>?, sortOrder: String?): android.database.Cursor {
                val names = projection?.map { it }?.toTypedArray()
                    ?: arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE)
                return android.database.MatrixCursor(names).apply {
                    addRow(names.map { if (it == android.provider.OpenableColumns.SIZE) content.size else "test.txt" })
                }
            }
            override fun getType(uri: android.net.Uri) = "text/plain"
            override fun insert(uri: android.net.Uri, values: android.content.ContentValues?) = error("read only")
            override fun delete(uri: android.net.Uri, selection: String?, args: Array<out String>?) = 0
            override fun update(uri: android.net.Uri, values: android.content.ContentValues?,
                selection: String?, args: Array<out String>?) = 0
        }
        val uri = android.net.Uri.parse("content://shelly-fixture/selected")
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("shelly-fixture", provider)
        org.robolectric.Shadows.shadowOf(compose.activity.applicationContext.contentResolver)
            .registerInputStreamSupplier(uri) { java.io.ByteArrayInputStream(content) }
        val fake = object : ShellRepository by original {
            override suspend fun openTerminal(hostId: String, confirm: ConfirmHost) = object : TerminalTransport {
                override val input = terminalInput
                override val lost = false
                override fun send(bytes: ByteArray) { sent.incrementAndGet() }
                override fun resize(columns: Int, rows: Int, width: Int, height: Int) = Unit
                override fun close() { input.close() }
            }
            override suspend fun uploadTemporary(plan: TemporaryUploadPlan, source: () -> java.io.InputStream,
                confirm: ConfirmHost, progress: TransferProgress): String {
                assertEquals(host.endpoint, plan.endpoint)
                assertEquals(host.id, plan.hostId)
                names += plan.path
                assertTrue(content.contentEquals(source().use { it.readBytes() }))
                assertTrue(progress.onBytes(2L))
                finish.await()
                return plan.path
            }
        }
        ServiceLocator::class.java.getDeclaredField("repo").apply { isAccessible = true }.set(null, fake)
        try {
            launchApp()
            compose.onNode(hasText(host.label) and hasClickAction()).performScrollTo().performClick()
            compose.waitUntil(12000) {
                compose.onAllNodes(hasContentDescription("Upload file to server") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Upload file to server").performClick()
            compose.runOnIdle {
                val shadow = org.robolectric.Shadows.shadowOf(compose.activity)
                val launched = requireNotNull(shadow.nextStartedActivityForResult).intent
                assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, launched.action)
                shadow.receiveResult(launched, android.app.Activity.RESULT_OK, android.content.Intent().setData(uri))
            }
            awaitText("Upload to this server?")
            assertTrue(names.isEmpty())
            compose.onNodeWithText("Upload file").performClick()
            compose.waitUntil(7000) {
                compose.onAllNodesWithText("Uploading test.txt").fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodesWithText("Couldn’t upload", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Uploading test.txt").assertIsDisplayed()
            compose.onNodeWithContentDescription("Cancel upload").assertIsDisplayed()
            capture("terminal-uploading")
            compose.runOnIdle { finish.complete(Unit) }
            awaitText("Uploaded")
            val remote = names.single()
            assertTrue(remote.startsWith("/tmp/shelly-"))
            assertTrue(remote.endsWith("/test.txt"))
            compose.onNodeWithText(remote).assertIsDisplayed()
            capture("terminal-upload-path")
            compose.onNodeWithText("Copy remote path").performClick()
            compose.runOnIdle {
                val clipboard = compose.activity.getSystemService(android.content.ClipboardManager::class.java)
                assertEquals(remote, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            }
            assertEquals(0, sent.get())
        } finally {
            finish.complete(Unit)
            pipe.close()
        }
    }

    @Test fun pinchCommitAndMenuUseTheSameSizeAcrossShells() {
        val store = LocalShellStore(compose.activity)
        val host = Host("zoom", "Zoom demo", "zoom.example", favorite = true)
        store.saveHosts(listOf(host))
        store.saveSettings(AppSettings(appearance = "Dark", accent = "Mint", backgroundSessions = false,
            workspace = WorkspaceSettings(connectionBarPosition = ConnectionBarPosition.Top)))
        ServiceLocator.initialize(compose.activity)
        val original = ServiceLocator.repo
        val pipes = java.util.concurrent.CopyOnWriteArrayList<java.io.PipedOutputStream>()
        val fake = object : ShellRepository by original {
            override suspend fun openTerminal(hostId: String, confirm: ConfirmHost): TerminalTransport {
                val pipe = java.io.PipedInputStream()
                pipes.add(java.io.PipedOutputStream(pipe))
                return object : TerminalTransport {
                    override val input = pipe
                    override val lost = false
                    override fun send(bytes: ByteArray) = Unit
                    override fun resize(columns: Int, rows: Int, width: Int, height: Int) = Unit
                    override fun close() { pipe.close() }
                }
            }
        }
        ServiceLocator::class.java.getDeclaredField("repo").apply { isAccessible = true }.set(null, fake)
        fun findView(root: android.view.View, visible: Boolean): android.webkit.WebView? {
            if (root is android.webkit.WebView && (root.visibility == android.view.View.VISIBLE) == visible) return root
            if (root is android.view.ViewGroup) for (i in 0 until root.childCount)
                findView(root.getChildAt(i), visible)?.let { return it }
            return null
        }
        fun relay(visible: Boolean = true) = compose.runOnIdle {
            val view = requireNotNull(findView(compose.activity.window.decorView, visible))
            org.robolectric.Shadows.shadowOf(view).getJavascriptInterface("Shelly") as TerminalBridge.Callbacks
        }
        fun size(value: Int) {
            compose.onNodeWithTag("terminal-menu-text-size").assertTextEquals(value.toString())
            assertEquals(value.toFloat(), LocalShellStore(compose.activity).settings().fontSize)
        }
        try {
            launchApp()
            compose.onNode(hasText(host.label) and hasClickAction()).performScrollTo().performClick()
            val first = relay()
            first.fontSize(21)
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Terminal actions").performClick()
            size(21)
            compose.onNodeWithText("Browse files").assertDoesNotExist()
            compose.onNodeWithText("Move bar to bottom").assertDoesNotExist()
            showScreenshotOfTerminalMenu()
            compose.onNodeWithContentDescription("Larger text").performClick()
            size(22)
            first.fontSize(12)
            compose.waitForIdle()
            size(12)
            compose.onNodeWithContentDescription("Smaller text").performClick()
            size(11)
            first.fontSize(90)
            compose.waitForIdle()
            size(11)
            // Close the overflow without losing the saved font. Open a different terminal via +.
            compose.onNodeWithTag("terminal-viewport").performTouchInput {
                click(androidx.compose.ui.geometry.Offset(8f, height - 8f))
            }
            compose.onNodeWithContentDescription("Open new tab").performClick()
            compose.onNodeWithText("New files tab").assertIsDisplayed()
            compose.onNodeWithText("New terminal").performClick()
            compose.onNode(hasText(host.label) and hasAnyAncestor(isDialog())).performClick()
            compose.onNodeWithText("Zoom demo #2").assertIsDisplayed()
            val second = relay()
            assertTrue(first !== second)
            assertSame(first, relay(visible = false))
            first.fontSize(31)
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Terminal actions").performClick()
            size(11)
            second.fontSize(30)
            compose.waitForIdle()
            size(30)
        } finally { pipes.forEach { it.close() } }
    }

    @Test fun sessionsPreviewUsesTheExistingShellOnlyAndCanBeHidden() {
        val store = LocalShellStore(compose.activity)
        val host = Host("preview", "Demo workspace", "demo.example", favorite = true)
        store.saveHosts(listOf(host))
        store.saveSettings(AppSettings(appearance = "Dim", accent = "Sky", background = AppBackground.DottedGrid, backgroundSessions = false))
        ServiceLocator.initialize(compose.activity)
        val original = ServiceLocator.repo
        val opens = java.util.concurrent.atomic.AtomicInteger()
        val writes = java.util.concurrent.atomic.AtomicInteger()
        val connections = java.util.concurrent.CopyOnWriteArrayList<java.io.PipedOutputStream>()
        val fake = object : ShellRepository by original {
            override suspend fun openTerminal(hostId: String, confirm: ConfirmHost): TerminalTransport {
                val input = java.io.PipedInputStream()
                connections.add(java.io.PipedOutputStream(input))
                opens.incrementAndGet()
                return object : TerminalTransport {
                    override val input = input
                    override val lost = false
                    override fun send(bytes: ByteArray) { writes.incrementAndGet() }
                    override fun resize(columns: Int, rows: Int, width: Int, height: Int) = Unit
                    override fun close() { input.close() }
                }
            }
            override suspend fun browse(hostId: String, path: String, confirm: ConfirmHost) =
                RemoteDirectory("/srv/demo", listOf(RemoteFile("releases", true), RemoteFile("readme.txt", false)))
        }
        ServiceLocator::class.java.getDeclaredField("repo").apply { isAccessible = true }.set(null, fake)
        val privacy = mutableListOf<Boolean>()
        fun add(name: String) {
            compose.onNodeWithContentDescription("Open new tab").performClick()
            compose.onNodeWithText(name).performClick()
            compose.onNode(hasText(host.label) and hasAnyAncestor(isDialog())).performClick()
        }
        fun webView(root: android.view.View): android.webkit.WebView? {
            if (root is android.webkit.WebView && root.visibility == android.view.View.VISIBLE) return root
            if (root is android.view.ViewGroup) for (i in 0 until root.childCount) webView(root.getChildAt(i))?.let { return it }
            return null
        }
        fun snapshot(text: String) {
            compose.runOnIdle {
                val view = requireNotNull(webView(compose.activity.window.decorView))
                val bridge = org.robolectric.Shadows.shadowOf(view).getJavascriptInterface("Shelly") as TerminalBridge.Callbacks
                bridge.sessionPreview(text)
            }
            compose.waitForIdle()
        }
        val previews = compose.onAllNodesWithContentDescription("Read-only terminal preview")
        try {
            launchApp { privacy.add(it) }
            compose.onNodeWithText("Sessions").performClick()
            compose.onNodeWithText("New shell").performScrollTo().performClick()
            compose.waitUntil(8000) { opens.get() == 1 }
            snapshot("demo@server:~$ pwd\n/srv/demo\n\ndemo@server:~$ ls\nreleases/    readme.txt\ndemo@server:~$")
            add("New terminal")
            compose.waitUntil(8000) { opens.get() == 2 }
            snapshot("demo@server:~$ date\nTue Dec 15 17:42:08 UTC 2026\n\ndemo@server:~$")
            add("New files tab")
            awaitText("readme.txt")
            compose.onNodeWithContentDescription("Switch to terminal").assertDoesNotExist()
            compose.onNodeWithText("Shell here").assertIsDisplayed()
            compose.onNodeWithText("File tools").assertIsDisplayed()
            capture("files-single-shell-action")
            compose.onNodeWithText("Sessions").performClick()
            previews.assertCountEquals(2)
            compose.onAllNodesWithText("Resume").assertCountEquals(2)
            compose.onNodeWithText("Files · Demo workspace · demo").assertExists()
            compose.onNodeWithText("Tue Dec", substring = true).assertDoesNotExist()
            assertTrue(privacy.last())
            assertTrue(compose.runOnIdle { webView(compose.activity.window.decorView) == null })
            assertFalse(storage.note("sessions").contains("Tue Dec"))
            assertEquals(2, opens.get())
            assertEquals(0, writes.get())
            capture("terminal-session-previews")
            compose.onNodeWithText("Settings").performClick()
            compose.onNode(hasText("Terminal appearance") and hasClickAction()).performScrollTo().performClick()
            compose.onNodeWithContentDescription("Session previews").assertIsOn().performClick().assertIsOff()
            capture("terminal-session-preview-setting")
            assertFalse(store.settings().workspace.sessionPreviews)
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Sessions").performClick()
            previews.assertCountEquals(0)
            assertFalse(privacy.last())
            compose.onAllNodesWithText("Resume").assertCountEquals(2)
            assertEquals(2, opens.get())
            assertEquals(0, writes.get())
        } finally { connections.forEach { it.close() } }
    }

    @Test fun wheelOnlyCommitsOnDone() {
        var chosen by mutableIntStateOf(14)
        var open by mutableStateOf(true)
        compose.setContent {
            ShellyTheme {
                if (open) com.shelly.app.ui.design.FontSizeWheel(chosen, 8..32, { open = false }) {
                    chosen = it
                    open = false
                }
            }
        }
        compose.onNodeWithText("15 sp").performClick()
        compose.onNodeWithText("15 sp").assertIsSelected()
        captureOverlay("font-wheel", isDialog())
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(14, chosen); open = true }
        compose.onNodeWithText("13 sp").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.runOnIdle { assertEquals(13, chosen) }
    }

    @Test fun newHostUsesSegmentedAuthentication() {
        launchApp()
        compose.onNodeWithContentDescription("New host").performClick()
        compose.onNode(hasText("Password") and isSelectable()).performScrollTo().performClick()
        compose.onNode(hasText("Password") and isSelectable()).assertIsSelected()
        capture("host-form")
        compose.onNodeWithText("SSH key").performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Quick connect").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun discardSettingsHasSeparateReachableCancel() {
        var canceled = false
        compose.setContent {
            ShellyTheme("Sky", "Dark") {
                com.shelly.app.ui.design.ShellyConfirmation(
                    "Discard settings changes?",
                    "The enable switch takes effect immediately. Other edits will be lost.",
                    { canceled = true }, "Discard", com.shelly.app.ui.design.Presentation.Destructive,
                ) { error("Cancel must not discard settings") }
            }
        }
        checkBottomActions("Discard")
        captureOverlay("discard", isDialog())
        compose.onNodeWithText("Cancel").performTouchInput { click() }
        compose.runOnIdle { assertTrue(canceled) }
    }

    @Test fun alertConfirmAndCancelAreIndependent() {
        var confirmed = 0
        var canceled = 0
        compose.setContent {
            ShellyTheme {
                com.shelly.app.ui.design.ShellyAlert(
                    onDismissRequest = { canceled++ },
                    title = { androidx.compose.material3.Text("Save changes?") },
                    text = { androidx.compose.material3.Text("Save your edits before leaving this file.") },
                    confirmButton = {
                        com.shelly.app.ui.design.ShellyTextButton({ confirmed++ }) { androidx.compose.material3.Text("Save") }
                    },
                    dismissButton = {
                        com.shelly.app.ui.design.ShellyTextButton({ canceled++ }) { androidx.compose.material3.Text("Cancel") }
                    },
                )
            }
        }
        captureOverlay("alert", isDialog())
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(0, confirmed)
        compose.onNodeWithText("Save").performClick()
        assertEquals(1, confirmed)
        assertEquals(1, canceled)
    }

    @Test fun snippetFormSharesOneGrid() {
        launchApp()
        openNewSnippet()
        captureOverlay("snippet-form", isDialog())
        checkSnippetForm(sideBySide = true)
    }

    @Test
    @Config(qualifiers = "w320dp-h900dp-xhdpi", fontScale = 1.3f)
    fun snippetFormSharesOneGridWithLargeText() {
        launchApp()
        openNewSnippet()
        captureOverlay("snippet-form-narrow", isDialog())
        checkSnippetForm(sideBySide = false)
    }

    private fun openNewSnippet() {
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Snippets").performScrollTo().performClick()
        compose.onNodeWithText("New snippet", useUnmergedTree = true).performClick()
    }

    private fun checkSnippetForm(sideBySide: Boolean) {
        fun bounds(matcher: SemanticsMatcher) = compose.onNode(matcher).fetchSemanticsNode().boundsInRoot
        val fields = listOf("Name", "Folder", "Tags", "Command").map { bounds(hasSetTextAction() and hasText(it)) } +
            bounds(isToggleable() and hasText("Favorite"))
        val gap = with(compose.density) { 12.dp.toPx() }
        fields.forEach {
            assertEquals(fields[0].left, it.left, 1f)
            assertEquals(fields[0].right, it.right, 1f)
        }
        fields.zipWithNext { above, below -> assertEquals(gap, below.top - above.bottom, 1.5f) }
        val cancel = bounds(hasText("Cancel") and hasClickAction())
        val save = bounds(hasText("Save") and hasClickAction())
        assertEquals(fields[0].left, cancel.left, 1f)
        assertEquals(fields[0].right, save.right, 1f)
        if (sideBySide) {
            assertEquals(cancel.width, save.width, 1f)
            assertEquals(gap, save.left - cancel.right, 1.5f)
        }
        compose.onNode(isToggleable() and hasText("Favorite")).performScrollTo().performClick().assertIsOn()
    }

    @Test fun backupLabelsToggleTheirChecks() {
        ServiceLocator.initialize(compose.activity)
        compose.setContent { ShellyTheme { com.shelly.app.ui.settings.BackupPage(emptyList()) {} } }
        val labels = listOf("Include passwords", "Include SSH keys and passphrases", "Include AI keys")
        for (label in labels) compose.onNodeWithText(label).performScrollTo().assertIsOff().performClick().assertIsOn()
        capture("backup-checks")
        val field = compose.onNode(hasSetTextAction() and hasText("Passphrase · 12+ characters")).fetchSemanticsNode().boundsInRoot
        for (label in labels) assertEquals(field.left, compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.left, 1f)
    }

    @Test fun fileEditReviewFieldsShareOneWidth() {
        ServiceLocator.initialize(compose.activity)
        val vm = AssistantViewModel(LocalShellStore(compose.activity))
        val preview = com.shelly.app.ui.sftp.FilePreviewState(
            com.shelly.app.ui.sftp.SftpLocation("dev", "/home/dev"), RemoteFile("app.conf", false))
        preview.position.draft = androidx.compose.ui.text.input.TextFieldValue("port=80\nworkers=2")
        compose.setContent { ShellyTheme { com.shelly.app.ui.ai.AiEdit(preview, vm) {} } }
        captureOverlay("file-edit", isDialog())
        val fields = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().map { it.boundsInRoot }
        assertEquals(2, fields.size)
        assertEquals(fields[0].left, fields[1].left, 1f)
        assertEquals(fields[0].right, fields[1].right, 1f)
    }

    @Test fun addKeySheetAlignsWithItsTitle() {
        launchApp()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("SSH keys").performClick()
        compose.onNodeWithText("Add key").performClick()
        captureOverlay("add-key", hasText("Generate new key"))
        val title = compose.onAllNodesWithText("Add an SSH key").onLast().fetchSemanticsNode().boundsInRoot
        for (label in listOf("Generate new key", "Import from file"))
            assertEquals(title.left, compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.left, 1f)
    }

    private fun checkBottomActions(label: String) {
        val dialog = compose.onNode(isDialog()).fetchSemanticsNode().boundsInRoot
        val confirm = compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot
        val cancel = compose.onNodeWithText("Cancel").fetchSemanticsNode().boundsInRoot
        assertTrue(confirm.height > 0 && cancel.height > 0)
        // Side by side with Cancel first, or stacked with the action first when text is large.
        assertTrue(if (compose.density.fontScale > 1.25f) confirm.bottom <= cancel.top else cancel.right <= confirm.left)
        assertTrue(confirm.top > dialog.bottom - dialog.height * .30f)
        val activityBottom = compose.activity.window.decorView.height.toFloat()
        assertTrue(dialog.bottom <= activityBottom)
        assertTrue(maxOf(confirm.bottom, cancel.bottom) <= activityBottom - with(compose.density) { 16.dp.toPx() })
    }

    private fun captureOverlay(name: String, matcher: SemanticsMatcher) {
        val directory = System.getenv("SHELLY_SCREENSHOTS") ?: return
        compose.waitForIdle()
        val root = compose.onNode(matcher).fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest
        val bitmap = compose.runOnIdle {
            val view = root.view
            android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888).also {
                view.draw(android.graphics.Canvas(it))
            }
        }
        java.io.File(directory, "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun showScreenshotOfTerminalMenu() = captureOverlay("terminal-actions-zoom", isPopup())

    // Dispatchers.Default is independent of the Compose test clock. The dark theme
    // uses black beneath the art, and all five patterns color the left margin.
    private fun awaitDarkArtwork() {
        val pixel = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            compose.waitUntil(5000) {
                compose.runOnIdle {
                    val view = compose.activity.window.decorView
                    val canvas = android.graphics.Canvas(pixel)
                    canvas.translate(-2f, -view.height / 4f)
                    view.draw(canvas)
                    pixel.getPixel(0, 0) != android.graphics.Color.BLACK
                }
            }
        } finally {
            pixel.recycle()
        }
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
