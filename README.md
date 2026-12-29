# calm-ports

Calmer versions of busy phone apps (WhatsApp first). An Android accessibility service reads the
real app's screen, an interpreter turns it into plain rows and buttons, and our own low-stimulation
UI draws them. Taps go back to the real app as clicks.

The reading half is borrowed from [Sidekit](https://github.com/HarlenPostill/Sidekit)'s Sideport
(MIT). See [PARTS.md](PARTS.md). The calm screens are ours.

## Status

Builds on GitHub Actions (reader tests pass, debug APK is attached to each run). **Not yet run on a
phone.** What exists:

- `reader/`: Sidekit's screen reading and interpretation (borrowed, see PARTS.md).
- `app/`: a Compose app. YouTube and Instagram open as words; tapping a row shows the real app so you can watch, with a small "Calm" button to return. A session-scoped accessibility service launches the real app, draws a
  black, text-only screen over it (an accessibility overlay), and sends taps and typing back.
  Every app opens normally until you switch on "Opens as plain text" for it under Settings > Apps. Apps open calmly only when opened from Calm ports, with Accessibility on.

Next:

1. Install the CI APK, switch on "Calm ports" in Accessibility, switch on "Opens as plain text" for WhatsApp under Settings > Apps, open it, and
   see what the generic interpreter makes of it.
2. Write a WhatsApp recipe from real screen dumps (an export button is not built yet).
3. Optional: notifications for "who messaged" without opening anything.

## The screens

- **Search**: swipe up (on Home, or on the Pixel home screen with "Swipe up for calm search" on in Settings). One pill with Voice, Lens, and pinned app icons at the top when the query is blank. Built-in calm universal search finds apps (with acronym matching), optional Contacts (with inline Call / Message), Google Calendar events (with inline preview/actions), Kula to-dos (with inline Mark done), Kula notes (with inline preview), **Kula OCR & text files** (match snippets + open paired file), **Google Drives** (multiple local sync folders by default, offline; plus optional multi-account Google Drive OAuth via `drive.metadata.readonly`), To read, Inbox messages and calls, and Phone settings shortcuts, with an offline calculator, URL/phone actions, plain words offered as a to-do, a note or To read ("call mum tomorrow at 5pm" needs no `todo` in front, though `todo`/`note`/`read`/`hey google` still work), Google app search, and Google Drive handoff. **Pull down** under the pinned apps for the apps you hid, then further for the ones you archived: Android removes an archived app but keeps its data, and a tap downloads it again. An app Android cannot archive can be deleted (its data goes) and still stay there, linked to its Play Store page. **Autocomplete**: the likely rest of the line shows in grey after the cursor (tap it to take it), from apps, people, events, to-dos, notes, Drive files, past searches and Google; Google's suggestions are listed below (Edit puts one in the box, long-press a Recent one to forget it). What you pick often, lately, at this hour or after the same letters ranks higher, as does what is on now or due today. `call pri` / `text pri` offers people, and one slip of the finger still finds the app.
- **Home**: a large clock with weather beside it (Open-Meteo, optional approximate location; short tap opens Weather, long-press refreshes), day dots, what is next, then **Call**, **Message**, **Camera**, **Memo** and **Inbox**. Your first four pinned apps are icons under those tiles; hold one to change them. Tap **Memo** to type, hold it to speak. Swipe right for Messages, left for the Calendar, up for all Apps (swipe down there to come back), down for the notification shade (falls back to Messages).
- **Messages** (swipe right): one row per person (a chat and a missed call from the same name are one row), under Needs you, People, Group chats, Email, Updates, Quiet and Later. It mirrors the notification shade for the apps you tick and hides no sender: silent notifications and people you make quiet fold under Quiet, dismissed ones leave. "Needs you" says why: flagged, marked important, sounds urgent, called, or asked something. A row can be replied to, added to To read, turned into a calendar event, flagged so it stays, put off until later, grouped as Work or Personal, or cleared.
- **Calendar**: two weeks of events (read only) and Kula to-dos, which can be ticked.
- **Inbox** (on Home): Memo feeds it and it feeds everything else. Each memo is first saved as a card in your Kula folder's `Inbox/`, then sent to To-do, Keep, To read, the calendar or an AI app, and the card shows where it went. What isn't clear waits at the top as cards under **New**; To-do, To read, Keep and Calendar are listed once under **Sorted**, each with the last thing that landed there. Tap a card, then the place it goes; its words can be put right there first, also later, and the to-do or note changes with them. **Sort one by one** brings up the next card as soon as one is dealt with. **Agents** gives a card to Claude, ChatGPT, Antigravity or Instinct, in a new chat or one you have, with a line on what to do if you like; it goes a few seconds after you finish sorting, with Undo until then, and you land back in the Inbox. Something already in a place stays there. A file opens in the agent's app and you press send there. **Keep** asks for a new note or one you have, and adds to its end (in a checklist, an item after the last one that says something). A new note can get labels there: ones that fit are suggested, from your own labelled notes and a few everyday ones, on the phone and never put on by themselves (opening a note in Keep suggests them too). "#clinic" in a memo that is kept becomes a label. Memo does that by itself for "add eggs to Groceries" when that is exactly one note's name. **To-do** has what is left and what is **Done** by day; the box ticks or puts back, a swipe deletes, and the words show the memo it came from. Tap a place to see what arrived, and an item there to move it. Swipe a card left to delete it, with Undo, or hold it to choose several. Deleting a card also takes it out of To-do, Keep or To read if it is unchanged there; its note is only put away in the vault. Any folder on the phone works; Satchel is not needed. Links shared from other apps go to To read by themselves. Calm ports reads each one in the background (following short addresses such as share.google) for its title, who made it and a line on what it is, and says so when a site won't answer.
- **Keep** (Inbox > Keep, or type "keep" in search): the same notes as Kula and Satchel, on the same two-column wall. Colours, labels, pins, checklists, Archive and Trash all work, and holding a note moves it. Reminders and recordings are shown but are set in Satchel or Kula.
- **Sync with laptop**: paste the code from Kula's "Pair a device". Inbox, To-do, Keep and To read then stay the same on both, without Satchel: a change here goes out within a second or so, and the laptop's come in within about a minute while Calm ports is open, otherwise about every 15 minutes. Two edits to one note are combined, or both kept.
- **To read**: links, text, PDFs and pictures. Pick "To read" in any app's Share sheet, type `read …` in the Apps search, or add them on the screen. It is a plain checklist in your Kula folder (`Read/To read.md`, files in `Read/Files/`).
- **Kula**: quick capture for **Note**, **To Do** (with due day and `Todo/_lists.md` list picker), **Read**, and **Memo** (records `.m4a` voice memos locally to `Inbox/Audio/` with a paired `Inbox/` note and optional transcript); tap a to-do in the Calendar to move its day; what you save lands in the **Inbox**; a Messages row can be saved to Kula as a follow-up.
- **Your days** (off until you tap Start on Home or switch it on in Settings): saves which app was open and when, your calendar, ticked to-dos and your answers, one small file a day in the app's private storage. Home makes at most one suggestion a day from exams, quizzes and dated to-dos (or rest, when nothing is close), and asks one question from 20:00. Pause, share as text or delete it all in Settings > Your days.
- **Modes** (tap the mode name on Home): pick a mode and how long it lasts, and it ends by itself. One the schedule started can be kept going. Each mode has one short page: when it starts by itself (days and times), gray screen, a daily limit, and one rule for each app: Open, Wait (a pause first), Hide (off the app list, and not found by search) or Block. Wait and Block work wherever the app is opened from, with Accessibility on. New phones start with Study and Wind-down; modes set up earlier are kept.
- **Templates** (Settings > Templates): a name and up to six named lines, such as `Plan tomorrow` with First, Then, Later. A calendar event with the same name opens it when tapped on Home (it moves to the top from an hour before it starts); saying the name to **Memo**, or tapping it under an empty Memo, opens it too. Fill it by typing, by picking a to-do under a line, or by holding to speak: the line names are the words it listens for, with plain rules and no AI. Saved lines show on Home the next day one at a time with **Done** and **Skip** (Done ticks the Kula to-do it was picked from), or go to To-do, or become a note.
- **Memo to to-do**: a memo that is only to-dos is saved without the check screen and shows **Undo**. Opening the to-do on Home or in the Calendar shows what you said; those words stay on this phone.
- **Setup** (first run) and **Settings** (top of Search and app-icon shortcut): Modes, **Apps** (every app once; narrow the list to Pinned, Messages, Plain or Hidden; tap one to pin it, show it in Messages, open it as plain text or hide it from the app list; apps hidden here are still found by name and in the pull-down shelf, unless the mode that is on hides them too), Calendar, Templates, Your days, **Connections** (Kula folder, Google Drives with multiple local sync folders + optional multi-account OAuth, AI apps), Swipes and search, and Setup, which moves to the top when something is off.
- **Finishing your words**: grey text carries on what you are writing in Search, Memo, templates, quick capture and replies. Swipe right to take it: a word at a time as your finger moves, all of it with a longer swipe or a flick. It learns from memos, to-dos, notes and templates you save, and also uses your to-do list, calendar and past searches. When two endings are about as likely it stays quiet. Turn it off or make it forget in Settings > Swipes and search.

`./gradlew :app:testDebugUnitTest` also draws each screen into `app/build/screenshots`.

Links open wherever they are shown: anything underlined on a calm screen, in Messages, a to-do, an event, an opened search result, the Inbox or an agent's answer opens in your browser or the app it belongs to. A tap beside it still goes to the row. Links an app has cut short ("exam…") are left alone, because they would open the wrong page.

## Install and update

CI attaches `calm-ports-debug` to every run. Debug builds are signed with a throwaway key that
changes every run, so **each new debug APK must be installed after uninstalling the old one**.
For updates that install over the top, make a release key once (`scripts/make-signing-key.sh`,
needs `keytool` and `openssl`; `--set` stores the four secrets with the gh CLI). After that every
push also produces `calm-ports-release`, signed with your key. Keep a backup of the key.

On Android 13+ you must also allow restricted settings before Accessibility lets you switch the
service on: App info, the three-dot menu, "Allow restricted settings".

## Rules

- Reading happens only while a calm app is open. If a mode blocks, delays or caps apps, the service is also told which
  app comes to the front (its name, not what is on screen) so it can stop it wherever it was opened from. Otherwise it
  watches nothing.
- Contacts, Calendar, call log, messages, Kula notes/OCR, local Drive folders, and microphone recordings stay on the phone. Optional `RECORD_AUDIO` is used only when you record a voice memo, saved locally to your Kula folder (`Inbox/Audio/`). Network requests are only: Kula's online copy if you connect it under Connections > Sync with laptop (notes are sealed on the phone first), the page behind a link you saved to To read or Kula's Inbox, for its title, description and an article's text (asked of that page in the background, with no account, on up to three days, and when you press Read), a post shown by Instagram, TikTok or YouTube while you sort links, optional Home weather from Open-Meteo using
  rounded (~1 km) approximate coordinates, and optional Google Drive OAuth metadata search (`drive.metadata.readonly`) if you connect accounts in Settings > Connections > Google Drives (tokens managed by Google Play Services), and Google suggestions: what you type in Search is sent to Google without an account, except to-dos, notes, sums, numbers, links and `call`/`text` when a contact matches (Settings > Google suggestions while you type turns it off). What search learns from your picks, and the lines it finishes your words from, stay on the phone; lines with links, addresses, long numbers or passwords are not learned, and neither are replies to messages. The inbox holds text and links in memory while the
  notification shows, shows text only when you open a row, and does not store it unless you ask. "Read later" saves a
  link; "Add to To read" saves the sender, the newest first line and any link to your Kula folder; "Add to
  calendar" hands the row's text to your calendar app, which keeps (and may sync) it if you save the event.
- Your days is never sent anywhere unless you share it. It never holds screen contents, messages or who you talked to, and counts money and password apps without naming them. It does hold calendar titles and your answers.
- Every borrowed file keeps its provenance header; PARTS.md lists them all.
