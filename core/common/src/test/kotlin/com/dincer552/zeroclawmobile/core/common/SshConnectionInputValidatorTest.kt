package com.dincer552.zeroclawmobile.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SshConnectionInputValidatorTest {
    @Test
    fun acceptsValidConnectionFieldsWithoutAttemptingAConnection() {
        val result = SshConnectionInputValidator.validate(
            host = "vps.example.net",
            portText = "2222",
            username = "zeroclaw",
        )

        assertTrue(result.isValid)
    }

    @Test
    fun rejectsMissingFieldsAndOutOfRangePorts() {
        val result = SshConnectionInputValidator.validate(
            host = "",
            portText = "65536",
            username = " ",
        )

        assertEquals("Enter a host or IP address.", result.host)
        assertEquals("Port must be between 1 and 65535.", result.port)
        assertEquals("Enter a Linux username.", result.username)
    }

    @Test
    fun rejectsNonNumericPort() {
        val result = SshConnectionInputValidator.validate(
            host = "vps.example.net",
            portText = "ssh",
            username = "zeroclaw",
        )

        assertEquals("Enter a numeric SSH port.", result.port)
    }
}
