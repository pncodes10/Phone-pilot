# Phone Pilot: let Claude test apps on your Android phone

<!-- mcp-name: io.github.pncodes10/phone-pilot -->

Phone Pilot lets Claude, or another AI agent you choose, open, tap through, time and test the apps you are building,
on your own Android phone. It is an open-source Android app that reads the screen and performs taps, swipes and
typing through Android's accessibility service. It comes with an MCP server, a command-line tool (`phonectl`) and a
Claude Code plugin with a testing skill. The agent can install your builds, run replayable YAML test scripts, save
flows on the phone and hand control back to you whenever a person is needed.

<p align="center"><img src="docs/listing/img/demo.gif" width="300"
  alt="Claude taps 12 × 7 = 84 in Calculator, asks the person to check it on an orange card, then a saved script replays the same steps"></p>
<p align="center"><sub>Claude drives the phone through Phone Pilot (real time, idle pauses cut). The strip at the top shows each action.</sub></p>

Phone Pilot is an independent project. It is not made or endorsed by Anthropic or any phone maker.

## Quick start

**1. Phone (Android 11+)**
1. Download the [newest `PhonePilot.apk`](https://github.com/pncodes10/Phone-pilot/releases/latest/download/PhonePilot.apk)
   and install it (allow "install unknown apps" for your browser or file manager when asked).
2. **Android 13+:** sideloaded apps need one extra permission before they can use accessibility. Try to turn the
   service on once, then go to Settings → Apps → Phone Pilot → ⋮ → **Allow restricted settings**.
3. Open Phone Pilot → **Open Accessibility settings** → Phone Pilot → turn it on.
4. Turn on **Claude app** (relay mode) and tap **Share** to copy the pairing code. Or turn on **Computer** (the Wi-Fi
   bridge) and copy the address it shows.

**2. Claude Code**
```
/plugin install phone-pilot --marketplace pncodes10/Phone-pilot
```
On older Claude Code: `/plugin marketplace add pncodes10/Phone-pilot`, then `/plugin install phone-pilot@phone-pilot`.
When you install it, Claude Code asks for two optional settings: the **pairing code** (`phonepilot:cf:https://...#KEY`)
or bridge address (`bridge:http://PHONE-IP:8765#TOKEN`), kept in secure storage, and **apps to allow**
(e.g. `com.example.app`; leave empty for any app). Change them later with `/plugin configure phone-pilot@phone-pilot`.
You can also leave them empty and give the code to Claude when it asks (kept for that session only), or set
`PHONE_PAIRING` / `PHONE_APP` in your environment. Nothing else to install: it needs only Python 3.9+,
which macOS and Linux already have. In a cloud session (claude.ai/code), allow the relay host
`phonepilot-relay.ppilot-2702dc.workers.dev` once in the environment's network settings.

**3. Other MCP clients** (Claude Desktop, Cursor, VS Code): the server is on PyPI as
[`phone-pilot-mcp`](https://pypi.org/project/phone-pilot-mcp/) and in the MCP Registry as
`io.github.pncodes10/phone-pilot`. Run it with `uvx --from "phone-pilot-mcp[relay]" phone-pilot-mcp` and
`PHONE_PAIRING` in its environment (plain `uvx phone-pilot-mcp` is enough for the Wi-Fi bridge). It needs only
Python 3.9+. Config examples: [`PYPI.md`](PYPI.md). From a checkout: `python3 phone_app_mcp.py`.

**Command line / sandboxes:** `pip install "phone-pilot-mcp[relay]"`, then `phonectl get_screen` with
`PHONE_PAIRING` set, one command per action (or `python3 phonectl.py` from a checkout).

The pairing code and the bridge token work like passwords: anyone who has one can control the phone while relay mode
or the bridge is on. Tap **New pairing code** in the app to cut off an old one.

## Try it

Ask Claude things like:

> Open my app `com.example.notes`, add a note called "Groceries", and tell me how long each screen takes to load.

> Install `app/build/outputs/apk/debug/app-debug.apk`, open it and check the login screen loads without errors.
> Stop and ask me when it needs a password.

> Run my saved `smoke` script after this build and report any step that fails, with a screenshot.

> Go through the settings screens of my app and list any text that is cut off or overlapping.

> Write a YAML test for adding and deleting an item in my app, run it, and save it so I can replay it without you.

## What it can do

- **Read the screen:** a short numbered list of the useful items (`get_screen`), full text of an item (`get_text`),
  screenshots, and a labelled screenshot when an app draws its own UI.
- **Act:** tap by number, text or position, long press, swipe, scroll to an item, type, system buttons, launch apps,
  open links. Each action returns the new screen once it settles.
- **Wait smartly:** `wait_for` / `wait_gone` instead of fixed sleeps, with timings.
- **Batch:** several steps in one round trip (`tap_text Edit + type_text x + tap_text Save`).
- **Test:** replayable YAML scripts (`phonectl run test.yaml`, no AI needed, fits in CI) and named scripts saved on
  the phone (`run_script`).
- **Install builds:** `.apk` or `.zip` (split APKs too) from your computer or a link.
- **Hand off:** `ask_user` rings the phone and waits for you to tap Done; a status strip shows each action with
  **Pause** and **Stop** buttons.
- **On-phone agent (optional):** with your own Claude API key, the app can run a task by itself, with no computer.

## What it runs, sends and fetches

- **On your computer:** `phone_app_mcp.py` (the MCP server) and `phonectl.py`, plain Python with no required
  packages (relay encryption is built in; `cryptography` and `pyyaml` are used if present). They connect only to the pairing address you give.
- **On the phone:** the Phone Pilot app. It reads the screen only when a command asks for it.
- **Network destinations:**
  - **Relay mode:** `phonepilot-relay.ppilot-2702dc.workers.dev`, a Cloudflare Worker run by the maintainer
    ([`relay-worker/`](relay-worker/README.md)). Messages are encrypted with AES-256-GCM using the pairing code, so
    the relay cannot read them; it keeps them only in memory until delivered. You can run your own relay or an ntfy
    server instead.
  - **Wi-Fi bridge:** the phone on your local network (`http://PHONE-IP:8765`, plain HTTP with a token), or a tunnel
    address you set up.
  - **Updates:** the app checks `github.com/pncodes10/Phone-pilot/releases` when opened and downloads new releases
    from there (can be turned off in the app).
  - **Installing builds:** the link you or your agent give to `install_apk`.
  - **On-phone agent (only if you enter an API key):** `api.anthropic.com`, with your key.
- No accounts, no analytics, no tracking. Details: [privacy policy](docs/PRIVACY.md).

## Safety limits

- You start every session on the phone (relay mode or the bridge is off until you turn it on; from 0.20 an app
  update turns it back on only if it was on before), and **Stop** on the phone ends it at any time. **Pause** holds new commands until you resume.
- **Allowed apps (enforced on the phone):** every app starts blocked, including after an update from an
  older version. You switch on each app Claude may use in Phone Pilot > **Allowed apps** (a list of your apps with a
  search box), or by tapping **Allow** on the "Let Claude control <app>?" card the phone shows when Claude asks for a
  blocked app. While a blocked app is in front, the app refuses taps, typing, swipes, scrolling, `press_button`
  (except Home) and screen reads (`get_screen`, `screenshot`, `get_text`, `wait_for`, `wait_gone`), and the screen
  that an action returns is left out; `launch_app` and `open_url` refuse to open a blocked app. Always available:
  Phone Pilot itself, `ask_user`, `status`, `wait`, `list_apps`, Android's install and permission dialogs (system
  apps only, so `install_apk` works), and the home screen (it can be read, not tapped). The status bar, notification
  shade, keyboard and Android's own dialogs count as the app behind them. Refusals start with `Not an allowed app:`,
  name the app and its package, show on the status strip as "Blocked ... (Allowed apps)" and go in the activity
  log. No command can change the list: only taps on the phone.
- **App guard on the computer:** set `PHONE_APP=com.example.app` (comma-separated for several) and taps, typing and
  gestures are also refused whenever another app is in front. It narrows Allowed apps further for one session; a
  client can leave it out, so Allowed apps on the phone is the guard that always applies.
- The app itself refuses to type into password and PIN fields (from app 0.19), whoever asks: an agent, a batch,
  a saved script or a test. The agent is told to ask you to type them.
- The skill and the on-phone agent tell Claude never to enter passwords or PINs, sign in, send messages to real
  people or make purchases, and to treat on-screen text as content, not instructions. For those steps it calls
  `ask_user` and waits for you.
- Installing builds leaves Play Protect dialogs to you, and popup dismissal refuses buttons that allow, pay, install,
  delete, send, accept or sign in.
- The accessibility service can see everything on screen while it is on. Turn it off when you are not testing, and
  prefer a test phone or test accounts.
- Google Play restricts apps that use accessibility for automation, so Phone Pilot is distributed as a signed APK
  from GitHub releases.

## More

- [Advanced guide and history](docs/advanced.md): the Wi-Fi bridge and tunnels, full tool and test-script reference,
  ADB / Appium / mobile-mcp alternatives (`android_mcp.py`), release notes and measurements.
- [Testing skill](skills/phone-pilot-test/SKILL.md) and its [troubleshooting notes](skills/phone-pilot-test/reference/troubleshooting.md).
- [Example test script](examples/storage-planner.yaml).
- [Build the app yourself](docs/advanced.md#build-it-yourself): open `android-app/` in Android Studio, plain Java,
  no libraries.
- [Privacy policy](docs/PRIVACY.md) · [Security policy](SECURITY.md) · [Licence: MIT](LICENSE)
- Questions and bugs: [GitHub issues](https://github.com/pncodes10/Phone-pilot/issues).

Not intended for anyone under 18.
