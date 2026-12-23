package com.rohan.calmports.home

import java.util.Locale

/** Source category for a built-in universal search result. */
enum class SearchKind(val label: String, val priority: Int) {
    App("App", 0),
    Contact("Contacts", 1),
    Calendar("Calendar", 2),
    Todo("To-do", 3),
    Note("Note", 4),
    VaultOcr("Kula OCR", 5),
    Drive("Google Drive", 6),
    ToRead("To read", 7),
    Inbox("Inbox", 8),
    Shortcut("Calm ports", 9),
    SystemSetting("Phone settings", 10),
}

/** One searchable item indexed locally in the background (no network calls). */
data class SearchEntry(
    val id: String,
    val kind: SearchKind,
    val title: String,
    val detail: String = "",
    val trailing: String = "",
    val keywords: String = "",
)

/** Ranked match returned by [UniversalSearch.search]. */
data class SearchResult(
    val entry: SearchEntry,
    val score: Int,
)

/**
 * Pure local matcher/ranker for Calm ports' built-in universal search across apps, Google Calendar
 * events, Kula to-dos, Kula notes/captures, To read items, Inbox messages/calls, Calm ports
 * screens, and Android system settings.
 */
object UniversalSearch {
    const val MAX_TOTAL = 30
    const val MAX_PER_KIND = 6
    private val WORD_SPLIT = Regex("[^a-z0-9]+")
    private val MULTI_SPACE = Regex("\\s+")

    fun search(
        query: String,
        entries: List<SearchEntry>,
        maxTotal: Int = MAX_TOTAL,
        maxPerKind: Int = MAX_PER_KIND,
    ): List<SearchResult> {
        val trimmed = query.trim().replace(MULTI_SPACE, " ").lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) return emptyList()
        val terms = trimmed.split(' ').filter { it.isNotEmpty() }
        if (terms.isEmpty()) return emptyList()

        val scored = ArrayList<SearchResult>()
        for (entry in entries) {
            val score = scoreEntry(trimmed, terms, entry)
            if (score > 0) scored.add(SearchResult(entry, score))
        }

        scored.sortWith(
            compareByDescending<SearchResult> { it.score }
                .thenBy { it.entry.kind.priority }
                .thenBy { it.entry.title.lowercase(Locale.ROOT) },
        )

        val counts = HashMap<SearchKind, Int>()
        val out = ArrayList<SearchResult>(minOf(scored.size, maxTotal))
        for (hit in scored) {
            val c = counts[hit.entry.kind] ?: 0
            if (c >= maxPerKind) continue
            counts[hit.entry.kind] = c + 1
            out.add(hit)
            if (out.size >= maxTotal) break
        }
        return out
    }

    private fun scoreEntry(full: String, terms: List<String>, entry: SearchEntry): Int {
        val title = entry.title.lowercase(Locale.ROOT)
        val detail = entry.detail.lowercase(Locale.ROOT)
        val keywords = entry.keywords.lowercase(Locale.ROOT)
        val words = title.split(WORD_SPLIT).filter { it.isNotEmpty() }
        val compactTitle = title.replace(WORD_SPLIT, "")
        val compactQuery = full.replace(WORD_SPLIT, "")

        val initials = if (words.size >= 2) words.joinToString("") { it.first().toString() } else ""
        val acronymMatch = compactQuery.length in 2..5 && initials.isNotEmpty() && initials.startsWith(compactQuery)
        val compactMatch = compactQuery.length >= 2 && compactQuery in compactTitle

        val haystack = "$title $detail $keywords $compactTitle"
        val allTermsMatch = terms.all { it in haystack }
        if (!allTermsMatch && !acronymMatch && !compactMatch) return 0

        return when {
            title == full -> 100
            title.startsWith(full) -> 85
            words.any { it.startsWith(full) } -> 70
            full in title -> 55
            acronymMatch -> 50
            compactMatch && compactTitle.startsWith(compactQuery) -> 48
            terms.all { it in title } -> 42
            compactMatch -> 35
            terms.all { it in title || it in detail } -> 25
            else -> 15
        }
    }
}
