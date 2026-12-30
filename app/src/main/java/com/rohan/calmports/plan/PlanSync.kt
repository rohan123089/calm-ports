package com.rohan.calmports.plan

import android.content.Context
import com.rohan.calmports.vault.SaveResult
import com.rohan.calmports.vault.Vault
import java.time.LocalDate

/**
 * Keeps this phone's plan and the plan note in Kula the same, so the laptop shows it too. Home reads the phone's own copy,
 * which is quick and works without a Kula folder; this brings the two together. Not for the main thread.
 */
object PlanSync {
    private val turn = Any()

    /** Yesterday to tomorrow. True when a plan on this phone changed. */
    fun run(ctx: Context): Boolean = synchronized(turn) {
        val vault = Vault(ctx.applicationContext)
        if (!vault.hasVault()) return false
        val today = LocalDate.now()
        (-1L..1L).map { day(ctx.applicationContext, vault, today.plusDays(it).toString()) }.any { it }
    }

    private fun day(ctx: Context, vault: Vault, date: String): Boolean {
        val rel = PlanNote.path(date)
        repeat(3) {
            val (mine, base) = PlanStore.both(ctx, date)
            val note = vault.readText(rel)
            val theirs = note?.let(PlanNote::read).orEmpty()
            val next = PlanNote.settle(base, mine, theirs)
            if (!PlanNote.same(next, theirs)) {
                val saved = vault.savePlan(rel, note, PlanNote.write(note, date, next))
                if (saved == SaveResult.Conflict) return@repeat
                // It stays on this phone and is tried again next time.
                if (saved != SaveResult.Saved) return false
            }
            // Something ticked on Home meanwhile: once more, from what is there now.
            if (PlanStore.agree(ctx, date, had = mine, now = next)) return next != mine
        }
        return false
    }
}
