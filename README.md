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
  Every app opens normally until you tick it under Settings, "Calm apps". Apps open calmly only when opened from Calm ports, with Accessibility on.

Next:

1. Install the CI APK, switch on "Calm ports" in Accessibility, tick WhatsApp under Settings > Calm apps, open it, and
   see what the generic interpreter makes of it.
2. Write a WhatsApp recipe from real screen dumps (an export button is not built yet).
3. Optional: notifications for "who messaged" without opening anything.

## The screens

- **Search**: swipe up (on Home, or on the Pixel home screen with that Settings switch on). One pill with Voice and Lens, like the Pixel bar. It finds apps, takes `todo`, `note` and `read` commands, and searches the web in your browser using Google's plain "Web" results. No suggestions or feed.
- **Home**: time, day dots, the next three things, up to six apps. Swipe right for the Inbox, left for the Calendar, up for all Apps; **To read** sits above the bottom row.
- **Inbox**: one row per person (a chat and a missed call from the same name are one row), under Needs you, People, Group chats, Email, Updates, Quiet and Later. It mirrors the notification shade for the apps you tick and hides no sender: silent notifications and people you make quiet fold under Quiet, dismissed ones leave. "Needs you" says why: flagged, marked important, sounds urgent, called, or asked something. A row can be replied to, added to To read, turned into a calendar event, flagged so it stays, put off until later, grouped as Work or Personal, or cleared.
- **Calendar**: two weeks of events (read only) and Kula to-dos, which can be ticked.
- **To read**: links, text, PDFs and pictures. Pick "To read" in any app's Share sheet, type `read …` in the Apps search, or add them on the screen. It is a plain checklist in your Kula folder (`Read/To read.md`, files in `Read/Files/`).
- **Kula**: tap a to-do in the Calendar to move its day; **Kula inbox** (bottom of Apps) lists recent captures; an inbox row can be saved to Kula as a follow-up.
- **Setup** (first run) and **Settings** (bottom of Apps): permissions, apps on Home, inbox apps, modes.

`./gradlew :app:testDebugUnitTest` also draws each screen into `app/build/screenshots`.

## Install and update

CI attaches `calm-ports-debug` to every run. Debug builds are signed with a throwaway key that
changes every run, so **each new debug APK must be installed after uninstalling the old one**.
For updates that install over the top, make a release key once (`scripts/make-signing-key.sh`,
needs `keytool` and `openssl`; `--set` stores the four secrets with the gh CLI). After that every
push also produces `calm-ports-release`, signed with your key. Keep a backup of the key.

On Android 13+ you must also allow restricted settings before Accessibility lets you switch the
service on: App info, the three-dot menu, "Allow restricted settings".

## Rules

- Reading happens only while a calm app is open. The service watches nothing otherwise.
- Message text stays on the phone. No network calls. The inbox holds text and links in memory while the
  notification shows, shows text only when you open a row, and does not store it unless you ask. "Read later" saves a
  link; "Add to To read" saves the sender, the newest first line and any link to your Kula folder; "Add to
  calendar" hands the row's text to your calendar app, which keeps (and may sync) it if you save the event.
- Every borrowed file keeps its provenance header; PARTS.md lists them all.
