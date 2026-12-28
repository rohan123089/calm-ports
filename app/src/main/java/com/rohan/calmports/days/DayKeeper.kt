package com.rohan.calmports.days

import android.content.Context
import com.rohan.calmports.calendar.CalendarList
import com.rohan.calmports.calendar.CalendarReader
import com.rohan.calmports.home.Agenda
import com.rohan.calmports.home.HomeData
import com.rohan.calmports.home.UsageReader
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.ports.Safety
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** What Home shows about your day, if anything. */
sealed interface DayCard {
    /** Saving has never been switched on. */
    data object Offer : DayCard
    data class Ask(val line: String, val detail: String) : DayCard
    /** What you said today is for. */
    data class Held(val title: String) : DayCard
    data class Evening(val date: String, val yesterday: Boolean) : DayCard
    /** The one line of today's plan to do now. */
    data class Now(val date: String, val at: Int, val label: String, val text: String) : DayCard
}

/**
 * Keeps one small file per day in the app's private storage. Off until you start it. Nothing here is sent
 * anywhere. The phone itself forgets which app was open after a few days, so this saves it as it goes.
 */
object DayKeeper {
    private const val PREFS = "calm_days"
    private const val LOOK_BACK = 6L
    private const val FULL_EVERY_MS = 6 * 3_600_000L
    private val NAME = Regex("""(\d{4}-\d{2}-\d{2})\.txt""")
    private val TICKED = Regex("""✅\s*(\d{4}-\d{2}-\d{2})""")

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun dir(ctx: Context) = File(ctx.filesDir, "days")
    private fun file(ctx: Context, date: String) = File(dir(ctx), "$date.txt")

    fun on(ctx: Context) = prefs(ctx).getBoolean("on", false)

    @Synchronized
    fun start(ctx: Context) {
        // The first time, the days the phone still remembers are saved too. After a pause, that gap stays a gap.
        val since = if (prefs(ctx).contains("since")) System.currentTimeMillis() else 0L
        prefs(ctx).edit().putBoolean("on", true).putLong("since", since).remove("full_at").commit()
        DaySaver.schedule(ctx)
    }

    @Synchronized
    fun pause(ctx: Context) {
        runCatching { save(ctx) }
        prefs(ctx).edit().putBoolean("on", false).commit()
        DaySaver.cancel(ctx)
    }

    /** Also moves the start to now, or the phone's own memory would fill the last few days straight back in. */
    @Synchronized
    fun deleteAll(ctx: Context) {
        dir(ctx).deleteRecursively()
        prefs(ctx).edit().putLong("since", System.currentTimeMillis()).commit()
    }

    fun hideOffer(ctx: Context) { prefs(ctx).edit().putBoolean("offer_hidden", true).commit() }

    @Synchronized
    fun read(ctx: Context, date: String): Day? = runCatching { DayLog.decode(date, file(ctx, date).readText()) }.getOrNull()

    /** Newest first. */
    @Synchronized
    fun all(ctx: Context): List<Day> = dir(ctx).list().orEmpty()
        .mapNotNull { NAME.matchEntire(it)?.groupValues?.get(1) }.sortedDescending().mapNotNull { read(ctx, it) }

    private fun write(ctx: Context, d: Day) {
        dir(ctx).mkdirs()
        // Written beside and moved over, so a phone that dies halfway keeps the last good copy.
        val part = File(dir(ctx), "${d.date}.part")
        part.writeText(DayLog.encode(d))
        check(part.renameTo(file(ctx, d.date))) { "Couldn't save the day" }
    }

    @Synchronized
    private fun edit(ctx: Context, date: String, change: (Day) -> Day) {
        if (on(ctx)) write(ctx, change(read(ctx, date) ?: Day(date)))
    }

    /** Saves today, and now and then the last few days in case nothing ran. [done] is what was ticked, by day. */
    @Synchronized
    fun save(ctx: Context, done: Map<String, List<String>>? = null, zone: ZoneId = ZoneId.systemDefault()) {
        if (!on(ctx)) return
        val now = System.currentTimeMillis()
        val since = prefs(ctx).getLong("since", 0)
        val today = LocalDate.now(zone)
        // The first save of a new day also finishes off the last one.
        val fullAt = prefs(ctx).getLong("full_at", 0)
        val full = now - fullAt > FULL_EVERY_MS || fullAt < today.atStartOfDay(zone).toInstant().toEpochMilli()
        for (back in (if (full) LOOK_BACK else 0L) downTo 0L) {
            val date = today.minusDays(back)
            val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val to = minOf(now, date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            if (to <= since) continue
            val old = read(ctx, date.toString())
            // A day the phone has half forgotten would look like one app was open since midnight.
            val seen = if (back == 0L || UsageReader.remembers(ctx, from)) UsageReader.spans(ctx, date, zone, to) else emptyList()
            val uses = DayLog.union(
                old?.uses.orEmpty(),
                DayLog.after(seen.map { Use(if (Safety.blocked(it.packageName)) DayLog.PRIVATE else it.packageName, it.startMs, it.endMs) }, since),
            )
            if (old == null && back != 0L && uses.isEmpty()) continue
            // A day that is over keeps the calendar as it was then.
            val plans = if (back == 0L || old == null) plans(ctx, date, zone) else null
            val before = old ?: Day(date.toString())
            val ticked = done?.get(before.date) ?: if (done != null && back == 0L) emptyList() else before.done
            val next = before.copy(uses = uses, plans = plans ?: before.plans, done = ticked)
            if (next != old) write(ctx, next)
        }
        if (full) prefs(ctx).edit().putLong("full_at", now).apply()
    }

    /** Null if the calendar couldn't be read, so an earlier reading is kept. */
    private fun plans(ctx: Context, date: LocalDate, zone: ZoneId): List<Plan>? {
        if (!CalendarReader.granted(ctx)) return null
        val events = CalendarReader.read(ctx, date, 0, zone) ?: return null
        return Agenda.fromEvents(events, date, zone).filter { it.day == date.toString() }
            .map { Plan(it.title, it.startMs, it.endMs, it.allDay) }.sortedBy { it.startMs }
    }

    /** Which day the evening question is about, or null when it isn't evening. Up late still counts as the day before. */
    fun eveningOf(now: LocalDateTime): LocalDate? = when {
        now.hour >= 20 -> now.toLocalDate()
        now.hour < 4 -> now.toLocalDate().minusDays(1)
        else -> null
    }

    /** At most one suggestion a day and one question in the evening. */
    @Synchronized
    fun card(ctx: Context, data: HomeData, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): DayCard? {
        if (!on(ctx)) return if (prefs(ctx).contains("since") || prefs(ctx).getBoolean("offer_hidden", false)) null else DayCard.Offer
        eveningOf(now)?.let { about ->
            val asked = read(ctx, about.toString())
            // Someone who starts just after midnight has no day before to talk about.
            if (asked == null && about != now.toLocalDate()) return null
            return if (asked?.eveningAsked == true) null else DayCard.Evening(about.toString(), about != now.toLocalDate())
        }
        if (now.hour < 5) return null
        val today = now.toLocalDate()
        val day = read(ctx, today.toString()) ?: Day(today.toString())
        when (day.answer) {
            Answer.NotNow -> return null
            Answer.Else -> return if (day.instead.isEmpty()) null else DayCard.Held(day.instead)
            Answer.Yes -> return if (day.guess in day.done) null else DayCard.Held(day.guess)
            Answer.None -> Unit
        }
        val items = data.agenda.flatMap { it.items }
        val from = sources(ctx) ?: return null
        val mine = items.filter { from.isMine(it) }
        if (Guesser.busy(mine, now.atZone(zone).toInstant().toEpochMilli())) return null
        val skipped = (1L..2L).mapNotNull { read(ctx, today.minusDays(it).toString()) }
            .filter { it.answer == Answer.NotNow || it.answer == Answer.Else }.map { it.guessKey }.toSet()
        val options = Guesser.options(items, now, zone, skipped, sawAll = data.calendarGranted && !data.calendarFailed && data.vaultConnected, from = from)
        val pick = Guesser.choose(options, day.guessKey) ?: return null
        if (pick.key != day.guessKey) edit(ctx, day.date) { it.copy(guess = pick.title, guessKey = pick.key) }
        return DayCard.Ask(pick.line, Guesser.freeUntil(mine, now, zone))
    }

    /** Null if the calendars couldn't be listed just now. */
    fun sources(ctx: Context): Sources? = CalendarList.read(ctx)?.let(Guesser::sources)

    fun answer(ctx: Context, answer: Answer) = edit(ctx, LocalDate.now().toString()) { it.copy(answer = answer) }
    fun instead(ctx: Context, words: String) = edit(ctx, LocalDate.now().toString()) { it.copy(answer = Answer.Else, instead = words.trim()) }

    /** Your words for the day, or blank for skipped. */
    fun evening(ctx: Context, date: String, words: String) =
        edit(ctx, date) { it.copy(evening = words.trim(), eveningSkipped = words.isBlank()) }

    /** To-dos ticked, by the day they were ticked. */
    fun doneByDay(notes: List<String>): Map<String, List<String>> = notes.flatMap { TodoFormat.listTasks(it) }
        .filter { it.done }
        .mapNotNull { t ->
            val day = TICKED.find(t.text)?.groupValues?.get(1) ?: return@mapNotNull null
            day to Agenda.stripMeta(TodoFormat.parseTaskText(t.text).title)
        }
        .filter { it.second.isNotEmpty() }.groupBy({ it.first }, { it.second })
}
