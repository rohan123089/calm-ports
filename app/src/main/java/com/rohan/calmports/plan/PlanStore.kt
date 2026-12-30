package com.rohan.calmports.plan

import android.content.Context
import com.rohan.calmports.days.DayCard
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Your templates and the days planned with them, in the app's private storage. Templates stay on this phone. With a Kula folder,
 * [PlanSync] also keeps each day's plan in a note there, which goes to the laptop with the rest if you sync with it.
 */
object PlanStore {
    private const val DAY = "day:"
    /** What this phone and the note in Kula last agreed on. */
    private const val BASE = "base:"
    private const val SAID = "said:"
    private const val MOST_SAID = 200

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("calm_plans", Context.MODE_PRIVATE)
    private fun saidPrefs(ctx: Context) = ctx.getSharedPreferences("calm_said", Context.MODE_PRIVATE)

    fun templates(ctx: Context): List<Template> = Templates.decode(prefs(ctx).getString("templates", "").orEmpty())

    fun save(ctx: Context, t: Template) {
        val old = templates(ctx)
        write(ctx, if (old.any { it.id == t.id }) old.map { if (it.id == t.id) t else it } else old + t)
    }

    fun delete(ctx: Context, id: Long) = write(ctx, templates(ctx).filter { it.id != id })
    private fun write(ctx: Context, all: List<Template>) { prefs(ctx).edit().putString("templates", Templates.encode(all)).commit() }

    fun plan(ctx: Context, date: LocalDate): DayPlan? = prefs(ctx).getString("$DAY$date", null)?.let { Templates.decodePlan("$date", it) }?.takeIf { it.steps.isNotEmpty() }

    /** Also forgets days that are over. */
    @Synchronized
    fun save(ctx: Context, plan: DayPlan) {
        val p = prefs(ctx)
        val edit = p.edit().putString("$DAY${plan.date}", Templates.encodePlan(plan))
        val old = LocalDate.now().minusDays(2).toString()
        for (kind in listOf(DAY, BASE)) p.all.keys.filter { it.startsWith(kind) && it.removePrefix(kind) < old }.forEach(edit::remove)
        edit.commit()
    }

    /** Marks the line that says [text]. The laptop may have moved it since it was shown at [at]. */
    @Synchronized
    fun mark(ctx: Context, date: String, at: Int, text: String, state: StepState) {
        val plan = checkNotNull(plan(ctx, LocalDate.parse(date)))
        val i = if (plan.steps.getOrNull(at)?.text == text) at else plan.steps.indexOfFirst { it.text == text }
        check(i >= 0) { "That line is no longer in the plan." }
        save(ctx, plan.mark(i, state))
    }

    private fun steps(ctx: Context, key: String, date: String) = prefs(ctx).getString("$key$date", null)?.let { Templates.decodePlan(date, it).steps }.orEmpty()

    /** This phone's steps for a day, and the ones last agreed on. */
    @Synchronized
    internal fun both(ctx: Context, date: String) = steps(ctx, DAY, date) to steps(ctx, BASE, date)

    /** Keeps what both sides now say, unless this phone's plan is no longer [had]. */
    @Synchronized
    internal fun agree(ctx: Context, date: String, had: List<Step>, now: List<Step>): Boolean {
        if (steps(ctx, DAY, date) != had) return false
        val edit = prefs(ctx).edit()
        for (key in listOf(DAY, BASE)) if (now.isEmpty()) edit.remove("$key$date") else edit.putString("$key$date", Templates.encodePlan(DayPlan(date, now)))
        return edit.commit()
    }

    /** A to-do in a plan was put into other words. */
    @Synchronized
    fun reworded(ctx: Context, old: String, new: String, raw: String) {
        for (day in listOf(LocalDate.now(), LocalDate.now().plusDays(1))) {
            val plan = plan(ctx, day) ?: continue
            val steps = plan.steps.map { if (it.raw.isNotEmpty() && it.text == old) it.copy(text = new, raw = raw) else it }
            if (steps != plan.steps) save(ctx, plan.copy(steps = steps))
        }
    }

    /** True once the coming day has been filled in. */
    fun planned(ctx: Context, now: LocalDateTime) = plan(ctx, Templates.dayFor(now)) != null

    /** What a plan puts on Home's card. [Use] is null when there is nothing planned and Home should do what it always does. */
    class Use(val card: DayCard?)

    /** [asksTonight] is true when a template of yours is in today's calendar, so Home doesn't ask a second question. */
    fun card(ctx: Context, now: LocalDateTime, asksTonight: Boolean): Use? {
        // Once tomorrow is filled in, today is closed.
        if (planned(ctx, now)) return Use(null)
        if (Templates.night(now)) return null
        val plan = plan(ctx, now.toLocalDate())
        val at = plan?.current ?: -1
        if (plan != null && at >= 0) return Use(DayCard.Now(plan.date, at, plan.steps[at].label, plan.steps[at].text))
        return if (now.hour >= 20 && asksTonight || plan != null && now.hour < 20) Use(null) else null
    }

    // ---- what you said, for to-dos that came from a memo ----

    private fun key(title: String) = SAID + title.trim().lowercase()

    fun said(ctx: Context, title: String): String = saidPrefs(ctx).getString(key(title), "").orEmpty().substringAfter('\t')

    fun keepSaid(ctx: Context, title: String, words: String) {
        val p = saidPrefs(ctx)
        val edit = p.edit().putString(key(title), "${System.currentTimeMillis()}\t$words")
        val over = p.all.size - MOST_SAID
        if (over > 0) p.all.entries.sortedBy { "${it.value}" }.take(over).forEach { edit.remove(it.key) }
        edit.apply()
    }
}
