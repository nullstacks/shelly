package com.shelly.app

import com.shelly.app.ui.design.*

import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.components.ShellIcons
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.MotionDurationScale
import android.provider.Settings
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.BrandMark
import com.shelly.app.ui.components.HostTrustDialog
import com.shelly.app.ui.navigation.AppNav
import com.shelly.app.ui.navigation.ShellyWelcome
import com.shelly.app.ui.navigation.ShellyWelcomeState
import com.shelly.app.data.AppSettings
import com.shelly.app.ui.theme.BackgroundArt
import com.shelly.app.ui.theme.ActionPadding
import com.shelly.app.ui.theme.ControlShape
import com.shelly.app.ui.theme.ShellColors
import com.shelly.app.ui.theme.ShellyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : FragmentActivity() {
    private var unlocked by mutableStateOf(false)
    private var unlockError by mutableStateOf<String?>(null)
    private var prompting by mutableStateOf(false)
    private var authenticationResult: ((Boolean, String?) -> Unit)? = null
    private lateinit var biometricPrompt: BiometricPrompt
    private var sessionPreviewProtected = false
    private var contentReady = false

    private fun applyCapturePolicy(biometric: Boolean, preview: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(!preview)
        // Before Android 13 there is no Recents-only control. Protect just the Sessions surface.
        if (biometric || (preview && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun protectSessionPreview(protect: Boolean) {
        sessionPreviewProtected = protect
        applyCapturePolicy(ServiceLocator.repo.settings.value.biometric, protect)
    }

    private fun receive(i:android.content.Intent){
        com.shelly.app.session.AgentAlerts.receive(i)
        if(i.action==android.content.Intent.ACTION_SEND){
            @Suppress("DEPRECATION")
            val uri=i.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)
            if(uri?.scheme=="content")com.shelly.app.ui.sftp.Transfers.shared=uri
        }
    }
    override fun onNewIntent(intent:android.content.Intent){super.onNewIntent(intent);receive(intent)}
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(savedInstanceState==null)receive(intent)
        biometricPrompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = finishAuthentication(true, null)
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = finishAuthentication(false, errString.toString())
        })
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        holdLaunchScreen()
        loadWorkspace()
    }

    /** Skip drawing until there is content, so the launch screen leads straight to it without a blank frame. */
    private fun holdLaunchScreen() {
        val content = findViewById<android.view.View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!contentReady) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) com.shelly.app.ui.theme.trimArtwork()
    }

    override fun onStop() {
        ServiceLocator.releaseIdleConnections()
        super.onStop()
    }

    private fun loadWorkspace() {
        lifecycleScope.launch {
            val welcome = try {
                withContext(Dispatchers.IO) {
                    ServiceLocator.initialize(applicationContext)
                    ShellyWelcomeState(applicationContext)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Preserve encrypted profiles if Android Keystore is temporarily unavailable.
                contentReady = true
                setContent {
                    ShellyTheme {
                        Surface(Modifier.fillMaxSize(), color=ShellColors.Ink) {
                            Column(
                                Modifier.safeDrawingPadding().padding(24.dp),
                                verticalArrangement=Arrangement.spacedBy(16.dp,Alignment.CenterVertically),
                                horizontalAlignment=Alignment.CenterHorizontally
                            ) {
                                BrandMark(size=48.dp)
                                Text("Couldn’t open your workspace", style=MaterialTheme.typography.titleLarge)
                                Text("Shelly couldn’t read its saved data. Unlock your device and try again. Your saved profiles have been kept.",textAlign=TextAlign.Center,color=ShellColors.TextLo)
                                ShellyButton(onClick=::loadWorkspace) { Text("Try again") }
                            }
                        }
                    }
                }
                return@launch
            }
            showContent(welcome)
        }
    }

    private fun showContent(welcome: ShellyWelcomeState) {
        // Combine Android's accessibility preference with the app's transition speed.
        val setting = Settings.Global.ANIMATOR_DURATION_SCALE
        fun systemScale() = Settings.Global.getFloat(contentResolver, setting, 1f).coerceAtLeast(0f)
        val system = mutableStateOf(systemScale())
        val observer = object : android.database.ContentObserver(android.os.Handler(mainLooper)) {
            override fun onChange(selfChange: Boolean) { system.value = systemScale() }
        }
        contentResolver.registerContentObserver(Settings.Global.getUriFor(setting), false, observer)
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                contentResolver.unregisterContentObserver(observer)
            }
        })
        val speed = mutableStateOf(ServiceLocator.repo.settings.value.appMotion.scale)
        val motion = object : MotionDurationScale {
            override val scaleFactor: Float get() = system.value * speed.value
        }
        val parent = window.decorView.createLifecycleAwareWindowRecomposer(motion, lifecycle)
        contentReady = true
        setContent(parent = parent) {
            val settings by ServiceLocator.repo.settings.collectAsStateWithLifecycle()
            SideEffect {
                speed.value = settings.appMotion.scale
                applyCapturePolicy(settings.biometric, sessionPreviewProtected)
            }
            ShellyTheme(settings.accent, settings.appearance, settings.reduceTransparency, settings.haptics) {
                val light = !ShellColors.dark
                SideEffect {
                    val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                    bars.isAppearanceLightStatusBars = light
                    bars.isAppearanceLightNavigationBars = light
                }
                if (!settings.biometric || unlocked) {
                    if (welcome.visible) {
                        ShellyWelcome(onStart = welcome::finish)
                    } else {
                        AppNav(onSessionPreview = ::protectSessionPreview, enableBiometric = ::enableBiometric)
                    }
                    HostTrustDialog(ServiceLocator.hostTrust)
                    com.shelly.app.data.ChallengeDialog()
                    com.shelly.app.ui.hosts.TailscaleApprovalDialog()
                } else {
                    UnlockScreen(settings)
                }
            }
        }
    }

    private fun authenticate(allowDeviceCredential: Boolean, result: (Boolean, String?) -> Unit) {
        if (prompting) return
        val authenticators = if (allowDeviceCredential) {
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else BiometricManager.Authenticators.BIOMETRIC_WEAK
        if (BiometricManager.from(this).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            val message = if (allowDeviceCredential) "Set up a secure screen lock in Android settings."
                else "Set up a fingerprint or face unlock in Android settings."
            result(false, message)
            return
        }
        authenticationResult = result
        prompting = true
        val prompt = BiometricPrompt.PromptInfo.Builder().setTitle("Unlock Shelly").setAllowedAuthenticators(authenticators)
        if (!allowDeviceCredential) prompt.setNegativeButtonText("Cancel")
        biometricPrompt.authenticate(prompt.build())
    }

    private fun enableBiometric(result: (Boolean, String?) -> Unit) {
        authenticate(allowDeviceCredential = false) { success, message ->
            if (success) unlocked = true
            result(success, message)
        }
    }

    private fun finishAuthentication(success: Boolean, message: String?) {
        prompting = false
        val callback = authenticationResult
        authenticationResult = null
        callback?.invoke(success, message)
    }

    @Composable
    private fun UnlockScreen(settings: AppSettings) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BackgroundArt(settings.background, settings.backgroundIntensity, Modifier.fillMaxSize(),
                color = settings.backgroundColor, size = settings.patternSize)
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                BrandMark(size = 84.dp)
                Spacer(Modifier.height(24.dp))
                Text("Shelly is locked", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Text("Authenticate to continue.", color = ShellColors.TextLo,
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                unlockError?.let {
                    Text(it, Modifier.padding(top = 16.dp).widthIn(max = 320.dp), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(32.dp))
                ShellyButton(onClick = {
                    authenticate(allowDeviceCredential = true) { success, message ->
                        unlocked = success
                        unlockError = message
                    }
                }, enabled = !prompting, shape = ControlShape, contentPadding = ActionPadding,
                    modifier = Modifier.widthIn(min = 200.dp)) {
                    ShellIcon(ShellIcons.Fingerprint, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Unlock")
                }
            }
        }
    }
}
