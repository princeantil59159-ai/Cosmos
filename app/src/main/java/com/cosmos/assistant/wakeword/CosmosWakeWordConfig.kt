package com.cosmos.assistant.wakeword

import java.util.Locale

object CosmosWakeWordConfig {
    const val ASSISTANT_NAME = "Cosmos"
    const val WAKE_WORD = "cosmos"

    fun matchesWakeWord(transcript: String): Boolean {
        return commandAfterWakeWord(transcript) != null
    }

    fun commandAfterWakeWord(transcript: String): String? {
        val tokens = normalizedTokens(transcript)
        val wakeWordLength = when {
            tokens.firstOrNull() == WAKE_WORD -> 1
            tokens.size >= 2 && tokens[0] == "hey" && tokens[1] == WAKE_WORD -> 2
            else -> return null
        }
        return tokens.drop(wakeWordLength).joinToString(" ")
    }

    fun normalizedPhrase(phrase: String): String =
        normalizedTokens(phrase).joinToString(" ")

    private fun normalizedTokens(phrase: String): List<String> =
        phrase.lowercase(Locale.ROOT)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter(String::isNotEmpty)
}
