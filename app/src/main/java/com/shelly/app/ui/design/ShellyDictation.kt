package com.shelly.app.ui.design

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.shelly.app.ui.components.ShellIcon
import com.shelly.app.ui.components.ShellIcons
import com.shelly.app.ui.theme.ShellColors

/** Speech to text through the phone's own recognizer. Nothing is recorded or kept by Shelly. */
internal class Dictation(private val context: Context) {
    private val ordinary = SpeechRecognizer.isRecognitionAvailable(context)
    private var onDevice = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    val available = onDevice || ordinary
    /** The phone's speech service may send audio to its maker. */
    val mayUseNetwork get() = !onDevice
    /** Offline speech turned out to be missing for this language, so the ordinary service has to be offered instead. */
    var fellBack by mutableStateOf(false)
    var listening by mutableStateOf(false)
        private set
    var heard by mutableStateOf("")
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var problem by mutableStateOf<String?>(null)
    private var recognizer: SpeechRecognizer? = null
    private var finished = ""
    private var ending = false
    private var deliver: (String) -> Unit = {}

    fun start(receive: (String) -> Unit) {
        if (listening) return
        deliver = receive
        finished = ""
        heard = ""
        problem = null
        ending = false
        listening = true
        listen()
    }

    private fun listen() {
        recognizer?.destroy()
        val next = if (Build.VERSION.SDK_INT >= 31 && onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            else SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = next
        next.setRecognitionListener(Listener(next))
        next.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName))
    }

    /** Keeps what was said. The last words can take a moment to arrive. */
    fun done() {
        if (!listening || ending) return
        ending = true
        recognizer?.stopListening()
    }

    fun cancel() = close(null)

    private fun close(text: String?) {
        if (!listening) return
        listening = false
        level = 0f
        recognizer?.destroy()
        recognizer = null
        if (!text.isNullOrBlank()) deliver(text.trim())
    }

    private inner class Listener(private val owner: SpeechRecognizer) : RecognitionListener {
        private fun words(results: Bundle?) = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
        private val current get() = listening && recognizer === owner
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
        override fun onRmsChanged(value: Float) { if (current) level = ((value + 2f) / 12f).coerceIn(0f, 1f) }
        override fun onPartialResults(results: Bundle?) { if (current) heard = joined(finished, words(results)) }
        override fun onResults(results: Bundle?) {
            if (!current) return
            finished = joined(finished, words(results))
            heard = finished
            // A pause ends one recognition, but the person hasn't said they are done.
            if (ending) close(finished) else listen()
        }
        override fun onError(error: Int) {
            if (!current) return
            // The phone has offline speech, but not the files for this language.
            if (onDevice && ordinary && (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)) {
                onDevice = false
                close(null)
                fellBack = true
                return
            }
            val quiet = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            if (!quiet) problem = when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Shelly needs the microphone for dictation."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "The speech service couldn’t connect."
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Speech isn’t available in your language. Download it in the phone’s voice input settings."
                else -> "Dictation stopped. Try again."
            }
            close(heard)
        }
    }
}

internal fun joined(first: String, second: String) = listOf(first.trim(), second.trim()).filter(String::isNotEmpty).joinToString(" ")

@Composable
internal fun rememberDictation(): Dictation? {
    val context = LocalContext.current.applicationContext
    val dictation = remember(context) { runCatching { Dictation(context) }.getOrNull()?.takeIf { it.available } }
    DisposableEffect(dictation) { onDispose { dictation?.cancel() } }
    return dictation
}

/** Asks for the microphone when first used. */
@Composable
internal fun rememberMicrophone(refused: () -> Unit, start: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val begin by rememberUpdatedState(start)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) begin() else refused() }
    return {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin()
        else launcher.launch(Manifest.permission.RECORD_AUDIO)
    }
}

/** Takes the type bar's place while listening. */
@Composable
internal fun DictationBar(heard: String, level: Float, cancel: () -> Unit, slim: Boolean = false, done: () -> Unit) {
    Column(Modifier.fillMaxWidth().then(if (slim) Modifier.padding(horizontal = 1.dp) else Modifier.padding(horizontal = 6.dp, vertical = 4.dp))) {
        if (heard.isNotEmpty()) Text(heard.takeLast(400), Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodyLarge, maxLines = 6)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ShellyIconButton(cancel, if (slim) Modifier.size(44.dp, 40.dp) else Modifier) { ShellIcon(ShellIcons.Close, "Cancel dictation") }
            Row(Modifier.height(28.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (share in listOf(.55f, .85f, 1f, .75f, .5f)) {
                    val height by animateFloatAsState(.2f + .8f * level * share, ShellyMotion.press, label = "Voice level")
                    Box(Modifier.width(3.dp).fillMaxHeight(height.coerceIn(.15f, 1f)).background(ShellColors.Danger, CircleShape))
                }
            }
            Text("Listening…", Modifier.weight(1f).padding(start = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = ShellColors.TextLo, style = MaterialTheme.typography.bodyMedium)
            ShellyFilledIconButton(done, if (slim) Modifier.padding(horizontal = 2.dp).size(34.dp) else Modifier) { ShellIcon(ShellIcons.Check, "Finish dictation", Modifier.size(if (slim) 18.dp else 24.dp)) }
        }
    }
}
