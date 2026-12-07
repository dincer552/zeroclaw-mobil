package com.dincer552.zeroclawmobile.core.security

import com.dincer552.zeroclawmobile.core.common.AppResult

@JvmInline
value class SecretId(val value: String)

interface SecretStore {
    suspend fun put(id: SecretId, secret: ByteArray): AppResult<Unit>

    suspend fun get(id: SecretId): AppResult<ByteArray?>

    suspend fun remove(id: SecretId): AppResult<Unit>
}
