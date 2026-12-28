package com.rohan.calmports.home

import android.content.Context
import com.rohan.calmports.calendar.CalendarReader
import com.rohan.calmports.days.DayKeeper
import com.rohan.calmports.inbox.CallReader
import com.rohan.calmports.inbox.InboxItem
import com.rohan.calmports.kula.SafeEdit
import com.rohan.calmports.ports.PortedApps
import com.rohan.calmports.vault.Vault
import com.rohan.calmports.vault.VaultStatus
import java.time.LocalDate
import java.time.ZoneId

/** Everything the home screen shows besides apps. Loaded off the main thread. */
data class HomeData(
    val agenda: List<AgendaGroup>,
    val dots: List<Dot>?,
    val calendarGranted: Boolean,
    val usageGranted: Boolean,
    val vaultConnected: Boolean,
    val calls: List<InboxItem> = emptyList(),
    val vaultStatus: VaultStatus = if (vaultConnected) VaultStatus.Connected else VaultStatus.Missing,
    val todoSnapshots: Map<String, SafeEdit.Snapshot> = emptyMap(),
    /** The calendar is allowed but could not be read just now. */
    val calendarFailed: Boolean = false,
    /** Every open to-do with a day, however far off, for the day and week views. */
    val todos: List<AgendaItem> = emptyList(),
    val undated: List<AgendaItem> = emptyList(),
    /** Finished to-dos, the last ones first. */
    val finished: List<AgendaItem> = emptyList(),
    /** To-dos ticked, by day. Null when Kula couldn't be read. */
    val done: Map<String, List<String>>? = null,
    /** Makes each reading its own, so views that look further ahead read again too. */
    val readAt: Long = 0,
) {
    companion object {
        fun load(ctx: Context, vault: Vault): HomeData {
            val today = LocalDate.now()
            val zone = ZoneId.systemDefault()
            val calendar = CalendarReader.granted(ctx)
            val usage = UsageReader.granted(ctx)
            val status = vault.vaultStatus()
            val todoFiles = if (status == VaultStatus.Connected) vault.todoFiles() else emptyList()
            val todoSnapshots = todoFiles.associate { it.rel to it.snapshot }
            val notes = todoFiles.map { it.rel to it.text }
            val events = if (calendar) CalendarReader.read(ctx, today, Agenda.HORIZON_DAYS, zone) else emptyList()
            val items = buildList {
                addAll(Agenda.fromEvents(events.orEmpty(), today, zone))
                if (status == VaultStatus.Connected) {
                    addAll(Agenda.fromTodoNotesWithSource(notes, today))
                }
            }
            val dots = if (usage) {
                val watched = PortedApps.watchOnOpen
                ActivityBar.hours(UsageReader.spans(ctx, today, zone), ActivityBar.DISTRACTING + watched, today, zone)
            } else null
            return HomeData(
                agenda = Agenda.merge(items, today),
                dots = dots,
                calendarGranted = calendar,
                usageGranted = usage,
                vaultConnected = status == VaultStatus.Connected,
                vaultStatus = status,
                todoSnapshots = todoSnapshots,
                calendarFailed = events == null,
                todos = Agenda.fromTodoNotesWithSource(notes, today, days = 3650),
                undated = Agenda.undated(notes),
                finished = Agenda.finished(notes),
                done = if (status == VaultStatus.Connected) DayKeeper.doneByDay(notes.map { it.second }) else null,
                readAt = System.currentTimeMillis(),
                calls = CallReader.missed(ctx),
            )
        }
    }
}
