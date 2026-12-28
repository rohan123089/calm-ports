package com.rohan.calmports.read

/** Where a saved link belongs. [tag] is what is written in the vault; Kula offers Recipes for a card labelled `recipe`. */
enum class LinkGroup(val tag: String, val label: String) {
    Recipe("recipe", "Recipes"),
    Place("place", "Places"),
    Article("article", "Articles"),
    Study("study", "Study"),
    Idea("idea", "Ideas"),
    Liked("liked", "Just liked");

    companion object {
        /** Satchel labels a post it read `places`; that is the same group. */
        fun of(tag: String) = entries.firstOrNull { it.tag == if (tag == "places") "place" else tag }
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
    /** What Satchel already wrote on the Inbox card about it: caption, recipe, places. */
    val notes: String = "",
    /** A line on what it is, from the page itself. */
    val about: String = "",
    /** False for words that only mention a link: those stay as they were written. */
    val shared: Boolean = true,
) {
    val chosen: LinkGroup? get() = LinkGroup.of(mark)
    val group: LinkGroup? get() = chosen ?: Links.guess(words, url)
    val named: Boolean get() = !Links.isBare(title, url)
    val name: String get() = if (named) title else Links.slugName(url).ifEmpty { Links.plainName(url) }
}

/** Everything about links that needs no phone: what they are called, what they are about, how to show them. */
object Links {
    /** Marks a link the user has finished with. Nothing is deleted. */
    const val LET_GO = "let-go"
    val marks: List<String> = LinkGroup.entries.map { it.tag } + "places" + LET_GO

    private val I = RegexOption.IGNORE_CASE
    private val HOST = Regex("^https?://([^/?#:]+)", I)
    private val INSTAGRAM = Regex("^https?://(?:www\\.|m\\.)?instagram\\.com/(?:[\\w.]+/)?(p|reel|reels|tv)/([\\w-]+)", I)
    private val YOUTUBE = Regex("^https?://(?:(?:www\\.|m\\.)?youtube\\.com/(?:watch\\?(?:[^#\\s]*&)?v=|shorts/|live/)|youtu\\.be/)([\\w-]{6,})", I)
    private val TIKTOK = Regex("^https?://(?:www\\.|m\\.)?tiktok\\.com/@[\\w.-]+/video/(\\d+)", I)

    fun host(url: String) = HOST.find(url)?.groupValues?.get(1)?.lowercase()?.removePrefix("www.").orEmpty()

    private val TRACKING = Regex("[?&](?:utm_[a-z]+|fbclid|gclid|igsh|igshid|si|smid|smtyp|mc_cid|mc_eid|ref_src|cmpid)=[^&#]*", I)
    private val WRAPPED = Regex("^https?://(?:(?:www\\.)?google\\.[a-z.]+/url|lm?\\.(?:instagram|facebook)\\.com/(?:l\\.php)?)\\?(?:[^#]*&)?(?:q|url|u)=(https?[^&#]+)", I)
    private val AMP = Regex("^https?://(?:www\\.)?google\\.[a-z.]+/amp/s/", I)

    /** The real address inside one that Google, Instagram or Facebook wrapped around it. */
    fun unwrap(url: String): String {
        if (AMP.containsMatchIn(url)) return AMP.replaceFirst(url, "https://")
        val inside = WRAPPED.find(url)?.groupValues?.get(1) ?: return url
        val plain = runCatching { java.net.URLDecoder.decode(inside, "UTF-8") }.getOrDefault("")
        return if (Regex("^https?://[^\\s<>\"]+$", I).matches(plain)) plain else url
    }

    /** The same post shared twice carries different tracking codes; this is the same for both. */
    fun key(address: String): String {
        val url = unwrap(address)
        INSTAGRAM.find(url)?.let { return "instagram:" + it.groupValues[2] }
        YOUTUBE.find(url)?.let { return "youtube:" + it.groupValues[1] }
        TIKTOK.find(url)?.let { return "tiktok:" + it.groupValues[1] }
        // The first parameter's "?" goes with it, so the next one takes its place.
        val clean = TRACKING.replace(url, "").let { if ('?' !in it && '&' in it) it.replaceFirst('&', '?') else it }
        return clean.replace(Regex("^https?://(www\\.)?", I), "").trimEnd('/')
    }

    /** True when the "title" is only the address again. */
    fun isBare(title: String, url: String): Boolean {
        fun flat(s: String) = s.replace("%28", "(").replace("%29", ")").replace(Regex("^https?://(www\\.)?", I), "").trimEnd('/', '…', '.')
        val t = flat(title.trim())
        return t.isEmpty() || flat(url).startsWith(t, ignoreCase = true)
    }

    /** Who posted it and what it is called, taken out of the sentence an app wraps around a link when it is shared. */
    data class Face(val title: String, val who: String = "")

    private val POSTED = Regex("^(.{1,80}?) on (?:Instagram|Threads|Facebook|TikTok|X|LinkedIn)\\s*:\\s*(.*)$", setOf(I, RegexOption.DOT_MATCHES_ALL))
    private val WRAPPER = Regex("^(?:check out (?:this|the) (?:video|page|post|article|link|reel)|(?:source|shared from|via)\\s*:?\\s+(?:youtube|google|chrome|instagram|tiktok|reddit|facebook)$)[\\s,:]*", I)
    private const val QUOTES = "\"\u201C\u201D "

    fun face(said: String): Face {
        val plain = said.replace(Regex("\\s+"), " ").trim()
        POSTED.find(plain)?.let { return Face(it.groupValues[2].trim { c -> c in QUOTES }, it.groupValues[1].substringBefore(" | ").trim()) }
        val left = WRAPPER.replace(plain, "")
        return Face(if (left == plain) plain else left.trim { it in QUOTES }.trimEnd(':', '-').trim())
    }

    /** Addresses that apps make when you press Share: words before one were written by the app, not by you. */
    private val SHORT = listOf("share.google", "g.co", "youtu.be", "maps.app.goo.gl", "vm.tiktok.com", "a.co", "apple.news", "redd.it", "pin.it", "t.co", "bit.ly")
    fun short(url: String) = on(url, SHORT)

    private val ENDS_IN_LINK = Regex("^([\\s\\S]{0,400}?)\\s*(https?://[^\\s<>\"]+)\\s*$", I)
    private val SHARE_CODE = Regex("[?&](?:igsh|igshid|si|utm_source|smid)=", I)

    /** The link in something shared from another app, or "" when the words are your own and only mention one. */
    fun shared(body: String): String {
        val m = ENDS_IN_LINK.find(body.trim()) ?: return ""
        val (words, url) = m.destructured
        if (words.contains("http", true)) return ""
        return if (words.isBlank() || short(url) || closed(url) || SHARE_CODE.containsMatchIn(url) || WRAPPER.containsMatchIn(words.trim())) unwrap(url) else ""
    }

    /** The words of a card with headings, addresses and anything the title already says taken out. */
    fun about(body: String, title: String): String {
        fun flat(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val name = flat(title)
        val seen = HashSet<String>()
        return body.lines().asSequence().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("![[") }
            .map { line -> face(line.replace(Regex("https?://\\S+"), " ").replace("**", "")).title.trim() }
            .filter { val f = flat(it); f.isNotEmpty() && !(name.isNotEmpty() && (name.startsWith(f) || f.startsWith(name) && f.length < name.length + 12)) && seen.add(f) }
            .joinToString("\n")
    }

    fun plainName(url: String): String {
        INSTAGRAM.find(url)?.let { return if (it.groupValues[1].lowercase() == "p") "Instagram post" else "Instagram reel" }
        val h = host(url)
        return when {
            h.endsWith("instagram.com") -> "Instagram link"
            h.endsWith("tiktok.com") -> "TikTok video"
            h.endsWith("youtube.com") || h == "youtu.be" -> "YouTube video"
            h == "x.com" || h == "twitter.com" -> "Post on X"
            h.isEmpty() -> "Link"
            else -> "Page on $h"
        }
    }

    private val RECIPE = Regex("\\b(recipes?|ingredients?|tbsp|tsp|tablespoons?|teaspoons?|preheat|marinade|marinate|air ?fryer|cook(ing)? (this|dinner)|meal prep|biryani|curry)\\b", I)
    private val PLACE = Regex("\\b(restaurants?|cafes?|coffee shops?|bakery|itinerary|places? to (eat|go|visit|stay)|things to do|hidden gems?|must visit|rooftop|hotels?|travel guide)\\b|📍", I)
    private val STUDY = Regex("\\b(usmle|comlex|level [12]|step [12]|boards|anki|pathoma|sketchy|first aid|osmosis|pathophys\\w*|pharmacology|anatomy|physiology|clinical|diagnos[ei]s|differential|med ?school|medical student|omm|rounds)\\b", I)

    private val MAPS = Regex("^https?://(?:maps\\.app\\.goo\\.gl|goo\\.gl/maps|maps\\.google\\.|(?:www\\.)?google\\.[a-z.]+/maps)", I)
    private val MEDICAL = listOf(
        "nih.gov", "nejm.org", "jamanetwork.com", "thelancet.com", "bmj.com", "doi.org", "uptodate.com", "medscape.com", "amboss.com",
        "statpearls.com", "osmosis.org", "aafp.org", "sciencedirect.com", "frontiersin.org", "cochranelibrary.com",
    )
    private val NEWS = listOf(
        "nytimes.com", "washingtonpost.com", "wsj.com", "theatlantic.com", "newyorker.com", "economist.com", "ft.com", "bloomberg.com",
        "reuters.com", "apnews.com", "bbc.com", "bbc.co.uk", "theguardian.com", "npr.org", "cnn.com", "chicagotribune.com", "suntimes.com",
        "blockclubchicago.org", "statnews.com", "propublica.org", "politico.com", "axios.com", "vox.com", "wired.com", "time.com",
        "apple.news", "news.google.com", "substack.com", "medium.com",
    )
    /** Sites whose addresses look like articles but aren't. */
    private val SOCIAL = listOf("reddit.com", "linkedin.com", "x.com", "twitter.com", "pinterest.com", "tiktok.com", "youtube.com", "youtu.be")
    private val DATED = Regex("/(?:19|20)\\d\\d/(?:\\d\\d?|[a-z]{3})/", I)

    private fun on(url: String, sites: List<String>) = host(url).let { h -> sites.any { h == it || h.endsWith(".$it") } }

    private fun path(url: String) = url.replace(HOST, "").substringBefore('?').substringBefore('#')

    /** Most news addresses carry the headline: `/2026/12/27/health/flu-season-is-early.html`. "" when this one doesn't. */
    fun slugName(url: String): String {
        if (closed(url)) return ""
        val part = path(url).split('/').filter { it.isNotEmpty() && '%' !in it }.maxByOrNull { s -> s.count { it == '-' || it == '_' } }.orEmpty()
        val words = part.replace(Regex("\\.(html?|php|aspx?)$", I), "").split('-', '_').filter { it.isNotEmpty() }
            .dropLastWhile { w -> w.any(Char::isDigit) && (w.length > 4 || w.all(Char::isDigit) && w.length > 2 && w.toIntOrNull() !in 1900..2100) }
        return if (words.size < 3 || words.none { w -> w.length > 3 && w.all(Char::isLetter) }) "" else words.joinToString(" ").take(120).replaceFirstChar { it.uppercase() }
    }

    /** What the words say, then what the site is. An article needs no sorting: it is something to read. */
    fun guess(words: String, url: String): LinkGroup? {
        if (closed(url)) return guess(words)
        if (MAPS.containsMatchIn(url)) return LinkGroup.Place
        guess("$words ${path(url).replace(Regex("[-_/.]+"), " ")}")?.let { return it }
        return when {
            on(url, MEDICAL) -> LinkGroup.Study
            on(url, SOCIAL) -> null
            on(url, NEWS) || DATED.containsMatchIn(path(url)) || slugName(url).split(' ').size >= 4 -> LinkGroup.Article
            else -> null
        }
    }

    /** Only when the words point one way. Two answers is no answer: the user is asked instead. */
    fun guess(words: String): LinkGroup? = listOfNotNull(
        LinkGroup.Recipe.takeIf { RECIPE.containsMatchIn(words) },
        LinkGroup.Place.takeIf { PLACE.containsMatchIn(words) },
        LinkGroup.Study.takeIf { STUDY.containsMatchIn(words) },
    ).singleOrNull()

    /** The same post on the list and on Inbox cards becomes one link. A choice made on either counts. */
    fun merge(list: List<ReadEntry>, cards: List<SavedLink>): List<SavedLink> {
        val out = LinkedHashMap<String, SavedLink>()
        // Finished on the list means finished: an Inbox card for the same link does not bring it back.
        val gone = list.filter { it.done && it.url.isNotEmpty() }.map { key(it.url) }.toSet()
        for (e in list) if (!e.done && e.url.isNotEmpty()) {
            val title = face(e.title).title
            out[key(e.url)] = SavedLink(e.url, title, if (isBare(title, e.url)) "" else e.title, e.mark, e.added, e)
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
                notes = had.notes.ifEmpty { c.notes },
                about = had.about.ifEmpty { c.about },
                shared = had.entry != null || had.shared && c.shared,
            ) ?: c
        }
        return out.values.filter { it.mark != LET_GO }.sortedByDescending { it.added }
    }

    /** Sites that only show a post through their own player: their titles are not read, the post is shown instead. */
    fun closed(url: String) = host(url).let { h -> listOf("instagram.com", "facebook.com", "fb.watch", "threads.net", "threads.com").any { h == it || h.endsWith(".$it") } }

    /** Pages worth opening as clean text. Videos and social posts are not; they are shown as themselves. */
    fun page(url: String) = !closed(url) && !on(url, SOCIAL) && !MAPS.containsMatchIn(url)

    /** The site's own embed, or null when it has none for this link. Only characters matched above reach the page. */
    fun embed(url: String): String? {
        INSTAGRAM.find(url)?.let {
            val kind = if (it.groupValues[1].lowercase() == "p") "p" else "reel"
            val post = "https://www.instagram.com/$kind/${it.groupValues[2]}/"
            return shell(
                "<blockquote class=\"instagram-media\" data-instgrm-captioned data-instgrm-permalink=\"$post\" data-instgrm-version=\"14\" style=\"width:100%;margin:0\">" +
                    "<a href=\"$post\">Loading from Instagram</a></blockquote><script async src=\"https://www.instagram.com/embed.js\"></script>",
            )
        }
        YOUTUBE.find(url)?.let { return shell(frame("https://www.youtube.com/embed/${it.groupValues[1]}", "56vw")) }
        TIKTOK.find(url)?.let { return shell(frame("https://www.tiktok.com/embed/v2/${it.groupValues[1]}", "100vh")) }
        return null
    }

    private fun frame(src: String, height: String) = "<iframe src=\"$src\" style=\"border:0;width:100%;height:$height\" allowfullscreen></iframe>"

    private fun shell(body: String) =
        "<!doctype html><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>body{margin:0;background:#000;color:#aaa;font:16px sans-serif}a{color:#aaa}</style>$body"

    private val OG = Regex("<meta\\b[^>]*\\b(?:property|name)\\s*=\\s*[\"']og:title[\"'][^>]*>", I)
    private val CONTENT = Regex("\\bcontent\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", I)
    private val TITLE = Regex("<title[^>]*>([^<]+)</title>", I)

    private val ABOUT = Regex("<meta\\b[^>]*\\b(?:property|name)\\s*=\\s*[\"'](?:og:description|description)[\"'][^>]*>", I)
    /** Instagram puts its counts in front of the caption: `12 likes, 3 comments - name on May 1, 2026: "…"`. */
    private val COUNTS = Regex("^[\\d.,KM]+ likes?, [\\d.,KM]+ comments? - .{1,60}? on [^:]{4,24}:\\s*", I)

    /** A line on what a page is, from its HTML. */
    fun aboutIn(html: String): String {
        val c = ABOUT.findAll(html).mapNotNull { CONTENT.find(it.value) }.map { it.groupValues[1].ifEmpty { it.groupValues[2] } }.firstOrNull { it.isNotBlank() }.orEmpty()
        val t = unescape(c).replace(Regex("\\s+"), " ").trim()
        val said = COUNTS.replace(t, "")
        return (if (said == t) t else said.trim { it in QUOTES }).take(300)
    }

    /** A page's title from its HTML, or "" when it has none worth showing. */
    fun titleIn(html: String): String {
        val og = OG.find(html)?.value?.let { CONTENT.find(it) }?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
        val t = unescape(og?.takeIf { it.isNotBlank() } ?: TITLE.find(html)?.groupValues?.get(1).orEmpty()).replace(Regex("\\s+"), " ").trim()
        return if (Regex("^(just a moment.*|access denied.*|attention required.*|log ?in|sign ?in|error|404.*|403.*|page not found.*|(log ?in|sign ?up|login)\\b.*(instagram|facebook|threads).*|instagram|facebook|threads|tiktok.*|youtube|google.*|- youtube)$", I).matches(t)) "" else t.take(160)
    }

    internal fun unescape(s: String) = Regex("&(#x[0-9a-f]{1,6}|#[0-9]{1,7}|amp|lt|gt|quot|apos|nbsp|rsquo|lsquo|rdquo|ldquo|ndash|mdash|hellip);", I).replace(s) { m ->
        val e = m.groupValues[1].lowercase()
        when (e) {
            "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"; "nbsp" -> " "
            "rsquo" -> "’"; "lsquo" -> "‘"; "rdquo" -> "”"; "ldquo" -> "“"; "ndash" -> "–"; "mdash" -> "—"; "hellip" -> "…"
            else -> {
                val code = if (e.startsWith("#x")) e.drop(2).toInt(16) else e.drop(1).toInt()
                if (Character.isValidCodePoint(code)) String(Character.toChars(code)) else ""
            }
        }
    }
}
