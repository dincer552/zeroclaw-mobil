package com.dincer552.zeroclawmobile.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * core:common must not depend on core:ssh (core:security -> core:common -> cycle),
 * so the mapper is exercised through generic exceptions whose messages/simple
 * names carry the failure kind, never through SshException subtypes.
 */
class TurkishErrorMapperTest {

    @Test
    fun mismatchInMessageWarnsAboutPossibleMitm() {
        assertEquals(
            "Host key değişmiş olabilir. Bu bir MITM saldırısı olabilir; bağlantı reddedildi.",
            TurkishErrorMapper.mapSshError(RuntimeException("Host key mismatch detected")),
        )
    }

    @Test
    fun timeoutInPlainMessageStringIsMapped() {
        assertEquals(
            "Bağlantı zaman aşımına uğradı. Sunucuya ulaşılamıyor olabilir.",
            TurkishErrorMapper.mapSshError(RuntimeException("Read timed out")),
        )
    }

    @Test
    fun permissionDeniedInPlainMessageStringIsMapped() {
        assertEquals(
            "Kullanıcı adı veya parola hatalı.",
            TurkishErrorMapper.mapSshError(RuntimeException("Permission denied (publickey,password).")),
        )
    }

    @Test
    fun authenticationInPlainMessageStringIsMapped() {
        assertEquals(
            "Kullanıcı adı veya parola hatalı.",
            TurkishErrorMapper.mapSshError(RuntimeException("Authentication failed for user")),
        )
    }

    @Test
    fun connectionRefusedInPlainMessageStringIsMapped() {
        assertEquals(
            "SSH portuna bağlantı kurulamadı (bağlantı reddedildi). Servis çalışıyor mu ve port doğru mu kontrol edin.",
            TurkishErrorMapper.mapSshError(RuntimeException("Connection refused")),
        )
    }

    @Test
    fun unknownHostInPlainMessageStringIsMapped() {
        assertEquals(
            "Sunucu bulunamadı. Host adını veya IP adresini kontrol edin.",
            TurkishErrorMapper.mapSshError(RuntimeException("java.net.UnknownHostException: vps.invalid")),
        )
    }

    @Test
    fun unsupportedFormatInPlainMessageStringIsMapped() {
        assertEquals(
            "Desteklenmeyen anahtar biçimi. PEM veya OpenSSH özel anahtarı seçin.",
            TurkishErrorMapper.mapSshError(RuntimeException("Unsupported key format")),
        )
    }

    @Test
    fun nullErrorFallsBackToGenericMessage() {
        assertEquals(
            "Beklenmeyen bir hata oluştu.",
            TurkishErrorMapper.mapSshError(null),
        )
    }

    @Test
    fun blankMessageFallsBackToGenericMessage() {
        assertEquals(
            "Beklenmeyen bir hata oluştu.",
            TurkishErrorMapper.mapSshError(RuntimeException("")),
        )
    }

    @Test
    fun unknownMessageIsPrefixedWithHata() {
        assertEquals(
            "Hata: something odd happened",
            TurkishErrorMapper.mapSshError(RuntimeException("something odd happened")),
        )
    }

    @Test
    fun mapAppErrorValidationPassesMessageThrough() {
        assertEquals(
            "Enter a host or IP address.",
            TurkishErrorMapper.mapAppError(AppError.Validation("Enter a host or IP address.")),
        )
    }

    @Test
    fun mapAppErrorStorageUnavailableMessage() {
        assertEquals(
            "Güvenli depolama kullanılamıyor. Lütfen tekrar deneyin.",
            TurkishErrorMapper.mapAppError(AppError.StorageUnavailable),
        )
    }

    @Test
    fun mapAppErrorNotImplementedMessage() {
        assertEquals(
            "Bu özellik henüz geliştirilme aşamasında.",
            TurkishErrorMapper.mapAppError(AppError.NotImplemented),
        )
    }

    @Test
    fun mapAppErrorUnexpectedMapsCauseMessage() {
        val error = AppError.Unexpected(
            "raw",
            RuntimeException("Read timed out"),
        )
        assertEquals(
            "Bağlantı zaman aşımına uğradı. Sunucuya ulaşılamıyor olabilir.",
            TurkishErrorMapper.mapAppError(error),
        )
    }

    @Test
    fun mapAppErrorUnexpectedWithoutCauseKeepsRawMessage() {
        assertEquals(
            "raw boom",
            TurkishErrorMapper.mapAppError(AppError.Unexpected("raw boom", null)),
        )
    }
}
