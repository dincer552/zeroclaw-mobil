package com.dincer552.zeroclawmobile.core.model

data class AgentSession(
    val id: String,
    val title: String?,
    val isRunning: Boolean,
)

data class ChatMessage(
    val id: String,
    val role: ChatRole,
    val content: String,
)

enum class ChatRole {
    USER,
    ASSISTANT,
    SYSTEM,
}
