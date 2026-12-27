package com.rohan.calmports.read

/** Where a saved link belongs. [tag] is what is written in the vault; Kula offers Recipes for a card labelled `recipe`. */
enum class LinkGroup(val tag: String, val label: String) {
    Recipe("recipe", "Recipes"),
    Place("place", "Places"),
    Study("study", "Study"),
    Idea("idea", "Ideas"),
    Liked("liked", "Just liked");

    companion object {
        fun of(tag: String) = entries.firstOrNull { it.tag == tag }
    }
}

/** One link, wherever it was saved: on the To read list, on Kula Inbox cards, or both. */
data class SavedLink(
    val url: String,
    val title: String,
    /** Everything known about it in words, for guessing its group. */
    val words: String,
    val mark: String = "",
    val added: String = "",
    val entry: ReadEntry? = null,
    /** Kula Inbox cards holding the same link. */
    val cards: List<String> = emptyList(),
) {
    val chosen: LinkGroup? get() = LinkGroup.of(mark)
    val group: LinkGroup? get() = chosen ?: Links.guess(words)
    val named: Boolean get() = !Links.isBare(title, url)
    val name: String get() = if (named) title else Links.plainName(url)
}

/** Everything about links that needs no phone: what they are called, what they are about, how to show them. */
object Links {
    /** Marks a link the user has finished with. Nothing is deleted. */
    const val LET_GO = "let-go"
    val marks: List<String> = LinkGroup.entries.map { it.tag } + LET_GO

    private val I = RegexOption.IGNORE_CASE
    private val HOST = Regex("^https?://([^/?#:]+)", I)
    private val INSTAGRAM = Regex("^https?://(?:www\\.|m\\.)?instagram\\.com/(?:[\\w.]+/)?(p|reel|reels|tv)/([\\w-]+)", I)
    private val YOUTUBE = Regex("^https?://(?:(?:www\\.|m\\.)?youtube\\.com/(?:watch\\?(?:[^#\\s]*&)?v=|shorts/|live/)|youtu\\.be/)([\\w-]{6,})", I)
    private val TIKTOK = Regex("^https?://(?:www\\.|m\\.)?tiktok\\.com/@[\\w.-]+/video/(\\d+)", I)

    fun host(url: String) = HOST.find(url)?.groupValues?.get(1)?.lowercase()?.removePrefix("www.").orEmpty()

    /** The same post shared twice carries different tracking codes; this is the same for both. */
    fun key(url: String): String {
        INSTAGRAM.find(url)?.let { return "instagram:" + it.groupValues[2] }
        YOUTUBE.find(url)?.let { return "youtube:" + it.groupValues[1] }
        TIKTOK.find(url)?.let { return "tiktok:" + it.groupValues[1] }
        return url.trimEnd('/')
    }

    /** True when the "title" is only the address again. */
    fun isBare(title: String, url: String): Boolean {
        fun flat(s: String) = s.replace("%28", "(").replace("%29", ")").replace(Regex("^https?://(www\\.)?", I), "").trimEnd('/', '…', '.')
        val t = flat(title.trim())
        return t.isEmpty() || flat(url).startsWith(t, ignoreCase = true)
    }

    fun plainName(url: String): String {
        INSTAGRAM.find(url)?.let { return if (it.groupValues[1].lowercase() == "p") "Instagram post" else "Instagram reel" }
        val h = host(url)
        return when {
            h.endsWith("instagram.com") -> "Instagram link"
            h.endsWith("tiktok.com") -> "TikTok video"
            h.endsWith("youtube.com") || h == "youtu.be" -> "YouTube video"
            h.isEmpty() -> "Link"
            else -> "Page on $h"
        }
    }

    private val RECIPE = Regex("\\b(recipes?|ingredients?|tbsp|tsp|tablespoons?|teaspoons?|preheat|marinade|marinate|air ?fryer|cook(ing)? (this|dinner)|meal prep|biryani|curry)\\b", I)
    private val PLACE = Regex("\\b(restaurants?|cafes?|coffee shops?|bakery|itinerary|places? to (eat|go|visit|stay)|things to do|hidden gems?|must visit|rooftop|hotels?|travel guide)\\b|📍", I)
    private val STUDY = Regex("\\b(usmle|comlex|level [12]|step [12]|boards|anki|pathoma|sketchy|first aid|osmosis|pathophys\\w*|pharmacology|anatomy|physiology|clinical|diagnos[ei]s|differential|med ?school|medical student|omm|rounds)\\b", I)

    /** Only when the words point one way. Two answers is no answer: the user is asked instead. */
    fun guess(words: String): LinkGroup? = listOfNotNull(
        LinkGroup.Recipe.takeIf { RECIPE.containsMatchIn(words) },
        LinkGroup.Place.takeIf { PLACE.containsMatchIn(words) },
        LinkGroup.Study.takeIf { STUDY.containsMatchIn(words) },
    ).singleOrNull()

    /** The same post on the list and on Inbox cards becomes one link. A choice made on either counts. */
    fun merge(list: List<ReadEntry>, cards: List<SavedLink>): List<SavedLink> {
        val out = LinkedHashMap<String, SavedLink>()
        val gone = list.filter { it.done && it.url.isNotEmpty() }.map { key(it.url) }.toSet()
        for (e in list) if (!e.done && e.url.isNotEmpty()) {
            out[key(e.url)] = SavedLink(e.url, e.title, if (isBare(e.title, e.url)) "" else e.title, e.mark, e.added, e)
        }
        for (c in cards) {
            val k = key(c.url)
            val had = out[k]
            if (had == null && k in gone) continue
            out[k] = had?.copy(
                title = if (had.named) had.title else c.title,
                words = "${had.words} ${c.words}".trim(),
                mark = had.mark.ifEmpty { c.mark },
                added = had.added.ifEmpty { c.added },
                cards = had.cards + c.cards,
            ) ?: c
        }
        return out.values.filter { it.mark != LET_GO }.sortedByDescending { it.added }
    }

    /** Sites that only show a post through their own player: their titles are not read, the post is shown instead. */
    fun closed(url: String) = host(url).let { h -> listOf("instagram.com", "facebook.com", "fb.watch", "threads.net", "threads.com").any { h == it || h.endsWith(".$it") } }

    /** The site's own embed, or null when it has none for this link. Only characters matched above reach the page. */
    fun embed(url: String): String? {
        INSTAGRAM.find(url)?.let {
            val kind = if (it.groupValues[1].lowercase() == "p") "p" else "reel"
            val post = "https://www.instagram.com/$kind/${it.groupValues[2]}/"
            return page(
                "<blockquote class=\"instagram-media\" data-instgrm-captioned data-instgrm-permalink=\"$post\" data-instgrm-version=\"14\" style=\"width:100%;margin:0\">" +
                    "<a href=\"$post\">Loading from Instagram</a></blockquote><script async src=\"https://www.instagram.com/embed.js\"></script>",
            )
        }
        YOUTUBE.find(url)?.let { return page(frame("https://www.youtube.com/embed/${it.groupValues[1]}", "56vw")) }
        TIKTOK.find(url)?.let { return page(frame("https://www.tiktok.com/embed/v2/${it.groupValues[1]}", "100vh")) }
        return null
    }

    private fun frame(src: String, height: String) = "<iframe src=\"$src\" style=\"border:0;width:100%;height:$height\" allowfullscreen></iframe>"

    private fun page(body: String) =
        "<!doctype html><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>body{margin:0;background:#000;color:#aaa;font:16px sans-serif}a{color:#aaa}</style>$body"

    private val OG = Regex("<meta\\b[^>]*\\b(?:property|name)\\s*=\\s*[\"']og:title[\"'][^>]*>", I)
    private val CONTENT = Regex("\\bcontent\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", I)
    private val TITLE = Regex("<title[^>]*>([^<]+)</title>", I)

    /** A page's title from its HTML, or "" when it has none worth showing. */
    fun titleIn(html: String): String {
        val og = OG.find(html)?.value?.let { CONTENT.find(it) }?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
        val t = unescape(og?.takeIf { it.isNotBlank() } ?: TITLE.find(html)?.groupValues?.get(1).orEmpty()).replace(Regex("\\s+"), " ").trim()
        return if (Regex("^(just a moment.*|access denied.*|attention required.*|log ?in|sign ?in|error|404.*|403.*|page not found.*)$", I).matches(t)) "" else t.take(160)
    }

    private fun unescape(s: String) = Regex("&(#x[0-9a-f]{1,6}|#[0-9]{1,7}|amp|lt|gt|quot|apos|nbsp);", I).replace(s) { m ->
        val e = m.groupValues[1].lowercase()
        when (e) {
            "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"; "nbsp" -> " "
            else -> {
                val code = if (e.startsWith("#x")) e.drop(2).toInt(16) else e.drop(1).toInt()
                if (Character.isValidCodePoint(code)) String(Character.toChars(code)) else ""
            }
        }
    }
}
