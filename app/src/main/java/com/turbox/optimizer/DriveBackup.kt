package com.turbox.optimizer

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Ayarları ve pil geçmişini tek bir JSON'a çevirir. API anahtarı yedeğe girmez. */
object Backup {
    private val BOOLS = listOf("effects", GuardService.HEAT, GuardService.CHARGE)

    fun create(c: Context): String {
        val p = prefs(c); val settings = JSONObject()
        for (k in BOOLS) if (p.contains(k)) settings.put(k, p.getBoolean(k, false))
        for (k in listOf("theme", "lang")) p.getString(k, null)?.let { settings.put(k, it) }
        if (p.contains("hue")) settings.put("hue", p.getInt("hue", 280))
        val samples = JSONArray()
        for (s in History.get(c).since(0)) samples.put(JSONArray().put(s.time).put(s.level).put(s.temp.toDouble()))
        return JSONObject().put("app", "turbox").put("version", 1).put("settings", settings).put("history", samples).toString()
    }

    /** Yalnızca tanınan ve geçerli değerleri uygular; geçersiz yedekte hiçbir şey değişmez. */
    fun restore(c: Context, text: String) {
        val json = JSONObject(text)
        require(json.optString("app") == "turbox" && json.optInt("version") == 1)
        val s = json.getJSONObject("settings"); val list = json.getJSONArray("history")
        val samples = (0 until list.length()).map { list.getJSONArray(it).run { Sample(getLong(0), getInt(1), getDouble(2).toFloat()) } }
        val e = prefs(c).edit()
        for (k in BOOLS) (s.opt(k) as? Boolean)?.let { e.putBoolean(k, it) }
        s.optString("theme").let { t -> if (t == Ui.CUSTOM || Ui.themes.any { it.id == t }) e.putString("theme", t) }
        s.optString("lang").let { if (it == "tr" || it == "en") e.putString("lang", it) }
        if (s.has("hue")) e.putInt("hue", s.getInt("hue").coerceIn(0, 359))
        e.commit()
        History.get(c).merge(samples)
    }
}

/** Uygulamanın Drive'daki gizli klasörünü (appDataFolder) kullanır; kullanıcının diğer dosyalarını göremez. */
class DriveBackup(private val token: String, private val base: String = "https://www.googleapis.com", private val auth: String = "https://oauth2.googleapis.com") {
    class Info(val id: String, val modified: String)
    private val headers get() = mapOf("Authorization" to "Bearer $token")

    fun email(): String = JSONObject(Http.call("GET", "$base/drive/v3/about?fields=user(emailAddress)", headers)).getJSONObject("user").getString("emailAddress")

    fun find(): Info? {
        val q = java.net.URLEncoder.encode("name = '$NAME'", "UTF-8")
        val files = JSONObject(Http.call("GET", "$base/drive/v3/files?spaces=appDataFolder&orderBy=modifiedTime%20desc&pageSize=1&fields=files(id,modifiedTime)&q=$q", headers)).getJSONArray("files")
        return files.optJSONObject(0)?.let { Info(it.getString("id"), it.getString("modifiedTime")) }
    }

    fun upload(content: String) {
        val old = find()
        if (old != null) { Http.call("PATCH", "$base/upload/drive/v3/files/${old.id}?uploadType=media", headers, content.toByteArray()); return }
        val mark = "turbox" + java.util.UUID.randomUUID()
        val meta = JSONObject().put("name", NAME).put("parents", JSONArray().put("appDataFolder"))
        val head = "Content-Type: application/json; charset=UTF-8"
        val body = "--$mark\r\n$head\r\n\r\n$meta\r\n--$mark\r\n$head\r\n\r\n$content\r\n--$mark--\r\n"
        Http.call("POST", "$base/upload/drive/v3/files?uploadType=multipart", headers, body.toByteArray(), "multipart/related; boundary=$mark")
    }

    fun download(id: String) = Http.call("GET", "$base/drive/v3/files/$id?alt=media", headers)
    fun delete(id: String) { Http.call("DELETE", "$base/drive/v3/files/$id", headers) }
    fun revoke() { Http.call("POST", "$auth/revoke", emptyMap(), "token=${java.net.URLEncoder.encode(token, "UTF-8")}".toByteArray(), "application/x-www-form-urlencoded") }

    companion object { const val NAME = "turbox-yedek.json"; const val SCOPE = "https://www.googleapis.com/auth/drive.appdata" }
}
