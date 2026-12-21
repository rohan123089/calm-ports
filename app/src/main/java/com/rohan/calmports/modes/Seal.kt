package com.rohan.calmports.modes

import java.time.Clock
import java.time.Instant
import java.time.ZonedDateTime

/** Persisted seal state. [month] is "yyyy-MM" of the month [passesUsed] counts for. */
data class SealState(
    val sealed: Boolean = false,
    val month: String = "",
    val passesUsed: Int = 0,
    val passUntilMs: Long = 0L,
)

/**
 * Seal mode: while sealed, the rules (modes, windows, grayscale, delays, caps) cannot be edited
 * or switched off in Calm ports' settings. The escape hatch is [PASSES_PER_MONTH] emergency
 * passes per calendar month, each lasting [PASS_MINUTES] minutes, during which settings can be
 * edited and the seal lifted.
 *
 * HONEST LIMIT: this is enforced inside the app only. You can still uninstall Calm ports, revoke
 * its permissions or clear its data in Android settings, and that is not prevented. Sealing never
 * blocks calls, messages, Settings or any safety-critical app; those are always reachable.
 */
class SealPolicy(private val clock: Clock = Clock.systemDefaultZone()) {
    private fun now(): Long = clock.millis()

    private fun monthKey(): String {
        val d = ZonedDateTime.ofInstant(Instant.ofEpochMilli(now()), clock.zone)
        return "%04d-%02d".format(d.year, d.monthValue)
    }

    /** Passes used this calendar month (resets on a new month). */
    fun passesUsed(s: SealState): Int = if (s.month == monthKey()) s.passesUsed else 0

    fun passesLeft(s: SealState): Int = (PASSES_PER_MONTH - passesUsed(s)).coerceAtLeast(0)

    fun passActive(s: SealState): Boolean = now() < s.passUntilMs

    /** Millis left on the running pass, 0 if none. */
    fun passRemainingMs(s: SealState): Long = (s.passUntilMs - now()).coerceAtLeast(0)

    /** True when the rules may be edited: not sealed, or an emergency pass is running. */
    fun canEdit(s: SealState): Boolean = !s.sealed || passActive(s)

    /** Seals. Allowed any time. */
    fun seal(s: SealState): SealState = s.copy(sealed = true)

    /** Unseals only if editing is allowed (not sealed, or a pass is running); otherwise unchanged. */
    fun unseal(s: SealState): SealState = if (canEdit(s)) s.copy(sealed = false) else s

    /**
     * Starts an emergency pass. Returns null if none are left this month or one is already running.
     * Works whether or not the seal is on.
     */
    fun startPass(s: SealState): SealState? {
        if (passActive(s) || passesLeft(s) <= 0) return null
        return s.copy(
            month = monthKey(),
            passesUsed = passesUsed(s) + 1,
            passUntilMs = now() + PASS_MINUTES * 60_000L,
        )
    }

    companion object {
        const val PASSES_PER_MONTH = 2
        const val PASS_MINUTES = 10
    }
}
