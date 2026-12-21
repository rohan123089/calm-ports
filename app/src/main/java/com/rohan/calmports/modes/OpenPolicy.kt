package com.rohan.calmports.modes

/** What happens when you try to open an app. Pure, so it can be tested. */
sealed interface OpenDecision {
    data object Open : OpenDecision
    data class Wait(val seconds: Int, val note: String = "") : OpenDecision
    data class Blocked(val note: String) : OpenDecision
}

object OpenPolicy {
    const val LIMIT_WAIT_SECONDS = 60

    fun capReached(usedMs: Long, capMinutes: Int): Boolean = capMinutes > 0 && usedMs >= capMinutes * 60_000L

    /**
     * Past the daily cap, apps wait a full minute. If the rules are sealed and no emergency pass is running,
     * they do not open at all (calls, messages, Settings and safety apps never reach here).
     */
    fun decide(delaySeconds: Int, capReached: Boolean, sealed: Boolean, passActive: Boolean): OpenDecision = when {
        capReached && sealed && !passActive -> OpenDecision.Blocked("Today's limit is reached and your rules are sealed. An emergency pass opens it for 10 minutes.")
        capReached -> OpenDecision.Wait(maxOf(delaySeconds, LIMIT_WAIT_SECONDS), "Today's limit is reached.")
        delaySeconds > 0 -> OpenDecision.Wait(delaySeconds)
        else -> OpenDecision.Open
    }
}
