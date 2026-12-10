package com.dincer552.zeroclawmobile.feature.server

import android.content.ContextWrapper
import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.model.SshAuthenticationType
import com.dincer552.zeroclawmobile.core.security.SecretId
import com.dincer552.zeroclawmobile.core.security.SecretStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** In-memory SecretStore; no Android Keystore on the JVM. */
private class FakeSecretStore : SecretStore {
    val data = ConcurrentHashMap<String, ByteArray>()

    override suspend fun put(id: SecretId, secret: ByteArray): AppResult<Unit> {
        data[id.value] = secret.copyOf()
        return AppResult.Success(Unit)
    }

    override suspend fun get(id: SecretId): AppResult<ByteArray?> =
        AppResult.Success(data[id.value]?.copyOf())

    override suspend fun remove(id: SecretId): AppResult<Unit> {
        data.remove(id.value)
        return AppResult.Success(Unit)
    }
}

/**
 * android.jar stub constructors throw RuntimeException("Stub!") on the JVM, so a
 * ContextWrapper subclass cannot be constructed normally in a unit test.
 * allocateInstance skips the constructor; the overridden getFilesDir() never
 * calls super, which is the only Context member the repository touches.
 */
private class FakeContext : ContextWrapper(null) {
    override fun getFilesDir(): File = filesDirHolder

    companion object {
        lateinit var filesDirHolder: File

        fun create(dir: File): FakeContext {
            filesDirHolder = dir
            // Fully reflective: sun.misc.Unsafe is not on the Android stub compile classpath.
            val unsafeClass = Class.forName("sun.misc.Unsafe")
            val field = unsafeClass.getDeclaredField("theUnsafe")
            field.isAccessible = true
            val unsafe = field.get(null)
            val allocate = unsafeClass.getMethod("allocateInstance", Class::class.java)
            return allocate.invoke(unsafe, FakeContext::class.java) as FakeContext
        }
    }
}

class ServerProfileRepositoryTest {

    private lateinit var secretStore: FakeSecretStore
    private lateinit var repository: ServerProfileRepository

    @Before
    fun setUp() {
        secretStore = FakeSecretStore()
        val dir = File(System.getProperty("java.io.tmpdir"), "zeroclaw-repo-test-${System.nanoTime()}")
        dir.mkdirs()
        repository = ServerProfileRepository(FakeContext.create(dir), secretStore)
    }

    private fun profile(id: String, isDefault: Boolean = false) = ServerProfile(
        id = id,
        name = "Server $id",
        host = "$id.example.net",
        port = 22,
        username = "zeroclaw",
        authenticationType = SshAuthenticationType.PASSWORD,
        passwordSecretId = "password_$id",
        isDefault = isDefault,
    )

    @Test
    fun firstSavedProfileBecomesDefault() = runBlocking {
        repository.save(profile("a"))
        val saved = repository.profiles.value.single()
        assertTrue(saved.isDefault)
        assertEquals("a", repository.defaultProfile()?.id)
    }

    @Test
    fun savingSecondNonDefaultProfileKeepsFirstAsDefault() = runBlocking {
        repository.save(profile("a"))
        repository.save(profile("b"))
        val defaults = repository.profiles.value.filter { it.isDefault }
        assertEquals(listOf("a"), defaults.map { it.id })
    }

    @Test
    fun setDefaultPromotesExactlyOneProfile() = runBlocking {
        repository.save(profile("a"))
        repository.save(profile("b"))
        repository.setDefault("b")
        val defaults = repository.profiles.value.filter { it.isDefault }
        assertEquals(listOf("b"), defaults.map { it.id })
    }

    @Test
    fun deletingDefaultPromotesFirstRemainingProfile() = runBlocking {
        repository.save(profile("a"))
        repository.save(profile("b"))
        repository.save(profile("c"))
        repository.setDefault("c")
        repository.delete("c")
        val defaults = repository.profiles.value.filter { it.isDefault }
        assertEquals(listOf("a"), defaults.map { it.id })
    }

    @Test
    fun deleteRemovesProfileSecretsFromStore() = runBlocking {
        val p = profile("a").copy(
            privateKeySecretId = "privatekey_a",
            passphraseSecretId = "passphrase_a",
        )
        secretStore.put(SecretId("password_a"), "pw".toByteArray())
        secretStore.put(SecretId("privatekey_a"), "key".toByteArray())
        secretStore.put(SecretId("passphrase_a"), "pp".toByteArray())
        repository.storePairingToken("a", "pair-token")
        repository.save(p)

        repository.delete("a")

        assertTrue(repository.profiles.value.isEmpty())
        assertNull((secretStore.get(SecretId("password_a")) as AppResult.Success).value)
        assertNull((secretStore.get(SecretId("privatekey_a")) as AppResult.Success).value)
        assertNull((secretStore.get(SecretId("passphrase_a")) as AppResult.Success).value)
        assertNull((repository.loadPairingToken("a") as AppResult.Success).value)
    }

    @Test
    fun profilesSurviveAcrossRepositoryInstances() = runBlocking {
        repository.save(profile("a").copy(hostKeyFingerprint = "SHA256:abc"))
        repository.save(profile("b"))
        repository.updateHostKeyFingerprint("b", "SHA256:xyz")
        val expected = repository.profiles.value

        val reloaded = ServerProfileRepository(
            FakeContext.create(FakeContext.filesDirHolder),
            secretStore,
        )
        reloaded.ensureLoaded()

        assertEquals(expected, reloaded.profiles.value)
    }

    @Test
    fun updateLastConnectedPersistsTimestamp() = runBlocking {
        repository.save(profile("a"))
        repository.updateLastConnected("a", 123_456L)
        val reloaded = ServerProfileRepository(
            FakeContext.create(FakeContext.filesDirHolder),
            secretStore,
        )
        reloaded.ensureLoaded()
        assertEquals(123_456L, reloaded.profiles.value.single().lastConnectedAt)
    }

    @Test
    fun pairingTokenRoundTrips() = runBlocking {
        repository.storePairingToken("a", "tok-123")
        val loaded = repository.loadPairingToken("a") as AppResult.Success
        assertNotNull(loaded.value)
        assertEquals("tok-123", loaded.value)
    }

}
