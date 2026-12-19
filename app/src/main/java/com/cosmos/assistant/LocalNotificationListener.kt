package com.cosmos.assistant

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class LocalNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sendBroadcast(
            android.content.Intent(ACTION_NOTIFICATION_RECEIVED)
                .setPackage(packageName)
        )
    }

    companion object {
        const val ACTION_NOTIFICATION_RECEIVED =
            "com.cosmos.assistant.ACTION_NOTIFICATION_RECEIVED"
    }
}
