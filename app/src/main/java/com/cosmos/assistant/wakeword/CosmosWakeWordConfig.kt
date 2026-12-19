package com.cosmos.assistant.wakeword

object CosmosWakeWordConfig {
    const val ASSISTANT_NAME = "Cosmos"
    const val WAKE_WORD = "cosmos"

    // Narrow Vosk grammar: limits search space to "cosmos" plus unknown noise/speech.
    const val VOSK_GRAMMAR_JSON = """["cosmos", "[unk]"]"""

    fun matchesWakeWord(transcript: String): Boolean {
        val tokens = transcript
            .lowercase()
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
        return tokens.contains(WAKE_WORD)
    }
}
