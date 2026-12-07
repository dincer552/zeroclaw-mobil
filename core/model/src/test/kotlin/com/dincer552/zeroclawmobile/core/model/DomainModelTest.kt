package com.dincer552.zeroclawmobile.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainModelTest {
    @Test
    fun serverProfileRejectsInvalidPorts() {
        listOf(0, 65_536).forEach { port ->
            val error = runCatching {
                ServerProfile(
                    id = "profile",
                    name = "Home",
                    host = "server.example",
                    port = port,
                    username = "agent",
                    authenticationType = SshAuthenticationType.PASSWORD,
                )
            }.exceptionOrNull()

            assertTrue("Expected port $port to be rejected", error is IllegalArgumentException)
        }
    }

    @Test
    fun taskTransitionsOnlyMoveForwardToTerminalStates() {
        assertTrue(TaskStatus.PENDING.canTransitionTo(TaskStatus.RUNNING))
        assertTrue(TaskStatus.RUNNING.canTransitionTo(TaskStatus.COMPLETED))
        assertTrue(TaskStatus.RUNNING.canTransitionTo(TaskStatus.FAILED))
        assertFalse(TaskStatus.PENDING.canTransitionTo(TaskStatus.COMPLETED))
        assertFalse(TaskStatus.COMPLETED.canTransitionTo(TaskStatus.RUNNING))
        assertFalse(TaskStatus.FAILED.canTransitionTo(TaskStatus.COMPLETED))
    }
}
