package dev.ftune.player.importer

import dev.ftune.player.NPDownloader
import okhttp3.FormBody
import okhttp3.Request

/** Реальный HTTP для импортёра Яндекс Музыки. Вызывать только из фонового потока. */
object OkYandexHttp : YandexHttp {

    private fun base(url: String) = Request.Builder()
        .url(url)
        .header("User-Agent", "Yandex-Music-API")
        .header("X-Yandex-Music-Client", "YandexMusicAndroid/24023231")
        .header("Accept", "application/json")
        .header("Accept-Language", "ru")

    private fun execute(request: Request): String =
        NPDownloader.client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw YandexHttpException(response.code, body.take(200))
            body
        }

    override fun get(url: String): String = execute(base(url).get().build())

    override fun postForm(url: String, form: Map<String, String>): String {
        val body = FormBody.Builder().apply { form.forEach { (k, v) -> add(k, v) } }.build()
        return execute(base(url).post(body).build())
    }
}
