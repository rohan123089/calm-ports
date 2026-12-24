package com.rohan.calmports.agents

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Starts a Claude Code routine with a web request, so nothing has to open on the phone.
 * The key is held only while the screen is open and only ever goes to api.anthropic.com.
 * Every accepted request starts a new session, so nothing here retries by itself.
 */
object RoutineFire {
    private val address = Regex("https://api\\.anthropic\\.com/v1/claude_code/routines/trig_[A-Za-z0-9_-]+/fire")
    private val key = Regex("sk-ant-oat01-[A-Za-z0-9_-]+")

    /** What is wrong with the two values, or null if they look right. */
    fun problem(url: String, token: String): String? = when {
        !address.matches(url.trim()) -> "That isn't a routine address. It starts with https://api.anthropic.com and ends with /fire."
        !key.matches(token.trim()) -> "That isn't a routine key. It starts with sk-ant-oat01-."
        else -> null
    }

    fun explain(code: Int): String = when (code) {
        200 -> "Started. It should show up in Claude Code"
        400 -> "Refused. The routine may be paused"
        401 -> "The key doesn't match this routine"
        403 -> "This account doesn't have access"
        404 -> "That routine doesn't exist"
        429 -> "Hourly limit reached"
        else -> "Claude's server had a problem ($code)"
    }

    /** Blocking. Call it off the main thread. */
    fun send(url: String, token: String, text: String): String {
        problem(url, token)?.let { return it }
        val http = URL(url.trim()).openConnection() as HttpURLConnection
        return try {
            http.requestMethod = "POST"
            http.instanceFollowRedirects = false
            http.connectTimeout = 10_000
            http.readTimeout = 30_000
            http.doOutput = true
            http.setRequestProperty("Authorization", "Bearer ${token.trim()}")
            http.setRequestProperty("anthropic-version", "2023-06-01")
            http.setRequestProperty("anthropic-beta", "experimental-cc-routine-2026-04-01")
            http.setRequestProperty("Content-Type", "application/json")
            http.outputStream.use { it.write(JSONObject().put("text", text).toString().toByteArray()) }
            explain(http.responseCode)
        } catch (e: java.io.IOException) {
            "No answer. It may still have started, so check Claude Code before trying again"
        } finally {
            http.disconnect()
        }
    }
}
