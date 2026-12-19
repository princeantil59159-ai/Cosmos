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
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.cosmos.assistant.wakeword.CosmosWakeWordConfig
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

class VoiceAssistantService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var textToSpeech: TextToSpeech? = null
    private var speechOutputReady = false
    private var speechOutputSpeaking = false
    private var activeUtteranceId: String? = null
    private var utteranceSequence = 0L
    private var stopping = false
    private var commandWindowExpiresAt = 0L
    private var callConfirmationExpiresAt = 0L
    private lateinit var notificationManager: NotificationManager

    private val retryListening = Runnable { beginListening() }
    private val expireCallConfirmation = Runnable {
        if (callConfirmationExpiresAt != 0L &&
            SystemClock.elapsedRealtime() >= callConfirmationExpiresAt
        ) {
            callConfirmationExpiresAt = 0L
            publishStatus("Call confirmation expired. No call was answered.")
        }
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        createChannel()
        initializeOfflineSpeechOutput()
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
        startForeground(NOTIFICATION_ID, buildNotification())
        acquireWakeLock()
        publishStatus("Listening on-device for “Cosmos”.")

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
        beginListening()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopping = true
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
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
            val transcript = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
            if (transcript != null) {
                val confidence = results
                    ?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                    ?.firstOrNull()
                handleTranscript(transcript, confidence)
            }
            if (!stopping) handler.postDelayed(retryListening, RETRY_DELAY_MS)
        }

        override fun onPartialResults(partialResults: android.os.Bundle?) = Unit
    }

    private fun handleTranscript(transcript: String, confidence: Float?) {
        val now = SystemClock.elapsedRealtime()
        if (callConfirmationExpiresAt != 0L) {
            if (now >= callConfirmationExpiresAt) {
                callConfirmationExpiresAt = 0L
            } else {
                handleCallConfirmation(transcript, confidence)
                return
            }
        }
        if (commandWindowExpiresAt != 0L && now >= commandWindowExpiresAt) {
            commandWindowExpiresAt = 0L
        }

        val commandAfterWakeWord = CosmosWakeWordConfig.commandAfterWakeWord(transcript)
        val commandText = when {
            commandAfterWakeWord == null && commandWindowExpiresAt > now -> {
                commandWindowExpiresAt = 0L
                transcript
            }
            commandAfterWakeWord == null -> return
            commandAfterWakeWord.isEmpty() -> {
                commandWindowExpiresAt = now + COMMAND_WINDOW_MS
                respond("I'm listening. Say help, time, date, stop listening, answer call, or read notifications.")
                return
            }
            else -> commandAfterWakeWord
        }

        commandWindowExpiresAt = 0L
        executeCommand(CosmosVoiceCommands.parse(commandText), confidence)
    }

    private fun handleCallConfirmation(transcript: String, confidence: Float?) {
        val commandAfterWakeWord = CosmosWakeWordConfig.commandAfterWakeWord(transcript) ?: return
        when (CosmosVoiceCommands.parse(commandAfterWakeWord)) {
            CosmosVoiceCommand.CONFIRM_ANSWER -> {
                callConfirmationExpiresAt = 0L
                handler.removeCallbacks(expireCallConfirmation)
                if (CallAnswering.answer(
                        context = this,
                        userConfirmed = true,
                        voiceTriggered = true,
                        confidence = confidence
                    )
                ) {
                    respond("Android was asked to answer the ringing call.")
                } else {
                    respond("The call is no longer ringing or the confirmation was not clear. No call was answered.")
                }
            }
            CosmosVoiceCommand.CANCEL -> {
                callConfirmationExpiresAt = 0L
                handler.removeCallbacks(expireCallConfirmation)
                respond("Call answering cancelled.")
            }
            else -> {
                callConfirmationExpiresAt = 0L
                handler.removeCallbacks(expireCallConfirmation)
                respond("Confirmation did not match. No call was answered.")
            }
        }
    }

    private fun executeCommand(command: CosmosVoiceCommand, confidence: Float?) {
        if (command == CosmosVoiceCommand.UNKNOWN) {
            respond("I don't recognize that command. Say Cosmos help.")
            return
        }
        if (CosmosVoiceCommands.isSensitive(command) &&
            !CosmosVoiceCommands.hasHighConfidence(confidence)
        ) {
            respond("I couldn't confirm that sensitive command clearly. Please try again or use the app controls.")
            return
        }

        when (command) {
            CosmosVoiceCommand.TIME -> {
                val time = LocalTime.now().format(
                    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault())
                )
                respond("The time is $time.")
            }
            CosmosVoiceCommand.DATE -> {
                val date = LocalDate.now().format(
                    DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault())
                )
                respond("Today is $date.")
            }
            CosmosVoiceCommand.HELP ->
                respond("You can ask for the time or date, say stop listening, answer call, or read notifications.")
            CosmosVoiceCommand.STOP_LISTENING -> {
                respond("Stopping Cosmos listening.")
                handler.postDelayed({ stopSelf() }, STOP_AFTER_RESPONSE_MS)
            }
            CosmosVoiceCommand.ANSWER_CALL -> prepareCallAnswer()
            CosmosVoiceCommand.READ_NOTIFICATIONS -> readNotificationsAloud()
            CosmosVoiceCommand.CONFIRM_ANSWER ->
                respond("There is no call waiting for confirmation.")
            CosmosVoiceCommand.CANCEL ->
                respond("There is no action to cancel.")
            CosmosVoiceCommand.UNKNOWN -> Unit
        }
    }

    private fun prepareCallAnswer() {
        if (!CallAnswering.hasPermissions(this)) {
            respond("Open Cosmos and grant Phone state and Answer calls permissions first.")
            return
        }
        if (!CallAnswerPolicy.mayPrepareAnswer(
                hasPermissions = true,
                isRinging = CallAnswering.isRinging(this)
            )
        ) {
            respond("There is no ringing phone call to answer.")
            return
        }
        callConfirmationExpiresAt =
            SystemClock.elapsedRealtime() + CALL_CONFIRMATION_WINDOW_MS
        handler.removeCallbacks(expireCallConfirmation)
        handler.postDelayed(expireCallConfirmation, CALL_CONFIRMATION_WINDOW_MS)
        respond("A phone call is ringing. To answer it, say Cosmos, confirm answer.")
    }

    private fun readNotificationsAloud() {
        val summaries = try {
            LocalNotificationListener.readActiveNotificationSummaries()
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
        when {
            summaries == null ->
                respond("Notification access is not available. Enable it in Cosmos settings first.")
            summaries.isEmpty() ->
                respond("There are no active notifications to read.")
            !speechOutputReady ->
                publishStatus("An offline voice is unavailable, so notifications were not read.")
            else -> {
                publishStatus("Reading active notification text aloud. Contents are not saved.")
                speakOffline(summaries.joinToString(". "))
            }
        }
    }

    private fun initializeOfflineSpeechOutput() {
        textToSpeech = TextToSpeech(this) { result ->
            val engine = textToSpeech
            if (result != TextToSpeech.SUCCESS || engine == null) {
                speechOutputReady = false
                return@TextToSpeech
            }

            val voices = engine.voices.orEmpty()
            val currentLanguage = Locale.getDefault().language
            val offlineVoice = voices.firstOrNull {
                it.locale.language == currentLanguage &&
                    TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS !in it.features
            } ?: voices.firstOrNull {
                TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS !in it.features
            }
            if (offlineVoice != null) {
                engine.voice = offlineVoice
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit

                    override fun onDone(utteranceId: String?) {
                        finishSpeechOutput(utteranceId)
                    }

                    override fun onError(utteranceId: String?) {
                        finishSpeechOutput(utteranceId)
                    }
                })
                speechOutputReady = true
            }
        }
    }

    private fun respond(message: String) {
        publishStatus(message)
        if (speechOutputReady) {
            speakOffline(message)
        }
    }

    private fun speakOffline(message: String) {
        val engine = textToSpeech ?: return
        val utteranceId = "cosmos-${++utteranceSequence}"
        activeUtteranceId = utteranceId
        speechOutputSpeaking = true
        if (engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, utteranceId) == TextToSpeech.ERROR) {
            finishSpeechOutput(utteranceId)
        }
    }

    private fun finishSpeechOutput(utteranceId: String?) {
        handler.post {
            if (utteranceId == activeUtteranceId) {
                activeUtteranceId = null
                speechOutputSpeaking = false
            }
        }
    }

    private fun beginListening() {
        val activeRecognizer = recognizer ?: return
        if (stopping) return
        if (speechOutputSpeaking) {
            handler.postDelayed(retryListening, RETRY_DELAY_MS)
            return
        }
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

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, AssistantActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Cosmos voice assistant")
            .setContentText("Listening on-device for “Cosmos”.")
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
        private const val COMMAND_WINDOW_MS = 8_000L
        private const val CALL_CONFIRMATION_WINDOW_MS = 12_000L
        private const val STOP_AFTER_RESPONSE_MS = 1_500L
        @Volatile
        var status: String = "Ready"
            private set
    }
}
