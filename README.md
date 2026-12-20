# calm-ports

Calmer versions of busy phone apps (WhatsApp first). An Android accessibility service reads the
real app's screen, an interpreter turns it into plain rows and buttons, and our own low-stimulation
UI draws them. Taps go back to the real app as clicks.

The reading half is borrowed from [Sidekit](https://github.com/HarlenPostill/Sidekit)'s Sideport
(MIT). See [PARTS.md](PARTS.md). The calm screens are ours.

## Status

Early. Only the borrowed reader is here, not yet built or run: the session that wrote it had no
Android SDK. Next steps:

1. Gradle project and an app module with a session-scoped accessibility service (idle = no events).
2. A calm UI for the interpreted screens: black, text only, no badges, counts or reactions.
3. A WhatsApp recipe for the chat list and a conversation, written from real screen dumps.
4. Optional: notifications for "who messaged" without opening anything.

## Rules

- Reading happens only while a calm app is open. The service watches nothing otherwise.
- Message text stays on the phone. No network calls.
- Every borrowed file keeps its provenance header; PARTS.md lists them all.
