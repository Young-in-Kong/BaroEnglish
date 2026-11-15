package com.example.baroenglish

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AudioTrack(val id: String, val title: String, val full: String, val english: String)

object AudioCatalog {
    internal fun parse(text: String): List<AudioTrack> {
        val root = JSONObject(text)
        require(root.getInt("schemaVersion") == 1)
        val tracks = root.getJSONObject("tracks")
        require(tracks.length() <= 2000)
        return tracks.keys().asSequence().map { id ->
            val t = tracks.getJSONObject(id)
            val full = t.getString("full"); val english = t.getString("english")
            val title = t.getString("title")
            require(id.matches(Regex("[A-Za-z0-9_-]{11}")) && title.isNotBlank() && title.length <= 200)
            require(listOf(full, english).all { it.matches(Regex("/audio/[a-f0-9]{64}\\.mp3")) })
            AudioTrack(id, title, full, english)
        }.toList()
    }
    fun cached(context: Context): List<AudioTrack> = runCatching {
        parse(context.getSharedPreferences("original_audio_catalog", Context.MODE_PRIVATE).getString("json", "")!!)
    }.getOrDefault(emptyList())
    fun load(context: Context, done: (List<AudioTrack>?, Boolean) -> Unit) {
        val app = context.applicationContext
        Thread {
            val prefs = app.getSharedPreferences("original_audio_catalog", Context.MODE_PRIVATE)
            val cached = runCatching { parse(prefs.getString("json", "")!!) }.getOrNull()
            val fresh = runCatching {
                val conn = URL(app.getString(R.string.home_url).trimEnd('/') + "/audio-catalog.json").openConnection() as HttpURLConnection
                conn.setRequestProperty("User-Agent", "BaroEnglish/1.0")
                conn.connectTimeout = 5000; conn.readTimeout = 5000; conn.useCaches = false
                try {
                    require(conn.responseCode == 200)
                    val bytes = conn.inputStream.use { it.readBytesLimited(524288) }
                    val text = bytes.toString(Charsets.UTF_8)
                    val result = parse(text)
                    prefs.edit().putString("json", text).apply()
                    result
                } finally { conn.disconnect() }
            }.getOrNull()
            Handler(Looper.getMainLooper()).post { done(fresh ?: cached, fresh == null) }
        }.start()
    }
    private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
        while (true) { val n = read(buffer); if (n < 0) break; require(out.size() + n <= limit); out.write(buffer, 0, n) }
        return out.toByteArray()
    }
}
