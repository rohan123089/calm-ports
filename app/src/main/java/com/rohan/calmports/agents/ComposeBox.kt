package com.rohan.calmports.agents

/** One element of another app's screen, in top-to-bottom tree order. [end] is one past its last descendant. */
data class Seen(
    val index: Int,
    val end: Int,
    val id: String = "",
    val kind: String = "",
    val text: String = "",
    val description: String = "",
    val hint: String = "",
    val showingHint: Boolean = false,
    val editable: Boolean = false,
    val clickable: Boolean = false,
    val enabled: Boolean = true,
    val visible: Boolean = true,
    val password: Boolean = false,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
) {
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2
}

/** Finds the message box and Send button on an AI app's screen. No Android types, so it can be tested. */
object ComposeBox {
    private val notMessages = Regex("\\be-?mail\\b|\\bphone\\b|\\bpassword\\b|\\bverification\\b|\\bone-time\\b|^search\\b", RegexOption.IGNORE_CASE)
    private val signIn = Regex("(log in|sign in|sign up|continue with (google|email|apple|phone|microsoft).*)", RegexOption.IGNORE_CASE)
    private val newChat = Regex("(start )?(a )?new (chat|conversation|session|thread|agent)", RegexOption.IGNORE_CASE)
    private val sendLabels = listOf(
        Regex("send( message| prompt| now| button)?", RegexOption.IGNORE_CASE),
        Regex("submit( message| prompt)?|start( agent| task)|run( agent| task)", RegexOption.IGNORE_CASE),
    )
    private val sendId = Regex("(^|[_\\-./:])(send|submit)([_\\-]?(button|btn|message|icon|prompt))?$", RegexOption.IGNORE_CASE)

    fun even(s: String) = s.replace(Regex("\\s+"), " ").trim()

    /** What a person would call it: its own words, or those of the icon or text inside it. */
    fun label(node: Seen, all: List<Seen>): String {
        node.description.trim().takeIf { it.isNotEmpty() }?.let { return it }
        node.text.trim().takeIf { it.isNotEmpty() }?.let { return it }
        for (i in node.index + 1 until minOf(node.end, all.size)) {
            val child = all[i]
            if (child.clickable) continue
            val words = child.description.trim().ifEmpty { child.text.trim() }
            if (words.isNotEmpty()) return words
        }
        return ""
    }

    fun box(all: List<Seen>): Seen? = all
        .filter { it.editable && it.visible && it.enabled && !it.password && it.bottom > it.top }
        .filterNot { notMessages.containsMatchIn(it.hint.ifBlank { label(it, all) }) }
        .maxByOrNull { it.bottom }

    /** Words already waiting in the box, which must not be typed over. */
    fun draft(box: Seen): String = if (box.showingHint || box.text.trim() == box.hint.trim()) "" else box.text.trim()

    fun signedOut(all: List<Seen>): Boolean =
        all.any { it.password && it.visible } ||
            (box(all) == null && all.any { it.clickable && it.visible && signIn.matches(label(it, all)) })

    fun newChat(all: List<Seen>): Seen? =
        all.firstOrNull { it.clickable && it.enabled && it.visible && newChat.matches(label(it, all)) }

    /** Buttons level with the box or on the strip just under it. */
    fun nearby(box: Seen, all: List<Seen>, density: Float): List<Seen> = all.filter {
        it.clickable && it.visible && it.index != box.index &&
            it.centerY >= box.top - 48 * density && it.centerY <= box.bottom + 120 * density
    }

    fun send(box: Seen, all: List<Seen>, density: Float): Seen? {
        val near = nearby(box, all, density).filter { it.enabled && it.centerX > box.centerX }
        for (rule in sendLabels) near.lastOrNull { rule.matches(label(it, all)) }?.let { return it }
        return near.lastOrNull { sendId.containsMatchIn(it.id) }
    }
}
