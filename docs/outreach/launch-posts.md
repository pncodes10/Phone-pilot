# Launch posts (drafts, step 5.2)

The owner posts these from their own accounts, ideally after PyPI (3.1) is live and with the demo GIF/video (5.1).
Lead with the developer use case. Never say "official" or imply Anthropic made or endorses it. Read each
community's self-promotion rules first (r/androiddev has a weekly thread for this; Show HN wants a working link,
not a landing page).

---

## Show HN

**Title:** Show HN: Phone Pilot – let Claude test the Android app you're building, on your own phone

**Link:** https://github.com/pncodes10/Phone-pilot

**Text:**

I build Android apps and wanted an AI agent to do the boring part of testing: open the app, tap through a flow,
check nothing is cut off, time each screen, and do it again after every build. ADB-based tools work, but need a
cable or wireless debugging and a computer next to the phone.

Phone Pilot is a small open-source Android app (plain Java, ~200 KB) that uses the accessibility service to read
the screen and perform taps, swipes and typing. Claude (or any MCP client) talks to it through an end-to-end
encrypted relay or over Wi-Fi. A few things that made it fast enough to be useful:

- The screen comes back as a short numbered list ("[5] Button "Save""), not a screenshot, so a step costs a few
  hundred tokens. Screenshots are there when the agent needs to judge visuals.
- Every action waits for the UI to settle and returns the new screen in the same round trip.
- Steps the agent can predict go out as one batch; flows it repeats after every build are saved on the phone and
  rerun with one call.
- YAML test scripts replay without any AI, so they fit in CI.

Safety: you start each session on the phone and there's a Stop/Pause strip on screen; the app refuses to type
into password fields; the agent is told never to sign in, send messages or buy anything, and rings the phone to
hand control back to you.

It's MIT-licensed, has no accounts or analytics, and the relay only ever sees ciphertext. I'd love feedback from
people testing on real devices, especially apps where the accessibility tree is thin (games, Flutter, web views).

---

## r/ClaudeAI

**Title:** I made a Claude Code plugin that tests my Android app on my actual phone (open source)

**Body:**

Phone Pilot = an Android app + MCP server + testing skill. Install the APK, turn on its accessibility service,
`/plugin install phone-pilot --marketplace pncodes10/Phone-pilot`, paste the pairing code, then ask things like:

> Install app-debug.apk, open it and check the login screen loads. Stop and ask me when it needs a password.

> Go through my app's settings screens and list any text that's cut off or overlapping.

Claude reads the screen as a numbered list, batches predictable steps, saves flows to rerun after each build, and
pings the phone (alarm + notification) when it needs you. It works from Claude Code, Claude Desktop or the Claude
app via the relay. Repo + demo: https://github.com/pncodes10/Phone-pilot

What would you want it to test first?

---

## r/androiddev (weekly self-promotion thread or "I made this" flair)

**Title:** Open-source accessibility-service app that lets an AI agent run through your app on a real device (no ADB)

**Body:** Short version of Show HN, plus the technical bits devs ask about: Android 11+, sideloaded (Play restricts
automation via accessibility), split-APK/zip installs from a link or your machine, `wait_for enabled=true` for
long-running work, YAML tests with per-step timings and failure screenshots, plain Java with no dependencies.
Known limits: system file picker ignores automated taps, FLAG_SECURE screens block screenshots, thin trees in
games/Flutter fall back to labelled screenshots.

---

## r/mcp

**Title:** Phone Pilot: MCP server for driving a real Android phone (29 tools, annotations, no ADB)

**Body:** Stdio server, standard library only, tools come from the phone at runtime with readOnly/destructive
annotations; pairing via plugin userConfig (sensitive) or `set_pairing`. `uvx phone-pilot-mcp` /
`io.github.pncodes10/phone-pilot` in the MCP Registry. Feedback on the tool design welcome: numbered screen items
that refuse to tap if the screen changed, every action returning the new screen, batches with `optional` and
`stop_if` steps.

---

## X / LinkedIn thread (5 posts)

1. I let Claude test my Android app on my real phone. Here's how it went 🧵 [demo GIF]
2. Phone Pilot is a tiny open-source app: it reads the screen via the accessibility service and taps/types for the
   agent. Claude connects through an encrypted relay, so no cable, no ADB.
3. The trick that made it fast: the screen is a short numbered list, every action returns the new screen, and
   predictable steps go as one batch. A 5-step flow is ~6 s.
4. Safety: you start each session on the phone, Stop/Pause are always on screen, it won't type into password
   fields, and it rings you when a human is needed.
5. MIT, no accounts, no analytics. Claude Code plugin + MCP server + YAML tests: github.com/pncodes10/Phone-pilot

---

## dev.to article outline: "Letting an AI agent test my Android app on a real phone, no ADB"

1. The problem: manual re-testing after every build.
2. Options compared (ADB + MCP, Appium, Maestro, accessibility service) — reuse `docs/advanced.md` table.
3. How Phone Pilot works (diagram: Claude → MCP server → relay → phone), why numbered items beat screenshots.
4. Walkthrough with the demo app: install build → tap through → timing report → save the flow → YAML test in CI.
5. Safety design and what it deliberately won't do.
6. Limits and what's next; link to repo and issues.
