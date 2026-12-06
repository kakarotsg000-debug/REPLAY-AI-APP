package com.example.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.PreferredLanguage
import com.example.data.TtsProviderMode
import com.example.security.CredentialSlot
import com.example.security.ReplayUserSettings
import com.example.security.SecureCredentialStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class VoiceOption(
    val name: String,
    val displayLabel: String,
    val localeTag: String
)

class VoiceEngine(
    context: Context,
    private val credentialStore: SecureCredentialStore
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speechRecognizer: SpeechRecognizer? = null
    private var mediaPlayer: MediaPlayer? = null
    private var currentSettings = ReplayUserSettings()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<VoiceOption>> = _availableVoices.asStateFlow()

    private val _voiceDiagnostic = MutableStateFlow("Initializing neural voice engine...")
    val voiceDiagnostic: StateFlow<String> = _voiceDiagnostic.asStateFlow()

    private var onSpeechResultCallback: ((String) -> Unit)? = null
    private var onSpeechErrorCallback: ((String) -> Unit)? = null
    private var onSpeechFinishedCallback: (() -> Unit)? = null

    init {
        initTts()
    }

    private fun initTts() {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                        _amplitude.value = 0.65f
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                        _amplitude.value = 0f
                        mainHandler.post { onSpeechFinishedCallback?.invoke() }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                        _amplitude.value = 0f
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _isSpeaking.value = false
                        _amplitude.value = 0f
                    }
                })
                refreshAvailableVoices()
                applyVoicePreferences(currentSettings)
                _voiceDiagnostic.value = "Android Neural TTS online"
            } else {
                ttsReady = false
                _voiceDiagnostic.value = "Android TTS initialization failed (code $status)"
            }
        }
    }

    private fun refreshAvailableVoices() {
        val engine = tts ?: return
        val voices = try {
            engine.voices.orEmpty()
                .filter { !it.isNetworkConnectionRequired || it.locale.language in listOf("en", "hi") }
                .sortedWith(compareBy<Voice> { it.locale.language != "en" }.thenBy { it.name })
                .take(25)
                .map { v ->
                    VoiceOption(
                        name = v.name,
                        displayLabel = "${v.locale.displayLanguage} (${v.locale.country}) • ${v.name.takeLast(16)}",
                        localeTag = v.locale.toLanguageTag()
                    )
                }
        } catch (_: Exception) {
            emptyList()
        }
        _availableVoices.value = voices
    }

    fun updateSettings(settings: ReplayUserSettings) {
        currentSettings = settings
        applyVoicePreferences(settings)
    }

    private fun applyVoicePreferences(settings: ReplayUserSettings) {
        val engine = tts ?: return
        if (!ttsReady) return
        val locale = when (settings.preferredLanguage) {
            PreferredLanguage.HINDI -> Locale("hi", "IN")
            PreferredLanguage.HINGLISH, PreferredLanguage.AUTO -> Locale("en", "IN")
            PreferredLanguage.ENGLISH -> Locale.US
        }
        engine.language = locale
        engine.setSpeechRate(settings.speechSpeed.coerceIn(0.5f, 2.0f))
        engine.setPitch(settings.speechPitch.coerceIn(0.5f, 1.5f))

        val selectedName = settings.selectedVoiceName
        val voices = try { engine.voices.orEmpty() } catch (_: Exception) { emptySet() }
        val chosenVoice = if (selectedName.isNotBlank()) {
            voices.firstOrNull { it.name == selectedName }
        } else {
            // Prefer deep/male English or Indian English voice if available
            voices.firstOrNull {
                it.locale.language == locale.language &&
                    (it.name.contains("male", true) ||
                        it.name.contains("en-in-x-end", true) ||
                        it.name.contains("en-us-x-iom", true) ||
                        it.name.contains("en-gb-x-gbd", true))
            } ?: voices.firstOrNull { it.locale == locale }
        }
        if (chosenVoice != null) {
            engine.voice = chosenVoice
        }
    }

    fun startListening(
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        mainHandler.post {
            if (ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.RECORD_AUDIO
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                onError("Microphone permission is required for voice commands.")
                return@post
            }

            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                onError("Android Speech Recognition service is unavailable on this device.")
                return@post
            }

            // Interrupt assistant speaking immediately when user initiates listening
            interruptSpeaking()
            WakeWordBus.setPausedForCommand(true)

            onSpeechResultCallback = onResult
            onSpeechErrorCallback = onError
            _partialTranscript.value = ""

            try {
                speechRecognizer?.destroy()
                val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
                speechRecognizer = sr
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _isListening.value = true
                    }

                    override fun onBeginningOfSpeech() {
                        _isListening.value = true
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
                        _amplitude.value = normalized
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        _amplitude.value = 0f
                    }

                    override fun onError(error: Int) {
                        _isListening.value = false
                        _amplitude.value = 0f
                        WakeWordBus.setPausedForCommand(false)
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized. Please try again."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "Speech recognition network unavailable."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                "Microphone permission required."
                            else -> "Speech recognizer error ($error)."
                        }
                        onSpeechErrorCallback?.invoke(msg)
                    }

                    override fun onResults(results: Bundle?) {
                        _isListening.value = false
                        _amplitude.value = 0f
                        WakeWordBus.setPausedForCommand(false)
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        val text = matches.firstOrNull().orEmpty().trim()
                        _partialTranscript.value = ""
                        if (text.isNotBlank()) {
                            onSpeechResultCallback?.invoke(text)
                        } else {
                            onSpeechErrorCallback?.invoke("Didn't catch that. Please repeat.")
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        if (partial.isNotBlank()) {
                            _partialTranscript.value = partial
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val timeoutMillis = currentSettings.listeningTimeoutSec * 1000L
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, currentSettings.preferredLanguage.localeTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, timeoutMillis)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, timeoutMillis)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }
                sr.startListening(intent)
                _isListening.value = true
            } catch (e: Exception) {
                _isListening.value = false
                WakeWordBus.setPausedForCommand(false)
                onError("Failed to start voice listener: ${e.localizedMessage}")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
            }
            _isListening.value = false
            _amplitude.value = 0f
            WakeWordBus.setPausedForCommand(false)
        }
    }

    fun speak(
        text: String,
        onFinished: (() -> Unit)? = null
    ) {
        val cleaned = text
            .replace(Regex("[*#`_]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isBlank()) return

        onSpeechFinishedCallback = onFinished

        if (currentSettings.ttsProviderMode == TtsProviderMode.EXTERNAL_API) {
            val apiKey = credentialStore.readSecret(CredentialSlot.EXTERNAL_TTS_KEY)
            if (!apiKey.isNullOrBlank()) {
                speakViaExternalApi(cleaned, apiKey)
                return
            }
        }

        speakViaAndroidTts(cleaned)
    }

    private fun speakViaAndroidTts(cleaned: String) {
        mainHandler.post {
            if (!ttsReady) {
                _voiceDiagnostic.value = "TTS engine not ready yet"
                return@post
            }
            applyVoicePreferences(currentSettings)
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentSettings.speechVolume)
            }
            val utteranceId = UUID.randomUUID().toString()
            tts?.speak(cleaned, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        }
    }

    private fun speakViaExternalApi(text: String, apiKey: String) {
        scope.launch {
            _isSpeaking.value = true
            _amplitude.value = 0.55f
            val providerCfg = credentialStore.getProviderSettings()
            val audioFile = withContext(Dispatchers.IO) {
                try {
                    val payload = JSONObject().apply {
                        put("model", providerCfg.ttsModel)
                        put("input", text.take(1500))
                        put("voice", providerCfg.ttsVoice)
                        put("speed", currentSettings.speechSpeed.toDouble())
                    }
                    val req = Request.Builder()
                        .url(providerCfg.ttsEndpointUrl)
                        .header("Authorization", "Bearer $apiKey")
                        .post(payload.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    okHttp.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            _voiceDiagnostic.value = "External TTS error HTTP ${resp.code}; using Android TTS"
                            return@withContext null
                        }
                        val bytes = resp.body?.bytes() ?: return@withContext null
                        val file = File(appContext.cacheDir, "replay_tts_${System.currentTimeMillis()}.mp3")
                        file.writeBytes(bytes)
                        file
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "External TTS error", e)
                    _voiceDiagnostic.value = "External TTS failed: ${e.localizedMessage}"
                    null
                }
            }

            if (audioFile == null) {
                _isSpeaking.value = false
                _amplitude.value = 0f
                speakViaAndroidTts(text)
                return@launch
            }

            try {
                mediaPlayer?.release()
                mediaPlayer = MediaPlayer().apply {
                    setDataSource(audioFile.absolutePath)
                    setVolume(currentSettings.speechVolume, currentSettings.speechVolume)
                    setOnCompletionListener {
                        _isSpeaking.value = false
                        _amplitude.value = 0f
                        audioFile.delete()
                        onSpeechFinishedCallback?.invoke()
                    }
                    setOnErrorListener { _, _, _ ->
                        _isSpeaking.value = false
                        _amplitude.value = 0f
                        audioFile.delete()
                        true
                    }
                    prepare()
                    start()
                }
                _voiceDiagnostic.value = "External TTS active"
            } catch (e: Exception) {
                _isSpeaking.value = false
                _amplitude.value = 0f
                speakViaAndroidTts(text)
            }
        }
    }

    fun interruptSpeaking() {
        mainHandler.post {
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
            try {
                mediaPlayer?.stop()
                mediaPlayer?.release()
            } catch (_: Exception) {
            }
            mediaPlayer = null
            _isSpeaking.value = false
            _amplitude.value = 0f
            onSpeechFinishedCallback = null
        }
    }

    suspend fun testExternalTtsConnection(): Result<String> = withContext(Dispatchers.IO) {
        val key = credentialStore.readSecret(CredentialSlot.EXTERNAL_TTS_KEY)
            ?: return@withContext Result.failure(IllegalStateException("No External TTS API key saved."))
        val cfg = credentialStore.getProviderSettings()
        try {
            val payload = JSONObject().apply {
                put("model", cfg.ttsModel)
                put("input", "Replay AI voice diagnostic nominal.")
                put("voice", cfg.ttsVoice)
            }
            val req = Request.Builder()
                .url(cfg.ttsEndpointUrl)
                .header("Authorization", "Bearer $key")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            okHttp.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    Result.success("External TTS endpoint responded HTTP ${resp.code}.")
                } else {
                    Result.failure(IllegalStateException("External TTS returned HTTP ${resp.code}: ${resp.message}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun release() {
        interruptSpeaking()
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
            speechRecognizer = null
            try {
                tts?.shutdown()
            } catch (_: Exception) {
            }
            tts = null
        }
    }

    companion object {
        private const val TAG = "VoiceEngine"
    }
}
