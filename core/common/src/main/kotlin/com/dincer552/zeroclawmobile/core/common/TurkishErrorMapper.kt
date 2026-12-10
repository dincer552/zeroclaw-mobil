package com.dincer552.zeroclawmobile.core.common

/**
 * Maps low-level failures to clear Turkish user-facing messages.
 * Matches SSH exception subtypes by class simple name so core:common does not
 * depend on core:ssh (core:ssh already depends on core:common). Never includes
 * secrets, passwords, or key material in the output.
 */
object TurkishErrorMapper {
    fun mapSshError(error: Throwable?): String = mapException(error)

    fun mapAppError(error: AppError): String = when (error) {
        is AppError.Validation -> error.message
        is AppError.StorageUnavailable -> "Güvenli depolama kullanılamıyor. Lütfen tekrar deneyin."
        is AppError.NotImplemented -> "Bu özellik henüz geliştirilme aşamasında."
        is AppError.Unexpected -> mapException(error.cause).let { msg ->
            if (msg == "Beklenmeyen bir hata oluştu.") error.message else msg
        }
    }

    private fun mapException(e: Throwable?): String {
        if (e == null) return "Beklenmeyen bir hata oluştu."
        return when (e.javaClass.simpleName) {
            "HostKeyMismatch" ->
                "Host key değişmiş olabilir. Bu bir MITM (ortadaki adam) saldırısı olabilir; bağlantı reddedildi."
            "HostKeyNotTrusted" -> "Host key doğrulanmadı."
            "AuthenticationFailed" ->
                "Kullanıcı adı veya parola hatalı ya da özel anahtar reddedildi."
            "ConnectionFailed" ->
                "Sunucuya ulaşılamıyor. Host ve SSH portunu kontrol edin."
            "InvalidKeyFormat" ->
                "Desteklenmeyen anahtar biçimi. PEM veya OpenSSH özel anahtarı seçin."
            "Timeout" -> "Bağlantı zaman aşımına uğradı. Sunucuya ulaşılamıyor olabilir."
            "NotConnected" -> "SSH bağlantısı yok."
            else -> mapByMessage(e.message ?: "")
        }
    }

    private fun mapByMessage(msg: String): String = when {
        msg.contains("mismatch", ignoreCase = true) ->
            "Host key değişmiş olabilir. Bu bir MITM saldırısı olabilir; bağlantı reddedildi."
        msg.contains("timeout", ignoreCase = true) || msg.contains("timed out", ignoreCase = true) ->
            "Bağlantı zaman aşımına uğradı. Sunucuya ulaşılamıyor olabilir."
        msg.contains("unknownhost", ignoreCase = true) ||
            msg.contains("unknown host", ignoreCase = true) ||
            msg.contains("name or service not known", ignoreCase = true) ->
            "Sunucu bulunamadı. Host adını veya IP adresini kontrol edin."
        msg.contains("connection refused", ignoreCase = true) ->
            "SSH portuna bağlantı kurulamadı (bağlantı reddedildi). Servis çalışıyor mu ve port doğru mu kontrol edin."
        msg.contains("permission denied", ignoreCase = true) ||
            msg.contains("authentication", ignoreCase = true) ->
            "Kullanıcı adı veya parola hatalı."
        msg.contains("No route to host", ignoreCase = true) ->
            "Sunucuya giden yol yok. Ağ bağlantısını kontrol edin."
        msg.contains("Unsupported") || msg.contains("unsupported") ||
            msg.contains("format", ignoreCase = true) ->
            "Desteklenmeyen anahtar biçimi. PEM veya OpenSSH özel anahtarı seçin."
        msg.isBlank() -> "Beklenmeyen bir hata oluştu."
        else -> "Hata: ${msg.take(200)}"
    }
}
