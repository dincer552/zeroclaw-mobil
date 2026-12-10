package com.dincer552.zeroclawmobile.core.ssh

import org.junit.Assert.assertEquals
import org.junit.Test

class SshClientTest {

    @Test
    fun sha256HexProducesDeterministicLowercaseHex() {
        val hash = SshClientImpl.Companion.sha256Hex("hello".toByteArray())
        // SHA-256 of "hello"
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            hash,
        )
    }

    @Test
    fun sha256HexEmptyInput() {
        val hash = SshClientImpl.Companion.sha256Hex(byteArrayOf())
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            hash,
        )
    }

    @Test
    fun sha256HexMatchesNistVectorForAbc() {
        // NIST FIPS 180-4 SHA-256 example: hash of "abc"
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            SshClientImpl.Companion.sha256Hex("abc".toByteArray()),
        )
    }
}