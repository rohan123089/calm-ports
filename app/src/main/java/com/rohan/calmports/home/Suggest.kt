package com.rohan.calmports.home

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** A whole search offered under the box. */
data class Suggestion(
    val text: String,
    /** Searched before, so it can be forgotten. */
    val recent: Boolean = false,
)

/** "call pri": what to do, and the name typed so far. */
data class PersonQuery(val verb: Verb, val name: String) {
    enum class Verb(val label: String) { Call("Call"), Message("Message") }
}

/** Finishes what is being typed. Pure, so all of it is tested without a phone. */
object Suggest {
    const val MAX_ROWS = 5
    /** When your own things fit well, so they are not pushed under the keyboard. */
    const val FEW_ROWS = 3
    /** An entry must match at least the start of a word to be offered as a person to call. */
    const val STRONG = 70
    private const val MAX_RECENT = 2
    private val PERSON = Regex("""^(call|phone|ring|text|message|msg)\s+(\S.*)$""", RegexOption.IGNORE_CASE)
    private val TODO = Regex("""^(?:(?:todo|task)\s|\+)""", RegexOption.IGNORE_CASE)
    private val COMMAND = Regex("""^(?:(?:todo|task|note|n|read)\s|\+|(?:hey|ok|okay)\s+google)""", RegexOption.IGNORE_CASE)
    private val DAYS = listOf("today", "tomorrow", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")

    fun person(query: String): PersonQuery? {
        val m = PERSON.matchEntire(query.trim()) ?: return null
        val verb = if (m.groupValues[1].lowercase(Locale.ROOT) in setOf("call", "phone", "ring")) PersonQuery.Verb.Call else PersonQuery.Verb.Message
        return PersonQuery(verb, m.groupValues[2])
    }

    private val LEAD = Regex("""^(?:(?:todo|task|note|n|read)\s+|\+\s*|(?:hey|ok|okay)\s+google,?\s+)""", RegexOption.IGNORE_CASE)

    /** What is being written, without the "todo" or "note" that says where it goes. */
    fun body(query: String): String = LEAD.replaceFirst(query.trimStart(), "")

    /** What is typed goes to Google only when it could be a web search: never to-dos, notes, numbers or people to call. */
    fun mayAskGoogle(query: String): Boolean {
        val q = query.trim()
        return q.length >= 2 && q.any { it.isLetter() } && !COMMAND.containsMatchIn(query.trimStart()) &&
            '@' !in q && "://" !in q && q.count { it.isDigit() } < 7
    }

    /** Past searches first, then Google's. Nothing twice, and nothing that is just what is typed. */
    fun rows(query: String, past: List<Remembered>, google: List<String>, skip: Set<String> = emptySet(), max: Int = MAX_ROWS): List<Suggestion> {
        if (query.isBlank()) return emptyList()
        val seen = skip.mapTo(HashSet()) { norm(it) }
        seen.add(norm(query))
        val out = ArrayList<Suggestion>()
        for (p in past) if (out.size < MAX_RECENT && seen.add(norm(p.label))) out.add(Suggestion(p.label, recent = true))
        for (g in google) if (out.size < max && g.isNotBlank() && seen.add(norm(g))) out.add(Suggestion(g.trim()))
        return out
    }

    /**
     * The grey letters after the cursor: the rest of the first of [candidates] that starts with exactly
     * what is typed, of one of [names] after "call" or "text", or of a day in a to-do. Empty when there
     * is nothing to add.
     */
    fun ghost(query: String, candidates: List<String>, names: List<String> = emptyList()): String {
        if (query.trim().length < 2 || query != query.trimStart()) return ""
        if (TODO.containsMatchIn(query)) return dayGhost(query)
        if (COMMAND.containsMatchIn(query)) return ""
        // "call pri" finishes the name.
        if (!query.last().isWhitespace()) person(query)?.let { p -> rest(p.name, names)?.let { return it } }
        return rest(query, candidates).orEmpty()
    }

    private fun rest(typed: String, from: List<String>): String? =
        from.firstOrNull { it.length > typed.length && it.startsWith(typed, ignoreCase = true) && '\n' !in it }?.drop(typed.length)

    private fun dayGhost(query: String): String {
        val words = query.split(' ')
        // The first word after "todo" is the task itself.
        if (words.size < 3) return ""
        val last = words.last().lowercase(Locale.ROOT)
        if (last.length < 3) return ""
        return DAYS.firstOrNull { it.length > last.length && it.startsWith(last) }?.drop(last.length).orEmpty()
    }

    /** Something on now or soon, or due today, matters more than the same words months away. */
    fun nowBoost(entry: SearchEntry, event: AgendaItem?, nowMs: Long): Int = when {
        event != null && event.endMs >= nowMs && event.startMs <= nowMs + 3 * 3_600_000L -> 15
        event != null && event.endMs < nowMs -> -10
        entry.kind == SearchKind.Calendar || entry.kind == SearchKind.Todo -> if (entry.trailing == "Today") 10 else 0
        else -> 0
    }

    private fun norm(s: String) = s.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
}

/** Google's own suggestions, the ones its search box shows. Sent without an account or cookies. */
object GoogleSuggest {
    private const val TIMEOUT_MS = 2_500
    private const val MAX_CHARS = 100_000

    fun url(query: String, language: String): String =
        "https://suggestqueries.google.com/complete/search?client=firefox&ie=utf-8&oe=utf-8" +
            "&hl=" + URLEncoder.encode(language, "UTF-8") + "&q=" + URLEncoder.encode(query.trim(), "UTF-8")

    /** Null when it could not be reached, so an empty answer can be told apart from a failure. */
    fun fetch(query: String, language: String = Locale.getDefault().language): List<String>? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url(query, language)).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
            }
            if (conn.responseCode != 200) null
            else conn.inputStream.bufferedReader().use { r ->
                val buf = CharArray(MAX_CHARS)
                var n = 0
                while (n < buf.size) { val got = r.read(buf, n, buf.size - n); if (got < 0) break; n += got }
                parse(String(buf, 0, n))
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** `["typed",["one","two"],...]` gives one, two. Anything else gives nothing. */
    fun parse(json: String): List<String> {
        var i = json.indexOf('[') + 1
        if (i == 0) return emptyList()
        while (i < json.length && json[i].isWhitespace()) i++
        i = string(json, i)?.second ?: return emptyList()
        while (i < json.length && (json[i] == ',' || json[i].isWhitespace())) i++
        if (i >= json.length || json[i] != '[') return emptyList()
        i++
        val out = ArrayList<String>()
        while (i < json.length) {
            when {
                json[i] == ']' -> return out
                json[i] == '"' -> {
                    val (text, next) = string(json, i) ?: return out
                    out.add(text)
                    i = next
                }
                else -> i++
            }
        }
        return out
    }

    /** The JSON string starting at [start], and where it ends. */
    private fun string(s: String, start: Int): Pair<String, Int>? {
        if (start >= s.length || s[start] != '"') return null
        val out = StringBuilder()
        var i = start + 1
        while (i < s.length) {
            val c = s[i]
            when {
                c == '"' -> return out.toString() to i + 1
                c == '\\' && i + 1 < s.length -> {
                    i++
                    when (s[i]) {
                        'n', 'r', 't', 'b', 'f' -> out.append(' ')
                        'u' -> {
                            if (i + 4 >= s.length) return null
                            out.append((s.substring(i + 1, i + 5).toIntOrNull(16) ?: return null).toChar())
                            i += 4
                        }
                        else -> out.append(s[i])
                    }
                }
                else -> out.append(c)
            }
            i++
        }
        return null
    }
}
