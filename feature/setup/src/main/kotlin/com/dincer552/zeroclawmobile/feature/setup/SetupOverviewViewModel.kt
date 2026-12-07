package com.dincer552.zeroclawmobile.feature.setup

import androidx.lifecycle.ViewModel
import com.dincer552.zeroclawmobile.core.model.InstallationState

data class SetupStepUi(
    val title: String,
    val state: InstallationState,
)

class SetupOverviewViewModel : ViewModel() {
    val steps = listOf(
        SetupStepUi("SSH server connection", InstallationState.NOT_STARTED),
        SetupStepUi("Read-only preflight", InstallationState.NOT_STARTED),
        SetupStepUi("ZeroClaw installation", InstallationState.NOT_STARTED),
        SetupStepUi("AI provider configuration", InstallationState.NOT_STARTED),
        SetupStepUi("Gateway connection", InstallationState.NOT_STARTED),
    )
}
