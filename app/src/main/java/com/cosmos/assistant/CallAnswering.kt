package com.cosmos.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

object CallAnswering {

    fun hasPermissions(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ANSWER_PHONE_CALLS
            ) == PackageManager.PERMISSION_GRANTED

    fun isRinging(context: Context): Boolean {
        if (!hasPermissions(context)) return false
        return try {
            context.getSystemService(TelephonyManager::class.java).callState ==
                TelephonyManager.CALL_STATE_RINGING
        } catch (_: SecurityException) {
            false
        }
    }

    fun answer(
        context: Context,
        userConfirmed: Boolean,
        voiceTriggered: Boolean = false,
        confidence: Float? = null
    ): Boolean {
        val permissionsGranted = hasPermissions(context)
        val isRinging = isRinging(context)
        if (!CallAnswerPolicy.mayAnswer(
                permissionsGranted,
                isRinging,
                userConfirmed,
                voiceTriggered,
                confidence
            )
        ) {
            return false
        }

        return try {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager)
                .acceptRingingCall()
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
