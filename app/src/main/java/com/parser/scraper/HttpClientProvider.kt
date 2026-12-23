package com.parser.scraper

import com.parser.model.GlobalSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.math.pow
import kotlin.random.Random

object HttpClientProvider {
    private val baseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true).followSslRedirects(true).build()
    }
    fun getRawClient(): OkHttpClient = baseClient

    private fun clientForProxy(proxyRaw: String?): OkHttpClient {
        if (proxyRaw.isNullOrBlank()) return baseClient
        return try {
            val uri = URI(if (proxyRaw.contains("://")) proxyRaw else "http://$proxyRaw")
            val host = uri.host ?: return baseClient
            val port = if (uri.port > 0) uri.port else 8080
            val type = if (uri.scheme.equals("socks", true) || uri.scheme.equals("socks5", true)) Proxy.Type.SOCKS else Proxy.Type.HTTP
            val b = baseClient.newBuilder().proxy(Proxy(type, InetSocketAddress(host, port)))
            val ui = uri.userInfo
            if (!ui.isNullOrBlank() && ui.contains(":")) {
                val p = ui.split(":", limit = 2)
                val cred = Credentials.basic(p[0], p[1])
                b.proxyAuthenticator(object : Authenticator {
                    override fun authenticate(route: Route?, response: Response): Request? =
                        if (response.request.header("Proxy-Authorization") != null) null
                        else response.request.newBuilder().header("Proxy-Authorization", cred).build()
                })
            }
            b.build()
        } catch (_: Exception) { baseClient }
    }

    suspend fun fetchHtmlWithRetry(url: String, settings: GlobalSettings, onLog: ((String) -> Unit)? = null): String? =
        withContext(Dispatchers.IO) {
            val maxAttempts = settings.maxRetries.coerceIn(1, 6)
            val uas = settings.userAgents.ifEmpty { listOf("Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/126.0.0.0 Safari/537.36") }
            for (attempt in 1..maxAttempts) {
                val minD = settings.requestDelayMinMs.coerceAtLeast(300L)
                delay(Random.nextLong(minD, settings.requestDelayMaxMs.coerceAtLeast(minD) + 1))
                val client = clientForProxy(if (settings.proxies.isNotEmpty()) settings.proxies[Random.nextInt(settings.proxies.size)] else null)
                val req = Request.Builder().url(url).header("User-Agent", uas[Random.nextInt(uas.size)])
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "uk-UA,uk;q=0.9,ru-RU;q=0.8,en-US;q=0.6").build()
                try {
                    client.newCall(req).execute().use { resp ->
                        val code = resp.code
                        if (code in 200..299) return@withContext resp.body?.string()
                        if (code == 403 || code == 429 || code >= 500) {
                            val bo = (3000.0 * 2.0.pow(attempt - 1)).toLong() + Random.nextLong(500, 2000)
                            onLog?.invoke("HTTP $code ($attempt/$maxAttempts) $url, пауза ${bo}мс")
                            delay(bo)
                        } else { onLog?.invoke("HTTP $code $url"); return@withContext null }
                    }
                } catch (e: IOException) {
                    val bo = (2000.0 * 2.0.pow(attempt - 1)).toLong()
                    onLog?.invoke("Сетевая ошибка (${e.message}) $attempt/$maxAttempts"); delay(bo)
                }
            }
            null
        }
}
