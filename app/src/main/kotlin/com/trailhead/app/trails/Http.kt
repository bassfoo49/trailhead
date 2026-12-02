package com.trailhead.app.trails

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** The server answered, but not with success. [code] 429 and 5xx usually mean "busy, try later". */
class HttpStatusException(val code: Int) : IOException("HTTP $code")

/**
 * Small HTTP helper. Requests can be cancelled mid-flight: cancelling the coroutine closes the connection,
 * so a Cancel button works at once instead of after the server finally answers.
 */
object Http {
    const val USER_AGENT = "Trailhead-Android/0.1 (personal hiking app)"
    private const val MAX_BYTES = 20 * 1024 * 1024

    suspend fun get(url: String, readTimeoutMs: Int = 20_000): String = request(url, null, readTimeoutMs)

    suspend fun postForm(url: String, field: String, value: String, readTimeoutMs: Int = 45_000): String =
        request(url, field to value, readTimeoutMs)

    private suspend fun request(url: String, form: Pair<String, String>?, readTimeoutMs: Int): String =
        withContext(Dispatchers.IO) {
            val connection = URL(url).openConnection() as HttpURLConnection
            val closeOnCancel = coroutineContext.job.invokeOnCompletion { cause ->
                if (cause is CancellationException) connection.disconnect()
            }
            try {
                connection.connectTimeout = 10_000
                connection.readTimeout = readTimeoutMs
                connection.setRequestProperty("User-Agent", USER_AGENT)
                if (form != null) {
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
                    val body = URLEncoder.encode(form.first, "UTF-8") + "=" + URLEncoder.encode(form.second, "UTF-8")
                    connection.outputStream.use { it.write(body.toByteArray()) }
                }
                val code = connection.responseCode
                if (code != HttpURLConnection.HTTP_OK) throw HttpStatusException(code)
                connection.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(32 * 1024)
                    var total = 0
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) throw IOException("Response too large")
                        out.write(buffer, 0, n)
                    }
                    out.toString(Charsets.UTF_8.name())
                }
            } finally {
                closeOnCancel.dispose()
                connection.disconnect()
            }
        }
}
