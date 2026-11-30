package com.mindcluster.safediary.assistantai.application.commands

data class SendPromptCommand(
    val prompt: String,
    val voiceMode: Boolean = false
)
