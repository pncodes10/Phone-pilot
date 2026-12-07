# Scope email to the Claude Directory team (draft, step 0.1)

**To:** directory@anthropic.com
**From:** the project owner's own account (Claude does not send this)
**Subject:** Scope question before submitting "Phone Pilot" (Android testing plugin)

---

Hello Directory team,

Before submitting, I'd like to check whether my project is in scope for the Claude Directory.

**What it is.** Phone Pilot is an open-source Android app plus a local MCP server and skill. Developers use it to let
Claude open, tap through, time and test the apps they are building, on their own phone. The app uses Android's
accessibility service to read the screen and perform taps, swipes and typing. Claude can also run replayable test
scripts and read app logs.

**How it connects.** The user pairs the phone with a code shown in the app. Commands go either over the local Wi-Fi
network or through a small Cloudflare Worker relay that I run. The relay only forwards AES-256-GCM encrypted messages
keyed by the pairing code. It cannot read them, and it keeps nothing beyond short in-memory queues.

**Safety limits.**
- The user starts every session on the phone and can end it at any time with a Stop button.
- An optional app guard limits actions to named apps.
- The skill tells Claude never to enter passwords or PINs, sign in, send messages or make purchases.
- An `ask_user` tool hands control back to the person for anything sensitive.

**My question.** Is this in scope for the directory, as a plugin bundle with the skill and the local MCP server? Is
there anything you would want changed before I submit?

Repository: https://github.com/pncodes10/Phone-pilot

Thank you,
[Your name]

---

## Notes for the owner
- About 240 words in the body. Replace `[Your name]` before sending.
- The repository is public, so the link works for the reviewers.
- After sending, tell Claude the date it went out. The reply is recorded in `docs/LAUNCH_PLAN.md` under step 0.1.
