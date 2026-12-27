package com.rohan.calmports.read

import android.content.Context
import com.rohan.calmports.vault.Vault
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Gives links that were saved as a bare address their page's title. Asks as "calm-ports", with no account or cookies.
 * Instagram, Facebook and Threads are not asked: their posts are shown in their own embed instead.
 */
class LinkTitles(context: Context, private val vault: Vault, private val get: (String) -> String? = ::fetch) {
    private val tries = context.getSharedPreferences("calm_links", Context.MODE_PRIVATE)

    /** Fills in up to [limit] titles. Returns true when any was found. Each address is tried on three different days, then left alone. */
    fun fill(links: List<SavedLink>, today: String, limit: Int = 15): Boolean {
        var found = false
        links.filter { !it.named && !Links.closed(it.url) && mayTry(it.url, today) }.take(limit).forEach { link ->
            val title = runCatching { title(link.url) }.getOrNull().orEmpty()
            if (title.isNotBlank() && vault.markLink(link, link.mark.ifEmpty { null }, title)) found = true else tried(link.url, today)
        }
        return found
    }

    private fun title(url: String): String {
        val h = Links.host(url)
        val q = URLEncoder.encode(url, "UTF-8")
        val card = when {
            h.endsWith("tiktok.com") -> "https://www.tiktok.com/oembed?url=$q"
            h.endsWith("youtube.com") || h == "youtu.be" -> "https://www.youtube.com/oembed?format=json&url=$q"
            else -> return Links.titleIn(get(url).orEmpty())
        }
        return JSONObject(get(card) ?: return "").optString("title")
    }

    private fun key(url: String) = Links.key(url).hashCode().toString()

    private fun mayTry(url: String, today: String): Boolean {
        val (n, day) = tries.getString(key(url), null)?.split('|') ?: return true
        return n.toInt() < 3 && day != today
    }

    private fun tried(url: String, today: String) {
        val n = tries.getString(key(url), null)?.substringBefore('|')?.toIntOrNull() ?: 0
        tries.edit().putString(key(url), "${n + 1}|$today").apply()
    }

    companion object {
        private const val MOST = 300_000

        fun fetch(url: String): String? {
            if (!url.startsWith("https://", ignoreCase = true)) return null
            val conn = URL(url).openConnection() as HttpURLConnection
            return try {
                conn.connectTimeout = 6_000
                conn.readTimeout = 6_000
                conn.setRequestProperty("User-Agent", "calm-ports")
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
                val type = conn.contentType.orEmpty()
                if (!type.contains("html") && !type.contains("json")) return null
                conn.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16_384)
                    while (out.size() < MOST) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n) }
                    out.toString("UTF-8")
                }
            } finally {
                conn.disconnect()
            }
        }
    }
}
