package com.cosmos.assistant

import com.cosmos.assistant.wakeword.CosmosWakeWordConfig

enum class CosmosVoiceCommand {
    TIME,
    DATE,
    HELP,
    STOP_LISTENING,
    ANSWER_CALL,
    CONFIRM_ANSWER,
    READ_NOTIFICATIONS,
    CANCEL,
    UNKNOWN
}

object CosmosVoiceCommands {
    const val MIN_SENSITIVE_COMMAND_CONFIDENCE = 0.85f

    private val phrases = mapOf(
        CosmosVoiceCommand.TIME to setOf(
            "time",
            "what time is it",
            "what is the time",
            "what s the time",
            "tell me the time"
        ),
        CosmosVoiceCommand.DATE to setOf(
            "date",
            "what is the date",
            "what s the date",
            "what s today s date",
            "what day is it",
            "tell me the date"
        ),
        CosmosVoiceCommand.HELP to setOf(
            "help",
            "what can you do",
            "list commands"
        ),
        CosmosVoiceCommand.STOP_LISTENING to setOf(
            "stop",
            "stop listening",
            "pause listening"
        ),
        CosmosVoiceCommand.ANSWER_CALL to setOf(
            "answer call",
            "answer the call",
            "pick up the call"
        ),
        CosmosVoiceCommand.CONFIRM_ANSWER to setOf(
            "confirm answer",
            "confirm call"
        ),
        CosmosVoiceCommand.READ_NOTIFICATIONS to setOf(
            "read notifications",
            "read my notifications",
            "read notifications aloud"
        ),
        CosmosVoiceCommand.CANCEL to setOf(
            "cancel",
            "cancel answer",
            "do not answer"
        )
    )

    fun parse(phrase: String): CosmosVoiceCommand {
        val normalized = CosmosWakeWordConfig.normalizedPhrase(phrase)
        return phrases.entries.firstOrNull { normalized in it.value }?.key
            ?: CosmosVoiceCommand.UNKNOWN
    }

    fun isSensitive(command: CosmosVoiceCommand): Boolean =
        command == CosmosVoiceCommand.ANSWER_CALL ||
            command == CosmosVoiceCommand.CONFIRM_ANSWER ||
            command == CosmosVoiceCommand.READ_NOTIFICATIONS

    fun hasHighConfidence(score: Float?): Boolean =
        score != null && score.isFinite() &&
            score in MIN_SENSITIVE_COMMAND_CONFIDENCE..1f
}

object CallAnswerPolicy {
    fun mayPrepareAnswer(hasPermissions: Boolean, isRinging: Boolean): Boolean =
        hasPermissions && isRinging

    fun mayAnswer(
        hasPermissions: Boolean,
        isRinging: Boolean,
        userConfirmed: Boolean,
        voiceTriggered: Boolean,
        confidence: Float?
    ): Boolean =
        hasPermissions &&
            isRinging &&
            userConfirmed &&
            (!voiceTriggered || CosmosVoiceCommands.hasHighConfidence(confidence))
}
