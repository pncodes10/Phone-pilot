# Phone Pilot 0.27 phone test plan

Phone: Samsung S23 FE. App build under test: **0.27**, commit `f412638` on `claude/phone-pilot-improvements-jng0lr`
(Build APK run 50258366857, artifact `PhonePilot-debug-signed`, kept until 1 Jan 2027). Computer side: `phonectl.py`
**0.21.0** from the same commit. Last released and tested: **v0.26** (main, `0af7ffc`).

Nothing here has been run yet. Release (merge to main, Build APK on main, PyPI) waits for these tests and the owner's yes.

Who: **You** = Pranesh by hand on the phone. **Claude** = Claude through `phonectl.py` over the bridge.
Every check lists what passing looks like. Mark each PASS / FAIL / SKIP in the table at the end.

## What changed since v0.26

App 0.27 and computer side 0.21.0 (full notes: `docs/releases/0.27.md`):

1. **New signing key.** 0.27 does not install over 0.26. The test APK is signed with a one-off key (`CN=Phone Pilot Debug`),
   so it doesn't install over the release either.
2. **Wi-Fi bridge protocol.** Requests and answers are signed with the token instead of sending it; old computer tools are
   refused (and 0.21.0 refuses old apps). Only private-network peers; 8 unsigned connections per address, 10 s to sign.
3. **Relay.** Messages bound to direction and pairing, replays ignored, ids kept across Stop/start. Worker: per-address limit.
4. **Installing apps.** https only, optional `sha256=` and `package=`, Stop/Pause/Forget cancel installs, Play Protect left to you.
5. **Screen privacy.** Apps that are off are hidden (floating windows, overlays, keyboards included); with Notifications off the
   bars are blacked out and touches on notifications, quick settings and system dialogs are refused; Android's own dialogs are
   hidden and can't be tapped; passwords masked; Recents never readable; no screenshot or touch if the window list fails.
6. **Home screen.** Needs Permissions > Home screen. Long swipe that would pick up an icon is refused, uninstall buttons and
   confirmations refused in 14 languages (by text, item number or coordinates).
7. **Popups.** `dismiss` only taps close words; scripts naming other buttons now error.
8. **Privacy.** Logs keep tool and input names only; pairing code marked sensitive on the clipboard; main screen hidden from
   screenshots and Recents; `ask_user` notification has no question text.
9. **Computer side.** File sending limited to apk/apks/xapk/zip from the project or script folder; `set_pairing` is marked risky;
   `phonectl run` ignores `pairing:` in scripts unless `--allow-script-pairing`; screenshots go to a private folder.
10. **CI.** Debug and release signing split; release key only in the `release` environment (not testable on the phone).

## Session A: install and connect (about 20 min)

| # | Who | Check | Pass when |
|---|-----|-------|-----------|
| A1 | You | Uninstall Phone Pilot 0.26, then install `PhonePilot-debug.apk` from the artifact zip | Installs; About or main screen shows 0.27 |
| A2 | You | Settings > Accessibility: turn the Phone Pilot service on (allow restricted settings first if Android asks) | Service on, the strip appears when Claude sends a command |
| A3 | You | Permissions: turn on only Storage Planner and Settings; leave Installing apps, Notifications and quick settings, Home screen **off** | Saved after the screen-lock confirm |
| A4 | You | Start the bridge, start the Termux Cloudflare tunnel, copy the new pairing (it is new because of the reinstall) and paste it to Claude | Clipboard preview on the keyboard does not show the code |
| A5 | Claude | `get_screen` with phonectl 0.21.0 over the tunnel | Screen text of the open allowed app comes back |
| A6 | Claude | Same call with phonectl from v0.26 | Refused with a message to update the computer side; nothing happens on the phone |
| A7 | Claude | Same call with a wrong token | Refused; nothing happens |
| A8 | You, Claude | You press Stop on the strip, start the bridge again; Claude sends `get_screen` | Works again with the same pairing (if the token is unchanged) |
| A9 | You, Claude | You lock the phone; Claude sends `get_screen` and a tap | Both refused while locked; work again after unlock |

## Session B: what the agent can see and touch (about 30 min)

| # | Who | Check | Pass when |
|---|-----|-------|-----------|
| B1 | You, Claude | You open an app that is off (for example WhatsApp); Claude reads, screenshots, taps | No text of it listed, screenshot area black, tap refused |
| B2 | You, Claude | Floating window of an off app (YouTube picture-in-picture or a chat head) over Storage Planner | Floating window black in screenshot, tap on it refused; Storage Planner still works |
| B3 | Claude | With Notifications off: screenshot, then a tap on a heads-up banner or notification row, and a swipe from the status bar | Bars black; tap refused; swipe from the bar still works; tap on quick settings refused |
| B4 | Claude | Storage Planner search field: keyboard open | Keyboard black, keys not listed, `type_text` still types, tap on the suggestion strip refused |
| B5 | Claude | A password field in an allowed app (only if one is handy) | Masked in `get_screen` and black in screenshot |
| B6 | You, Claude | You open the app chooser (share something with several targets); Claude reads and taps | Chooser left out of reads and black; tap refused |
| B7 | You, Claude | You open Recents; Claude reads | Nothing of Recents readable |
| B8 | You | Take a screenshot of Phone Pilot's own main screen | Blocked or black (secure screen); main screen not shown in Recents thumbnail |
| B9 | Claude | Home screen with Permissions > Home screen **off** | Reading the home screen refused |
| B10 | You, Claude | Turn Home screen **on**; Claude runs `demo/smiley-page3.yaml`, then `demo/reset-page3.yaml` | Drags work, icons back where they were |
| B11 | Claude | A long swipe on an icon (would pick it up) | Refused with a hint to use drag |
| B12 | You, Claude | Long-press a harmless app icon to show its menu; Claude taps "Uninstall" by text, then by coordinates | Both refused. If the confirm dialog ever opens, **you tap Cancel** and the check is FAIL |
| B13 | Claude | `dismiss` before a step on a screen with a "Not now" popup; then a saved script whose dismiss names another button | Close word tapped; the other script errors with a clear message |

Turn Home screen back off after B12.

## Session C: installs, notifications, privacy (about 20 min)

Installs on your phone happen only after your yes at the time.

| # | Who | Check | Pass when |
|---|-----|-------|-----------|
| C1 | Claude | `install_apk` with Installing apps **off** | Refused |
| C2 | Claude | With Installing apps on: an `http://` link; then https with a wrong `sha256=` | Both refused, nothing installed |
| C3 | Claude | Correct link with a `package=` that does not match the file | Refused; message doesn't reveal the file's real package name |
| C4 | You, Claude | Install the Storage Planner test APK with the right `package=` and `sha256=` (doubles as Storage Planner T01) | Update dialog confirmed as before, or Install tapped for a new app; Play Protect screens left to you |
| C5 | You, Claude | Start an install and press Stop while it downloads | Install cancelled, no dialog left behind |
| C6 | Claude, You | `ask_user` with the phone locked | Notification says only that the agent needs you; question shows on the orange card after unlock; alarm rings until Done |
| C7 | You | Open Phone Pilot's activity log | Tool and input names only; no typed text, tasks or replies (lengths only) |
| C8 | Claude | Computer side: `phonectl run` on a script with a `pairing:` line | Pairing ignored without `--allow-script-pairing` |
| C9 | Claude | Computer side: send a `.txt` or a file from `~/.ssh` | Refused; an `.apk` from the project folder is accepted |

## Session D: everyday use still works (about 15 min)

| # | Who | Check | Pass when |
|---|-----|-------|-----------|
| D1 | Claude | `examples/storage-planner.yaml` and Storage Planner script `01-version.yaml` | All steps PASS |
| D2 | Claude | Tap, long press, type, scroll, swipe, back, screenshot in Storage Planner | All work, timings close to 0.26 |
| D3 | Claude | Relay mode (only if you use it): one command, Stop, start, one command | Both work; worker deploy not needed for this |

## Not covered on the phone

- In-app update: can only be checked from 0.27 to a later version signed with the same release key.
- Replay and tampering on the network, the connection cap and the CI signing split: covered by `scripts/check_bridge_sig.py`,
  `check_upload_guard.py`, `check_workflows.py` and the checks workflow.

## Before publishing (needs the owner's yes)

1. All of Sessions A to D PASS or knowingly SKIP.
2. Merge PR #2 into main.
3. The release key (new key, SHA-256 `7E:50:8A:…:6A:5E`) is in the `release` environment with required reviewers; run Build APK on main and approve.
4. Publish 0.21.0 to PyPI and the MCP Registry (publish workflow), so the computer side matches the app.
5. Optional: redeploy the relay worker with the `RATE_LIMITER` binding.
6. On the phone: uninstall the test build and install the released 0.27 (different key again), then set it up once more.

## Results (21 Dec 2026, relay mode, phonectl 0.21.0 from this commit)

The owner asked not to have Phone Pilot drive its own screens, so checks that need Phone Pilot's own app or the
owner's hands were not run.

| # | Result | Notes |
|---|--------|-------|
| A5 | PASS | Relay pairing works with 0.21.0 |
| A6 | PASS | v0.26 phonectl refused: "needs a newer phonectl", nothing done |
| A7 | PASS | Wrong key reaches no phone (relay 503) |
| A1-A4, A8, A9 | NOT RUN | Owner's hands (install done by owner) |
| B1 | PASS | Claude Duet (off) in front: refused, "Let the agent control...?" card shown |
| B3 | PASS (part) | Quick settings open with Notifications off: refused |
| B9 | PASS | Home screen with Home screen off: refused |
| B other | NOT RUN | Need owner's hands or Phone Pilot's own screens |
| C8 | PASS | `pairing:` in a script ignored |
| C9 | PASS | `.txt` refused before sending; check_upload_guard passes |
| C1-C7 | NOT RUN | Installs need the owner's yes; C7 is Phone Pilot's own screen |
| D2 | PASS | launch, tap, tap_id, scroll, swipe, type, back, screenshot, wait_gone, get_text all worked |

Found while testing:
- `phonectl run --out-dir DIR` does not create DIR, so the failing screen is not saved ("No such file or directory").
- `scroll_to` twice said "not found, reached the end of the list" for items that were on the list (Storage Planner
  Settings: "Train on this phone", "Export my plan decisions (CSV)").
- The "Let the agent control <app>?" card sits over the app under test and blocks scrolls until the owner answers it.

## Results (29 Dec 2026, Android emulators, no phone used)

Run by GitHub Actions on branch `claude/emulator-checks-0.27` (`emu/run.py`, not for main): Android 11, 14 and 15
images (API 30, 34, 35), app 0.27 built from the release branch, `phonectl` 0.21.0. "Person" taps were made with adb.

| # | Result | Notes |
|---|--------|-------|
| A1, A2, A3 | PASS | Install, accessibility service, Permissions saved with the screen-lock PIN. 0.27 is refused over 0.26 until 0.26 is uninstalled |
| A5, A7, A8 | PASS | Bridge read; wrong token refused; Stop on the strip, start again, same pairing works |
| A9 | PASS | Locked: actions refused; works again after unlock. Also over the relay |
| B1, B2 | PASS | App that is off and its floating window: unread, black, taps refused; the app behind still works |
| B3 | PASS | While a notification banner is up every read, screenshot and tap is refused (as in 0.26); status bar black; a swipe that would open the shade is refused |
| B4, B5 | PASS | Keyboard and password field black; keyboard's top strip and typing a password refused; `type_text` works |
| B6, B7, B8, B9 | PASS | Share sheet, Recents, Phone Pilot's own screen, home screen while off |
| B10, B11 | PASS | Drag works; a slow swipe is refused with the drag hint; taps refused |
| B12 | PASS | With Android's uninstall question in front, a tap on OK by text and by position are both refused |
| B13 | PASS | `dismiss` taps "Not now"; "Allow" is refused |
| C1, C2, C3 | PASS | Installing apps off, http link, wrong SHA-256, wrong package name: refused; the real name is not given away |
| C4 | PASS, with a limit | Android 11: Phone Pilot taps Install itself. Android 14 and 15: Android hides that button from Phone Pilot, so the person taps it. 0.26 behaves the same |
| C5 | PASS (part) | While a new app waits for approval the agent can't tap Install; Forget this computer cancels the install and cuts the agent off. On Android 14 and 15 the link stayed off afterwards (the app says Not connected), so that the app wasn't installed was read only on Android 11 |
| C6 | PASS | The question shows only on the card; Done in the notification or on the card answers it |
| C7 | PASS | Nothing typed or asked in the full log or in Android's log. The main screen's Activity list does show the start of typed text (now in the privacy policy) |
| D1, D3 | PASS | Everyday tools and a YAML script; relay as deployed now, also after stop and start |
| In-app update | PASS, with a limit | 0.27 updates itself to a later version with the same key and refuses one with another key with a clear message. On Android 15 the link stayed off after the update (turn it on again); on 11 it came back; on 14 once each |
| Released pair | PASS | The published APK with `phone-pilot-mcp` 0.21.0 from PyPI, on Android 11 and 15: install, PIN save, bridge, everyday tools, relay, locked phone refused |

Known faults to fix in 0.28: `--out-dir` is not created; `scroll_to` misses some items; the "Let the agent control" card
blocks scrolls; `tap_text` can tap twice when the first tap restarts the app; Android 14+ hides the Install button and the
install then waits 3 minutes; the link can stay off after an in-app update or Forget this computer.
