package com.shelly.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.shelly.app.di.ServiceLocator
import com.shelly.app.ui.components.BrandMark
import com.shelly.app.ui.components.HostTrustDialog
import com.shelly.app.ui.navigation.AppNav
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        biometricPrompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = finishAuthentication(true, null)
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = finishAuthentication(false, errString.toString())
        })
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { ServiceLocator.initialize(applicationContext) }
            showContent()
        }
    }

    private fun showContent() {
        setContent {
            val settings by ServiceLocator.repo.settings.collectAsStateWithLifecycle()
            SideEffect {
                if (settings.biometric) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            ShellyTheme {
                if (!settings.biometric || unlocked) {
                    AppNav(::enableBiometric)
                    HostTrustDialog(ServiceLocator.hostTrust)
                } else {
                    UnlockScreen()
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
    private fun UnlockScreen() {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                BrandMark()
                Spacer(Modifier.height(14.dp))
                Text("Shelly is locked", style = MaterialTheme.typography.headlineSmall)
                unlockError?.let { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error) }
                Button(onClick = {
                    authenticate(allowDeviceCredential = true) { success, message ->
                        unlocked = success
                        unlockError = message
                    }
                }, enabled = !prompting, modifier = Modifier.padding(top = 16.dp)) { Text("Unlock") }
            }
        }
    }
}

