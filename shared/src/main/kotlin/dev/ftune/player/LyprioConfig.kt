package dev.ftune.player

/**
 * Доступ к Lyprio. Это закрытый сервис: адрес и ключ подписи выдаёт его владелец.
 * Пока оба поля пустые, Lyprio не опрашивается. Не выкладывайте заполненный ключ в публичный репозиторий.
 */
object LyprioConfig {
    /** Например "https://example.org", без пути. */
    const val BASE_URL = ""
    /** 32 байта в Base64. */
    const val HMAC_KEY = ""
}
