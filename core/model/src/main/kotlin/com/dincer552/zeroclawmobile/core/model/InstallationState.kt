package com.dincer552.zeroclawmobile.core.model

enum class PreflightStatus {
    PASS,
    WARNING,
    BLOCKED,
    INFO,
}

data class PreflightCheck(
    val id: String,
    val status: PreflightStatus,
    val summary: String,
    val detail: String? = null,
)

data class PreflightReport(
    val checks: List<PreflightCheck>,
)

enum class InstallationState {
    NOT_STARTED,
    PLAN_READY,
    AWAITING_APPROVAL,
    RUNNING,
    SUCCEEDED,
    FAILED,
}
