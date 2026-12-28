package com.rohan.calmports.read

import android.content.Context
import com.rohan.calmports.vault.Vault
import com.rohan.calmports.vault.VaultLogic
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A page as it was found: [url] is where it really is, after any short address was followed. */
data class Fetched(val url: String, val text: String)

/**
 * Finds out what saved links are: their real address, title, who made them and a line about them, and the text of articles.
 * Asks as "calm-ports", with no account or cookies. A site that only answers people who are signed in is left alone after three days.
 */
class LinkTitles(context: Context, private val vault: Vault, private val get: (String) -> Fetched? = ::fetch) {
    private val tries = context.getSharedPreferences("calm_links_read", Context.MODE_PRIVATE)

    private class Found(val url: String, val title: String, val who: String, val about: String, val page: Article?)

    /**
     * Reads links that have not been read yet, up to [limit] a visit, saying so after each with [each].
     * Each address is tried on three different days, then left alone. True when anything was learned.
     */
    fun fill(links: List<SavedLink>, today: String, limit: Int = 15, each: () -> Unit = {}): Boolean = synchronized(lane) {
        var found = false
        val kept = vault.savedPages()
        links.filter { (!it.named || it.shared && it.about.isEmpty() && it.notes.isEmpty() || it.group == LinkGroup.Article && Links.key(it.url) !in kept) && mayTry(it.url, today) }
            .take(limit).forEach { link ->
                val f = runCatching { look(link.url) }.getOrNull()
                val title = f?.title.orEmpty()
                if (f == null || title.isBlank() && (!link.named || f.about.isBlank())) { tried(link.url, today); return@forEach }
                val group = link.chosen ?: Links.guess("${link.words} $title ${f.about}", f.url)
                if (f.page?.readable == true && group == LinkGroup.Article) vault.savePage(f.url, f.page)
                // A name you can already read is kept; only a bare address gets the page's own.
                if (vault.describeLink(link, f.url, title.takeIf { !link.named }, f.who, f.about)) { found = true; done(link.url); done(f.url); each() } else tried(link.url, today)
            }
        found
    }

    /** True when a link has no name yet and there is no point waiting for one. */
    fun gaveUp(url: String) = (tries.getString(key(url), null)?.substringBefore('|')?.toIntOrNull() ?: 0) >= 1

    private fun look(address: String): Found? {
        val card = card(address)
        if (card != null) return get(card)?.let { said(address, it.text) }
        val got = get(address) ?: return null
        // A short address often leads to a video or post, which has a better card than its page.
        card(got.url)?.let { c -> get(c)?.let { return said(got.url, it.text) } }
        val face = Links.face(Links.titleIn(got.text))
        val page = if (Links.page(got.url)) ArticleText.read(got.text, got.url) else null
        // The short address itself never counts as the page.
        if (Links.short(got.url) || Links.host(got.url) == "google.com") return null
        return Found(got.url, face.title, face.who, if (face.title.isEmpty() && face.who.isEmpty() && Links.closed(got.url)) "" else Links.aboutIn(got.text), page)
    }

    private fun said(url: String, json: String): Found {
        val o = JSONObject(json)
        return Found(url, o.optString("title").trim(), o.optString("author_name").trim(), "", null)
    }

    /** The small card a video site offers for its own links. */
    private fun card(url: String): String? {
        val h = Links.host(url)
        val q = URLEncoder.encode(url, "UTF-8")
        return when {
            h.endsWith("tiktok.com") && "/video/" in url -> "https://www.tiktok.com/oembed?url=$q"
            h == "youtube.com" || h.endsWith(".youtube.com") || h == "youtu.be" -> "https://www.youtube.com/oembed?format=json&url=$q"
            else -> null
        }
    }

    /** The words of a link: the saved copy, else the page itself (saved for next time), else what Satchel wrote about the post. */
    fun reading(link: SavedLink): Reading? {
        vault.savedPage(link.url)?.let { return it }
        if (link.notes.isNotBlank()) return Reading(link.name, Links.host(link.url), link.notes)
        val page = article(link.url)?.takeIf { it.readable } ?: return null
        vault.savePage(link.url, page)
        return VaultLogic.reading(VaultLogic.savedPageNote(link.url, page).second)
    }

    private fun article(url: String): Article? =
        if (!Links.page(url)) null else runCatching { get(url) }.getOrNull()?.let { ArticleText.read(it.text, it.url) }

    private fun key(url: String) = Links.key(url).hashCode().toString()

    private fun mayTry(url: String, today: String): Boolean {
        val (n, day) = tries.getString(key(url), null)?.split('|') ?: return true
        return day != NEVER && n.toInt() < 3 && day != today
    }

    private fun tried(url: String, today: String) {
        val n = tries.getString(key(url), null)?.substringBefore('|')?.toIntOrNull() ?: 0
        tries.edit().putString(key(url), "${n + 1}|$today").apply()
    }

    /** Learned, so not asked again. */
    private fun done(url: String) = tries.edit().putString(key(url), "0|$NEVER").apply()

    companion object {
        /** One reader at a time, so the screen and the background never ask for the same page twice. */
        private val lane = Any()
        private const val NEVER = "never"
        private const val MOST = 3_000_000

        fun fetch(address: String): Fetched? {
            val url = address.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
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
                    val named = Regex("charset=[\"']?([\\w-]+)", RegexOption.IGNORE_CASE).find(type)?.groupValues?.get(1)
                    Fetched(conn.url.toString(), out.toString(named?.takeIf { runCatching { java.nio.charset.Charset.isSupported(it) }.getOrDefault(false) } ?: "UTF-8"))
                }
            } finally {
                conn.disconnect()
            }
        }
    }
}
