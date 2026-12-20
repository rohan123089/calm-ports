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

## Rules

- Reading happens only while a calm app is open. The service watches nothing otherwise.
- Message text stays on the phone. No network calls.
- Every borrowed file keeps its provenance header; PARTS.md lists them all.
