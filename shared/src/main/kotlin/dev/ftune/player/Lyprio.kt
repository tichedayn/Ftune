package dev.ftune.player

import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/** Один вариант текста: format — "lrc", "ttml" или "plain". */
data class LyprioText(val format: String, val lyrics: String, val source: String)

/** Сколько всего ждать, пока сервис соберёт текст (ответ 202). */
private const val LYPRIO_WAIT_MS = 15_000L

// java.util.Base64 появился только в Android 8, а приложение поддерживает Android 7
internal fun decodeBase64(text: String): ByteArray {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    val out = java.io.ByteArrayOutputStream()
    var buffer = 0
    var bits = 0
    for (c in text) {
        val value = alphabet.indexOf(c)
        if (value < 0) continue
        buffer = ((buffer shl 6) or value) and 0xFFFFFF
        bits += 6
        if (bits >= 8) {
            bits -= 8
            out.write((buffer shr bits) and 0xFF)
        }
    }
    return out.toByteArray()
}

internal fun lyprioSignature(key: ByteArray, timestamp: String, body: String): String {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(key, "HmacSHA256"))
    return mac.doFinal("$timestamp\n$body".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}

/** Пословные и построчные тексты из Lyprio. Пусто, если сервис не настроен или текста нет. */
fun lyprioSearch(title: String, artist: String, durationSec: Long, videoId: String): List<LyprioText> {
    val base = LyprioConfig.BASE_URL.trimEnd('/')
    // только HTTPS: запрос подписан ключом и не должен идти открытым текстом
    if (!base.startsWith("https://") || LyprioConfig.HMAC_KEY.isBlank()) return emptyList()
    val key = decodeBase64(LyprioConfig.HMAC_KEY)
    check(key.size == 32) { "Lyprio key must be 32 bytes" }

    val request = JSONObject().put("title", title).put("artist", artist)
    if (durationSec > 0) request.put("duration", durationSec)
    if (videoId.isNotBlank()) request.put("videoId", videoId)

    val deadline = System.currentTimeMillis() + LYPRIO_WAIT_MS
    var found = emptyList<LyprioText>()
    // сначала быстрые источники, и только если там пусто — все
    for (allSources in listOf(false, true)) {
        val body = request.put("allSources", allSources).toString()
        while (true) {
            val time = (System.currentTimeMillis() / 1000).toString()
            val connection = URL("$base/v2/lyrics/search").openConnection() as HttpURLConnection
            val code: Int
            val answer: String
            try {
                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                connection.instanceFollowRedirects = false
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("X-Lyprio-Timestamp", time)
                connection.setRequestProperty("X-Lyprio-Signature", lyprioSignature(key, time, body))
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                code = connection.responseCode
                val stream = if (code < 400) connection.inputStream else connection.errorStream
                answer = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            } finally {
                connection.disconnect()
            }
            if (code == 404 && answer.contains("not_found")) break
            check(code == 200 || code == 202 || code == 429 || code == 503) { "Lyprio: HTTP $code" }
            val json = JSONObject(answer)
            val results = json.optJSONArray("results")
            if (code == 200 && results != null) {
                found = (0 until results.length()).map { results.getJSONObject(it) }.map {
                    LyprioText(it.optString("format").lowercase(), it.optString("lyrics"), it.optString("subprovider"))
                }.filter { it.lyrics.isNotBlank() }
            }
            if (json.optBoolean("complete")) break
            val pause = json.optLong("retryAfterMs", 2000L).coerceIn(500L, 10_000L)
            if (System.currentTimeMillis() + pause > deadline) return found
            Thread.sleep(pause)
        }
        if (found.isNotEmpty()) break
    }
    return found
}
