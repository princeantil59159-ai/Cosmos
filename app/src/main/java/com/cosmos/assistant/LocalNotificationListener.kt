package com.cosmos.assistant

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class LocalNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        connectedListener = this
    }

    override fun onListenerDisconnected() {
        connectedListener = null
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sendBroadcast(
            android.content.Intent(ACTION_NOTIFICATION_RECEIVED)
                .setPackage(packageName)
        )
    }

    companion object {
        const val ACTION_NOTIFICATION_RECEIVED =
            "com.cosmos.assistant.ACTION_NOTIFICATION_RECEIVED"
        private const val MAX_NOTIFICATIONS_TO_READ = 5
        private const val MAX_NOTIFICATION_TEXT_LENGTH = 180

        @Volatile
        private var connectedListener: LocalNotificationListener? = null

        fun readActiveNotificationSummaries(): List<String>? {
            val listener = connectedListener ?: return null
            return listener.activeNotifications
                .orEmpty()
                .asSequence()
                .filter { it.packageName != listener.packageName }
                .sortedByDescending { it.postTime }
                .take(MAX_NOTIFICATIONS_TO_READ)
                .mapNotNull { notification ->
                    val extras = notification.notification.extras
                    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
                    val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
                    listOfNotNull(title, text)
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .joinToString(". ")
                        .take(MAX_NOTIFICATION_TEXT_LENGTH)
                        .takeIf { it.isNotEmpty() }
                }
                .toList()
        }
    }
}
