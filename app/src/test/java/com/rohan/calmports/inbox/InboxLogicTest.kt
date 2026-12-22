package com.rohan.calmports.inbox

import com.rohan.calmports.notify.Signal
import com.rohan.calmports.notify.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class InboxLogicTest {
    private fun item(
        who: String,
        at: Long = 1,
        kind: SourceKind = SourceKind.Message,
        isGroup: Boolean = false,
        signal: Signal = Signal.None,
        count: Int = 1,
        quiet: Boolean = false,
    ) = InboxItem("$kind|$who", "pkg-$kind", who, kind, count, at, quiet = quiet, isGroup = isGroup, signal = signal)

    private fun organize(vararg items: InboxItem, sorting: Sorting = Sorting(), filter: Group = Group.All) =
        InboxLogic.organize(items.toList(), sorting, filter, now = 1_000)

    private fun sectionOf(item: InboxItem, sorting: Sorting = Sorting()) = organize(item, sorting = sorting).single().section

    @Test fun aCallAndAChatFromOnePersonAreOneThread() {
        val t = organize(item("Mona", 5), item("mona ", 9, SourceKind.Call)).single()
        assertEquals(2, t.items.size)
        assertEquals(9L, t.at)
        assertEquals(Section.NeedsYou, t.section)
        assertEquals("Called you", t.reason)
    }

    @Test fun groupChatStaysApartFromAPersonOfTheSameName() {
        assertEquals(2, organize(item("Lab"), item("Lab", isGroup = true)).size)
    }

    @Test fun sections() {
        assertEquals(Section.People, sectionOf(item("Ann")))
        assertEquals(Section.NeedsYou, sectionOf(item("Ann", signal = Signal.Question)))
        assertEquals(Section.Groups, sectionOf(item("Study", isGroup = true, signal = Signal.Question)))
        assertEquals(Section.Email, sectionOf(item("Dr Lee", kind = SourceKind.Email)))
        assertEquals(Section.Updates, sectionOf(item("Canvas Notifications", kind = SourceKind.Email)))
        assertEquals(Section.Updates, sectionOf(item("no-reply@bank.com", kind = SourceKind.Email, signal = Signal.Urgent)))
        assertEquals(Section.Updates, sectionOf(item("72727")))
        assertEquals(Section.People, sectionOf(item("+1 (555) 010-9999", kind = SourceKind.Call)))
        assertEquals(Section.NeedsYou, sectionOf(item("+1 (555) 010-9999", kind = SourceKind.Call, count = 2)))
    }

    @Test fun silentNotificationsAreQuietEvenWhenTheyAsk() {
        assertEquals(Section.Quiet, sectionOf(item("Ann", quiet = true, signal = Signal.Question)))
        assertEquals(Section.NeedsYou, sectionOf(item("Ann", quiet = true), Sorting(important = setOf("ann"))))
    }

    @Test fun whatYouSaidAboutASenderWins() {
        val news = item("Canvas Notifications", kind = SourceKind.Email)
        val key = InboxLogic.senderKey(news.who)
        assertEquals(Section.NeedsYou, sectionOf(news, Sorting(important = setOf(key))))
        assertEquals(Section.Quiet, sectionOf(item("Ann", signal = Signal.Urgent), Sorting(quiet = setOf("ann"))))
        assertEquals(Section.Later, sectionOf(item("Ann"), Sorting(important = setOf("ann"), snoozedUntil = mapOf("ann" to 2_000L))))
        assertEquals(Section.People, sectionOf(item("Ann"), Sorting(snoozedUntil = mapOf("ann" to 500L))))
    }

    @Test fun orderedBySectionThenPriorityThenNewest() {
        val order = organize(
            item("Old", 1), item("New", 8), item("Asks", 9, signal = Signal.Question),
            item("Vip", 2), item("Urgent", 3, signal = Signal.Urgent), item("Kept", 1),
            sorting = Sorting(important = setOf("vip"), flagged = setOf("Message|Kept")),
        ).map { it.who }
        assertEquals(listOf("Kept", "Vip", "Urgent", "Asks", "New", "Old"), order)
    }

    @Test fun groupFilter() {
        val sorting = Sorting(groups = mapOf("ann" to Group.Work, "bob" to Group.Personal))
        val items = arrayOf(item("Ann"), item("Bob"), item("Cy"))
        assertEquals(3, organize(*items, sorting = sorting).size)
        assertEquals(listOf("Ann"), organize(*items, sorting = sorting, filter = Group.Work).map { it.who })
    }

    @Test fun homeCountsWhoIsWaitingButNotQuietOrPutOff() {
        val items = listOf(item("Ann"), item("Ann", 2, SourceKind.Call), item("Bob", quiet = true), item("Cy"), item("Canvas Notifications"))
        assertEquals(2, InboxLogic.waiting(items, Sorting(snoozedUntil = mapOf("cy" to 2_000L)), 1_000))
    }

    @Test fun storageRoundTrips() {
        val groups = mapOf("ann" to Group.Work, "a|b" to Group.Personal)
        assertEquals(groups, InboxLogic.decodeGroups(InboxLogic.encodeGroups(groups)))
        assertTrue(InboxLogic.decodeGroups(setOf("junk", "All|x", "Nope|y")).isEmpty())
        val times = mapOf("a|b" to 12L)
        assertEquals(times, InboxLogic.decodeTimes(InboxLogic.encodeTimes(times)))
        assertTrue(InboxLogic.decodeTimes(setOf("junk", "x|y")).isEmpty())
    }

    @Test fun snoozeChoicesDropThisEveningWhenItIsLate() {
        val utc = java.time.ZoneId.of("UTC")
        fun at(hour: Int) = java.time.LocalDateTime.of(2026, 12, 21, hour, 0).atZone(utc).toInstant().toEpochMilli()
        assertEquals(listOf("3 hours", "This evening", "Tomorrow"), InboxLogic.snoozes(at(9), utc).map { it.label })
        assertEquals(listOf("3 hours", "Tomorrow"), InboxLogic.snoozes(at(20), utc).map { it.label })
    }

    @Test fun missedCallsUseNameElseNumberNewestFirst() {
        val rows = listOf(
            CallRow("+1555", null, 10), CallRow("+1999", "Mona", 20), CallRow("+1555", "", 30), CallRow(null, null, 40),
        )
        val items = InboxLogic.callItems(rows, "dialer")
        assertEquals(listOf("+1555", "Mona"), items.map { it.who })
        assertEquals(2, items.first().count)
        assertEquals(30L, items.first().at)
        assertTrue(items.all { it.kind == SourceKind.Call && it.packageName == "dialer" })
    }
}

class ReplyStoreTest {
    @Before fun reset() = ReplyStore.clearAll()

    @Test fun sendsWhenActive() {
        var got: String? = null
        ReplyStore.put("k", "sbn1", ReplyHandle { got = it; true })
        assertEquals(ReplyResult.Sent, ReplyStore.reply("k", "hi"))
        assertEquals("hi", got)
    }

    @Test fun goneAfterNotificationRemoved() {
        ReplyStore.put("k", "sbn1", ReplyHandle { true })
        ReplyStore.removeBySbn("sbn1")
        assertEquals(ReplyResult.Gone, ReplyStore.reply("k", "hi"))
    }

    @Test fun blankAndFailureAreReported() {
        ReplyStore.put("k", "s", ReplyHandle { false })
        assertEquals(ReplyResult.Empty, ReplyStore.reply("k", "  "))
        assertEquals(ReplyResult.Failed, ReplyStore.reply("k", "hi"))
        assertEquals(ReplyResult.Gone, ReplyStore.reply("k", "hi"))
    }

    @Test fun throwingHandleIsFailure() {
        ReplyStore.put("k", "s", ReplyHandle { throw IllegalStateException() })
        assertEquals(ReplyResult.Failed, ReplyStore.reply("k", "hi"))
    }
}

class InboxKeepingTest {
    private fun item(key: String, at: Long) =
        InboxItem(key, "pkg", key, SourceKind.Message, 1, at, lines = listOf("secret"), links = listOf("https://x.test"), isGroup = true)

    @Test fun flaggedRowsOutliveTheirNotificationWithoutText() {
        val saved = InboxLogic.decodeFlag(InboxLogic.encodeFlag(item("a", 5)))!!
        assertTrue(saved.lines.isEmpty())
        assertTrue(saved.links.isEmpty())
        assertTrue(saved.isGroup)
        val all = InboxLogic.merge(emptyList(), emptyList(), listOf(saved))
        assertEquals(listOf("a"), all.map { it.key })
        assertTrue(all[0].gone)
        assertEquals(0, InboxLogic.waiting(all, Sorting(), 1_000))
    }

    @Test fun aClearedCallStaysClearedUntilTheyRingAgain() {
        val calls = InboxLogic.callItems(listOf(CallRow("+1", "Mum", 10)), "dialer")
        assertTrue(InboxLogic.merge(emptyList(), calls, clearedCalls = mapOf("call|Mum" to 10L)).isEmpty())
        val again = InboxLogic.callItems(listOf(CallRow("+1", "Mum", 11)), "dialer")
        assertEquals(1, InboxLogic.merge(emptyList(), again, clearedCalls = mapOf("call|Mum" to 10L)).size)
    }
}

class InboxHandOffTest {
    private fun thread(vararg items: InboxItem) = InboxLogic.organize(items.toList(), Sorting(), Group.All, 1_000).single()

    private fun mail(vararg lines: String) =
        InboxItem("k", "gm", "Dr Lee", SourceKind.Email, 1, 1, lines = lines.toList())

    @Test fun headlineIsTheSenderAndTheNewestSubject() {
        assertEquals("Dr Lee: Journal club Friday", InboxLogic.headline(thread(mail("old", "Journal club Friday\nRoom 4 at 12"))))
        assertEquals("Dr Lee", InboxLogic.headline(thread(mail())))
        assertEquals("Dr Lee: ".length + 80, InboxLogic.headline(thread(mail("x".repeat(200)))).length)
    }

    @Test fun headlineLeavesTheLinkOut() {
        assertEquals("Dr Lee: the menu", InboxLogic.headline(thread(mail("the menu: https://x.test/m"))))
        assertEquals("Dr Lee", InboxLogic.headline(thread(mail("https://x.test/m"))))
    }

    @Test fun aMissedCallAsksYouToCallBack() {
        assertEquals("Call back Mum", InboxLogic.headline(thread(InboxItem("call|Mum", "d", "Mum", SourceKind.Call, 1, 1))))
    }

    @Test fun eventNotesKeepTheWholeText() {
        assertEquals("Journal club\nRoom 4 at 12", InboxLogic.eventNotes(thread(mail("Journal club\nRoom 4 at 12"))))
    }
}
