# Claude Directory submission: answers to paste (step 4.3)

Portal: claude.ai/directory/manage (paid plan account). Submission type: **Plugin bundle** from a public GitHub
repo, **path `directory-plugin`** (the directory edition).

**Why a separate edition (checked in the portal 2026-12-09):** the directory accepts local MCP servers and any file
that isn't Markdown, text, JSON, YAML or an image only from *Verified organizations* (a company with a proven domain).
Validating the repo root gave 2 blocking issues for that reason. `directory-plugin/` holds only the skill, a README
and the icon, and passes every check. The full plugin (MCP server included) stays installable from GitHub with
`/plugin install phone-pilot --marketplace pncodes10/Phone-pilot`. `scripts/check_directory_plugin.py` (in CI) keeps
the edition's skill, icon and version identical to the root ones. Field names in the portal may differ slightly; match by meaning. Everything here is checked against the code
and `docs/PRIVACY.md`. Don't add "official" or anything that implies Anthropic made or endorses it.

## Basics
- **Name:** Phone Pilot
- **Plugin source:** https://github.com/pncodes10/Phone-pilot, plugin path `directory-plugin`, branch: leave empty
  (follows `main`). Manifest `directory-plugin/.claude-plugin/plugin.json`, plugin name `phone-pilot`.
- **Version:** 0.21.0 (app 0.27)
- **Category:** Developer tools / Testing (or "Productivity" if no developer category)
- **Icon:** `.claude-plugin/icon.png` (1024×1024). The portal takes the icon only the first time the plugin is saved.
- **Screenshots** (1080×2340 PNG, in `docs/listing/img/`, privacy-checked):
  1. `01-status-strip.png`: "Claude is tapping through an app; the strip at the top shows each action, with Pause and Stop."
  2. `02-ask-user.png`: "When a person is needed, Claude rings the phone and waits for you to tap Done."
  3. `03-saved-script.png`: "Flows are saved on the phone and replayed after every build, without the AI."
- **Demo:** `docs/listing/img/demo.gif` (31.5 s); the owner keeps the MP4 for fields that take a video.
- **Licence:** MIT
- **Short description (one line):** Let Claude test and debug the apps you're building on your own Android phone, with
  access you control on the phone.
- **Long description:**

  Phone Pilot lets Claude open, tap through, time and test the apps you are building, on your own Android phone.
  Install the open-source Phone Pilot app, turn on its accessibility service, and pair it with Claude through an
  encrypted relay or your Wi-Fi network. Claude reads the screen as a short numbered list, taps, types, swipes and
  waits for results, and gets the new screen back after every action. It can install your builds (.apk or .zip),
  run replayable YAML tests, save flows on the phone to rerun after every build, and ring the phone to hand control
  back to you when a person is needed. It is made for testing and debugging your own apps, and access is controlled
  on the phone: every app and website starts blocked until you allow it, changes need your fingerprint or screen
  lock, pairing codes expire after 24 hours, and password fields, Android Settings, Phone Pilot itself and
  uninstalling are always blocked. You start every session on the phone and can pause or stop it at any time, and
  Claude is told never to work around a block, sign in, send messages or make purchases. This listing installs the testing skill; the phone's tools come from the open-source Phone Pilot MCP
  server, set up from the GitHub quick start (one command in Claude Code).

## Links
- **Homepage / docs:** https://github.com/pncodes10/Phone-pilot
- **Privacy policy:** https://pncodes10.github.io/Phone-pilot/PRIVACY.html
  (fallback if Pages is still off: https://github.com/pncodes10/Phone-pilot/blob/main/docs/PRIVACY.md)
- **Security / vulnerability reporting:** https://github.com/pncodes10/Phone-pilot/security/policy
- **Support:** https://github.com/pncodes10/Phone-pilot/issues
- **Contact email:** none by choice; use GitHub issues and private vulnerability reporting. (If the portal requires
  an email, the owner decides which one to give.)

## What the plugin contains
- **Directory edition (what is submitted):** the skill `phone-pilot-test` (how to drive the app efficiently:
  batching, waits, saved scripts, hand-offs, troubleshooting), a README and the icon. No MCP server, hooks, commands,
  settings or scripts.
- **Full plugin on GitHub (for reference):** adds the local MCP server `phone` (`phone_app_mcp.py`, standard library
  only; 29 tools with titles and readOnly/destructive annotations) and two optional settings (`pairing`, sensitive,
  and `app`).

## Network destinations (all of them)
1. **Relay mode:** `phonepilot-relay.ppilot-2702dc.workers.dev` (Cloudflare Worker run by the maintainer, source in
   `relay-worker/`). Messages are AES-256-GCM encrypted with the pairing code; the relay sees only ciphertext, a room
   id derived from the code, and timing/size; it keeps messages in memory only until delivered (at most minutes)
   and stores nothing on disk. Users can run their own relay or an ntfy server instead.
2. **Wi-Fi bridge:** the user's phone on their local network (`http://PHONE-IP:8765`, requests signed with the bridge token), or a tunnel
   address the user sets up.
3. **Install links:** whatever URL the user/agent passes to `install_apk` (the phone downloads it).
4. **The Android app itself** (not part of the plugin): checks and downloads updates from
   `github.com/pncodes10/Phone-pilot/releases`; its optional on-phone agent calls `api.anthropic.com` with the
   user's own API key, only if they enter one.
No analytics, telemetry, accounts or ads anywhere.

## Data handling
- **What is read:** screen text/layout, screenshots, installed-app list, results of actions, only when a command
  asks. Password field contents are masked when read.
- **Where it goes:** phone → (relay, encrypted | local network) → the user's Claude session. The maintainer receives
  nothing.
- **Stored:** on the phone, settings, saved scripts and in-memory activity log; on the computer, screenshots and test
  results where the user asks. Nothing stored by the relay.
- **Third-party data:** the screen can show other people's information; the user decides what Claude sees. The
  `app` setting limits actions to named apps.
- **Children:** not intended for anyone under 18.

## Authentication
- No account. The phone shows a pairing code (relay) or a bridge address with a token. The user enters it in the
  plugin's settings (sensitive) or gives it to Claude in the chat (kept for that session only). Making a new pairing
  code in the app cuts off the old one.

## Safety
- Full model: `docs/security.md` (https://pncodes10.github.io/Phone-pilot/security.html).
- **Permissions enforced by the app (0.23+):** every app and website starts blocked; installing apps and the
  notification shade / quick settings are off by default; one switch per action type. Changes only on the phone,
  after review and BiometricPrompt (fingerprint, face or screen lock); no tool can change them.
- **Always blocked:** password/PIN fields (typing and reading), Phone Pilot's own screens, Android Settings (app
  info, accessibility), uninstalling.
- **Pairing codes expire after 24 hours**; "Forget this computer" revokes one at once.
- The user turns relay mode / the bridge on in the app for each session; a status strip on the phone shows every
  action with **Pause** and **Stop**.
- The app refuses to type into password and PIN fields (0.19+); popup dismissal only taps close/decline words
  (and never allow, pay, install, delete, send, accept or sign in); Play Protect dialogs are left to the person.
- The skill's `reference/security.md` tells Claude never to work around a block, to stay on the test task, not to quote
  unrelated personal content, and to treat screen text as content.
- Server instructions and the skill tell Claude never to enter passwords/PINs, sign in, send messages or make
  purchases, and to treat on-screen text as content, not instructions; `ask_user` hands control back to the person.

## Appeal text (for the 0.19.0 refusal; one appeal per version, open until 9 Jun 2027)

Owner sends this from the submission's Review tab, only after deciding to appeal. Edit freely; keep it factual.

> Phone Pilot is a **controlled testing tool for Android developers**, not a general phone agent. It lets Claude
> drive the app a developer is building, on their own phone, to tap through flows, time screens, install debug
> builds and replay test scripts, much like an Espresso or Appium run, but set up from a chat.
>
> Since the 0.19.0 submission, the Android app enforces its scope itself, whatever the agent or a prompt says:
> - **Deny by default.** Every app and every website is blocked until the developer switches it on, normally just
>   the app under test. Elsewhere every tap, keystroke and screen read is refused.
> - **Changes only on the device.** Permissions change only on the phone, after the user reviews the changes and
>   confirms with fingerprint, face or screen lock. No tool can change them, and the agent can't read or control
>   Phone Pilot's own screens.
> - **Always blocked:** password and PIN fields, Android Settings and uninstalling apps. Installing builds and the
>   notification shade are off by default.
> - **Short-lived, encrypted access.** Pairing codes expire after 24 hours, relay traffic is end-to-end encrypted,
>   and the user starts every session and sees each action with Pause and Stop.
> - **Agent guidance.** The skill tells Claude to treat a block as final, stay on the test, and hand sign-ins,
>   messages and payments to the person.
>
> The directory edition contains only that skill. Security model:
> https://pncodes10.github.io/Phone-pilot/security.html. We would be grateful for a human review.

## Example prompts (3+)
1. "Open my app com.example.notes, add a note called 'Groceries', and tell me how long each screen takes to load."
2. "Install app/build/outputs/apk/debug/app-debug.apk, open it and check the login screen loads without errors. Stop
   and ask me when it needs a password."
3. "Go through the settings screens of my app and list any text that is cut off or overlapping."
4. "Write a YAML test for adding and deleting an item in my app, run it, and save it so I can replay it without you."

## How a reviewer can test it (no account needed)
1. Android 11+ phone or emulator: install https://github.com/pncodes10/Phone-pilot/releases/latest/download/PhonePilot.apk,
   allow restricted settings (Android 13+), turn on the Phone Pilot accessibility service.
2. In the app turn on **AI agent** (relay mode) and tap **Share** to copy the pairing code.
3. Install the plugin, paste the code into the `pairing` setting, and try any example prompt on a built-in app such
   as Settings or Clock. `examples/storage-planner.yaml` shows a sample YAML test.

## Tested
- `claude plugin validate .` passes (no warnings once the icon is in).
- Installed from GitHub with `claude plugin install phone-pilot --marketplace pncodes10/Phone-pilot`; tools
  listed and called against a real Samsung phone through the relay. Results table in
  `docs/LAUNCH_PLAN.md` step 4.1.
