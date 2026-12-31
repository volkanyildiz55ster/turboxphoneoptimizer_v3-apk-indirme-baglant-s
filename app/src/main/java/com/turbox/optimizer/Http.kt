package com.turbox.optimizer

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

class HttpError(val code: Int, message: String) : IOException(message)

object Http {
    /** Hata mesajları anahtar veya belirteç içermez; bunlar yalnızca başlıkta gönderilir. */
    fun call(method: String, url: String, headers: Map<String, String>, body: ByteArray? = null, type: String = "application/json; charset=utf-8", readTimeout: Int = 20_000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = readTimeout; c.useCaches = false; c.instanceFollowRedirects = false
            // HttpURLConnection PATCH desteklemeyebilir; Google API'leri bu başlığı kabul eder
            c.requestMethod = if (method == "PATCH") "POST" else method
            if (method == "PATCH") c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", type); c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            if (code !in 200..299) throw HttpError(code, try { JSONObject(text).getJSONObject("error").getString("message") } catch (_: Exception) { "HTTP $code" })
            return text
        } finally { c.disconnect() }
    }
}
