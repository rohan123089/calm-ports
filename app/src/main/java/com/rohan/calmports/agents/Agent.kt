package com.rohan.calmports.agents

import android.content.Context
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ports.PortedApps
import com.rohan.calmports.ports.Safety

/** The AI apps calm ports can hand work to. [packageName] is only set where it is known for certain. */
enum class Agent(val label: String, val packageName: String? = null) {
    Claude("Claude", "com.anthropic.claude"),
    ChatGpt("ChatGPT", "com.openai.chatgpt"),
    Antigravity("Antigravity"),
    Instinct("Instinct"),
}

object Agents {
    /** Known package first, then an exact name, then "Google Antigravity" style names. Never a guess between two. */
    fun match(agent: Agent, installed: List<PortedApp>): PortedApp? {
        val safe = installed.filterNot { Safety.blocked(it.packageName) }
        agent.packageName?.let { known -> return safe.firstOrNull { it.packageName == known } }
        val exact = safe.filter { it.label.trim().equals(agent.label, ignoreCase = true) }
        if (exact.isNotEmpty()) return exact.singleOrNull()
        val word = Regex("\\b${Regex.escape(agent.label)}\\b", RegexOption.IGNORE_CASE)
        return safe.filter { word.containsMatchIn(it.label) }.singleOrNull()
    }

    fun onPhone(context: Context): Map<Agent, PortedApp> {
        val installed = PortedApps.launchable(context)
        return Agent.entries.mapNotNull { a -> match(a, installed)?.let { a to it } }.toMap()
    }
}
