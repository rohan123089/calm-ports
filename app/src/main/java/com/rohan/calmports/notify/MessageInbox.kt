package com.rohan.calmports.notify

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Who has messaged, from notifications. Names and counts only are shown; kept in memory, never written to disk. */
data class Conversation(val key: String, val packageName: String, val who: String, val count: Int, val at: Long)

object MessageInbox {
    /** Messaging apps whose notifications are collected. */
    val sources = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.thoughtcrime.securesms", "org.telegram.messenger",
        "com.google.android.apps.messaging",
    )
    private const val MAX = 40

    private val _list = MutableStateFlow<List<Conversation>>(emptyList())
    val list: StateFlow<List<Conversation>> = _list.asStateFlow()

    /** Notification titles that are the app talking about itself, not a person. */
    fun isNoise(title: String?, appLabel: String, text: String?): Boolean {
        val t = title?.trim().orEmpty()
        if (t.isEmpty() || t.equals(appLabel, ignoreCase = true)) return true
        val body = text?.trim().orEmpty()
        return body.startsWith("Checking for new messages", ignoreCase = true) ||
            Regex("^\\d+ (new )?messages?( from \\d+ chats?)?$", RegexOption.IGNORE_CASE).matches(body)
    }

    fun record(packageName: String, who: String, at: Long) {
        val key = "$packageName|$who"
        val old = _list.value
        val prev = old.firstOrNull { it.key == key }
        val next = Conversation(key, packageName, who, (prev?.count ?: 0) + 1, at)
        _list.value = (listOf(next) + old.filter { it.key != key }).take(MAX)
    }

    fun clear(key: String) {
        _list.value = _list.value.filter { it.key != key }
    }

    fun clearAll() {
        _list.value = emptyList()
    }
}
