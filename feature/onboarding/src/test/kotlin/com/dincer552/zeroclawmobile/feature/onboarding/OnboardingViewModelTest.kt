package com.dincer552.zeroclawmobile.feature.onboarding

import com.dincer552.zeroclawmobile.core.model.SshAuthenticationType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingViewModelTest {
    @Test
    fun validationDoesNotReportConnectionSuccess() {
        val viewModel = OnboardingViewModel()
        viewModel.updateHost("vps.example.net")
        viewModel.updatePort("22")
        viewModel.updateUsername("zeroclaw")
        viewModel.updateAuthenticationType(SshAuthenticationType.PASSWORD)

        assertTrue(viewModel.validate())
        assertTrue(viewModel.uiState.value.errors.isValid)
    }

    @Test
    fun invalidPortKeepsTheFormOnOnboarding() {
        val viewModel = OnboardingViewModel()
        viewModel.updateHost("vps.example.net")
        viewModel.updatePort("0")
        viewModel.updateUsername("zeroclaw")

        assertFalse(viewModel.validate())
        assertFalse(viewModel.uiState.value.errors.isValid)
    }
}
