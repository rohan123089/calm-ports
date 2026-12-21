package com.rohan.calmports.home

import android.content.Context
import com.rohan.calmports.calendar.CalendarReader
import com.rohan.calmports.inbox.CallReader
import com.rohan.calmports.inbox.InboxItem
import com.rohan.calmports.ports.PortedApps
import com.rohan.calmports.vault.Vault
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
) {
    companion object {
        fun load(ctx: Context, vault: Vault): HomeData {
            val today = LocalDate.now()
            val zone = ZoneId.systemDefault()
            val calendar = CalendarReader.granted(ctx)
            val usage = UsageReader.granted(ctx)
            val items = buildList {
                if (calendar) addAll(Agenda.fromEvents(CalendarReader.events(ctx, today, Agenda.HORIZON_DAYS, zone), today, zone))
                if (vault.hasVault()) addAll(Agenda.fromTodoFiles(vault.todoNotes(), today))
            }
            val dots = if (usage) {
                val watched = PortedApps.watchOnOpen
                ActivityBar.hours(UsageReader.spans(ctx, today, zone), ActivityBar.DISTRACTING + watched, today, zone)
            } else null
            return HomeData(Agenda.merge(items, today), dots, calendar, usage, vault.hasVault(), CallReader.missed(ctx))
        }
    }
}
