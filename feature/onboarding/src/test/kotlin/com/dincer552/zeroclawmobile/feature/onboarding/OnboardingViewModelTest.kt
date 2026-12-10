package com.dincer552.zeroclawmobile.feature.onboarding

import com.dincer552.zeroclawmobile.core.common.AppError
import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.model.SshAuthenticationType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun garbageKeyBytesAreStoredWithTurkishUnsupportedFormatError() {
        val viewModel = OnboardingViewModel()
        val garbage = "not a private key".toByteArray()

        viewModel.updatePrivateKeyData(garbage, "id_rsa")

        assertArrayEquals(garbage, viewModel.uiState.value.privateKeyData)
        assertEquals("id_rsa", viewModel.uiState.value.privateKeyName)
        assertEquals(
            "Desteklenmeyen anahtar biçimi. PEM veya OpenSSH özel anahtarı seçin.",
            viewModel.uiState.value.privateKeyError,
        )
    }

    @Test
    fun clearingPrivateKeyDataResetsState() {
        val viewModel = OnboardingViewModel()
        viewModel.updatePrivateKeyData("junk".toByteArray(), "id_rsa")

        viewModel.updatePrivateKeyData(null, null)

        assertNull(viewModel.uiState.value.privateKeyData)
        assertNull(viewModel.uiState.value.privateKeyName)
        assertNull(viewModel.uiState.value.privateKeyError)
    }

    @Test
    fun connectWithGarbageKeyFailsValidationBeforeAnyNetwork() {
        val viewModel = OnboardingViewModel()
        viewModel.updateHost("vps.example.net")
        viewModel.updatePort("22")
        viewModel.updateUsername("zeroclaw")
        viewModel.updateAuthenticationType(SshAuthenticationType.PRIVATE_KEY)
        viewModel.updatePrivateKeyData("garbage".toByteArray(), "id_rsa")

        val result = runBlocking { viewModel.connect(null) }

        assertTrue(result is AppResult.Failure)
        val error = (result as AppResult.Failure).error
        assertEquals(
            "Desteklenmeyen anahtar biçimi. PEM veya OpenSSH özel anahtarı seçin.",
            (error as AppError.Validation).message,
        )
        assertEquals(
            "Desteklenmeyen anahtar biçimi. PEM veya OpenSSH özel anahtarı seçin.",
            viewModel.uiState.value.privateKeyError,
        )
    }
}
