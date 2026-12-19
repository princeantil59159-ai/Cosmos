package com.cosmos.assistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

internal class CosmosStatusReceiver(
    private val onStatus: (String) -> Unit
) : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        val receivedIntent = intent ?: return
        val message = when (receivedIntent.action) {
            VoiceAssistantService.ACTION_STATUS ->
                receivedIntent.getStringExtra(VoiceAssistantService.EXTRA_STATUS)
            LocalNotificationListener.ACTION_NOTIFICATION_RECEIVED ->
                "A notification event was received locally; its contents were not stored."
            else -> null
        }
        if (message != null) onStatus(message)
    }
}
