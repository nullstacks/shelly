package com.shelly.app.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shelly.app.BuildConfig
import com.shelly.app.R
import com.shelly.app.ui.components.*
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.*
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val Site = "https://nullstacks.github.io/shelly/"
private const val Download = "https://github.com/nullstacks/shelly/releases/latest"
private val releases by lazy {
    OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).followRedirects(false).build()
}

internal fun updateMessage(installed: String, tag: String): String {
    fun parts(version: String): List<Int> {
        require(Regex("[0-9]+\\.[0-9]+\\.[0-9]+").matches(version))
        return version.split('.').map(String::toInt)
    }
    val latest = tag.removePrefix("v")
    val current = parts(installed.substringBefore('-'))
    val remote = parts(latest)
    val order = current.indices.firstOrNull { current[it] != remote[it] }
    return when {
        order == null && '-' !in installed -> "Shelly is up to date."
        order != null && current[order] > remote[order] -> "Latest public release is $latest."
        else -> "Shelly $latest is available."
    }
}

internal suspend fun checkRelease(): String = withContext(Dispatchers.IO) {
    val request = Request.Builder().url("https://api.github.com/repos/nullstacks/shelly/releases/latest")
        .header("Accept", "application/vnd.github+json").header("User-Agent", "Shelly-Android").build()
    releases.newCall(request).execute().use { response ->
        if (response.code == 403 || response.code == 429) return@withContext "GitHub limited this check. Try again later."
        check(response.isSuccessful)
        val release = JSONObject(response.body.string())
        check(!release.getBoolean("draft") && !release.getBoolean("prerelease"))
        updateMessage(BuildConfig.VERSION_NAME, release.getString("tag_name"))
    }
}

@Composable
internal fun AboutScreen(check: suspend () -> String = ::checkRelease, back: () -> Unit) {
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var unavailable by rememberSaveable { mutableStateOf(false) }
    fun open(url: String) {
        try { uri.openUri(url) } catch (_: Exception) { unavailable = true }
    }
    ConstrainedContent(Modifier.statusBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = PageGutter - 2.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkspaceBack(back)
                Text("About", style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = PageGutter).padding(bottom = LocalDockInset.current + 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(R.drawable.shelly_about), null, Modifier.size(112.dp))
                Text("Shelly", style = MaterialTheme.typography.headlineLarge)
                Text("Version ${BuildConfig.VERSION_NAME}", color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                ShellyButton({
                    if (!checking) {
                        checking = true
                        scope.launch {
                            try { message = check() }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { message = "Couldn’t check GitHub. Check your connection and try again." }
                            finally { checking = false }
                        }
                    }
                }, enabled = !checking) {
                    if (checking) ShellyProgress(Modifier.size(18.dp)) else ShellIcon(ShellIcons.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (checking) "Checking…" else "Check for updates")
                }
                Text(if (checking) "Contacting GitHub…" else message ?: "Checks GitHub only when you tap.",
                    Modifier.padding(vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    textAlign = TextAlign.Center, color = ShellColors.TextLo, style = MaterialTheme.typography.bodySmall)
                ShellySection {
                    GroupRow("Download Update", "Latest APK on GitHub", ShellIcons.FileDownload) { open(Download) }
                    GroupDivider()
                    GroupRow("Guide", null, ShellIcons.Book, tint = ShellColors.Sky) { open(Site + "guide.html") }
                    GroupDivider()
                    GroupRow("Changelog", null, ShellIcons.History, tint = ShellColors.Online) { open(Site + "changelog.html") }
                }
                ShellySection(title = "Legal") {
                    GroupRow("Privacy Policy", null, ShellIcons.GppGood, tint = ShellColors.Lilac) { open(Site + "privacy.html") }
                    GroupDivider()
                    GroupRow("Terms of Use", null, ShellIcons.Description, tint = ShellColors.Amber) { open(Site + "terms.html") }
                }
                Text("Made by Pushkar", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.bodySmall, color = ShellColors.TextLo)
            }
        }
    }
    if (unavailable) ShellyAlert(onDismissRequest = { unavailable = false }, title = { Text("Couldn’t open link") },
        text = { Text("Check that a browser is available on this device.") },
        confirmButton = { ShellyTextButton({ unavailable = false }) { Text("OK") } })
}
