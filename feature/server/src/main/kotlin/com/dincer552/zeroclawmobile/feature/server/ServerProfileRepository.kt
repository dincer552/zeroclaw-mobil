package com.dincer552.zeroclawmobile.feature.server

import android.content.Context
import com.dincer552.zeroclawmobile.core.common.AppError
import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.model.ConnectionType
import com.dincer552.zeroclawmobile.core.model.ServerProfile
import com.dincer552.zeroclawmobile.core.model.SshAuthenticationType
import com.dincer552.zeroclawmobile.core.security.SecretId
import com.dincer552.zeroclawmobile.core.security.SecretStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Persistent multi-profile store.
 *
 * Profiles (metadata only, no secrets) are serialized as JSON inside a blob
 * protected by the SecretStore's Android Keystore-backed encryption, so no
 * credential ever lands in plain SharedPreferences or unencrypted JSON.
 * Each profile's password / private key / passphrase / pairing token live
 * under their own SecretStore ids and are removed together with the profile.
 */
class ServerProfileRepository(
    private val context: Context,
    private val secretStore: SecretStore,
) {
    private val _profiles = MutableStateFlow<List<ServerProfile>>(emptyList())
    val profiles: StateFlow<List<ServerProfile>> = _profiles.asStateFlow()

    private val gson = Gson()
    private val storeKey = SecretId(STORE_SECRET_ID)

    private companion object {
        const val STORE_SECRET_ID = "server_profiles_store_v1"
        const val STORE_MARKER_FILE = "server_profiles_store.marker"
    }

    private var loaded = false

    suspend fun ensureLoaded() {
        if (loaded) return
        withContext(Dispatchers.IO) {
            val result = secretStore.get(storeKey)
            val list: List<ServerProfile> = when (result) {
                is AppResult.Success -> {
                    val bytes = result.value
                    if (bytes == null) {
                        emptyList()
                    } else {
                        val json = bytes.toString(Charsets.UTF_8)
                        val type = object : TypeToken<List<ProfileDisk>>() {}.type
                        runCatching { gson.fromJson<List<ProfileDisk>>(json, type) }
                            .getOrDefault(emptyList())
                            .map { it.toProfile() }
                    }
                }
                else -> emptyList()
            }
            _profiles.value = list
            loaded = true
        }
    }

    fun defaultProfile(): ServerProfile? = _profiles.value.firstOrNull { it.isDefault } ?: _profiles.value.firstOrNull()

    suspend fun save(profile: ServerProfile): AppResult<Unit> = withContext(Dispatchers.IO) {
        ensureLoaded()
        val updated = _profiles.value.filter { it.id != profile.id } + profile
        val normalized = normalizeDefaults(updated, preferredDefaultId = profile.id.takeIf { profile.isDefault })
        persist(normalized)
    }

    suspend fun setDefault(profileId: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        ensureLoaded()
        val current = _profiles.value.firstOrNull { it.id == profileId }
            ?: return@withContext AppResult.Failure(AppError.Validation("Profil bulunamadı"))
        val updated = _profiles.value.map { it.copy(isDefault = it.id == profileId) }
        persist(updated)
    }

    suspend fun updateLastConnected(profileId: String, timestampMs: Long): AppResult<Unit> = withContext(Dispatchers.IO) {
        ensureLoaded()
        val updated = _profiles.value.map {
            if (it.id == profileId) it.copy(lastConnectedAt = timestampMs) else it
        }
        persist(updated)
    }

    suspend fun updateHostKeyFingerprint(profileId: String, fingerprint: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        ensureLoaded()
        val updated = _profiles.value.map {
            if (it.id == profileId) it.copy(hostKeyFingerprint = fingerprint) else it
        }
        persist(updated)
    }

    suspend fun delete(profileId: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        ensureLoaded()
        val profile = _profiles.value.firstOrNull { it.id == profileId }
        // Remove all secrets belonging to the profile first, then the metadata.
        profile?.let { p ->
            p.passwordSecretId?.let { secretStore.remove(SecretId(it)) }
            p.privateKeySecretId?.let { secretStore.remove(SecretId(it)) }
            p.passphraseSecretId?.let { secretStore.remove(SecretId(it)) }
            secretStore.remove(SecretId(pairingSecretId(p.id)))
        }
        var updated = _profiles.value.filter { it.id != profileId }
        // If the deleted profile was the default, promote the first remaining one.
        if (profile?.isDefault == true && updated.isNotEmpty()) {
            updated = updated.mapIndexed { idx, p -> p.copy(isDefault = idx == 0) }
        }
        persist(updated)
    }

    fun pairingSecretId(profileId: String): String = "pairing_$profileId"

    suspend fun storePairingToken(profileId: String, token: String): AppResult<Unit> =
        secretStore.put(SecretId(pairingSecretId(profileId)), token.toByteArray(Charsets.UTF_8))

    suspend fun loadPairingToken(profileId: String): AppResult<String?> = withContext(Dispatchers.IO) {
        when (val r = secretStore.get(SecretId(pairingSecretId(profileId)))) {
            is AppResult.Success -> AppResult.Success(r.value?.toString(Charsets.UTF_8))
            is AppResult.Failure -> r
            else -> AppResult.Success(null)
        }
    }

    private suspend fun persist(list: List<ServerProfile>): AppResult<Unit> {
        val disks = list.map { it.toDisk() }
        val put = secretStore.put(storeKey, gson.toJson(disks).toByteArray(Charsets.UTF_8))
        if (put is AppResult.Success) {
            _profiles.value = list
            runCatching { File(context.filesDir, STORE_MARKER_FILE).writeText("") }
            return AppResult.Success(Unit)
        }
        return put
    }

    private fun normalizeDefaults(list: List<ServerProfile>, preferredDefaultId: String?): List<ServerProfile> {
        if (list.isEmpty()) return list
        val hasDefault = list.any { it.isDefault }
        if (hasDefault) {
            var seenDefault = false
            return list.map { p ->
                if (p.isDefault) {
                    if (seenDefault) p.copy(isDefault = false) else { seenDefault = true; p }
                } else p
            }
        }
        if (preferredDefaultId != null && list.any { it.id == preferredDefaultId }) {
            return list.map { p -> p.copy(isDefault = p.id == preferredDefaultId) }
        }
        return list.mapIndexed { idx, p -> p.copy(isDefault = idx == 0) }
    }
}

/** Gson-friendly mirror so field names survive model changes. */
internal data class ProfileDisk(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val username: String,
    val authenticationType: SshAuthenticationType,
    val passwordSecretId: String? = null,
    val privateKeySecretId: String? = null,
    val passphraseSecretId: String? = null,
    val hostKeyFingerprint: String? = null,
    val description: String? = null,
    val connectionType: ConnectionType = ConnectionType.DIRECT,
    val isDefault: Boolean = false,
    val lastConnectedAt: Long? = null,
)

internal fun ServerProfile.toDisk(): ProfileDisk = ProfileDisk(
    id = id, name = name, host = host, port = port, username = username,
    authenticationType = authenticationType, passwordSecretId = passwordSecretId,
    privateKeySecretId = privateKeySecretId, passphraseSecretId = passphraseSecretId,
    hostKeyFingerprint = hostKeyFingerprint, description = description,
    connectionType = connectionType, isDefault = isDefault, lastConnectedAt = lastConnectedAt,
)

internal fun ProfileDisk.toProfile(): ServerProfile = ServerProfile(
    id = id, name = name, host = host, port = port, username = username,
    authenticationType = authenticationType, passwordSecretId = passwordSecretId,
    privateKeySecretId = privateKeySecretId, passphraseSecretId = passphraseSecretId,
    hostKeyFingerprint = hostKeyFingerprint, description = description,
    connectionType = connectionType, isDefault = isDefault, lastConnectedAt = lastConnectedAt,
)
