package dev.ftune.player

import okhttp3.ConnectionSpec
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.TlsVersion
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * Только IPv4, если он есть; IPv6 нужен лишь сетям без IPv4. Многие VPN не пропускают IPv6: запрос
 * зависал до таймаута (30 с), и скачивание или поиск выглядели как «не ответил».
 */
object Ipv4FirstDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val all = Dns.SYSTEM.lookup(hostname)
        val v4 = all.filterIsInstance<Inet4Address>()
        return v4.ifEmpty { all }
    }
}

/**
 * Запасной клиент: TLS 1.2 и HTTP/1.1. Нужен там, где провайдер или VPN сбрасывает соединение
 * на TLS-рукопожатии именно у этой программы (с curl и браузером всё работает, с Java нет).
 */
fun compatClient(base: OkHttpClient): OkHttpClient = base.newBuilder()
    .protocols(listOf(Protocol.HTTP_1_1))
    .connectionSpecs(
        listOf(
            ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS).tlsVersions(TlsVersion.TLS_1_2).build(),
            ConnectionSpec.CLEARTEXT
        )
    )
    .connectTimeout(15, TimeUnit.SECONDS)
    .build()

/** Если соединение не удалось, один раз повторяет запрос через запасной клиент. */
class CompatFallbackInterceptor(private val fallback: Lazy<OkHttpClient>) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        try {
            return chain.proceed(request)
        } catch (e: IOException) {
            if (chain.call().isCanceled() || request.body?.isOneShot() == true) throw e
            AppLog.error("Connection to ${request.url.host} failed, retrying with TLS 1.2 / HTTP 1.1", e)
            try {
                return fallback.value.newCall(request).execute()
            } catch (e2: IOException) {
                e2.addSuppressed(e)
                throw e2
            }
        }
    }
}
