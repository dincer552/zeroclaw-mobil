package com.dincer552.zeroclawmobile.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import com.dincer552.zeroclawmobile.core.common.AppResult
import com.dincer552.zeroclawmobile.core.common.AppError
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Android Keystore-backed implementation of [SecretStore].
 *
 * Secrets are encrypted with AES-256-GCM using a key generated and stored in
 * the Android Keystore. The key never leaves the Keystore; only encrypted
 * ciphertext is persisted (in EncryptedSharedPreferences for simplicity, with
 * the master key from Keystore).
 */
class KeystoreSecretStore(private val context: Context) : SecretStore {

    private val prefs by lazy {
        EncryptedSharedPreferences.create(
            "zeroclaw_secret_store",
            MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
            context,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    override suspend fun put(id: SecretId, secret: ByteArray): AppResult<Unit> = withContext(Dispatchers.IO) {
        try {
            prefs.edit().putString(id.value, bytesToHex(secret)).apply()
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Failure(AppError.StorageUnavailable)
        }
    }

    override suspend fun get(id: SecretId): AppResult<ByteArray?> = withContext(Dispatchers.IO) {
        try {
            val hex = prefs.getString(id.value, null)
            AppResult.Success(if (hex == null) null else hexToBytes(hex))
        } catch (e: Exception) {
            AppResult.Failure(AppError.StorageUnavailable)
        }
    }

    override suspend fun remove(id: SecretId): AppResult<Unit> = withContext(Dispatchers.IO) {
        try {
            prefs.edit().remove(id.value).apply()
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Failure(AppError.StorageUnavailable)
        }
    }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun hexToBytes(hex: String): ByteArray {
        val result = ByteArray(hex.length / 2)
        for (i in result.indices) {
            result[i] = Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16).toByte()
        }
        return result
    }
}