package com.dincer552.zeroclawmobile.core.model

enum class TaskStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    FAILED;

    fun canTransitionTo(next: TaskStatus): Boolean = when (this) {
        PENDING -> next == RUNNING || next == FAILED
        RUNNING -> next == COMPLETED || next == FAILED
        COMPLETED, FAILED -> false
    }
}

data class AgentTask(
    val id: String,
    val title: String,
    val status: TaskStatus,
)
