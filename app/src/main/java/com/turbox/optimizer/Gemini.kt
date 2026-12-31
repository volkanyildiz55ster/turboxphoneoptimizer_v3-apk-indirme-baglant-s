package com.turbox.optimizer

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Kullanıcının API anahtarını, Android Keystore'da duran bir anahtarla şifreleyerek saklar. */
object SecretStore {
    internal var keySource: () -> SecretKey = {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("turbox_secret", null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("turbox_secret", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    private fun file(c: Context) = c.getSharedPreferences("secret", Context.MODE_PRIVATE)

    fun save(c: Context, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, keySource()) }
        val data = cipher.doFinal(value.toByteArray())
        file(c).edit().putString("gemini", Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(data, Base64.NO_WRAP)).apply()
    }

    fun load(c: Context): String? {
        val (iv, data) = file(c).getString("gemini", null)?.split(":")?.map { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, keySource(), GCMParameterSpec(128, iv)) }.doFinal(data).toString(Charsets.UTF_8)
        } catch (_: Exception) { clear(c); null }
    }

    fun has(c: Context) = file(c).contains("gemini")
    fun clear(c: Context) = file(c).edit().clear().apply()
}

class Turn(val fromUser: Boolean, val text: String)

class Gemini(private val key: String, private val base: String = "https://generativelanguage.googleapis.com") {
    private val headers get() = mapOf("x-goog-api-key" to key)

    /** Anahtarı doğrular ve kullanılabilir güncel Flash modelini seçer. */
    fun pickModel(): String {
        val names = mutableListOf<String>(); var page = ""
        do {
            val json = JSONObject(Http.call("GET", "$base/v1beta/models?pageSize=1000" + if (page.isEmpty()) "" else "&pageToken=" + java.net.URLEncoder.encode(page, "UTF-8"), headers))
            val list = json.optJSONArray("models") ?: JSONArray()
            for (i in 0 until list.length()) {
                val m = list.getJSONObject(i); val methods = m.optJSONArray("supportedGenerationMethods")?.toString() ?: ""
                if ("generateContent" in methods) names.add(m.getString("name"))
            }
            page = json.optString("nextPageToken")
        } while (page.isNotEmpty())
        return choose(names) ?: throw HttpError(404, "Gemini Flash")
    }

    fun ask(model: String, system: String, turns: List<Turn>): String? {
        val contents = JSONArray()
        for (t in turns) contents.put(JSONObject().put("role", if (t.fromUser) "user" else "model").put("parts", JSONArray().put(JSONObject().put("text", t.text))))
        val body = JSONObject().put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system)))).put("contents", contents)
        val json = JSONObject(Http.call("POST", "$base/v1beta/$model:generateContent", headers, body.toString().toByteArray(), readTimeout = 60_000))
        val parts = json.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return null
        return (0 until parts.length()).map { parts.getJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }.trim().ifEmpty { null }
    }

    companion object {
        private val STABLE = Regex("models/gemini-(\\d+)(?:\\.(\\d+))?-flash")
        fun choose(names: List<String>): String? = names.find { it == "models/gemini-flash-latest" }
            ?: names.mapNotNull { n -> STABLE.matchEntire(n)?.let { n to it.groupValues[1].toInt() * 1000 + (it.groupValues[2].toIntOrNull() ?: 0) } }.maxByOrNull { it.second }?.first

        /** Gemini'ye gönderilen telefon bilgileri. Dosya, uygulama listesi ve hesap bilgisi içermez. */
        fun facts(c: Context, r: Reading): String {
            val day = History.get(c).since(System.currentTimeMillis() - History.DAY)
            fun gb(b: Long) = String.format(java.util.Locale.US, "%.1f GB", b / 1073741824.0)
            return "Model: ${Build.MANUFACTURER} ${Build.MODEL}; Android ${Build.VERSION.RELEASE}; free RAM ${gb(r.freeRam)} of ${gb(r.totalRam)}; free storage ${gb(r.freeDisk)} of ${gb(r.totalDisk)}; " +
                "battery ${r.level}%, ${r.temp} C, charging: ${r.charging}" + if (day.isEmpty()) "" else "; battery temperature last 24 h: average %.1f C, peak %.1f C".format(java.util.Locale.US, day.map { it.temp }.average(), day.maxOf { it.temp })
        }

        fun system(facts: String, language: String) = "You are the help assistant inside TurboX, an Android app that measures phone status. Answer in $language, in plain text without Markdown, in at most 120 words. " +
            "Base claims about this phone only on the readings below and say when they are not enough. Android apps cannot clear other apps' RAM or cache, so never claim TurboX did or can. " +
            "Do not recommend 'cleaner' or 'booster' apps. If the battery is swollen, smoking or very hot, tell the user to stop using it and contact service.\nReadings: $facts"
    }
}
