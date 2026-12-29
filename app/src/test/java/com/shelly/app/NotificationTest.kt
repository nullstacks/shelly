package com.shelly.app

import android.app.Notification
import android.app.NotificationManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shelly.app.data.*
import com.shelly.app.data.agents.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.session.*
import com.shelly.app.ui.agents.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.ShellyTheme
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = compose.activity
    private val ask = AgentAlert("h", "%1", AgentKind.Claude, "Claude Code needs you", "Run wrangler deploy --env prod", "web-app", "studio", "42.1.7", model = "opus-4-7")
    private val done = ask.copy(kind = AgentKind.Codex, title = "Codex finished", detail = "All 42 tests pass and the release notes are ready.", askId = null, needs = false, request = null, model = null)
    private val risky = ask.copy(detail = "Run rm -rf build", askId = null, request = "42.1.8", model = null)

    @Before fun accent() = use("Mint")
    private fun use(accent: String) { release(); LocalShellStore(context).saveSettings(AppSettings(accent = accent)); ServiceLocator.initialize(context) }
    @After fun release() { ServiceLocator::class.java.getDeclaredField("repo").apply { isAccessible = true }.set(null, null) }

    private fun Notification.said(key: String) = extras.getCharSequence(key)?.toString()
    private fun Notification.buttons() = actions.orEmpty().map { it.title.toString() }
    private fun plain(note: Notification) {
        // The phone draws all of it, so that it matches the notifications around it.
        assertNull(note.contentView); assertNull(note.bigContentView); assertNull(note.headsUpContentView)
        assertEquals(note.said(Notification.EXTRA_TEXT), note.said(Notification.EXTRA_BIG_TEXT))
    }

    @Test fun alertsUseThePhonesStyle() {
        val note = AgentAlerts.build(context, ask)
        plain(note)
        assertNotNull(note.getLargeIcon())
        assertEquals("Claude Code needs you", note.said(Notification.EXTRA_TITLE))
        assertEquals("web-app · Run wrangler deploy --env prod", note.said(Notification.EXTRA_TEXT))
        assertEquals(listOf("Deny", "Approve"), note.buttons())
        assertTrue(note.actions.all { it.isAuthenticationRequired })
        val finished = AgentAlerts.build(context, done)
        plain(finished)
        assertEquals("Codex finished", finished.said(Notification.EXTRA_TITLE))
        assertEquals("web-app · ${done.detail}", finished.said(Notification.EXTRA_TEXT))
        assertTrue(finished.buttons().isEmpty())
        assertNotNull(finished.contentIntent)
        assertEquals(listOf("Review"), AgentAlerts.build(context, risky).buttons())
        val question = AgentAlerts.build(context, risky.copy(question = "Which region should I deploy to?"))
        assertEquals("web-app · Which region should I deploy to?", question.said(Notification.EXTRA_TEXT))
    }

    @Test fun everyAgentHasALogo() = AgentKind.entries.forEach { kind ->
        val logo = agentLogo(context, kind)
        val colors = (0 until logo.width).flatMap { x -> (0 until logo.height).map { logo.getPixel(x, it) } }
        assertTrue(kind.id, colors.count { it == android.graphics.Color.WHITE } > 40)
        System.getenv("SHELLY_SCREENSHOTS")?.let { folder ->
            java.io.File(folder, "logo-${kind.id}.png").outputStream().use { logo.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test @Config(sdk = [30]) fun olderAndroidOpensShelly() = assertEquals(listOf("Review"), AgentAlerts.build(context, ask).buttons())

    @Test fun lockScreenShowsNoDetail() {
        val note = AgentAlerts.build(context, ask.copy(question = "Use the staging password?"))
        assertEquals(Notification.VISIBILITY_PRIVATE, note.visibility)
        val public = note.publicVersion
        assertTrue(public.buttons().isEmpty())
        val said = public.extras.keySet().mapNotNull { public.extras.getCharSequence(it)?.toString() }
        assertEquals(setOf("Claude Code needs you", "web-app"), said.toSet())
    }

    @Test fun approveSendsOneAnswer() {
        shadowOf(context.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val answers = mutableListOf<AlertAnswer>()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { AgentAlerts.answers.collect { answers += it } }
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        try {
            AgentAlerts.show(context, ask)
            manager.getNotification("h/%1", 2).actions.last().actionIntent.send()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            // Robolectric records the broadcast but doesn't deliver it.
            AgentAlertReceiver().onReceive(context, shadowOf(context.application).broadcastIntents.last())
            assertEquals(listOf("42.1.7" to true), answers.map { it.askId to it.allow })
            assertNull(manager.getNotification("h/%1", 2))
        } finally { scope.cancel() }
    }

    @Test fun openSessionsKeepTheirButton() {
        val service = Robolectric.buildService(SessionService::class.java).create().get()
        val one = service.notification(listOf("Studio"))
        plain(one)
        assertEquals("Connected to Studio", one.said(Notification.EXTRA_TITLE))
        assertEquals("Tap to return to the terminal.", one.said(Notification.EXTRA_TEXT))
        assertEquals(listOf("Disconnect"), one.buttons())
        assertTrue(one.flags and Notification.FLAG_ONGOING_EVENT != 0)
        val many = service.notification(listOf("Studio", "Tunnel · db", "File transfer"))
        plain(many)
        assertEquals("Studio, Tunnel · db, File transfer", many.said(Notification.EXTRA_TEXT))
        assertEquals(listOf("Disconnect all"), many.buttons())
    }

    private fun agents() = AgentsViewModel({ "" }, { error("offline") }, readNote = { "" }, writeNote = { _, _ -> })

    @Test fun inAppCardsStayOutOfTheWay() {
        val vm = agents()
        vm.showCard(ask)
        vm.showCard(ask.copy(detail = "Run ls"))
        assertEquals(listOf("Run ls"), vm.cards.map { it.detail })
        vm.showCard(done.copy(key = "%2"))
        // The workspace that is open needs no card, and neither does the list of all agents.
        vm.viewing = "h/%1"
        assertEquals(listOf("h/%2"), vm.cards.map { it.id })
        vm.showCard(ask)
        assertEquals(1, vm.cards.size)
        vm.viewing = null
        vm.showInbox(true)
        vm.showCard(ask)
        assertTrue(vm.cards.isEmpty())
        vm.showInbox(false)
        vm.showCard(ask)
        vm.answer(AlertAnswer("h", "%1", "42.1.7", true))
        assertTrue(vm.cards.isEmpty())
        vm.showCard(ask)
        vm.chooseAlerts(false)
        assertTrue(vm.cards.isEmpty())
    }

    @Test fun finishedCardLeavesAndQuestionStays() {
        val vm = agents()
        val opened = mutableListOf<String>()
        compose.setContent { ShellyTheme("Mint", "Light") { ShellyAlertCards(vm) { opened += it.id } } }
        compose.runOnIdle { vm.showCard(risky); vm.showCard(done.copy(key = "%2")) }
        compose.onNodeWithText("Codex finished").assertIsDisplayed()
        compose.onNodeWithText("+1 more").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(6_000)
        compose.waitForIdle()
        compose.onNodeWithText("Claude Code needs you").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(20_000)
        compose.onNodeWithText("Review").performClick()
        compose.runOnIdle { assertEquals(listOf("h/%1"), opened); assertTrue(vm.cards.isEmpty()); vm.showCard(ask) }
        compose.onNodeWithText("Claude Code needs you").performTouchInput { swipeUp(startY = centerY, endY = centerY - 300) }
        compose.runOnIdle { assertTrue(vm.cards.isEmpty()) }
    }

    private fun gallery(name: String, look: String, scale: Float) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                ShellyTheme("Mint", look) {
                    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = com.shelly.app.ui.theme.ShellColors.Ink) {
                        Column(Modifier.padding(12.dp), Arrangement.spacedBy(12.dp)) {
                            ShellyAlertCard(ask, 2, {}, {}) {}
                            if (scale == 1f) ShellyAlertCard(done, 0, {}, {}) {}
                            ShellyNotice { NoticeText("The terminal is still loading.", Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) }
                            ShellySnackbarHost(remember(name).also { state ->
                                androidx.compose.runtime.LaunchedEffect(state) { state.showSnackbar("Installed on Studio.", "Use this key", true) }
                            })
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Use this key").assertIsDisplayed()
        compose.onNodeWithText("Installed on Studio.").assertIsDisplayed()
        compose.onNodeWithText("Approve").assertIsDisplayed()
        val folder = System.getenv("SHELLY_SCREENSHOTS") ?: return
        val bitmap = compose.runOnIdle { compose.activity.window.decorView.let { v ->
            android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
        } }
        java.io.File(folder, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    @androidx.compose.runtime.Composable private fun remember(name: String) = androidx.compose.runtime.remember(name) { androidx.compose.material3.SnackbarHostState() }

    @Test fun inAppLight() = gallery("cards-light", "Light", 1f)
    @Test fun inAppDark() = gallery("cards-dark", "Dark", 1f)
    @Test @Config(qualifiers = "w320dp-h740dp-xhdpi") fun inAppLargeText() = gallery("cards-large", "Dark", 2f)
}
