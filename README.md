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

## Inbox and To read

Swipe right from home for the **inbox**, left for **To read**.

The inbox is one row per person (a chat and a missed call from the same name are one row), in sections:
Needs you, People, Group chats, Email, Updates and Later. "Needs you" shows why: marked important,
sounds urgent, called, or asked something. Each row can be put off until later, marked important or
quiet, grouped as Work or Personal, replied to, or cleared. Opening a chat app from the inbox still
goes through your modes and pauses.

**To read** takes links, text, PDFs and pictures: pick "To read" in any app's Share sheet, type `read …`
in the home search, or add from the screen itself. It is a plain checklist in your Kula folder
(`Read/To read.md`, files in `Read/Files/`).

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
- Message text stays on the phone. No network calls. The inbox reads a message only to spot a question,
  something urgent or a link, and does not show or store the text. A link is saved only if you tap
  "Read later" on it.
- Every borrowed file keeps its provenance header; PARTS.md lists them all.
