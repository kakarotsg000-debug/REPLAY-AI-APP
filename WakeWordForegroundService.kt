package com.example.voice

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

object WakeWordBus {
    private val _wakeEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val wakeEvents: SharedFlow<String> = _wakeEvents.asSharedFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _isPausedForCommand = MutableStateFlow(false)
    val isPausedForCommand: StateFlow<Boolean> = _isPausedForCommand.asStateFlow()

    internal fun setRunning(running: Boolean) {
        _isRunning.value = running
    }

    fun setPausedForCommand(paused: Boolean) {
        _isPausedForCommand.value = paused
    }

    internal fun emitWake(transcript: String) {
        _wakeEvents.tryEmit(transcript)
    }
}

class WakeWordForegroundService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isStopping = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic || !SpeechRecognizer.isRecognitionAvailable(this)) {
            Log.w(TAG, "Microphone permission or SpeechRecognizer unavailable; stopping wake-word service.")
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification())
        WakeWordBus.setRunning(true)
        isStopping = false
        scheduleListenCycle(delayMs = 250L)
        return START_STICKY
    }

    private fun scheduleListenCycle(delayMs: Long) {
        if (isStopping) return
        mainHandler.removeCallbacks(listenRunnable)
        mainHandler.postDelayed(listenRunnable, delayMs)
    }

    private val listenRunnable = Runnable {
        if (isStopping) return@Runnable
        if (WakeWordBus.isPausedForCommand.value) {
            scheduleListenCycle(delayMs = 1200L)
            return@Runnable
        }
        startRecognizerOnce()
    }

    private fun startRecognizerOnce() {
        try {
            recognizer?.destroy()
            val sr = SpeechRecognizer.createSpeechRecognizer(applicationContext)
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    val backoff = when (error) {
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                        SpeechRecognizer.ERROR_AUDIO -> 1500L
                        else -> 700L
                    }
                    scheduleListenCycle(backoff)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    val combined = matches.firstOrNull().orEmpty()
                    if (matches.any { containsWakeWord(it) }) {
                        WakeWordBus.emitWake(combined)
                        scheduleListenCycle(2500L)
                    } else {
                        scheduleListenCycle(450L)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    if (matches.any { containsWakeWord(it) }) {
                        sr.stopListening()
                        WakeWordBus.emitWake(matches.firstOrNull().orEmpty())
                        scheduleListenCycle(2500L)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            sr.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Wake-word recognizer cycle error", e)
            scheduleListenCycle(2000L)
        }
    }

    private fun containsWakeWord(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("hey replay") ||
            lower.contains("ok replay") ||
            lower.contains("hello replay") ||
            lower == "replay" ||
            lower.contains("हे रिप्ले") ||
            lower.contains("रिप्ले")
    }

    private fun stopSelfCleanly() {
        isStopping = true
        mainHandler.removeCallbacksAndMessages(null)
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        WakeWordBus.setRunning(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        isStopping = true
        mainHandler.removeCallbacksAndMessages(null)
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        WakeWordBus.setRunning(false)
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Replay AI Wake-Word Microphone",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Visible indicator while Replay AI listens for 'Hey Replay'."
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, WakeWordForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Replay AI Microphone Active")
            .setContentText("Listening for \"Hey Replay\" within Android background limits")
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Disable", stopIntent)
            .build()
    }

    companion object {
        private const val TAG = "WakeWordService"
        private const val CHANNEL_ID = "replay_wake_word_channel"
        private const val NOTIFICATION_ID = 4201
        const val ACTION_STOP = "com.example.voice.STOP_WAKE_WORD"

        fun start(context: Context) {
            val intent = Intent(context, WakeWordForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, WakeWordForegroundService::class.java).apply { action = ACTION_STOP }
            )
        }
    }
}
