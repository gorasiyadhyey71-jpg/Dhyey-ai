package com.dhyey.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                useMaleVoice()
            }
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    AssistantScreen { tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "dhyey") }
                }
            }
        }
    }

    // Android has no official gender setting, so this looks for a voice
    // labelled male, then lowers the pitch a little for a deeper sound.
    private fun useMaleVoice() {
        val engine = tts ?: return
        val voices = engine.voices
            ?.filter { it.locale.language == Locale.getDefault().language } ?: emptyList()
        val male = voices.firstOrNull { v ->
            val labels = listOf(v.name) + v.features
            labels.any { it.contains("male", ignoreCase = true) && !it.contains("female", ignoreCase = true) }
        }
        if (male != null) engine.voice = male
        engine.setPitch(0.8f)
        engine.setSpeechRate(0.95f)
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
fun AssistantScreen(speak: (String) -> Unit) {
    val context = LocalContext.current
    var listening by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf("Tap the button and say a command.") }
    var pending by remember { mutableStateOf<Pair<String, String>?>(null) }

    val recognizer = remember { SpeechRecognizer.createSpeechRecognizer(context) }
    DisposableEffect(Unit) { onDispose { recognizer.destroy() } }

    fun handleText(text: String) {
        val p = pending
        if (p != null) {
            pending = null
            val yes = listOf("yes", "yeah", "haan", "ha", "ok", "okay", "call", "confirm")
            reply = if (text.lowercase().trim() in yes) {
                ActionHandler.placeCall(context, p.second, p.first)
            } else {
                "Okay, cancelled."
            }
            speak(reply)
            return
        }
        val action = ActionHandler.parse(text)
        if (action is Action.CallContact) {
            val match = ActionHandler.findContact(context, action.name)
            if (match == null) {
                reply = "I couldn't find ${action.name} in your contacts."
            } else {
                pending = match
                reply = "Call ${match.first}? Tap the button and say yes to confirm."
            }
        } else {
            reply = ActionHandler.run(context, action)
        }
        speak(reply)
    }

    fun startListening() {
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: android.os.Bundle?) {
                listening = false
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull() ?: return
                heard = text
                handleText(text)
            }
            override fun onError(error: Int) {
                listening = false
                reply = "I didn't catch that. Try again."
            }
            override fun onReadyForSpeech(params: android.os.Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: android.os.Bundle?) {}
            override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        listening = true
        recognizer.startListening(intent)
    }

    val allPermissions = arrayOf(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.CALL_PHONE
    )
    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val micOk = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (micOk) startListening() else reply = "I need microphone permission to listen."
    }

    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Dhyey AI", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = {
                val missing = allPermissions.filter {
                    ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isEmpty()) startListening() else permission.launch(missing.toTypedArray())
            },
            enabled = !listening
        ) { Text(if (listening) "Listening..." else "Tap to speak") }
        Spacer(Modifier.height(32.dp))
        if (heard.isNotEmpty()) Text("You: $heard")
        Spacer(Modifier.height(8.dp))
        Text(reply)
    }
}
