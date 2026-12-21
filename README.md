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
  Home lists WhatsApp and WhatsApp Business.

Next:

1. Install the CI APK, switch on "Calm ports" in Accessibility, open WhatsApp from the list, and
   see what the generic interpreter makes of it.
2. Write a WhatsApp recipe from real screen dumps (an export button is not built yet).
3. Optional: notifications for "who messaged" without opening anything.

## The screens

- **Home**: time, day dots, the next three things, up to six apps. Swipe right for the Inbox, left for the Calendar, up for all Apps.
- **Inbox**: one row per sender per app, newest first, flagged rows on top. It mirrors the notification shade for the apps you tick: silent notifications fold under "Quiet", dismissed ones leave. Message text is held in memory only.
- **Calendar**: two weeks of events (read only) and Kula to-dos, which can be ticked.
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
- Message text stays on the phone. No network calls.
- Every borrowed file keeps its provenance header; PARTS.md lists them all.
