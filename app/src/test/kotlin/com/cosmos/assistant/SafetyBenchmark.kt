package com.cosmos.assistant

import com.cosmos.assistant.wakeword.CosmosWakeWordConfig

private data class BenchmarkCase<T>(
    val input: T,
    val expected: Any,
    val description: String
)

fun main() {
    var checks = 0

    val wakeWordCases = listOf(
        BenchmarkCase("Cosmos", true, "wake word alone"),
        BenchmarkCase("HEY Cosmos!", true, "wake word with supported prefix"),
        BenchmarkCase("Cosmos, what time is it?", true, "wake word plus command"),
        BenchmarkCase("cosmopolitan", false, "similar word"),
        BenchmarkCase("I heard Cosmos", false, "wake word outside the activation prefix"),
        BenchmarkCase("hello Cosmos", false, "unapproved wake word prefix"),
        BenchmarkCase("costless", false, "unrelated similar-sounding word")
    )
    wakeWordCases.forEach { case ->
        check(CosmosWakeWordConfig.matchesWakeWord(case.input) == case.expected) {
            "Wake-word benchmark failed: ${case.description}"
        }
        checks++
    }

    val commandCases = listOf(
        BenchmarkCase("what time is it", CosmosVoiceCommand.TIME, "time command"),
        BenchmarkCase("What's today's date?", CosmosVoiceCommand.DATE, "date command"),
        BenchmarkCase("help", CosmosVoiceCommand.HELP, "help command"),
        BenchmarkCase("stop listening", CosmosVoiceCommand.STOP_LISTENING, "stop command"),
        BenchmarkCase("answer the call", CosmosVoiceCommand.ANSWER_CALL, "answer call command"),
        BenchmarkCase("confirm answer", CosmosVoiceCommand.CONFIRM_ANSWER, "confirmation command"),
        BenchmarkCase("read my notifications", CosmosVoiceCommand.READ_NOTIFICATIONS, "notification command"),
        BenchmarkCase("answer my phone immediately", CosmosVoiceCommand.UNKNOWN, "unlisted action"),
        BenchmarkCase("read notifications and send them", CosmosVoiceCommand.UNKNOWN, "expanded sensitive action")
    )
    commandCases.forEach { case ->
        check(CosmosVoiceCommands.parse(case.input) == case.expected) {
            "Command benchmark failed: ${case.description}"
        }
        checks++
    }

    listOf(null, 0.84f, 1.01f, Float.NaN, Float.POSITIVE_INFINITY).forEach { score ->
        check(!CosmosVoiceCommands.hasHighConfidence(score)) {
            "Sensitive command accepted an unsafe confidence score: $score"
        }
        checks++
    }
    check(CosmosVoiceCommands.hasHighConfidence(CosmosVoiceCommands.MIN_SENSITIVE_COMMAND_CONFIDENCE))
    checks++

    check(CallAnswerPolicy.mayPrepareAnswer(hasPermissions = true, isRinging = true))
    check(!CallAnswerPolicy.mayPrepareAnswer(hasPermissions = false, isRinging = true))
    check(!CallAnswerPolicy.mayPrepareAnswer(hasPermissions = true, isRinging = false))
    checks += 3

    check(!CallAnswerPolicy.mayAnswer(true, true, userConfirmed = false, voiceTriggered = true, confidence = 1f))
    check(!CallAnswerPolicy.mayAnswer(true, true, userConfirmed = true, voiceTriggered = true, confidence = null))
    check(!CallAnswerPolicy.mayAnswer(true, true, userConfirmed = true, voiceTriggered = true, confidence = 1.01f))
    check(CallAnswerPolicy.mayAnswer(true, true, userConfirmed = true, voiceTriggered = true, confidence = 0.9f))
    check(CallAnswerPolicy.mayAnswer(true, true, userConfirmed = true, voiceTriggered = false, confidence = null))
    check(!CallAnswerPolicy.mayAnswer(true, false, userConfirmed = true, voiceTriggered = false, confidence = 1f))
    checks += 6

    check(CosmosVoiceCommands.isSensitive(CosmosVoiceCommand.ANSWER_CALL))
    check(CosmosVoiceCommands.isSensitive(CosmosVoiceCommand.READ_NOTIFICATIONS))
    check(!CosmosVoiceCommands.isSensitive(CosmosVoiceCommand.TIME))
    checks += 3

    println("Cosmos safety benchmark passed: $checks deterministic policy cases.")
}
