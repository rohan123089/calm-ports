package com.rohan.calmports.agents

/** Plain text to paste into a chat. It has results and button names, and nothing from any conversation. */
object AgentReport {
    fun seconds(millis: Long) = "%.1f s".format(java.util.Locale.US, millis / 1000.0)

    fun line(r: RunResult): String = buildString {
        append(r.outcome.words)
        if (r.millis > 0) append(", ${seconds(r.millis)}")
        if (r.sending && r.newChat) append(", in a new chat")
        if (r.note.isNotEmpty()) append(". ${r.note}")
    }

    fun write(
        phone: String,
        apps: Map<Agent, com.rohan.calmports.ports.PortedApp>,
        versions: Map<Agent, String>,
        results: Map<Agent, RunResult>,
        notes: List<AgentNote>,
        routine: String,
        replies: Map<Agent, String>,
    ): String = buildString {
        appendLine("Calm ports agent test")
        appendLine(phone)
        for (a in Agent.entries) {
            appendLine()
            appendLine("${a.label}: " + (apps[a]?.let { "${it.packageName} ${versions[a].orEmpty()}".trim() } ?: "not found"))
            results[a]?.let { r ->
                appendLine("  ${if (r.sending) "Send" else "Check"}: ${line(r)}")
                if (r.box.isNotEmpty()) appendLine("  Box: ${r.box}")
                if (r.buttons.isNotEmpty()) appendLine("  Buttons: ${r.buttons.joinToString(" | ")}")
            }
            val mine = notes.filter { it.agent == a }
            if (mine.isNotEmpty()) {
                appendLine("  Notifications: ${mine.size}, still running: ${mine.count { it.running }}, can reply: ${mine.count { it.canReply }}")
            }
            replies[a]?.let { appendLine("  Reply without opening: $it") }
        }
        if (routine.isNotEmpty()) { appendLine(); appendLine("Claude Code by web request: $routine") }
    }.trimEnd()
}
