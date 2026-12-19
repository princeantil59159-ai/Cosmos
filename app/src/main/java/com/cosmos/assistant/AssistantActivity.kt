package com.cosmos.assistant

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.telecom.TelecomManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class AssistantActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var permissionsText: TextView
    private var answerAfterPermissionGrant = false
    private var receiverRegistered = false

    private lateinit var voicePermissionRequest: ActivityResultLauncher<Array<String>>
    private lateinit var phonePermissionRequest: ActivityResultLauncher<Array<String>>

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val message = when (intent.action) {
                VoiceAssistantService.ACTION_STATUS ->
                    intent.getStringExtra(VoiceAssistantService.EXTRA_STATUS)
                LocalNotificationListener.ACTION_NOTIFICATION_RECEIVED ->
                    "A notification event was received locally; its contents were not stored."
                else -> null
            }
            if (message != null) setStatus(message)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        voicePermissionRequest =
            registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _: Map<String, Boolean> ->
                if (voicePermissionsGranted()) {
                    startVoiceAssistant()
                } else {
                    setStatus("Microphone and notification permissions are needed to start Cosmos.")
                }
                refreshPermissionStatus()
            }
        phonePermissionRequest =
            registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _: Map<String, Boolean> ->
                val shouldAnswer = answerAfterPermissionGrant
                answerAfterPermissionGrant = false
                refreshPermissionStatus()
                if (shouldAnswer && phonePermissionsGranted()) {
                    answerIncomingCall()
                }
            }
        buildScreen()
        setStatus(VoiceAssistantService.status)
        refreshPermissionStatus()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(VoiceAssistantService.ACTION_STATUS).apply {
            addAction(LocalNotificationListener.ACTION_NOTIFICATION_RECEIVED)
        }
        ContextCompat.registerReceiver(
            this,
            statusReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        receiverRegistered = true
    }

    override fun onStop() {
        if (receiverRegistered) {
            unregisterReceiver(statusReceiver)
            receiverRegistered = false
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
    }

    private fun buildScreen() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(28), dp(24), dp(28))
        }
        val scrollView = ScrollView(this).apply {
            setBackgroundColor(0xFFF4F6FC.toInt())
            addView(content)
        }

        content.addView(text("COSMOS", 14f, 0xFF5265C5.toInt(), true))
        content.addView(text("Your private voice assistant", 26f, 0xFF17213A.toInt(), true))
        content.addView(text(
            "Wake-word listening runs on-device when your Android speech service supports it. " +
                "The microphone stays active and uses battery while listening. Cosmos does not " +
                "request internet access.",
            15f,
            0xFF596579.toInt()
        ))

        statusText = text("Ready", 16f, 0xFF26334B.toInt(), true).apply {
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setBackgroundColor(0xFFE6EAF8.toInt())
        }
        content.addView(statusText, spacedParams(top = 20, bottom = 16))

        content.addView(button("Start voice assistant") { requestVoicePermissions() }, spacedParams(bottom = 8))
        content.addView(button("Stop voice assistant") {
            stopService(Intent(this, VoiceAssistantService::class.java))
            setStatus("Voice assistant stopped.")
        }, spacedParams(bottom = 24))

        content.addView(text("Optional access", 20f, 0xFF17213A.toInt(), true))
        content.addView(text(
            "Notification access lets Cosmos receive notification events. Phone access is only " +
                "used for the call-answer action, which you trigger yourself.",
            14f,
            0xFF596579.toInt()
        ))
        permissionsText = text("", 14f, 0xFF26334B.toInt()).apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        content.addView(permissionsText, spacedParams(top = 12, bottom = 12))

        content.addView(button("Set up notification access") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }, spacedParams(bottom = 8))
        content.addView(button("Grant call permissions") { requestPhonePermissions() }, spacedParams(bottom = 8))
        content.addView(button("Answer incoming call") {
            if (phonePermissionsGranted()) {
                answerIncomingCall()
            } else {
                answerAfterPermissionGrant = true
                requestPhonePermissions()
            }
        })

        setContentView(scrollView)
    }

    private fun requestVoicePermissions() {
        val missing = buildList {
            if (!hasPermission(Manifest.permission.RECORD_AUDIO)) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !hasPermission(Manifest.permission.POST_NOTIFICATIONS)
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (missing.isEmpty()) {
            startVoiceAssistant()
        } else {
            voicePermissionRequest.launch(missing.toTypedArray())
        }
    }

    private fun voicePermissionsGranted(): Boolean =
        hasPermission(Manifest.permission.RECORD_AUDIO) &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                hasPermission(Manifest.permission.POST_NOTIFICATIONS))

    private fun startVoiceAssistant() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            setStatus("On-device speech recognition requires Android 12 or later.")
            return
        }
        if (!android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            setStatus("This device does not provide an on-device speech recognition service.")
            return
        }
        ContextCompat.startForegroundService(
            this,
            Intent(this, VoiceAssistantService::class.java)
        )
        setStatus("Starting on-device wake-word listening…")
    }

    private fun requestPhonePermissions() {
        val missing = buildList {
            if (!hasPermission(Manifest.permission.ANSWER_PHONE_CALLS)) {
                add(Manifest.permission.ANSWER_PHONE_CALLS)
            }
        }
        if (missing.isEmpty()) {
            setStatus("Call permissions are already granted.")
        } else {
            phonePermissionRequest.launch(missing.toTypedArray())
        }
    }

    private fun phonePermissionsGranted(): Boolean =
        hasPermission(Manifest.permission.ANSWER_PHONE_CALLS)

    private fun answerIncomingCall() {
        if (answerIncomingCall(this)) {
            setStatus("Android was asked to answer the ringing call.")
        } else {
            setStatus("Could not answer the call. Check call permissions and that a call is ringing.")
        }
    }

    private fun refreshPermissionStatus() {
        val notificationAccess = isNotificationAccessEnabled()
        permissionsText.text = listOf(
            "Microphone: ${granted(Manifest.permission.RECORD_AUDIO)}",
            "Notifications: ${if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) "not required" else granted(Manifest.permission.POST_NOTIFICATIONS)}",
            "Notification access: ${if (notificationAccess) "enabled" else "not enabled"}",
            "Answer calls: ${granted(Manifest.permission.ANSWER_PHONE_CALLS)}"
        ).joinToString("\n")
    }

    private fun isNotificationAccessEnabled(): Boolean {
        val listeners = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_NOTIFICATION_LISTENERS
        ).orEmpty()
        val expected = ComponentName(this, LocalNotificationListener::class.java).flattenToString()
        return listeners.split(':').any { it == expected }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun granted(permission: String): String =
        if (hasPermission(permission)) "granted" else "not granted"

    private fun setStatus(message: String) {
        if (::statusText.isInitialized) statusText.text = message
    }

    private fun button(label: String, onClick: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { onClick() }
        }

    private fun text(
        value: String,
        sizeSp: Float,
        color: Int,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = sizeSp
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, dp(6), 0, dp(6))
    }

    private fun spacedParams(top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    fun answerIncomingCall(context: Context): Boolean {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ANSWER_PHONE_CALLS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val telecom = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        return try {
            @Suppress("DEPRECATION")
            telecom.acceptRingingCall()
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
