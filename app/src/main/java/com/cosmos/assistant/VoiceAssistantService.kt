package com.cosmos.assistant

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.cosmos.assistant.wakeword.CosmosWakeWordConfig

class VoiceAssistantService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var stopping = false
    private lateinit var notificationManager: NotificationManager

    private val retryListening = Runnable { beginListening() }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        ) {
            publishStatus("On-device speech recognition is unavailable on this device.")
            stopSelf()
            return START_NOT_STICKY
        }
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            publishStatus("Microphone permission is required.")
            stopSelf()
            return START_NOT_STICKY
        }
        if (recognizer != null) return START_STICKY

        stopping = false
        startForeground(NOTIFICATION_ID, buildNotification("Starting on-device listening…"))
        acquireWakeLock()
        publishStatus("Listening on-device for “Cosmos”.")

        if (recognizer == null) {
            try {
                recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this).apply {
                    setRecognitionListener(createRecognitionListener())
                }
            } catch (_: IllegalStateException) {
                publishStatus("Could not start on-device speech recognition.")
                stopSelf()
                return START_NOT_STICKY
            } catch (_: IllegalArgumentException) {
                publishStatus("Could not start on-device speech recognition.")
                stopSelf()
                return START_NOT_STICKY
            }
        }
        notificationManager.notify(
            NOTIFICATION_ID,
            buildNotification("Listening on-device for “Cosmos”.")
        )
        beginListening()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopping = true
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        wakeLock = null
        publishStatus("Voice assistant stopped.")
        super.onDestroy()
    }

    private fun createRecognitionListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: android.os.Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: android.os.Bundle?) = Unit

        override fun onError(error: Int) {
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
                error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            ) {
                publishStatus("On-device speech recognition stopped (error $error).")
                stopSelf()
                return
            }
            if (!stopping) handler.postDelayed(retryListening, RETRY_DELAY_MS)
        }

        override fun onResults(results: android.os.Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            if (matches.orEmpty().any { CosmosWakeWordConfig.matchesWakeWord(it) }) {
                publishStatus("Wake word heard.")
                notificationManager.notify(
                    NOTIFICATION_ID,
                    buildNotification("Wake word heard.")
                )
            }
            if (!stopping) handler.postDelayed(retryListening, RETRY_DELAY_MS)
        }

        override fun onPartialResults(partialResults: android.os.Bundle?) = Unit
    }

    private fun beginListening() {
        val activeRecognizer = recognizer ?: return
        if (stopping) return
        val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putStringArrayListExtra(
                    RecognizerIntent.EXTRA_BIASING_STRINGS,
                    arrayListOf(CosmosWakeWordConfig.ASSISTANT_NAME)
                )
            }
        }
        try {
            activeRecognizer.startListening(request)
        } catch (_: IllegalStateException) {
            if (!stopping) handler.postDelayed(retryListening, RETRY_DELAY_MS)
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val powerManager = getSystemService(PowerManager::class.java)
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "Cosmos:WakeWordListener"
        ).apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun publishStatus(message: String) {
        status = message
        sendBroadcast(
            Intent(ACTION_STATUS)
                .setPackage(packageName)
                .putExtra(EXTRA_STATUS, message)
        )
    }

    private fun buildNotification(message: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, AssistantActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Cosmos voice assistant")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Cosmos Voice Assistant",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }

    companion object {
        const val CHANNEL_ID = "cosmos_assistant_channel"
        const val ACTION_STATUS = "com.cosmos.assistant.ACTION_STATUS"
        const val EXTRA_STATUS = "status"

        private const val NOTIFICATION_ID = 101
        private const val RETRY_DELAY_MS = 500L

        @Volatile
        var status: String = "Ready"
            private set
    }
}
