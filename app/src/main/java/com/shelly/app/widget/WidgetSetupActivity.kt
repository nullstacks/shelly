package com.shelly.app.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.shelly.app.data.Host
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opened by the launcher when a widget is added or edited. It lists saved hosts, so the app lock applies. */
class WidgetSetupActivity : FragmentActivity() {
    private var unlocked by mutableStateOf(false)
    private var message by mutableStateOf<String?>(null)
    private lateinit var prompt: BiometricPrompt

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widget = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
        // Leaving without saving cancels adding the widget.
        setResult(Activity.RESULT_CANCELED, result)
        val kind = WidgetKind.entries.firstOrNull { widget in it.ids(this) }
        if (kind == null || kind == WidgetKind.Sessions) return finish()
        prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { unlocked = true }
            override fun onAuthenticationError(code: Int, text: CharSequence) { message = text.toString() }
        })
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) { runCatching { ServiceLocator.initialize(applicationContext) }.isSuccess }
            if (!loaded) return@launch finish()
            val locked = ServiceLocator.repo.settings.value.biometric
            if (locked) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            setContent {
                val settings by ServiceLocator.repo.settings.collectAsState()
                ShellyTheme(settings.accent, settings.appearance, settings.reduceTransparency, settings.haptics) {
                    val light = !ShellColors.dark
                    SideEffect {
                        WindowCompat.getInsetsController(window, window.decorView).run {
                            isAppearanceLightStatusBars = light
                            isAppearanceLightNavigationBars = light
                        }
                    }
                    Surface(Modifier.fillMaxSize(), color = ShellColors.Ink) {
                        if (locked && !unlocked) Locked(message, ::unlock)
                        else {
                            val hosts by ServiceLocator.repo.hosts.collectAsState()
                            WidgetSetup(kind, hosts, remember { WidgetStore(this@WidgetSetupActivity).config(widget) }, ::finish) {
                                save(kind, widget, it)
                                setResult(Activity.RESULT_OK, result)
                                finish()
                            }
                        }
                    }
                }
            }
            if (locked) unlock()
        }
    }

    private fun unlock() {
        message = null
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock Shelly")
            .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL).build())
    }

    private fun save(kind: WidgetKind, widget: Int, config: WidgetConfig) {
        val app = applicationContext
        WidgetStore(app).save(widget, config)
        if (kind == WidgetKind.Health) {
            HealthChecks.sync(app, ServiceLocator.repo.hosts.value.mapTo(hashSetOf()) { it.id })
            config.hostId?.let { HealthChecks.now(app, it) }
        }
        WidgetUpdates.request()
    }

    internal companion object {
        fun intent(context: Context, widget: Int): Intent = Intent(context, WidgetSetupActivity::class.java)
            .setData(Uri.parse("shelly-widget://setup/$widget"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

@Composable
private fun Locked(message: String?, unlock: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        Alignment.CenterHorizontally) {
        BrandMark(size = 64.dp)
        Text("Shelly is locked", style = MaterialTheme.typography.titleLarge)
        Text(message ?: "Unlock to choose a host for this widget.", color = ShellColors.TextLo, textAlign = TextAlign.Center)
        ShellyButton(unlock) { Text("Unlock") }
    }
}

@Composable
internal fun WidgetSetup(kind: WidgetKind, hosts: List<Host>, saved: WidgetConfig, cancel: () -> Unit, save: (WidgetConfig) -> Unit) {
    val health = kind == WidgetKind.Health
    var scope by rememberSaveable { mutableStateOf(if (health) HostScope.One else saved.scope) }
    var hostId by rememberSaveable { mutableStateOf(saved.hostId ?: hosts.singleOrNull()?.id) }
    var minutes by rememberSaveable { mutableIntStateOf(saved.minutes) }
    val host = hosts.firstOrNull { it.id == hostId }
    ConstrainedContent(Modifier.safeDrawingPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                WorkspaceBack(cancel)
                Text(if (health) "Server health widget" else "Hosts widget", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = PageGutter, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(ItemGap)) {
                if (!health) {
                    SectionLabel("Show", topPadding = 0.dp, bottomPadding = 0.dp)
                    ShellySegments(HostScope.entries.map { it.label }, scope.ordinal) { scope = HostScope.entries[it] }
                }
                if (hosts.isEmpty()) Note("You have no saved hosts yet. Add one in Shelly and the widget will pick it up.")
                else if (scope == HostScope.One) HostSelector(hosts, host, title = if (health) "Choose a server" else "Choose a host") { hostId = it.id }
                if (health) {
                    SectionLabel("Automatic checks", topPadding = 8.dp, bottomPadding = 0.dp)
                    ShellySegments(listOf("Off", "30 min", "1 hour"), WidgetConfig.intervals.indexOf(minutes)) { minutes = WidgetConfig.intervals[it] }
                    Note("When off, the server is checked only when you tap refresh or open Monitor. Automatic checks sign in to this server " +
                        "in the background. They need a network connection, pause when the battery is low, and Android may delay them.")
                    Note("Servers that ask for a sign-in code can’t be checked from a widget. Open Monitor to update their readings.")
                }
            }
            ShellyButton({ save(WidgetConfig(scope, hostId.takeIf { scope == HostScope.One }, if (health) minutes else 0)) },
                Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = ItemGap), enabled = hosts.isEmpty() || scope != HostScope.One || host != null) {
                Text("Save widget")
            }
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, Modifier.padding(horizontal = CardInset), color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
