package com.shelly.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.performScrollTo as scrollIntoView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import com.shelly.app.data.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.hosts.*
import com.shelly.app.ui.theme.ShellyTheme
import kotlinx.coroutines.CompletableDeferred
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HostFormTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @After fun releaseRepository() {
        ServiceLocator::class.java.getDeclaredField("repo").apply { isAccessible = true }.set(null, null)
    }

    /** Replaces only the parts that need a server or a keystore. */
    private class Desk(private val real: ShellRepository) : ShellRepository by real {
        val mosh = mutableMapOf<String, Boolean>()
        val tests = mutableListOf<Host>()
        var answer = CompletableDeferred<Unit>()
        override val keys = kotlinx.coroutines.flow.MutableStateFlow(emptyList<SshKey>())
        override fun prefersMosh(id: String) = mosh[id] == true
        override fun hasProxy(id: String) = id == "proxied"
        override fun saveHost(host: Host, password: String?, mosh: Boolean) { real.upsertHost(host, password); this.mosh[host.id] = mosh }
        override suspend fun testHost(host: Host, password: String?, confirm: ConfirmHost) { tests += host; answer.await() }
    }

    private fun desk(vararg hosts: Host): Desk {
        LocalShellStore(compose.activity).saveHosts(hosts.toList())
        ServiceLocator.initialize(compose.activity)
        val desk = Desk(ServiceLocator.repo)
        ServiceLocator::class.java.getDeclaredField("repo").apply { isAccessible = true }.set(null, desk)
        return desk
    }

    private fun show(id: String? = null, look: String = "Light", scale: Float = 1f, target: SshTarget? = null, onKeys: () -> Unit = {}) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
            ShellyTheme(appearance = look) {
                androidx.compose.material3.Surface(color = com.shelly.app.ui.theme.ShellColors.Ink) { HostEditScreen(id, target, onKeys, {}, {}) }
            }
        }
    }

    /** The form scrolls beneath its floating bar, so a target there has to come up a little further. */
    private fun SemanticsNodeInteraction.performScrollTo(): SemanticsNodeInteraction {
        scrollIntoView()
        val save = compose.onAllNodes(hasText("Save") or hasText("Save & connect")).fetchSemanticsNodes().singleOrNull() ?: return this
        val hidden = fetchSemanticsNode().boundsInRoot.bottom + 40f - save.boundsInRoot.top
        if (hidden > 0f) compose.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.ScrollBy)).onFirst()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, hidden) }
        compose.waitForIdle()
        return this
    }

    private fun advanced() = compose.onNodeWithText("Advanced").performScrollTo()
    private fun openAdvanced() {
        advanced().performClick()
        compose.onNodeWithText("Connect through a jump host").assertIsDisplayed()
    }

    private val laptop = SshKey("k1", "Laptop", "ED25519", 256, "SHA256:Zm9vYmFyYmF6cXV4Zm9vYmFy", "today", false, "")
    private val work = SshKey("k2", "Work", "RSA", 4096, "SHA256:d29ya3dvcmt3b3Jrd29yaw", "today", false, "")

    private val jump = Host("jump", "Bastion", "bastion.test", authType = AuthType.TAILSCALE)

    @Test fun tailscaleHostSavesWithRouteAndTransport() {
        val desk = desk(jump)
        show(target = SshTarget("100.64.0.5", "alex", 2222))
        compose.onNodeWithText("Tailscale").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Tailscale SSH works only on port 22.").assertExists()
        openAdvanced()
        compose.onNodeWithText("Mosh").performScrollTo().performClick().assertIsSelected()
        capture("host-tailscale-light")
        compose.onNodeWithText("Connect through a jump host").performScrollTo().performClick()
        compose.onNodeWithText("Save & connect").assertIsNotEnabled()
        compose.onNodeWithText("Test connection").assertIsNotEnabled()
        compose.onNodeWithText("Mosh").assertIsNotEnabled()
        compose.onNodeWithText("Mosh is unavailable with a jump host.").assertExists()
        compose.onNodeWithText("alex@100.64.0.5").performScrollTo()
        capture("host-route-empty-light")
        compose.onNodeWithText("Choose a jump host").performClick()
        compose.onNodeWithText("root@bastion.test:22").performClick()
        compose.onNodeWithText("Bastion").assertExists()
        compose.onNodeWithText("Save & connect").assertIsEnabled().performClick()
        compose.waitUntil(5_000) { desk.hosts.value.size == 2 }
        val saved = desk.hosts.value.last()
        assertEquals("jump", saved.jumpHostId)
        assertEquals(AuthType.TAILSCALE, saved.authType)
        compose.waitUntil(5_000) { desk.mosh[saved.id] == false }
    }

    @Test fun turningTheJumpOffGoesDirectAndKeepsMosh() {
        val desk = desk(jump, Host("a", "Studio", "studio.test", authType = AuthType.TAILSCALE, jumpHostId = "jump"))
        desk.mosh["a"] = true
        show("a", "Dark")
        openAdvanced()
        compose.onNodeWithText("This host").performScrollTo()
        capture("host-route-dark")
        compose.onNodeWithText("SSH").assertIsSelected()
        compose.onNodeWithText("Connect through a jump host").performScrollTo().performClick()
        compose.onNodeWithText("Mosh").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) { desk.host("a")?.jumpHostId == null }
        compose.waitForIdle()
        assertEquals(true, desk.mosh["a"])
    }

    @Test fun proxyExplainsWhyMoshIsUnavailable() {
        desk(Host("proxied", "Studio", "studio.test", authType = AuthType.TAILSCALE))
        show("proxied")
        openAdvanced()
        compose.onNodeWithText("Mosh").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("proxy", substring = true).assertExists()
        // The only saved host is this one, so there is nothing to jump through.
        compose.onNodeWithText("Save another host first.").assertExists()
    }

    @Test fun advancedStaysClosedAndSaysWhatIsSet() {
        desk(jump, Host("a", "Studio", "studio.test", authType = AuthType.TAILSCALE, jumpHostId = "jump", startupCommand = "tmux", keepAliveSec = 0))
        show("a")
        for (hidden in listOf("Connect through a jump host", "Preferred transport", "Forward SSH agent"))
            compose.onNodeWithText(hidden).assertDoesNotExist()
        advanced().assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Collapsed"))
        compose.onNodeWithText("Via Bastion · Startup command · Keep-alive off").assertExists()
        capture("host-advanced-closed-light")
        openAdvanced()
        compose.waitForIdle()
        capture("host-advanced-open-light")
        // Opening brings the row to the top, so its contents are not left behind the bottom bar.
        assertTrue(compose.onNodeWithText("Advanced").fetchSemanticsNode().boundsInRoot.top < compose.activity.window.decorView.height / 3f)
        compose.onNodeWithText("Forward SSH agent").performScrollTo()
        capture("host-session-light")
        advanced()
        compose.onNodeWithText("Advanced").performClick()
        compose.onNodeWithText("Preferred transport").assertDoesNotExist()
    }

    @Test fun closedAdvancedSaysWhySaveIsBlocked() {
        desk(jump)
        show(target = SshTarget("100.64.0.5", "alex", 22))
        compose.onNodeWithText("Tailscale").performScrollTo().performClick()
        compose.onNodeWithText("Jump host, transport, startup command").assertExists()
        openAdvanced()
        compose.onNodeWithText("Connect through a jump host").performClick()
        advanced().performClick()
        compose.onNodeWithText("Choose a jump host").assertIsDisplayed()
        compose.onNodeWithText("Save & connect").assertIsNotEnabled()
        capture("host-advanced-blocked")
    }

    @Test fun keyRowPicksAKeyAndOpensKeyManagement() {
        val desk = desk(Host("a", "Studio", "studio.test", keyId = "deleted"))
        desk.keys.value = listOf(laptop, work)
        var managed = 0
        show("a", "Dark", onKeys = { managed++ })
        compose.onNodeWithText("Save").assertIsNotEnabled()
        capture("host-key-none")
        compose.onNodeWithText("Choose an SSH key").performScrollTo().performClick()
        captureOverlay("host-key-picker")
        compose.onNodeWithText("Work").performClick()
        compose.onNodeWithText("Laptop").assertDoesNotExist()
        compose.onNodeWithText("RSA", substring = true).assertIsDisplayed()
        capture("host-key-row")
        compose.onNodeWithText("Work").performClick()
        compose.onNodeWithText("Manage keys").performClick()
        compose.runOnIdle { assertEquals(1, managed) }
        compose.onNodeWithText("Save").assertIsEnabled()
        compose.onNodeWithText("Test connection").performClick()
        compose.runOnIdle { assertEquals("k2", desk.tests.single().keyId) }
    }

    @Test fun newHostStartsWithTheOnlyKey() {
        val desk = desk()
        show(target = SshTarget("box.test", "alex", 22))
        compose.onNodeWithText("Add an SSH key").assertExists()
        // As when a key is added on the Keys screen and the form comes back.
        compose.runOnIdle { desk.keys.value = listOf(laptop) }
        compose.onNodeWithText("Laptop").assertExists()
        compose.onNodeWithText("Save & connect").assertIsEnabled()
        capture("host-key-light")
    }

    @Test fun testResultLastsUntilTheDetailsChange() {
        val desk = desk(Host("a", "Studio", "studio.test", authType = AuthType.TAILSCALE))
        show("a")
        compose.onNodeWithText("Test connection").performClick()
        compose.onNodeWithText("Signing in…").assertIsDisplayed()
        compose.onNodeWithText("Stop").performClick()
        compose.onNodeWithText("Signed in", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Signing in…").assertDoesNotExist()
        compose.onNodeWithText("Test connection").performClick()
        compose.runOnIdle { desk.answer.complete(Unit) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Signed in", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction() and hasText("studio.test")).performScrollTo().performTextReplacement("other.test")
        compose.onNodeWithText("Signed in", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Signing in…").assertDoesNotExist()
        desk.answer = CompletableDeferred<Unit>().apply { completeExceptionally(java.io.IOException("Could not reach other.test.")) }
        compose.onNodeWithText("Test connection").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Could not reach other.test.").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("studio.test", "studio.test", "other.test"), desk.tests.map { it.address })
        assertEquals("studio.test", desk.host("a")?.address)
        capture("host-test-failed")
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun largeTextFitsANarrowPhone() {
        desk(jump, Host("a", "Studio", "studio.test", authType = AuthType.TAILSCALE, jumpHostId = "jump"))
        show("a", "Dark", 2f)
        compose.onNodeWithText("Save").assertIsDisplayed()
        compose.onNodeWithContentDescription("Test connection").assertIsDisplayed()
        compose.onNodeWithText("Tailscale").performScrollTo().assertIsDisplayed()
        capture("host-large-login")
        advanced()
        capture("host-large-advanced-closed")
        openAdvanced()
        capture("host-large-advanced")
        compose.onNodeWithText("Mosh").performScrollTo().assertIsDisplayed()
        capture("host-large-transport")
    }

    @Test fun tailnetConnectsAndListsDevices() {
        val aes = javax.crypto.KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        MockWebServer().use { server ->
            val store = LocalShellStore(compose.activity) { aes }
            val tailnet = Tailnet(store, TailscaleClient(server.url("/api/v2/")))
            ServiceLocator.initialize(compose.activity)
            val repo = ServiceLocator.repo as DeviceShellRepository
            DeviceShellRepository::class.java.getDeclaredField("tailnet\$delegate").apply { isAccessible = true }.set(repo, lazyOf(tailnet))
            var connected: String? = null
            var setup: SshTarget? = null
            compose.setContent {
                ShellyTheme(appearance = "Dark") {
                    androidx.compose.material3.Surface(color = com.shelly.app.ui.theme.ShellColors.Ink) {
                        HostsScreen({ connected = it }, {}, {}, {}, { setup = it }) {}
                    }
                }
            }
            compose.onNodeWithText("Connect your tailnet").performScrollTo()
            capture("tailnet-row")
            compose.onNodeWithText("Connect your tailnet").performClick()
            compose.onNodeWithText("Connect").assertIsNotEnabled()
            compose.onNode(hasSetTextAction() and hasText("API key", substring = true)).performTextInput("tskey-api-1")
            compose.onNodeWithText("Advanced settings").performScrollTo().performClick()
            captureOverlay("tailnet-sheet")
            server.enqueue(MockResponse().setResponseCode(401))
            compose.onNodeWithText("Connect").performScrollTo().performClick()
            compose.waitUntil(8_000) { compose.onAllNodesWithText("did not accept", substring = true).fetchSemanticsNodes().isNotEmpty() }
            server.enqueue(MockResponse().setBody("""{"devices":[
                {"nodeId":"1","name":"studio.t.ts.net","addresses":["100.64.0.5"],"os":"linux","authorized":true,"sshEnabled":true},
                {"nodeId":"2","name":"desk.t.ts.net","addresses":["100.64.0.6"],"os":"windows","authorized":true,"connectedToControl":false}]}"""))
            compose.onNodeWithText("Connect").performScrollTo().performClick()
            compose.waitUntil(8_000) { compose.onAllNodesWithText("studio").fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            capture("tailnet-devices")
            compose.onNodeWithText("desk").performScrollTo().performClick()
            compose.runOnIdle { assertEquals(SshTarget("100.64.0.6", "root", 22), setup) }
            compose.onNodeWithText("studio").performScrollTo().performClick()
            compose.runOnIdle { assertEquals("studio", connected?.let(repo::host)?.label) }
            assertEquals(AuthType.TAILSCALE, repo.hosts.value.single().authType)
            compose.onAllNodesWithText("Tailscale SSH is off", substring = true).assertCountEquals(1)
        }
    }

    @Test fun approvalDialogNamesTheSite() {
        var canceled = 0
        compose.setContent { ShellyTheme { TailscaleApprovalDialog() } }
        val approval = TailscaleApproval("Studio", "https://login.tailscale.com/a/1") { canceled++ }
        compose.runOnIdle { TailscaleApprovals.show(approval) }
        try {
            compose.onNodeWithText("Studio wants you to confirm this login at login.tailscale.com.").assertIsDisplayed()
            captureOverlay("tailscale-approval")
            compose.onNodeWithText("Open browser").performClick()
            compose.onNodeWithText("Waiting for approval", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()
            compose.runOnIdle { assertEquals(1, canceled) }
        } finally { compose.runOnIdle { TailscaleApprovals.remove(approval) } }
        compose.onNodeWithText("Approve sign-in").assertDoesNotExist()
    }

    private fun save(name: String, view: () -> android.view.View) {
        val folder = System.getenv("SHELLY_SCREENSHOTS") ?: return
        compose.waitForIdle()
        val bitmap = compose.runOnIdle { view().let { v ->
            android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) }
        } }
        java.io.File(folder, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun capture(name: String) = save(name) { compose.activity.window.decorView }
    private fun captureOverlay(name: String) = save(name) {
        (compose.onAllNodes(isDialog()).onLast().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view
    }
}
