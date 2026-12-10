package com.dincer552.zeroclawmobile.core.gateway

import com.dincer552.zeroclawmobile.core.common.AppError
import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.model.GatewayConnectionState
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.model.SshAuthenticationType
import com.dincer552.zeroclawmobile.core.ssh.KeepAliveConfig
import com.dincer552.zeroclawmobile.core.ssh.SshClient
import com.dincer552.zeroclawmobile.core.ssh.SshConnectionInfo
import com.dincer552.zeroclawmobile.core.ssh.SshHostKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

/** Minimal SshClient stub; GatewayClient only needs it as a constructor dependency. */
private class FakeSshClient : SshClient {
    override val isConnected: Boolean = false

    private val state = MutableStateFlow<SshClient.ConnectionState>(SshClient.ConnectionState.Disconnected)
    override val connectionState: StateFlow<SshClient.ConnectionState> = state

    override val keepAliveConfig: KeepAliveConfig = KeepAliveConfig()

    override suspend fun connect(
        info: SshConnectionInfo,
        onUntrustedHostKey: suspend (hostKey: SshHostKey) -> Boolean,
        keepAliveConfig: KeepAliveConfig,
    ): AppResult<Unit> = AppResult.Failure(AppError.Unexpected("fake ssh: no network"))

    override suspend fun disconnect(): AppResult<Unit> = AppResult.Success(Unit)

    override suspend fun executeCommand(command: String, timeoutMillis: Long) =
        AppResult.Failure(AppError.Unexpected("fake ssh"))

    override suspend fun uploadFile(localPath: String, remotePath: String) =
        AppResult.Failure(AppError.Unexpected("fake ssh"))

    override suspend fun downloadFile(remotePath: String, localPath: String) =
        AppResult.Failure(AppError.Unexpected("fake ssh"))

    override suspend fun createPortForward(remoteHost: String, remotePort: Int, bindAddress: String) =
        AppResult.Failure(AppError.Unexpected("fake ssh"))

    override suspend fun reconnect(): AppResult<Unit> =
        AppResult.Failure(AppError.Unexpected("fake ssh"))
}

/**
 * One-shot HTTP server on an ephemeral loopback port. The first connection gets
 * [response]; later connections (e.g. the WebSocket upgrade attempt) are accepted
 * and held silently so no failure races the assertions.
 */
private class FakeGatewayServer(private val response: String) : AutoCloseable {
    private val serverSocket = ServerSocket()
    val port: Int

    private val heldSockets = mutableListOf<Socket>()
    private val thread: Thread

    init {
        serverSocket.bind(InetSocketAddress("127.0.0.1", 0))
        port = serverSocket.localPort
        thread = Thread {
            var first = true
            while (!serverSocket.isClosed) {
                val socket = try {
                    serverSocket.accept()
                } catch (e: Exception) {
                    break
                }
                if (first) {
                    first = false
                    handleFirst(socket)
                } else {
                    synchronized(heldSockets) { heldSockets.add(socket) }
                }
            }
        }
        thread.isDaemon = true
        thread.start()
    }

    private fun handleFirst(socket: Socket) {
        try {
            socket.soTimeout = 5_000
            readRequestHead(socket)
            val out: OutputStream = socket.getOutputStream()
            out.write(response.toByteArray(Charsets.UTF_8))
            out.flush()
            // Keep the socket open briefly so OkHttp finishes reading the response.
            Thread.sleep(100)
        } catch (e: Exception) {
            // Test is ending or peer went away; nothing to assert here.
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun readRequestHead(socket: Socket) {
        val input = socket.getInputStream()
        val head = StringBuilder()
        try {
            while (!head.endsWith("\r\n\r\n") && head.length < 8192) {
                val b = input.read()
                if (b == -1) break
                head.append(b.toChar())
            }
        } catch (_: SocketTimeoutException) {
            // Proceed with whatever was read.
        }
    }

    override fun close() {
        try {
            serverSocket.close()
        } catch (_: Exception) {
        }
        synchronized(heldSockets) {
            heldSockets.forEach { try { it.close() } catch (_: Exception) {} }
            heldSockets.clear()
        }
    }
}

class GatewayClientTest {

    private fun profile() = ServerProfile(
        id = "p1",
        name = "Test server",
        host = "127.0.0.1",
        port = 22,
        username = "zeroclaw",
        authenticationType = SshAuthenticationType.PASSWORD,
    )

    private fun httpResponse(statusLine: String, body: String): String {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        return "HTTP/1.1 $statusLine\r\n" +
            "Content-Type: application/json\r\n" +
            "Content-Length: ${bodyBytes.size}\r\n" +
            "Connection: close\r\n\r\n" +
            body
    }

    @Test
    fun pairSucceedsOnHttp200() = runBlocking {
        FakeGatewayServer(httpResponse("200 OK", "{}")).use { server ->
            val client = GatewayClient(FakeSshClient(), profile(), server.port)
            val result = client.pair("pair-token")
            assertTrue("expected Success, got $result", result is AppResult.Success)
            assertEquals(GatewayConnectionState.CONNECTED, client.connectionState.value)
            client.disconnect()
        }
    }

    @Test
    fun pairFailsOnHttp401() = runBlocking {
        FakeGatewayServer(httpResponse("401 Unauthorized", "{}")).use { server ->
            val client = GatewayClient(FakeSshClient(), profile(), server.port)
            val result = client.pair("bad-token")
            assertTrue(result is AppResult.Failure)
            val message = ((result as AppResult.Failure).error as AppError.Unexpected).message
            assertTrue(message.contains("401"))
            assertEquals(GatewayConnectionState.FAILED, client.connectionState.value)
        }
    }

    @Test
    fun pairFailsWhenNothingListens() = runBlocking {
        val probe = ServerSocket(0)
        val closedPort = probe.localPort
        probe.close()

        val client = GatewayClient(FakeSshClient(), profile(), closedPort)
        val result = client.pair("pair-token")
        assertTrue(result is AppResult.Failure)
        assertEquals(GatewayConnectionState.FAILED, client.connectionState.value)
    }

    @Test
    fun sendMessageWhileDisconnectedReturnsFailure() = runBlocking {
        val client = GatewayClient(FakeSshClient(), profile(), 1)
        assertEquals(GatewayConnectionState.DISCONNECTED, client.connectionState.value)
        val result = client.sendMessage("hello")
        assertTrue(result is AppResult.Failure)
        val message = ((result as AppResult.Failure).error as AppError.Unexpected).message
        assertEquals("Not connected to Gateway", message)
    }

    @Test
    fun stopTaskWithoutWebSocketStillSucceeds() = runBlocking {
        val client = GatewayClient(FakeSshClient(), profile(), 1)
        val result = client.stopTask("task-1")
        assertTrue(result is AppResult.Success)
    }
}
