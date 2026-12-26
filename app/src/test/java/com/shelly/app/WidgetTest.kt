package com.shelly.app

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import com.shelly.app.data.*
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.navigation.AppNav
import com.shelly.app.ui.settings.SampleHosts
import com.shelly.app.ui.settings.SampleReadings
import com.shelly.app.ui.theme.ShellyTheme
import com.shelly.app.widget.*
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalGlanceRemoteViewsApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val small = DpSize(150.dp, 160.dp)
    private val least = DpSize(110.dp, 110.dp)
    private val wide = DpSize(340.dp, 170.dp)
    private val short = DpSize(250.dp, 110.dp)
    private val large = DpSize(340.dp, 340.dp)
    private val sizes = mapOf("small" to small, "least" to least, "wide" to wide, "short" to short, "large" to large)
    private val now = System.currentTimeMillis()

    @Before fun keystore() = TestKeyStore.install()

    @After fun reset() {
        TestKeyStore.remove()
        WidgetRoute.pending = null
        OpenShells.publish(emptyList())
        HealthChecks.running.clear()
        ServiceLocator::class.java.getDeclaredField("repo").apply { isAccessible = true }.set(null, null)
    }

    // region Rendering

    private val clipped = mutableListOf<String>()
    @After fun nothingIsCutOff() = assertTrue(clipped.joinToString("\n"), clipped.isEmpty())

    private fun context(dark: Boolean = false, scale: Float = 1f, rtl: Boolean = false): Context {
        val config = Configuration(compose.activity.resources.configuration)
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        config.fontScale = scale
        if (rtl) config.setLocale(java.util.Locale.forLanguageTag("ar"))
        return compose.activity.createConfigurationContext(config)
    }

    /** Draws a widget the way a launcher does and returns every visible text and description in it. */
    private fun render(name: String, size: DpSize, context: Context = context(), content: @Composable () -> Unit): List<String> {
        lateinit var root: View
        val views = runBlocking { GlanceRemoteViews().compose(context, size, content = content).remoteViews }
        val density = context.resources.displayMetrics.density
        val width = (size.width.value * density).toInt()
        val height = (size.height.value * density).toInt()
        // Lists only load their rows inside the view launchers use.
        val frame = android.appwidget.AppWidgetHostView(context)
        frame.layoutDirection = context.resources.configuration.layoutDirection
        compose.runOnUiThread {
            root = views.apply(context, frame)
            frame.addView(root)
            compose.activity.setContentView(frame, ViewGroup.LayoutParams(width, height))
        }
        // compose.waitForIdle() would wait two seconds here for a Compose screen that does not exist.
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val found = mutableListOf<String>()
        val problems = mutableListOf<String>()
        compose.runOnUiThread {
            // Lists attach their rows after the first layout.
            repeat(2) {
                frame.forceLayout()
                frame.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                frame.layout(0, 0, width, height)
                shadowOf(android.os.Looper.getMainLooper()).idle()
            }
            fun visit(view: View) {
                if (view.visibility != View.VISIBLE) return
                view.contentDescription?.let { found += it.toString() }
                if (view is TextView && view.text.isNotEmpty()) {
                    found += view.text.toString()
                    if (view.width == 0 || view.layout.height > view.height + 1) problems += "\"${view.text}\" (${view.layout.height} of ${view.height}px)"
                }
                if (view is ViewGroup) for (index in 0 until view.childCount) visit(view.getChildAt(index))
            }
            visit(frame)
            System.getenv("SHELLY_SCREENSHOTS")?.let { directory ->
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                frame.draw(Canvas(bitmap))
                java.io.File(directory, "widget-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        if (problems.isNotEmpty()) clipped += "$name: $problems"
        return found
    }

    private fun colors(context: Context, appearance: String = "System") = WidgetColors.from(context, AppSettings(appearance = appearance))
    private fun List<String>.has(text: String) = assertTrue("$text missing from $this", any { text in it })
    private fun List<String>.hasNot(text: String) = assertFalse("$text found in $this", any { text in it })

    private val shells = listOf(OpenShell("a", "1", "deploy", true, false), OpenShell("b", "2", "logs", false, true), OpenShell("c", "2", "", false, false))
    private val names = SampleHosts.associate { it.id to it.label }

    @Test fun everyWidgetFitsEverySize() {
        for (dark in listOf(false, true)) for ((label, size) in sizes) {
            val context = context(dark)
            val c = colors(context)
            val tag = "$label-${if (dark) "dark" else "light"}"
            render("hosts-$tag", size, context) { HostsContent(HostsData(c, SampleHosts)) }.run {
                has("Web server")
                if (size.width < WideFrom) hasNot("Database") else has("Files on Web server")
                if (size == large) { has("New host"); has("Files on Database") }
            }
            render("health-$tag", size, context) { HealthContent(HealthData(c, SampleHosts[0], HealthState(SampleReadings))) }.run {
                has("42%"); has("Web server"); if (size != least) has("Refresh Web server")
                if (size.width >= WideFrom) { has("63%"); has("78%") }
                if (size == large) { has("CPU history, 17 readings, from 18% to 61%"); has("5.0 / 8.0 GiB") }
            }
            render("sessions-$tag", size, context) { SessionsContent(SessionsData(c, shells, names)) }.run {
                has("Disconnected")
                if (size.width < WideFrom) has("3") else if (size != short) has("Connecting")
                if (size == large) { has("deploy"); has("Connected") }
            }
        }
    }

    @Test fun largeTextFits() {
        for ((label, size) in sizes) {
            val big = context(scale = 2f)
            val c = colors(big)
            render("hosts-$label-text2", size, big) { HostsContent(HostsData(c, SampleHosts)) }.has("Web server")
            render("health-$label-text2", size, big) { HealthContent(HealthData(c, SampleHosts[0], HealthState(SampleReadings))) }.has("42%")
            render("sessions-$label-text2", size, big) { SessionsContent(SessionsData(c, shells, names)) }.has("Disconnected")
            render("health-$label-first-text2", size, big) { HealthContent(HealthData(c, SampleHosts[0])) }.has(if (size.height > 140.dp) "Tap refresh" else "Tap to check")
            render("sessions-$label-empty-text2", size, big) { SessionsContent(SessionsData(c, emptyList())) }.has("No open shells")
        }
    }

    @Test fun rightToLeftMirrorsRowsAndInsets() {
        // Widgets follow the phone's language, which a configuration alone does not change.
        val language = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar"))
        try {
            val rtl = context(rtl = true)
            val c = colors(rtl)
            render("hosts-wide-rtl", wide, rtl) { HostsContent(HostsData(c, SampleHosts)) }.has("Database")
            fun texts(view: View): List<TextView> = if (view is ViewGroup) (0 until view.childCount).flatMap { texts(view.getChildAt(it)) } else listOfNotNull(view as? TextView)
            val label = texts(compose.activity.findViewById(android.R.id.content)).first { it.text.toString() == "Database" }
            assertEquals(View.LAYOUT_DIRECTION_RTL, label.layoutDirection)
            render("health-wide-rtl", wide, rtl) { HealthContent(HealthData(c, SampleHosts[0], HealthState(SampleReadings))) }.has("Web server")
        } finally {
            java.util.Locale.setDefault(language)
        }
    }

    @Test fun emptyAndErrorStatesExplainThemselves() {
        val context = context()
        val c = colors(context)
        val gone = WidgetConfig(HostScope.One, "gone")
        for ((label, size) in sizes) {
            render("hosts-$label-empty", size) { HostsContent(HostsData(c, emptyList())) }.has("Add a host")
            render("hosts-$label-pinned", size) { HostsContent(HostsData(c, emptyList(), WidgetConfig(HostScope.Pinned), true)) }.has("No pinned hosts")
            render("hosts-$label-removed", size) { HostsContent(HostsData(c, emptyList(), gone, true)) }.has("Host removed")
            render("health-$label-empty", size) { HealthContent(HealthData(c, null)) }.has("Add a host")
            render("health-$label-choose", size) { HealthContent(HealthData(c, null, anyHosts = true)) }.has("Choose a server")
            render("health-$label-removed", size) { HealthContent(HealthData(c, null, config = gone, anyHosts = true)) }.has("Host removed")
            render("health-$label-first", size) { HealthContent(HealthData(c, SampleHosts[0])) }.has("Tap refresh for a first reading")
            render("health-$label-signin", size) { HealthContent(HealthData(c, SampleHosts[0], HealthState(problem = HealthProblem.SignIn))) }.has("Needs sign-in")
            render("health-$label-offline", size) {
                HealthContent(HealthData(c, SampleHosts[0], HealthState(SampleReadings, HealthProblem.Offline)))
            }.run { has(if (size.width < WideFrom) "Can't connect" else "Couldn't connect"); has(readingTime(context, SampleReadings.last().at)); has("42%") }
            render("health-$label-checking", size) {
                HealthContent(HealthData(c, SampleHosts[0], HealthState(SampleReadings), checking = true))
            }.run { has("Checking"); has("42%") }
            render("sessions-$label-empty", size) { SessionsContent(SessionsData(c, emptyList())) }.has("No open shells")
        }
        render("health-large-alert", large) {
            HealthContent(HealthData(c, SampleHosts[0], HealthState(listOf(HealthSample(now, 100, null, 91)))))
        }.run { has("100%"); has("Memory unavailable"); has("91%") }
    }

    @Test @Config(sdk = [26, 31]) fun olderAndroidVersionsDrawWidgets() {
        val context = context()
        val c = colors(context, "Dark")
        render("hosts-old", wide) { HostsContent(HostsData(c, SampleHosts)) }.has("Web server")
        render("health-old", wide) { HealthContent(HealthData(c, SampleHosts[0], HealthState(SampleReadings))) }.has("42%")
        render("sessions-old", wide) { SessionsContent(SessionsData(c, shells, names)) }.has("logs")
    }

    @Test fun pickerPreviewsInflate() {
        for (layout in listOf(R.layout.widget_hosts_preview, R.layout.widget_health_preview, R.layout.widget_sessions_preview)) {
            android.view.LayoutInflater.from(context()).inflate(layout, FrameLayout(context()), true)
        }
        for (art in listOf(R.drawable.widget_hosts_preview, R.drawable.widget_health_preview, R.drawable.widget_sessions_preview))
            assertNotNull(context().getDrawable(art))
    }

    // endregion

    // region Data

    @Test fun hostsArePinnedThenRecent() {
        val hosts = listOf(Host("a", "Old", "a", lastConnectedAt = 1), Host("b", "New", "b", lastConnectedAt = 9),
            Host("c", "Pinned", "c", favorite = true), Host("d", "Never", "d"))
        assertEquals(listOf("c", "b", "a", "d"), widgetHosts(hosts, WidgetConfig()).map { it.id })
        assertEquals(listOf("c"), widgetHosts(hosts, WidgetConfig(HostScope.Pinned)).map { it.id })
        assertEquals(listOf("a"), widgetHosts(hosts, WidgetConfig(HostScope.One, "a")).map { it.id })
        assertTrue(widgetHosts(hosts, WidgetConfig(HostScope.One, "gone")).isEmpty())
    }

    @Test fun levelsChangeAtTheirLimits() {
        assertEquals(listOf(HealthLevel.Normal, HealthLevel.High, HealthLevel.High, HealthLevel.Critical, HealthLevel.Critical),
            listOf(74, 75, 89, 90, 100).map(::healthLevel))
    }

    @Test fun readingsAreLimitedKeptAfterFailureAndDeletedWithTheHost() {
        ServiceLocator.initialize(compose.activity)
        val store = LocalShellStore(compose.activity)
        store.saveHosts(listOf(Host("one", "Web", "web.test")))
        ServiceLocator.reload(compose.activity)
        repeat(30) { HealthLog.add("one", HealthSample(it.toLong(), it, null, 5, "", "1G / 20G")) }
        assertEquals((6L..29L).toList(), HealthLog.read("one").samples.map { it.at })
        HealthLog.fail("one", HealthProblem.Offline)
        assertEquals(HealthProblem.Offline, HealthLog.read("one").problem)
        assertEquals(29, HealthLog.read("one").latest?.cpu)
        assertNull(HealthLog.read("one").latest?.memory)
        HealthLog.add("one", HealthSample(40, 1, 2, 3))
        assertNull(HealthLog.read("one").problem)
        val raw = compose.activity.getSharedPreferences("shelly_widgets", 0).all.toString()
        assertFalse(raw.contains("web.test"))
        runBlocking { ServiceLocator.repo.deleteHost("one") }
        assertEquals(HealthState(), HealthLog.read("one"))
        HealthLog.add("one", HealthSample(50, 1, 2, 3))
        assertEquals(HealthState(), HealthLog.read("one"))
    }

    @Test fun monitorReadingsAreKeptOnceAMinute() = runBlocking {
        LocalShellStore(compose.activity).saveHosts(listOf(Host("live", "Web", "web.test")))
        ServiceLocator.initialize(compose.activity)
        val output = "Mem: 8000 4000 100\n/dev/sda1 100G 78G 22G 78% /"
        assertTrue(HealthLog.fromMonitor("live", 12.6f, output, 1_000_000))
        assertFalse(HealthLog.fromMonitor("live", 50f, output, 1_030_000))
        assertTrue(HealthLog.fromMonitor("live", 50f, output, 1_060_000))
        assertEquals(listOf(12, 50), HealthLog.read("live").samples.map { it.cpu })
        assertEquals(50, HealthLog.read("live").latest?.memory)
        assertEquals(78, HealthLog.read("live").latest?.disk)
    }

    @Test fun automaticChecksUseTheShortestIntervalForSavedHosts() {
        val plan = HealthChecks.plan(listOf(WidgetConfig(HostScope.One, "a", 60), WidgetConfig(HostScope.One, "a", 30),
            WidgetConfig(HostScope.One, "b", 0), WidgetConfig(HostScope.One, "gone", 30)), setOf("a", "b"))
        assertEquals(mapOf("a" to 30), plan)
        val store = WidgetStore(compose.activity)
        store.save(7, WidgetConfig(HostScope.One, "a", 30))
        assertEquals(WidgetConfig(HostScope.One, "a", 30), store.config(7))
        store.remove(intArrayOf(7))
        assertEquals(WidgetConfig(), store.config(7))
    }

    @Test fun backgroundChecksNeverAskForACode() {
        val prompts = arrayOf("Code: ")
        assertNull(Interactive("web.test", null, unattended = true).promptKeyboardInteractive(null, null, "MFA", prompts, booleanArrayOf(false)))
        assertTrue(Challenges.active.value.isEmpty())
        // The same prompt still reaches the screen when someone is there to answer it.
        runBlocking {
            val answer = async(kotlinx.coroutines.Dispatchers.IO) {
                Interactive("web.test").promptKeyboardInteractive(null, null, "MFA", prompts, booleanArrayOf(false))
            }
            while (Challenges.active.value.isEmpty()) kotlinx.coroutines.delay(5)
            Challenges.active.value.single().reply.complete(arrayOf("123"))
            assertArrayEquals(prompts.map { "123" }.toTypedArray(), answer.await())
        }
        assertEquals(HealthProblem.SignIn, healthProblem(com.jcraft.jsch.JSchException("Auth fail for methods 'password'")))
        assertEquals(HealthProblem.Offline, healthProblem(java.net.SocketTimeoutException("timeout")))
        assertEquals(HealthProblem.Offline, healthProblem(java.net.UnknownHostException("authentication.test")))
    }

    // endregion

    // region Opening Shelly

    private val saved = listOf(Host("one", "Studio", "one.test"), Host("two", "Archive", "two.test"))

    private fun launch(unlocked: () -> Boolean = { true }) {
        LocalShellStore(compose.activity).saveHosts(saved)
        ServiceLocator.initialize(compose.activity)
        compose.setContent { ShellyTheme { if (unlocked()) AppNav({}) {} } }
    }

    private fun tap(place: WidgetPlace, id: String = "") = compose.runOnIdle { WidgetRoute.pending = WidgetTarget(place, id) }

    @Test fun launchActivityIsPrivateAndCarriesTheDestination() {
        val intent = WidgetLaunchActivity.intent(compose.activity, WidgetPlace.Files, "two")
        assertFalse(compose.activity.packageManager.getActivityInfo(intent.component!!, 0).exported)
        val activity = Robolectric.buildActivity(WidgetLaunchActivity::class.java, intent).create().get()
        assertTrue(activity.isFinishing)
        assertEquals("two", WidgetRoute.pending?.id)
        assertEquals(WidgetPlace.Files, WidgetRoute.pending?.place)
        val next = shadowOf(activity).nextStartedActivity
        assertEquals(MainActivity::class.java.name, next.component?.className)
        // Nothing about the host travels to the exported activity.
        assertNull(next.extras)
        assertNull(next.data)
    }

    @Test fun aTapOpensOnceAndExpires() {
        WidgetRoute.pending = WidgetTarget(WidgetPlace.Host, "one", at = 1_000)
        assertEquals("one", WidgetRoute.take(2_000)?.id)
        assertNull(WidgetRoute.take(2_000))
        WidgetRoute.pending = WidgetTarget(WidgetPlace.Host, "one", at = 1_000)
        assertNull(WidgetRoute.take(200_000))
        assertNull(WidgetRoute.pending)
    }

    @Test fun aTapWaitsForUnlock() {
        var unlocked by mutableStateOf(false)
        launch { unlocked }
        tap(WidgetPlace.NewHost)
        compose.waitForIdle()
        assertNotNull(WidgetRoute.pending)
        compose.runOnIdle { unlocked = true }
        compose.waitForIdle()
        assertNull(WidgetRoute.pending)
        compose.onNodeWithText("New host").assertIsDisplayed()
    }

    @Test fun healthTapSelectsItsServerInMonitor() {
        launch()
        tap(WidgetPlace.Monitor, "two")
        compose.waitForIdle()
        compose.onAllNodesWithText("Archive").onFirst().assertIsDisplayed()
        compose.onNodeWithText("Studio").assertDoesNotExist()
        tap(WidgetPlace.Monitor, "one")
        compose.waitForIdle()
        compose.onAllNodesWithText("Studio").onFirst().assertIsDisplayed()
        compose.onNodeWithText("Archive").assertDoesNotExist()
    }

    @Test fun hiddenMonitorAndRemovedTargetsStayUsable() {
        LocalShellStore(compose.activity).saveSettings(AppSettings(workspace = WorkspaceSettings(hidden = setOf(Feature.Monitor))))
        launch()
        tap(WidgetPlace.Monitor, "two")
        compose.waitForIdle()
        compose.onNodeWithText("Quick connect").assertIsDisplayed()
        tap(WidgetPlace.Host, "gone")
        compose.waitForIdle()
        compose.onNodeWithText("This host has been removed.").assertIsDisplayed()
        tap(WidgetPlace.Session, "gone")
        compose.waitForIdle()
        compose.onNodeWithText("That shell has closed.").assertIsDisplayed()
    }

    // endregion

    // region Setup and Settings

    private fun shoot(name: String) {
        val directory = System.getenv("SHELLY_SCREENSHOTS") ?: return
        compose.waitForIdle()
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            java.io.File(directory, "widget-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun healthSetupNeedsAServer() {
        var result: WidgetConfig? = null
        compose.setContent { ShellyTheme(appearance = "Light") { androidx.compose.material3.Surface { WidgetSetup(WidgetKind.Health, saved, WidgetConfig(), {}) { result = it } } } }
        compose.onNodeWithText("Save widget").assertIsNotEnabled()
        compose.onNodeWithText("Choose a server").performClick()
        compose.onNodeWithText("Archive").performClick()
        compose.onNodeWithText("30 min").performClick()
        shoot("setup-health")
        compose.onNodeWithText("Save widget").performClick()
        assertEquals(WidgetConfig(HostScope.One, "two", 30), result)
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun hostsSetupFitsLargeText() {
        var result: WidgetConfig? = null
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                ShellyTheme(appearance = "Dim") { androidx.compose.material3.Surface { WidgetSetup(WidgetKind.Hosts, saved, WidgetConfig(), {}) { result = it } } }
            }
        }
        compose.onNodeWithText("Pinned hosts").performClick()
        shoot("setup-hosts-text2")
        compose.onNodeWithText("Save widget").assertIsDisplayed().performClick()
        assertEquals(WidgetConfig(HostScope.Pinned), result)
    }

    @Test fun setupRejectsWidgetsItDoesNotOwn() {
        val intent = Intent(compose.activity, WidgetSetupActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 999)
        val activity = Robolectric.buildActivity(WidgetSetupActivity::class.java, intent).create().get()
        assertTrue(activity.isFinishing)
        assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
    }

    @Test fun settingsShowsEveryWidget() {
        for (appearance in listOf("Light", "Dim")) LocalShellStore(compose.activity).saveSettings(AppSettings(appearance = appearance))
        ServiceLocator.initialize(compose.activity)
        compose.setContent { ShellyTheme(appearance = "Dim") { AppNav({}) {} } }
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Widgets").performScrollTo().performClick()
        compose.onNodeWithText("Server health").assertIsDisplayed()
        Thread.sleep(300)
        shoot("settings")
        compose.onNodeWithText("Open sessions").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("while Shelly is locked", substring = true).performScrollTo().assertIsDisplayed()
    }

    // endregion
}
