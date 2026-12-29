package com.rohan.calmports.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.github.takahirom.roborazzi.captureRoboImage
import com.rohan.calmports.agents.Agent
import com.rohan.calmports.agents.AgentNote
import com.rohan.calmports.agents.AgentTestActions
import com.rohan.calmports.agents.AgentTestContent
import com.rohan.calmports.agents.AgentTestUi
import com.rohan.calmports.agents.Outcome
import com.rohan.calmports.agents.RunResult
import com.rohan.calmports.apps.AppsActions
import com.rohan.calmports.apps.AppsContent
import com.rohan.calmports.apps.AppsUi
import com.rohan.calmports.calendar.CalendarActions
import com.rohan.calmports.calendar.CalendarContent
import com.rohan.calmports.calendar.CalendarUi
import com.rohan.calmports.days.Answer
import com.rohan.calmports.days.Day
import com.rohan.calmports.days.DayCard
import com.rohan.calmports.days.DaysActions
import com.rohan.calmports.days.DaysContent
import com.rohan.calmports.days.DaysUi
import com.rohan.calmports.days.Use
import com.rohan.calmports.home.AgendaGroup
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.Dot
import com.rohan.calmports.home.HomeActions
import com.rohan.calmports.home.HomeContent
import com.rohan.calmports.home.HomeUi
import com.rohan.calmports.home.Kind
import com.rohan.calmports.inbox.Group
import com.rohan.calmports.inbox.InboxActions
import com.rohan.calmports.inbox.InboxContent
import com.rohan.calmports.inbox.InboxItem
import com.rohan.calmports.inbox.InboxLogic
import com.rohan.calmports.inbox.InboxUi
import com.rohan.calmports.inbox.Sorting
import com.rohan.calmports.modes.Mode
import com.rohan.calmports.modes.ModeAppsPage
import com.rohan.calmports.modes.ModePage
import com.rohan.calmports.modes.ModeTimesPage
import com.rohan.calmports.modes.Modes
import com.rohan.calmports.modes.ModesContent
import com.rohan.calmports.modes.ModesScreen
import com.rohan.calmports.modes.Pick
import com.rohan.calmports.modes.Schedule
import com.rohan.calmports.modes.TimeWindow
import com.rohan.calmports.notify.Signal
import com.rohan.calmports.notify.SourceKind
import com.rohan.calmports.ports.FeedLimit
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.reader.interpret.ActionSpec
import com.rohan.calmports.reader.interpret.FieldBlock
import com.rohan.calmports.reader.interpret.ItemBlock
import com.rohan.calmports.reader.interpret.ListRegion
import com.rohan.calmports.reader.interpret.ScreenModel
import com.rohan.calmports.reader.interpret.TextBlock
import com.rohan.calmports.reader.interpret.Tone
import com.rohan.calmports.setup.AppSwitch
import com.rohan.calmports.setup.AppsSettingsContent
import com.rohan.calmports.setup.AppSettingsUi
import com.rohan.calmports.setup.ConnectionsContent
import com.rohan.calmports.setup.CalmOffContent
import com.rohan.calmports.setup.GesturesContent
import com.rohan.calmports.setup.SettingsActions
import com.rohan.calmports.setup.SettingsContent
import com.rohan.calmports.setup.SettingsUi
import com.rohan.calmports.setup.SetupContent
import com.rohan.calmports.setup.setupSummary
import com.rohan.calmports.setup.Step
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Draws each screen with made-up data into build/screenshots, to check the layout without a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun shoot(name: String, content: @Composable () -> Unit) {
        compose.setContent { CalmTheme { content() } }
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    private fun app(name: String) = PortedApp(name, name, name.lowercase())
    private val apps = listOf("Camera", "Chrome", "Gmail", "Messages", "Outlook", "Phone", "WhatsApp", "YouTube").map(::app)
    private val today = LocalDate.of(2026, 12, 21)

    private val standup = AgendaItem("2026-12-21", "15:00", "Standup", Kind.Event, endTime = "15:30", location = "Room 2", eventId = 1)
    private val call = AgendaItem("2026-12-21", "17:00", "Call mum", Kind.Todo)
    private val groups = listOf(
        AgendaGroup("Overdue", listOf(AgendaItem("2026-12-18", "", "Send the form", Kind.Todo))),
        AgendaGroup("Today", listOf(AgendaItem("2026-12-21", "", "Holiday", Kind.Event), standup, call)),
        AgendaGroup("Tomorrow", listOf(AgendaItem("2026-12-22", "09:00", "Lecture: renal physiology", Kind.Event, endTime = "10:00", location = "Hall B"))),
    )

    private val home = HomeUi(
        now = LocalDateTime.of(2026, 12, 21, 14, 32),
        mode = "Work",
        dots = List(24) { if (it in 7..14) (if (it == 12) Dot.Distracted else Dot.Used) else Dot.Quiet },
        next = listOf("Today" to standup, "Today" to call, "Overdue" to groups[0].items[0]),
        waiting = 3,
        toPlace = 2,
        weather = "57° · Partly cloudy",
        pinned = listOf("Phone", "Messages", "WhatsApp", "Canvas").map(::app),
    )

    @Test fun home() = shoot("home") { HomeContent(home, object : HomeActions {}) }

    private fun homeDay(card: DayCard): @Composable () -> Unit = { HomeContent(home.copy(day = card), object : HomeActions {}) }
    private val ask = DayCard.Ask("Micro exam is in 4 days. Work on it?", "Free until 15:00")
    @Test fun homeDayOffer() = shoot("home-day-offer", homeDay(DayCard.Offer))
    @Test fun homeDayAsk() = shoot("home-day-ask", homeDay(ask))
    @Test fun homeDayHeld() = shoot("home-day-held", homeDay(DayCard.Held("Micro exam")))
    @Test fun homeDayEvening() = shoot("home-day-evening", homeDay(DayCard.Evening("2026-12-21", false)))
    @Test
    @Config(qualifiers = "w360dp-h640dp-320dpi")
    fun homeDaySmallPhone() = shoot("home-day-small", homeDay(ask))
    @Test fun yourDays() = shoot("your-days") {
        fun use(app: String, minutes: Long) = Use(app, 0, minutes * 60_000)
        DaysContent(
            DaysUi(
                on = true,
                days = listOf(
                    Day("2026-12-21", listOf(use("Chrome", 72), use("YouTube", 41), use("WhatsApp", 18)), done = listOf("a", "b"), guess = "Micro exam", guessKey = "k", answer = Answer.Yes, evening = "Two hours of micro, then fixing the launcher"),
                    Day("2026-12-20", listOf(use("YouTube", 95)), guess = "Send the form", guessKey = "k", answer = Answer.Else, instead = "Dinner with friends", eveningSkipped = true),
                ),
            ),
            object : DaysActions {},
            startOpen = setOf("2026-12-21"),
        )
    }

    @Test fun agentTest() = shoot("agent-test") {
        AgentTestContent(
            AgentTestUi(
                apps = Agent.entries.filter { it != Agent.Instinct }.associateWith { app(it.label) },
                screenAccess = true,
                results = mapOf(
                    Agent.Claude to RunResult(Outcome.Sent, sending = true, millis = 4_200, newChat = true),
                    Agent.ChatGpt to RunResult(Outcome.SignedOut, sending = false, millis = 2_100),
                ),
                notes = listOf(AgentNote("k", Agent.Claude, 0, running = false, canReply = true)),
            ),
            object : AgentTestActions {},
        )
    }

    private val agentsReady = Agent.entries.associateWith { if (it == Agent.ChatGpt) com.rohan.calmports.agents.Readiness.Missing else com.rohan.calmports.agents.Readiness.Ready }
    private fun memo(setUp: (com.rohan.calmports.memo.MemoState) -> Unit): @Composable () -> Unit = {
        val s = androidx.compose.runtime.remember { com.rohan.calmports.memo.MemoState().also(setUp) }
        com.rohan.calmports.memo.MemoContent(s, "Have Claude plan the agents page", 0.7f, false, agentsReady, emptyList(), "Next", object : com.rohan.calmports.memo.MemoActions {}, autoFocus = false)
    }

    @Test fun memoRecording() = shoot("memo-recording", memo { it.stage = com.rohan.calmports.memo.MemoStage.Recording })
    @Test fun memoTyping() = shoot("memo-typing", memo { it.type("Plan the quiz page") })
    @Test fun memoCheck() = shoot("memo-check", memo {
        it.check(com.rohan.calmports.memo.MemoParser.parse("Have Claude plan the agents page, then have Antigravity build it. Ask ChatGPT to check it. Remind me to pack", Agent.entries.toSet(), "2026-12-24"))
    })

    private val planning = com.rohan.calmports.plan.Template(1, "Plan tomorrow", listOf("First", "Then", "Later"))
    @Test fun homeNow() = shoot("home-now", homeDay(DayCard.Now("2026-12-21", 0, "First", "Approach to Edema")))
    @Test
    @Config(qualifiers = "w360dp-h640dp-320dpi")
    fun homeNowSmall() = shoot("home-now-small", homeDay(DayCard.Now("2026-12-21", 0, "First", "Approach to Edema")))
    @Test fun templateFill() = shoot("template-fill", memo {
        val f = com.rohan.calmports.memo.Filling(
            planning, today, listOf("Send the form", "Ten questions on edema", "Buy a towel").map { t -> com.rohan.calmports.plan.Choice(t) }, listOf("Approach to Edema", "", ""),
        )
        f.at = 1
        it.fill(f)
    })
    private val longWords = "Watch Approach to Edema and fill in the comparison table for heart, liver and kidney causes before lunch"
    private fun filling(values: List<String>, at: Int) = memo {
        val f = com.rohan.calmports.memo.Filling(
            planning, today, listOf("Send the form", "Ten questions on edema", longWords, "Buy a towel").map { t -> com.rohan.calmports.plan.Choice(t) }, values,
        )
        f.at = at
        it.fill(f)
    }
    @Test fun templateFillEmpty() = shoot("template-fill-empty", filling(listOf("", "", ""), -1))
    @Test
    @Config(qualifiers = "w360dp-h640dp-320dpi")
    fun templateFillSmall() = shoot("template-fill-small", filling(listOf(longWords, "", ""), 1))
    /** About the room left above a keyboard, with the phone's text at its largest usual size. */
    @Test
    @Config(qualifiers = "w360dp-h380dp-320dpi", fontScale = 1.3f)
    fun templateFillKeyboard() {
        val screen = filling(listOf("Approach to Edema", "", ""), 1)
        compose.setContent { CalmTheme { screen() } }
        compose.mainClock.advanceTimeBy(1_500)
        compose.onRoot().captureRoboImage("build/screenshots/template-fill-keyboard.png")
    }
    @Test
    @Config(qualifiers = "w360dp-h640dp-320dpi", fontScale = 1.3f)
    fun homeNowLong() = shoot("home-now-long", { HomeContent(home.copy(day = DayCard.Now("2026-12-21", 0, "First", longWords), memoStatus = "Done, and ticked in To-do", memoAction = "Undo"), object : HomeActions {}) })
    @Test fun homePlanTonight() = shoot("home-plan-tonight") {
        val plan = AgendaItem("2026-12-21", "21:30", "Plan tomorrow", Kind.Event, startMs = 1)
        HomeContent(home.copy(now = LocalDateTime.of(2026, 12, 21, 21, 32), next = listOf("Today" to plan, "Today" to call)), object : HomeActions {})
    }
    @Test fun memoWithTemplates() = shoot("memo-templates") {
        val s = androidx.compose.runtime.remember { com.rohan.calmports.memo.MemoState().also { it.type("") } }
        com.rohan.calmports.memo.MemoContent(s, "", 0f, false, agentsReady, emptyList(), "Next", object : com.rohan.calmports.memo.MemoActions {}, autoFocus = false, templates = listOf(planning))
    }
    @Test
    @Config(qualifiers = "w360dp-h640dp-320dpi", fontScale = 1.3f)
    fun templateNewSmall() = shoot("template-new-small") {
        com.rohan.calmports.plan.TemplatesContent(emptyList(), object : com.rohan.calmports.plan.TemplatesActions {}, startWith = com.rohan.calmports.plan.Template(2, "", emptyList()))
    }
    @Test fun templates() = shoot("templates") { com.rohan.calmports.plan.TemplatesContent(listOf(planning), object : com.rohan.calmports.plan.TemplatesActions {}) }
    @Test fun templateNew() = shoot("template-new") {
        com.rohan.calmports.plan.TemplatesContent(emptyList(), object : com.rohan.calmports.plan.TemplatesActions {}, startWith = com.rohan.calmports.plan.Template(2, "", emptyList()))
    }

    @Test fun homeUnfinished() = shoot("home-unfinished") {
        HomeContent(HomeUi(now = home.now, needsSetup = true), object : HomeActions {})
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-320dpi")
    fun homeSmallPhone() = shoot("home-small") { HomeContent(home, object : HomeActions {}) }

    @Test fun apps() = shoot("apps") {
        AppsContent(
            AppsUi(
                apps,
                calm = setOf("whatsapp", "youtube"),
                favorites = listOf("phone", "messages", "whatsapp", "gmail", "outlook", "camera"),
            ),
            object : AppsActions {},
            autoFocus = false,
        )
    }

    private fun shelf(name: String, pulls: Int, hidden: Set<String>, archived: List<PortedApp>) {
        val ui = AppsUi(
            apps.filter { it.packageName !in hidden }, searchable = apps + archived,
            favorites = listOf("phone", "messages", "whatsapp", "gmail") + archived.take(1).map { it.packageName }, hidden = hidden, archived = archived,
        )
        compose.setContent { CalmTheme { AppsContent(ui, object : AppsActions {}, autoFocus = false) } }
        repeat(pulls) { compose.onNodeWithContentDescription("Hidden and archived apps").performClick(); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }
    private val away = listOf("Maps", "Parking", "Transit").map(::app)
    @Test fun appsShelfClosed() = shelf("apps-shelf-closed", 0, setOf("youtube", "chrome"), away)
    @Test fun appsShelfHidden() = shelf("apps-shelf-hidden", 1, setOf("youtube", "chrome"), away)
    @Test fun appsShelfArchived() = shelf("apps-shelf-archived", 2, setOf("youtube", "chrome"), away)
    @Test fun appsShelfEmpty() = shelf("apps-shelf-empty", 1, emptySet(), emptyList())

    @Test fun appsOffer() = shoot("apps-offer") {
        AppsContent(AppsUi(apps, query = "call mum tomorrow at 5pm", offer = "Add to-do: call mum  \u00B7 Tomorrow 17:00"), object : AppsActions {}, autoFocus = false)
    }

    @Test fun appsSearch() = shoot("apps-search") {
        AppsContent(AppsUi(apps, query = "cam"), object : AppsActions {}, autoFocus = false)
    }

    @Test fun appsSearchSuggestions() = shoot("apps-search-suggestions") {
        AppsContent(
            AppsUi(
                apps, query = "ortho", ghost = "static hypotension",
                suggestions = listOf(
                    com.rohan.calmports.home.Suggestion("orthostatic hypotension", recent = true),
                    com.rohan.calmports.home.Suggestion("orthopedic surgeon"),
                    com.rohan.calmports.home.Suggestion("orthodontist near me"),
                ),
            ),
            object : AppsActions {},
            autoFocus = false,
        )
    }

    @Test fun appsSearchUniversal() = shoot("apps-search-universal") {
        val hits = listOf(
            com.rohan.calmports.home.SearchResult(
                com.rohan.calmports.home.SearchEntry("cal:1", com.rohan.calmports.home.SearchKind.Calendar, "Dentist appointment", "10:00 · Main St · Work", trailing = "Tomorrow"),
                85,
            ),
            com.rohan.calmports.home.SearchResult(
                com.rohan.calmports.home.SearchEntry("todo:1", com.rohan.calmports.home.SearchKind.Todo, "Confirm dentist insurance", "To-do", trailing = "Today"),
                70,
            ),
            com.rohan.calmports.home.SearchResult(
                com.rohan.calmports.home.SearchEntry("note:1", com.rohan.calmports.home.SearchKind.Note, "Dental questions", "note · Ask about night guard", trailing = "2026-12-20"),
                55,
            ),
            com.rohan.calmports.home.SearchResult(
                com.rohan.calmports.home.SearchEntry("inbox:1", com.rohan.calmports.home.SearchKind.Inbox, "Dr. Shah", "Gmail · Confirming your appointment", trailing = "2"),
                50,
            ),
        )
        AppsContent(
            AppsUi(apps, query = "dentist", localResults = hits),
            object : AppsActions {},
            autoFocus = false,
        )
    }

    private fun keep(name: String, color: String, body: String, extra: String = "") = com.rohan.calmports.keep.KeepNote("Keep/$name.md",
        "---\ntype: keep-card\nkind: note\ncolor: $color\npinned: ${name == "a"}\narchived: false\nlabels: [clinic]\n$extra---\n$body\n")
    private fun sync(name: String, paired: Boolean) = shoot(name) {
        val at = 1_800_000_000_000L
        com.rohan.calmports.sync.SyncContent(com.rohan.calmports.sync.KulaSync.Status(paired, at - 180_000, ""), at, folder = true, busy = false, notice = "", onBack = {}, onPair = {}, onSync = {}, onUnpair = {})
    }
    @Test fun syncConnect() = sync("sync-connect", false)
    @Test fun syncOn() = sync("sync-on", true)
    @Test fun keepWall() = shoot("keep-wall") {
        com.rohan.calmports.keep.KeepWall(
            listOf(
                keep("a", "butter", "Lab door code\n\nAsk at the front desk if it changes"), keep("b", "sage", "Shop\n\n- [ ] milk\n- [ ] eggs\n- [x] rice"),
                keep("c", "sky", "Renal\n\nWhat the loop does, in one drawing. Redo this after the lecture and compare."), keep("d", "plain", "Book the car in"), keep("e", "rose", "- [ ] ring mum\n- [ ] post the form"),
            ),
            "", false, photo = { _, _ -> }, act = object : com.rohan.calmports.keep.KeepActions {},
        )
    }
    @Test fun keepNote() = shoot("keep-note") {
        com.rohan.calmports.keep.KeepEditor(keep("b", "sage", "Shop\n\n- [ ] milk\n- [ ] eggs\n- [x] rice"), photo = { _, _ -> }, act = object : com.rohan.calmports.keep.EditorActions {})
    }
    private fun keepNote(name: String, body: String) = com.rohan.calmports.keep.KeepNote("Keep/$name.md", "---\ntype: keep-card\nkind: note\n---\n$body\n")
    private fun memoInboxUi(): com.rohan.calmports.memo.MemoInboxUi {
        fun card(t: String, to: String, line: String = "", day: String = "2026-12-21", into: String = "") = com.rohan.calmports.vault.InboxCard("Inbox/$t.md", t, t, to, line, "${day}T10:00:00", into)
        val milk = card("Buy milk", "To-do", "- [ ] Buy milk 📅 2026-12-22").copy(words = "Remind me to buy milk tomorrow")
        val keep = listOf(keepNote("a", "Clinic\n\nLab code is on the door"), keepNote("b", "Groceries\n\n- [ ] eggs\n- [ ] rice"), keepNote("c", "Trip ideas"))
        fun todo(day: String, t: String, raw: String) = AgendaItem(day, "", t, Kind.Todo, sourceRel = "Todo/To-do.md", rawTaskText = raw)
        return com.rohan.calmports.memo.MemoInboxUi(
            "2026-12-21",
            listOf(card("Oat milk for the groceries", ""), card("Call the dentist", ""), milk, card("Lab code is on the door", "Keep", into = "Keep/a.md"), card("Plan the quiz page", "Claude", day = "2026-12-20")),
            todos = listOf(todo("2026-12-22", "Buy milk", "Buy milk 📅 2026-12-22"), todo("2026-12-19", "Send the form", "Send the form 📅 2026-12-19"), todo("", "Fix the lamp", "Fix the lamp")),
            keep = keep, events = 5, reading = 12, names = keep.associate { it.rel to it.name },
            finished = listOf(todo("2026-12-21", "Email Dr. Shah", "Email Dr. Shah ✅ 2026-12-21"), todo("2026-12-20", "Return the book", "Return the book ✅ 2026-12-20")),
            agents = com.rohan.calmports.agents.Agent.entries.associateWith { if (it.packageName != null) com.rohan.calmports.agents.Readiness.Ready else com.rohan.calmports.agents.Readiness.Missing },
            chats = listOf(com.rohan.calmports.agents.AgentJob(1, com.rohan.calmports.memo.Place.Claude, "Plan the quiz page", "", com.rohan.calmports.agents.JobState.Sent, anchor = "x")),
            sources = mapOf("Buy milk" to milk), inPlan = mapOf("Buy milk 📅 2026-12-22" to "First in tomorrow's plan"),
        )
    }
    private val asked = mutableListOf<String>()
    private val sorting = mutableListOf<Boolean>()
    private val inboxActions = object : com.rohan.calmports.memo.MemoInboxActions {
        override fun move(cards: List<com.rohan.calmports.vault.InboxCard>, to: String, words: String?, labels: List<String>?) { asked += "${words ?: cards.single().title} > $to" + labels.orEmpty().joinToString("") { " #$it" } }
        override fun addTo(cards: List<com.rohan.calmports.vault.InboxCard>, note: com.rohan.calmports.keep.KeepNote, words: String?) { asked += "${words ?: cards.single().title} > ${note.name}" }
        override fun handTo(cards: List<com.rohan.calmports.vault.InboxCard>, to: com.rohan.calmports.agents.Agent, chat: com.rohan.calmports.agents.AgentJob?, ask: String, words: String?) {
            asked += "${words ?: cards.joinToString("+") { it.title }} > ${to.label}${chat?.let { " in ${it.title}" }.orEmpty()}: $ask"
        }
        override fun fix(agent: com.rohan.calmports.agents.Agent) { asked += "fix ${agent.label}" }
        override fun busy(on: Boolean) { sorting += on }
        override fun reword(card: com.rohan.calmports.vault.InboxCard, words: String) { asked += "${card.title} = $words" }
        override fun tick(todo: AgendaItem) { asked += "tick ${todo.title}" }
        override fun reopen(todo: AgendaItem) { asked += "reopen ${todo.title}" }
        override fun deleteTodo(todo: AgendaItem) { asked += "delete ${todo.title}" }
        override fun openNote(rel: String) { asked += "open $rel" }
    }
    private fun picture(name: String) { compose.waitForIdle(); compose.onRoot().captureRoboImage("build/screenshots/$name.png") }
    private fun tapOn(words: String) { compose.onAllNodesWithText(words).onFirst().performClick(); compose.waitForIdle() }
    private fun memoInboxPage() = compose.setContent { CalmTheme { com.rohan.calmports.memo.MemoInboxContent(memoInboxUi(), inboxActions) } }
    private val field get() = compose.onNodeWithContentDescription("Words, tap to change")

    @Test fun memoInbox() = shoot("memo-inbox") { com.rohan.calmports.memo.MemoInboxContent(memoInboxUi().copy(notice = "Deleted", canUndo = true), inboxActions) }
    @Test fun inboxToAKeepNote() {
        memoInboxPage()
        tapOn("Oat milk for the groceries")
        picture("memo-inbox-card")
        tapOn("Keep")
        picture("memo-inbox-keep")
        tapOn("Groceries")
        tapOn("Oat milk for the groceries")
        tapOn("Keep")
        tapOn("Shopping")
        picture("memo-inbox-keep-label")
        tapOn("New note")
        // From the place it is in, back to its note.
        tapOn("Keep")
        compose.onAllNodesWithText("Lab code is on the door").onLast().performClick()
        compose.waitForIdle()
        tapOn("Show")
        org.junit.Assert.assertEquals(listOf("Oat milk for the groceries > Groceries", "Oat milk for the groceries > Keep #Shopping", "open Keep/a.md"), asked)
    }
    @Test fun inboxToAnAgent() {
        memoInboxPage()
        tapOn("Oat milk for the groceries")
        field.performTextReplacement("Goat milk")
        picture("memo-inbox-agents-row")
        tapOn("Agents")
        picture("memo-inbox-agents")
        tapOn("Antigravity")
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextReplacement("Find the cheapest")
        tapOn("ChatGPT")
        tapOn("Call the dentist")
        tapOn("Agents")
        tapOn("Plan the quiz page")
        org.junit.Assert.assertEquals(listOf("fix Antigravity", "Goat milk > ChatGPT: Find the cheapest", "Call the dentist > Claude in Plan the quiz page: "), asked)
        // Nothing is sent while something is still open.
        org.junit.Assert.assertEquals(listOf(false, true, false, true, false), sorting)
    }
    @Test @org.robolectric.annotation.Config(qualifiers = "w320dp-h568dp-320dpi", fontScale = 1.3f)
    fun inboxToAnAgentSmall() {
        memoInboxPage()
        tapOn("Oat milk for the groceries")
        compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).onFirst().performScrollToNode(androidx.compose.ui.test.hasText("Agents"))
        picture("memo-inbox-agents-row-small")
        tapOn("Agents")
        picture("memo-inbox-agents-small")
    }
    /** The smallest phone and the largest text people really use. */
    @Test @org.robolectric.annotation.Config(qualifiers = "w320dp-h568dp-320dpi", fontScale = 1.3f)
    fun memoInboxSmall() {
        compose.setContent { CalmTheme { com.rohan.calmports.memo.MemoInboxContent(memoInboxUi().copy(notice = "Deleted, and taken out of To-do", canUndo = true), inboxActions) } }
        picture("memo-inbox-small")
        tapOn("Oat milk for the groceries")
        tapOn("Keep")
        picture("memo-inbox-keep-small")
        tapOn("Back")
        tapOn("Back")
        tapOn("To-do")
        compose.onAllNodesWithText("Buy milk").onLast().performClick()
        compose.waitForIdle()
        tapOn("Show")
        picture("todo-small")
    }
    @Test fun wordsCanBePutRight() {
        memoInboxPage()
        tapOn("Oat milk for the groceries")
        field.performTextReplacement("Goat milk")
        tapOn("To-do")
        tapOn("Oat milk for the groceries")
        field.performTextReplacement("Coat")
        tapOn("Back")
        tapOn("Oat milk for the groceries")
        field.performTextReplacement(" ")
        tapOn("Back")
        org.junit.Assert.assertEquals(listOf("Goat milk > To-do", "Oat milk for the groceries = Coat"), asked)
    }
    @Test fun oneByOneBringsUpTheNext() {
        memoInboxPage()
        tapOn("Sort one by one")
        picture("memo-inbox-one-by-one")
        compose.onAllNodesWithText("Call the dentist").assertCountEquals(0)
        Thread.sleep(400)
        tapOn("To-do")
        field.assertTextContains("Call the dentist")
        // The same tap again, too soon, is not meant for this one.
        tapOn("To-do")
        org.junit.Assert.assertEquals(listOf("Oat milk for the groceries > To-do"), asked)
        tapOn("Back")
        tapOn("Sort one by one")
    }
    @Test fun todoShowsWhatIsDoneAndWhereItCameFrom() {
        memoInboxPage()
        tapOn("To-do")
        compose.onAllNodesWithText("Buy milk").onLast().performClick()
        compose.waitForIdle()
        tapOn("Show")
        compose.onAllNodesWithText("Remind me to buy milk tomorrow").onFirst().assertExists()
        picture("todo-open")
        compose.onNodeWithContentDescription("Done: Buy milk").performClick()
        tapOn("Done 2")
        picture("todo-done")
        compose.onNodeWithContentDescription("Not done: Return the book").performClick()
        compose.onAllNodesWithText("Email Dr. Shah").onFirst().performTouchInput { swipeLeft() }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(listOf("tick Buy milk", "reopen Return the book", "delete Email Dr. Shah"), asked)
    }
    @Test fun reader() = shoot("reader") {
        com.rohan.calmports.read.ReaderContent(
            com.rohan.calmports.read.Reading("Why the river turned green", "A. Writer, smallpaper.org, 6 min",
                "On Saturday the river was green again, and nobody on the bridge seemed surprised by it.\n\n## The dye\n\nIt starts out **orange**.\n\n- [Riverwalk](https://example.com), best seen from the south side\n- The lock at Wolf Point\n\n> It fades by Monday."),
            false, "", "", androidx.compose.foundation.lazy.rememberLazyListState(), {}, {}, {},
        )
    }
    private fun sort(link: com.rohan.calmports.read.SavedLink?, went: List<String>) = @Composable {
        com.rohan.calmports.read.SortLinksContent(
            link, "3 of 5", went, left = 37, more = true, words = "", onWords = {}, notice = "", onPut = {}, onLetGo = {}, onSkip = {},
            onOpen = {}, onUndo = {}, onMore = {}, onClose = {}, post = { ListRow(it.name, detail = it.url) },
        )
    }
    @Test fun sortLinks() = shoot("sort-links", sort(com.rohan.calmports.read.SavedLink("https://www.instagram.com/reel/abc/", "", ""), listOf("Recipes", "Places")))
    @Test fun sortLinksDone() = shoot("sort-links-done", sort(null, listOf("Recipes", "Recipes", "Places", "Study", "Let go")))

    @Test fun inbox() = shoot("inbox") {
        val now = today.atTime(14, 32).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val items = listOf(
            InboxItem("a", "whatsapp", "Priya", SourceKind.Message, 2, now - 1_320_000, lines = listOf("are we still on for 6?", "the menu: https://example.com/menu"), signal = Signal.Question, links = listOf("https://example.com/menu")),
            InboxItem("b", "outlook", "Dr. Shah", SourceKind.Email, 1, now - 12_600_000),
            InboxItem("c", "dialer", "Mum", SourceKind.Call, 1, now - 17_520_000, number = "+1"),
            InboxItem("d", "gmail", "Library", SourceKind.Email, 3, now - 90_000_000, quiet = true),
        )
        InboxContent(
            InboxUi(
                threads = InboxLogic.organize(items, Sorting(), Group.All, now),
                expanded = "priya",
                appLabels = mapOf("whatsapp" to "WhatsApp", "outlook" to "Outlook", "gmail" to "Gmail"),
                now = now,
            ),
            object : InboxActions { override fun canReply(item: InboxItem) = item.key == "a" },
        )
    }

    @Test fun calendar() = shoot("calendar") { CalendarContent(CalendarUi(today, groups), object : CalendarActions {}, com.rohan.calmports.calendar.CalendarGridState()) }

    private fun ms(day: Int, hour: Int, minute: Int = 0) = today.withDayOfMonth(day).atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val busy = listOf(
        com.rohan.calmports.home.CalEvent("Lecture: renal physiology", ms(21, 9), ms(21, 10), false, "School", 1, "Hall B", 0xFF039BE5.toInt()),
        com.rohan.calmports.home.CalEvent("Standup", ms(21, 15), ms(21, 15, 30), false, "School", 2, "Room 2", 0xFF33B679.toInt()),
        com.rohan.calmports.home.CalEvent("Jazz Piano Hour", ms(23, 15), ms(23, 16), false, "Trip", 3, "419 Decatur St", 0xFF8E24AA.toInt()),
        com.rohan.calmports.home.CalEvent("Dinner", ms(23, 15, 30), ms(23, 17), false, "Trip", 4, "", 0xFFF4511E.toInt()),
        com.rohan.calmports.home.CalEvent("Stay at #2 French Quarter", java.time.Instant.parse("2026-12-22T00:00:00Z").toEpochMilli(), java.time.Instant.parse("2026-12-27T00:00:00Z").toEpochMilli(), true, "Trip", 5, "", 0xFF7CB342.toInt()),
    )
    private fun view(days: Int) = @Composable {
        CalendarContent(CalendarUi(today, groups, now = today.atTime(14, 32), events = busy, todos = listOf(call)), object : CalendarActions {}, androidx.compose.runtime.remember { com.rohan.calmports.calendar.CalendarGridState(days) })
    }
    @Test fun calendarWeek() = shoot("calendar-week", view(7))
    @Test fun calendarDay() = shoot("calendar-day", view(1))
    @Test fun calendarThreeDays() = shoot("calendar-3-days", view(3))

    @Test fun event() = shoot("event") {
        val item = AgendaItem("2026-12-23", "15:00", "Jazz Piano Hour", Kind.Event, location = "419 Decatur St", eventId = 3, startMs = ms(23, 15), endMs = ms(23, 16), color = 0xFF8E24AA.toInt())
        com.rohan.calmports.calendar.EventContent(
            com.rohan.calmports.calendar.EventUi(
                item, today,
                com.rohan.calmports.calendar.EventDetails(
                    item, com.rohan.calmports.calendar.EventSource("Outlook", "x", true), "Calendar", "me@example.org", notes = "Doors at 14:30.",
                    links = listOf(com.rohan.calmports.calendar.EventLink("Open Eventbrite", "https://eventbrite.com/1")),
                ),
            ),
            object : com.rohan.calmports.calendar.EventActions {},
        )
    }

    @Test fun calendarSettings() = shoot("calendar-settings") {
        com.rohan.calmports.calendar.CalendarSettingsContent(
            com.rohan.calmports.calendar.CalendarSettingsUi(
                calendars = listOf(
                    com.rohan.calmports.calendar.PhoneCalendar(1, "me@gmail.com", "me@gmail.com", "Google Calendar", 0xFF039BE5.toInt(), true),
                    com.rohan.calmports.calendar.PhoneCalendar(2, "Holidays", "me@gmail.com", "Google Calendar", 0xFF0B8043.toInt(), false),
                ),
                outlookInstalled = true, colors = listOf(com.rohan.calmports.calendar.ColorUse(0xFF039BE5.toInt(), "Standup, Lecture")),
            ),
            object : com.rohan.calmports.calendar.CalendarSettingsActions {},
        )
    }

    @Test fun setup() = shoot("setup") { SetupContent(setOf(Step.Calendar, Step.Kula), onDone = {}) {} }

    @Test fun settings() = shoot("settings") {
        SettingsContent(
            SettingsUi(setupSummary(setOf(Step.Notifications, Step.Accessibility, Step.Calendar, Step.Kula), emptySet()), "Study", true, "6 pinned, 5 in Inbox, 3 hidden", "4 of 6 calendars shown", "Kula, 2 Google Drives", "Swipe up, Google suggestions"),
            object : SettingsActions {},
        )
    }

    @Test fun settingsNew() = shoot("settings-new") {
        SettingsContent(SettingsUi(setupSummary(setOf(Step.Calendar), emptySet())), object : SettingsActions {})
    }

    @Test fun gestures() = shoot("gestures") { GesturesContent(true, true, true, false, false, false, {}, {}, {}, {}, {}, {}) }

    @Test fun gesturesOff() = shoot("gestures-off") { GesturesContent(false, false, false, true, false, false, {}, {}, {}, {}, {}, {}) }

    @Test fun calmOff() = shoot("calm-off") { CalmOffContent("WhatsApp", switchedOn = false, {}, {}, {}, {}) }

    @Test fun appSettings() = shoot("app-settings") {
        AppsSettingsContent(
            AppSettingsUi(apps, mapOf(AppSwitch.Pinned to setOf("camera", "phone"), AppSwitch.Inbox to setOf("whatsapp"), AppSwitch.Calm to setOf("whatsapp"), AppSwitch.Hidden to setOf("youtube"))),
            startOpen = "whatsapp",
        )
    }

    @Test fun connections() = shoot("connections") { ConnectionsContent(true, "On", {}, 2, {}, {}, {}, {}, {}) }

    private val study = Mode(1, "Study", blockPackages = setOf("youtube"), delayPackages = setOf("whatsapp", "chrome"), delaySeconds = 10, capMinutes = 120)
    private val windDown = Mode(2, "Wind-down", grayscale = true, hidePackages = setOf("gmail", "outlook"))
    private val studyTimes = listOf(TimeWindow(540, 720, 1, Modes.WEEKDAYS))
    private val names = apps.associate { it.packageName to it.label }
    private fun ms(at: LocalDateTime) = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun modesPicked() {
        val now = LocalDateTime.of(2026, 12, 21, 18, 0)
        shoot("modes-picked") { ModesContent(listOf(study, windDown), Schedule(studyTimes), Pick(1, ms(now.plusHours(1))), now, names) }
    }

    @Test fun modesScheduled() = shoot("modes-scheduled") {
        ModesContent(listOf(study, windDown), Schedule(studyTimes), null, LocalDateTime.of(2026, 12, 21, 10, 0), names, accessibilityOff = true)
    }

    @Test fun modePage() = shoot("mode-page") { ModePage(study, studyTimes, apps) }

    @Test fun modeTimes() = shoot("mode-times") { ModeTimesPage(study, studyTimes) }

    @Test fun modeApps() = shoot("mode-apps") { ModeAppsPage(study, apps, startOpen = "chrome") }

    @Test fun appSettingsHidden() = shoot("app-settings-hidden") {
        AppsSettingsContent(AppSettingsUi(apps, mapOf(AppSwitch.Hidden to setOf("youtube"))), startOnly = AppSwitch.Hidden)
    }

    @Test fun modes() = shoot("modes") { ModesScreen(onClose = {}) }

    private val whatsappListItems = listOf(
        ItemBlock("wa1", "Priya Patel", "Are we still on for 6? · 14:10", click = 1, selected = true, inList = true),
        ItemBlock("wa2", "Family group", "Mum: bringing soup tonight · 12:45 · 3", click = 2, inList = true),
        ItemBlock("wa3", "Dr. Shah", "See you Thursday morning · Yesterday", click = 3, inList = true),
        ItemBlock("wa4", "Alex Rivera", "Sent a photo · Tue", click = 4, inList = true),
    )

    private val whatsappTabs = listOf(
        ActionSpec("tab.Chats", "Chats", 10, Tone.Primary, selected = true),
        ActionSpec("tab.Updates", "Updates", 11, Tone.Muted),
        ActionSpec("tab.Communities", "Communities", 12, Tone.Muted),
        ActionSpec("tab.Calls", "Calls", 13, Tone.Muted),
    )

    private val whatsappToolbar = listOf(
        ActionSpec("tb.search", "Search", 20, Tone.Muted),
        ActionSpec("tb.camera", "Camera", 21, Tone.Muted),
        ActionSpec("tb.menu", "Menu", 22, Tone.Muted),
    )

    @Test fun calmWhatsappList() = shoot("calm-whatsapp-list") {
        val model = ScreenModel(
            packageName = "com.whatsapp",
            title = "WhatsApp",
            header = emptyList(),
            items = whatsappListItems,
            footer = emptyList(),
            list = ListRegion(100, canScrollForward = true, canScrollBackward = false),
            actions = listOf(ActionSpec("fab.new", "New chat", 30, Tone.Primary)),
            options = whatsappToolbar + whatsappTabs,
            signature = "com.whatsapp|Home|WhatsApp",
        )
        CalmContent(CalmUi("WhatsApp", model, whatsappListItems), object : CalmActions {})
    }

    @Test fun calmWhatsappChat() = shoot("calm-whatsapp-chat") {
        val messages = listOf(
            TextBlock("m1", "Hey! Still good for dinner tonight?", detail = "14:04", inList = true),
            TextBlock("m2", "Yes, 6pm works great. Should I bring anything?", detail = "14:06", inList = true),
            TextBlock("m3", "Just yourself — here is the menu link.", detail = "14:10", inList = true),
        )
        val composer = listOf(FieldBlock("f.msg", 40, "", "Message"))
        val model = ScreenModel(
            packageName = "com.whatsapp",
            title = "Priya Patel with a very long display name",
            header = emptyList(),
            items = messages,
            footer = composer,
            list = ListRegion(101, canScrollForward = false, canScrollBackward = true),
            actions = listOf(ActionSpec("btn.send", "Send", 41, Tone.Secondary)),
            options = listOf(
                ActionSpec("tb.call", "Voice call", 42, Tone.Muted),
                ActionSpec("tb.video", "Video call", 43, Tone.Muted),
                ActionSpec("tb.attach", "Attach", 44, Tone.Muted),
            ),
            signature = "com.whatsapp|Chat|Priya",
        )
        CalmContent(CalmUi("WhatsApp", model, messages), object : CalmActions {})
    }

    @Test fun calmLinks() = shoot("calm-links") {
        val messages = listOf(
            TextBlock("l1", "Sign up here: https://example.com/clinic/volunteer?shift=saturday before Friday", detail = "Priya · 10:02", inList = true),
            ItemBlock("l2", "You: got it, and the map is at maps.app.goo.gl/abc", "10:04", click = 1, inList = true),
        )
        val model = ScreenModel(
            packageName = "com.whatsapp", title = "Priya", header = emptyList(), items = messages, footer = emptyList(),
            list = null, actions = emptyList(), options = emptyList(), signature = "com.whatsapp|Chat|Links",
        )
        CalmContent(CalmUi("WhatsApp", model, messages), object : CalmActions {})
    }

    @Test fun calmMoreMenu() = shoot("calm-more-menu") {
        val model = ScreenModel(
            packageName = "com.whatsapp",
            title = "WhatsApp",
            header = emptyList(),
            items = whatsappListItems,
            footer = emptyList(),
            list = null,
            actions = emptyList(),
            options = whatsappToolbar + whatsappTabs,
            signature = "com.whatsapp|Home|WhatsApp",
        )
        CalmContent(CalmUi("WhatsApp", model, whatsappListItems, optionsOpen = true), object : CalmActions {})
    }

    @Test fun calmYoutubeLimit() = shoot("calm-youtube-limit") {
        val vids = (1..4).map {
            ItemBlock("v$it", "Calm video $it about craft and cooking", "Channel $it · 12 min", click = it, inList = true)
        }
        val model = ScreenModel(
            packageName = "com.google.android.youtube",
            title = "YouTube",
            header = emptyList(),
            items = vids,
            footer = emptyList(),
            list = ListRegion(102, canScrollForward = true, canScrollBackward = false),
            actions = emptyList(),
            options = listOf(
                ActionSpec("tab.Home", "Home", 50, Tone.Primary, selected = true),
                ActionSpec("tab.Subs", "Subscriptions", 51, Tone.Muted),
                ActionSpec("tab.You", "You", 52, Tone.Muted),
            ),
            signature = "com.google.android.youtube|Home|YouTube",
        )
        CalmContent(CalmUi("YouTube", model, vids, limit = 3), object : CalmActions {})
    }
}
