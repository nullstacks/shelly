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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.shelly.app.data.Host
import com.shelly.app.data.LocalShellStore
import com.shelly.app.data.OsType
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.connections.ConnectionsScreen
import com.shelly.app.ui.navigation.AppNav
import com.shelly.app.ui.navigation.Tab
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.terminal.TerminalChrome
import com.shelly.app.ui.terminal.TerminalBridge
import com.shelly.app.ui.terminal.TerminalKeyBar
import com.shelly.app.ui.terminal.TerminalStatus
import com.shelly.app.ui.terminal.AssistantSheet
import com.shelly.app.ui.terminal.TerminalTab
import com.shelly.app.ui.theme.ShellyTheme
import com.shelly.app.ui.components.Pose
import com.shelly.app.ui.components.ShellBuddy
import com.shelly.app.ui.theme.ShellColors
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
            ShellyTheme(settings.accent, settings.appearance, settings.iconStyle) { AppNav(onSessionPreview) {} }
        }
    }

    @Test fun mascotVariantsFitTheirSlots() {
        var appearance by mutableStateOf("Dark")
        compose.setContent {
            ShellyTheme(appearance = appearance) {
                Column(Modifier.fillMaxSize().background(ShellColors.Ink).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                    for (group in Pose.entries.chunked(3)) {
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
                assertTrue(pose.prop.rows.all { it.length + pose.prop.x <= if (pose.compact) 17 else 33 })
                assertTrue(pose.prop.rows.size + pose.prop.y <= if (pose.compact) 16 else 32)
            }
            capture("mascots-" + theme.lowercase())
        }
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
        compose.onNodeWithText("Shelly").performScrollTo().assertIsDisplayed()
        capture("about")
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

    @Test fun featureSettingsHandleOlderAndInvalidData() {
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
            assertEquals(base.copy(background = style), store.settings())
            if (style == AppBackground.AmbientMesh) capture("background-picker")
            compose.onNodeWithContentDescription("Preview background").performClick()
            capture("background-" + style.id)
            compose.onNodeWithText("Close preview").performClick()
        }
        compose.onNodeWithContentDescription("Background intensity").performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(42f) }
        compose.onNodeWithText("42%").assertIsDisplayed()
        assertEquals(42, store.settings().backgroundIntensity)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Circuit pattern").assertIsDisplayed()
        compose.onNodeWithText("Light").performClick()
        compose.onNodeWithText("App background").performClick()
        compose.onNodeWithText("Circuit pattern").assertIsSelected()
        capture("background-picker-light")
        compose.onNodeWithText("Default").performScrollTo().performClick().assertIsSelected()
        assertEquals(base.copy(appearance = "Light", backgroundIntensity = 42), store.settings())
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

    @Test fun revisionShortcutValidationMigrationAndReset(){
        val migrated=ShortcutLayout.defaults("Esc bad F3 Esc Tab")
        assertEquals(listOf("Esc","F3","Tab"),migrated.inArea(KeyArea.Bar).map{it.label})
        val custom=Shortcut("custom:demo","Logs",KeyKind.Insert,"tail -f ",KeyArea.Menu,KeySymbol.Bolt,KeyAccent.Mint)
        for(value in listOf("a\nb","a\rb","x\u001b","x\u0000","a\u2028b","a\u007f"))assertFalse(custom.copy(value=value).valid())
        assertFalse(custom.copy(kind=KeyKind.Combo,value="Shift+F3").valid())
        assertFalse(custom.copy(kind=KeyKind.Special,value="Enter").valid())
        assertTrue(custom.copy(kind=KeyKind.Special,value="F12").valid())
        assertTrue(custom.copy(kind=KeyKind.Snippet,value="snippet-id").valid())
        val edited=migrated.place(custom,KeyArea.Menu,0).place(custom,KeyArea.Bar,1)
        assertEquals(custom.id,edited.inArea(KeyArea.Bar)[1].id)
        assertEquals(edited,ShortcutLayout.decode(edited.encode()))
        assertEquals(custom.id,edited.reset().inArea(KeyArea.Available).single().id)
        assertTrue(runCatching{ShortcutLayout.decode(edited.encode().replace("tail -f ","\\n"))}.isFailure)
        assertTrue(runCatching{ShortcutLayout(edited.items+custom)}.isFailure)
    }

    private fun initializeEncryptedKeys(){
        ServiceLocator.initialize(compose.activity)
        val aes=javax.crypto.KeyGenerator.getInstance("AES").apply{init(256)}.generateKey()
        LocalShellStore::class.java.getDeclaredField("encryptionKey").apply{isAccessible=true;set(storage,{aes})}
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
        compose.onNodeWithTag("shortcut-key:→").performTouchInput {
            down(center)
            moveTo(center,800)
            repeat(10){moveBy(androidx.compose.ui.geometry.Offset(0f,height*.11f),20)}
            up()
        }
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        assertEquals("→",storage.shortcuts().inArea(KeyArea.Menu).first().label)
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

    @Test fun iconSelectionPersistsWithoutChangingAppearance() {
        val store = LocalShellStore(compose.activity)
        val original = store.settings()
        assertEquals(IconStyle.Pixel, original.iconStyle)
        launchApp()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Pixel").assertIsSelected()
        compose.onNodeWithText("Classic").performClick().assertIsSelected()
        assertEquals(original.copy(iconStyle = IconStyle.Classic), LocalShellStore(compose.activity).settings())
        capture("classic-settings")
        compose.onNodeWithText("Home").performClick()
        capture("classic-home")
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Classic").assertIsSelected()
        compose.onNodeWithText("Pixel").performClick().assertIsSelected()
        assertEquals(original, store.settings())
        for (tab in Tab.entries) for (selected in listOf(true, false)) {
            assertTrue(tab.artwork(IconStyle.Pixel, selected) != tab.artwork(IconStyle.Classic, selected))
        }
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
            val classic = com.shelly.app.ui.components.ClassicIcons.resolve(icon)
            assertTrue(icon.name, classic !== icon && classic.root.size > 0)
        }
    }

    @Test fun monitorControlsAndWorkloads() {
        val host = Host("one", "Studio", "edge.example.org", username = "alex")
        val raw = "Mem: 32768 21700 0 0 0 0\n/dev/vda 240G 96G 144G 40% /"
        val samples = List(48) { (22 + 14 * kotlin.math.sin(it / 2.5) + it % 7 * 4).toFloat() }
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
                            com.shelly.app.ui.navigation.MonitorReading(output, samples, "19:17:53", paused = paused, interval = seconds, order = order),
                            {}, { section, name -> mode = section; target = name }, { paused = !paused },
                            { seconds = it }, { refreshes++ }, { order = it }, { reviewed = it }, false, "", false,
                        ) { requested = it }
                    }
                }
            }
        }
        compose.onNodeWithText("40%").assertIsDisplayed()
        capture("monitor-health")
        compose.onNodeWithContentDescription("Pause").performClick()
        compose.onNodeWithContentDescription("Refresh").performClick()
        assertEquals(1, refreshes)
        compose.onNodeWithText("Paused").assertIsDisplayed()
        compose.onNodeWithContentDescription("Refresh interval").performClick()
        compose.onNodeWithText("15s").performClick()
        compose.onNodeWithText("15s").assertIsDisplayed()
        compose.onNodeWithContentDescription("Resume").performClick()
        compose.onNodeWithText("Processes").performClick()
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
        compose.onNodeWithText("Docker").performClick()
        capture("monitor-containers")
        compose.onAllNodesWithText("Logs").onFirst().performClick()
        compose.onNodeWithText("Docker logs").assertExists()
        compose.onNodeWithText("Podman").performClick()
        compose.onNodeWithText("studio-api").assertIsDisplayed()
        compose.onNodeWithText("Journal").performClick()
        capture("monitor-journal")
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
        compose.onNodeWithText("Podman").assertIsDisplayed()
        capture("monitor-compact")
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
        compose.onNodeWithContentDescription("Open new tab").performClick()
        compose.onNodeWithText("New terminal").performClick()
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
        compose.onNode(hasContentDescription("Files tab, Dev box", substring = true)).performClick()
        compose.onNodeWithText(last).assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit file").performClick()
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
            compose.onNodeWithText("Ask").assertIsDisplayed()
            assertEquals(0, server.requestCount)
            compose.onNodeWithText("Diagnose").performClick()
            compose.onNode(hasSetTextAction()).assertTextContains("What does this error tell us", substring = true)
            compose.onNode(hasSetTextAction()).performTextReplacement("Why did my backup fail?\nNo space left on device\nTOKEN=dummy-private-data")
            compose.onNodeWithContentDescription("Send question").performClick()
            compose.onNodeWithText("Request preview").assertIsDisplayed()
            compose.onNodeWithText("dummy-private-data", substring = true).assertDoesNotExist()
            compose.onNodeWithText("[redacted]", substring = true).assertExists()
            assertEquals(0, server.requestCount)
            capture("context-dark")
            compose.onNodeWithText("System instructions").performClick()
            compose.onNodeWithText("Likely cause", substring = true).assertExists()
            compose.onNodeWithText("System instructions").performClick()
            val answer = "## Evidence\nThe backup reported **No space left on device**.\n\n" +
                "## Likely cause\nThe destination may be full. It could also be out of file entries (inodes).\n\n" +
                "## Next check\nCompare free space and inode usage for the backup folder. Neither check changes files."
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":${JSONObject.quote(answer)}}}]}"""))
            compose.onNodeWithText("Send").performClick()
            awaitText("Rule it out")
            val payload = JSONObject(server.takeRequest().body.readUtf8())
            val messages = payload.getJSONArray("messages")
            assertEquals(2, messages.length())
            assertTrue(messages.getJSONObject(0).getString("content").contains("Mode: Diagnose"))
            assertFalse(payload.toString().contains("dummy-private-data"))
            assertEquals("Why did my backup fail?\nNo space left on device\n[redacted]", messages.getJSONObject(1).getString("content"))
            capture("diagnosis-dark")
            compose.onNodeWithText("Rule it out").performScrollTo().performClick()
            assertEquals(1, server.requestCount)
            compose.onNodeWithText("Context").performClick()
            compose.onNodeWithText("Earlier question").assertExists()
            compose.onNodeWithText("None").performClick()
            compose.onNodeWithText("Earlier question").assertDoesNotExist()
            compose.onNodeWithText("Earlier reply").assertDoesNotExist()
            compose.onNodeWithText("Edit").performClick()
            compose.onNode(hasSetTextAction()).performTextReplacement("What does an inode represent?")
            compose.onNodeWithText("Diagnose").performClick()
            compose.onNodeWithText("Explain").performClick()
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"A file record."}}]}"""))
            compose.onNodeWithContentDescription("Send question").performClick()
            awaitText("A file record.")
            val next = JSONObject(server.takeRequest().body.readUtf8()).getJSONArray("messages")
            assertEquals(2, next.length())
            assertTrue(next.getJSONObject(0).getString("content").contains("Mode: Explain"))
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
        compose.onNodeWithText("Review").performScrollTo().performClick()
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
        compose.onNodeWithText("Context").performClick()
        compose.onNodeWithText("Send").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(1, requests.size)
        assertTrue(requests.single().first().text.contains("Mode: Review"))
        val body = requests.single().last().text
        assertTrue(body.contains("ERROR: no space left"))
        assertFalse(body.contains("example-private") || body.contains("scheduled job"))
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
        ServiceLocator.initialize(compose.activity)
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
            compose.onNode(hasContentDescription("Back") and hasAnyAncestor(isDialog())).performClick()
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
                            TerminalKeyBar("", ime, { ime = !ime }, ShortcutLayout.defaults(),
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
        store.saveSettings(AppSettings(appearance = "Dark", accent = "Mint", backgroundSessions = false))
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
                else -> RemoteDirectory("/home/demo", listOf(RemoteFile("logs", true), RemoteFile("reports", true)))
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
            compose.onNodeWithText("logs").performClick()
            awaitText("log-only.txt")
            add("New files tab")
            awaitText("log-only.txt")
            compose.onNodeWithText("demo").performClick()
            awaitText("reports")
            compose.onNodeWithText("reports").performClick()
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
        fun findView(root: android.view.View): android.webkit.WebView? {
            if (root is android.webkit.WebView) return root
            if (root is android.view.ViewGroup) for (i in 0 until root.childCount)
                findView(root.getChildAt(i))?.let { return it }
            return null
        }
        fun relay() = compose.runOnIdle {
            val view = requireNotNull(findView(compose.activity.window.decorView))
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
        store.saveSettings(AppSettings(appearance = "Dark", accent = "Mint", backgroundSessions = false))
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
            if (root is android.webkit.WebView) return root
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

    private fun showScreenshotOfTerminalMenu() {
        val directory = System.getenv("SHELLY_SCREENSHOTS") ?: return
        compose.waitForIdle()
        val bitmap = runCatching { compose.onNode(isPopup()).captureToImage().asAndroidBitmap() }.getOrNull() ?: return
        java.io.File(directory, "terminal-actions-zoom.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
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
