package com.dincer552.zeroclawmobile.core.ssh

import org.junit.Assert.assertEquals
import org.junit.Test

class SshHostKeyTest {

    @Test
    fun fingerprintDisplayFormatsHexWithColons() {
        val key = SshHostKey(
            host = "192.168.1.10",
            port = 22,
            algorithm = "ssh-ed25519",
            keyData = byteArrayOf(0x12.toByte(), 0x34.toByte(), 0x56.toByte(), 0x78.toByte(), 0x9A.toByte(), 0xBC.toByte()),
            fingerprintSha256 = "a1b2c3d4e5f60718293a4b5c6d7e8f901234567890abcdef1234567890abcdef",
        )
        assertEquals(
            "A1:B2:C3:D4:E5:F6:07:18:29:3A:4B:5C:6D:7E:8F:90:12:34:56:78:90:AB:CD:EF:12:34:56:78:90:AB:CD:EF",
            key.fingerprintDisplay(),
        )
    }

    @Test
    fun hostKeyEqualityIncludesAllFields() {
        val keyData = byteArrayOf(0x01, 0x02, 0x03)
        val a = SshHostKey("host", 22, "ssh-rsa", keyData, "abc")
        val b = SshHostKey("host", 22, "ssh-rsa", keyData, "abc")
        val c = SshHostKey("host", 23, "ssh-rsa", keyData, "abc")
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertEquals(false, a.equals(c))
    }
}