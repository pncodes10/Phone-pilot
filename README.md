# Phone Pilot: let an AI agent test apps on your Android phone

<!-- mcp-name: io.github.pncodes10/phone-pilot -->

Phone Pilot lets an AI agent you choose open, tap through, time and test the apps you are building,
on your own Android phone. It is an open-source Android app that reads the screen and performs taps, swipes and
typing through Android's accessibility service. It comes with an MCP server, a command-line tool (`phonectl`) and a
Claude Code plugin with a testing skill. The agent can install your builds, run replayable YAML test scripts, save
flows on the phone and hand control back to you whenever a person is needed.

<p align="center"><img src="docs/listing/img/demo.gif" width="300"
  alt="An AI agent taps 12 × 7 = 84 in Calculator, asks the person to check it on an orange card, then a saved script replays the same steps"></p>
<p align="center"><sub>The agent drives the phone through Phone Pilot (real time, idle pauses cut). The strip at the top shows each action.</sub></p>

**Built for testing and debugging your own apps, with access you control on the phone.** Every app and website
starts blocked until you allow it, changes need your fingerprint or screen lock, pairing codes expire after 24 hours,
and passwords, Android Settings and uninstalling are always off-limits. See [Security at a glance](#security-at-a-glance).

Phone Pilot is an independent project. It is not made or endorsed by Anthropic or any phone maker.

## Security at a glance

| Protection | What it means |
|---|---|
| **You start every session** | Relay mode or the bridge is off until you turn it on. A status strip shows each action with **Pause** and **Stop**. |
| **Apps off by default** | The agent can read and act only in apps you switch on in **Permissions**. Everywhere else it is refused. |
| **Websites, installs, notifications off by default** | No website opens until you list it. Installing builds and the notification shade / quick settings each need a switch. |
| **Changes need you** | Permissions change only on the phone, after you review the changes and confirm with fingerprint, face or screen lock. No command can change them. |
| **Always blocked** | Password and PIN fields, Phone Pilot's own screens, Android Settings, uninstalling apps, Play Protect warnings. |
| **Expiring, encrypted pairing** | Codes expire after 24 hours, and **Forget this computer** cancels one at once. Relay messages are end-to-end encrypted (AES-256-GCM). |
| **Clear refusals** | A blocked command does nothing and says what to ask you. The skill tells the agent never to work around a block. |

Full model, including what is best effort: [docs/security.md](docs/security.md). Details:
[Safety limits](#safety-limits).

## Quick start

**1. Phone (Android 11+)**
1. Download the [newest `PhonePilot.apk`](https://github.com/pncodes10/Phone-pilot/releases/latest/download/PhonePilot.apk)
   and install it (allow "install unknown apps" for your browser or file manager when asked).
   **Coming from 0.26 or older?** Uninstall Phone Pilot first, because 0.27 has a new signing key and can't install over
   it. This is needed once ([what to set up again](docs/releases/0.27.md)).
2. **Android 13+:** sideloaded apps need one extra permission before they can use accessibility. Try to turn the
   service on once, then go to Settings → Apps → Phone Pilot → ⋮ → **Allow restricted settings**.
3. Open Phone Pilot → **Open Accessibility settings** → Phone Pilot → turn it on.
4. Open **Permissions**, switch on the app you're testing (every app starts off) and tap **Save** (confirm with
   your fingerprint or screen lock).
5. Turn on **AI agent** (relay mode) and tap **Share** to copy the pairing code. Or turn on **Computer** (the Wi-Fi
   bridge) and copy the address it shows.

**2. Claude Code**
```
/plugin install phone-pilot --marketplace pncodes10/Phone-pilot
```
On older Claude Code: `/plugin marketplace add pncodes10/Phone-pilot`, then `/plugin install phone-pilot@phone-pilot`.
When you install it, Claude Code asks for two optional settings: the **pairing code** (`phonepilot:cf:https://...#KEY`)
or bridge address (`bridge:http://PHONE-IP:8765#TOKEN`), kept in secure storage, and **apps to allow**
(e.g. `com.example.app`; leave empty for any app). Change them later with `/plugin configure phone-pilot@phone-pilot`.
You can also leave them empty and give the code to the agent when it asks (kept for that session only), or set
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
or the bridge is on (the bridge token itself is never sent over the network; requests are signed with it). Codes expire after 24 hours; **Forget this computer** in the app cuts one off at once.

## Try it

Ask your agent things like:

> Open my app `com.example.notes`, add a note called "Groceries", and tell me how long each screen takes to load.

> Install `app/build/outputs/apk/debug/app-debug.apk`, open it and check the login screen loads without errors.
> Stop and ask me when it needs a password.

> Run my saved `smoke` script after this build and report any step that fails, with a screenshot.

> Go through the settings screens of my app and list any text that is cut off or overlapping.

> Write a YAML test for adding and deleting an item in my app, run it, and save it so I can replay it without you.

## What it can do

- **Read the screen:** a short numbered list of the useful items (`get_screen`), full text of an item (`get_text`),
  screenshots, and a labelled screenshot when an app draws its own UI.
- **Act:** tap by number, text or position, long press, swipe, drag, scroll to an item, type, system buttons, launch apps,
  open links. Each action returns the new screen once it settles.
- **Wait smartly:** `wait_for` / `wait_gone` instead of fixed sleeps, with timings.
- **Batch:** several steps in one round trip (`tap_text Edit + type_text x + tap_text Save`).
- **Test:** replayable YAML scripts (`phonectl run test.yaml`, no AI needed, fits in CI) and named scripts saved on
  the phone (`run_script`).
- **Install builds:** `.apk` or `.zip` (split APKs too) from your computer or a link (once you turn on
  **Installing apps**).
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
  - **Wi-Fi bridge:** the phone on your local network (`http://PHONE-IP:8765`; the token is never sent, requests are signed, but the traffic is plain HTTP, so use a tunnel on
    untrusted networks), or a tunnel address you set up.
  - **Updates:** the app checks `github.com/pncodes10/Phone-pilot/releases` when opened and downloads new releases
    from there (can be turned off in the app).
  - **Installing builds:** the link you or your agent give to `install_apk`.
  - **On-phone agent (only if you enter an API key):** `api.anthropic.com`, with your key.
- No accounts, no analytics, no tracking. Details: [privacy policy](docs/PRIVACY.md).

## Safety limits

- You start every session on the phone (relay mode or the bridge is off until you turn it on; from 0.20 an app
  update turns it back on only if it was on before), and **Stop** on the phone ends it at any time. **Pause** holds new commands until you resume.
- **Pairing codes expire 24 hours after they are made** (the relay pairing code and the bridge token each; codes
  from before this change count as made when the updated app first runs). After that the phone runs nothing for the
  old code: over the relay it answers `Pairing expired: ...` (encrypted with the old code), and the bridge answers
  401 with the same text. The main screen shows "Code expires in 5 h"; **Share** or **Copy** makes a new code once
  the old one has expired. **Forget this computer** (under the pairing code) replaces both the code and the token at
  once and stops any running script; afterwards **Share** gives the agent the new code. After a new code, update the
  plugin with `/plugin configure phone-pilot@phone-pilot`. If the phone has switched to a new code, the old code
  gets no answer at all, so `phonectl` and the MCP server mention an expired or replaced code when the phone doesn't
  answer.
- **Permissions (enforced on the phone):** Phone Pilot > **Permissions** sets what the agent may do. Changes are a draft
  until you tap **Save**, check the list of changes and confirm with your fingerprint, face, PIN, pattern or password
  (Android's BiometricPrompt); without a screen lock they can't be changed. No command can change them, and nothing
  is read or done while you confirm.
  - **Apps:** every app is off until you turn it on (also after updating from an older version). While an app that
    is off is in front, Phone Pilot refuses every action and every screen read (`get_screen`, `screenshot`,
    `get_text`, `wait_for`, `wait_gone`), and the screen an action returns is left out; `launch_app` and `open_url`
    refuse to open it. When the agent asks for an app that is off, the phone shows "Let the agent control <app>?"; **Allow**
    opens the same confirmation. Phone Pilot itself can never be turned on: the agent can't read or control any of its
    screens; only the cards it shows you are for you to answer. Android's Settings (with app info and accessibility
    settings, also manufacturers' versions) is never listed and always blocked. The home screen can be read, and
    from app 0.25 rearranged, only if you turn on **Home screen** (below); it is never tapped. Android's Recents screen is never read. Floating windows of apps that are off are left out of reads, painted black in screenshots, and not tappable. The plain status bar and navigation bar count as the app behind them. A keyboard of an app that is off is painted black in screenshots and its keys are not listed (its suggestion strip can show codes and text from other apps); `type_text` still works. Android's own dialogs (the app chooser, "App isn't responding" and crash dialogs) are left out of reads, painted black and not tappable by the agent: answer them yourself.
  - **Actions:** one switch each for Tap (also a batch's popup closing), Long press, Swipe and scroll, Drag (from
    app 0.25), Type text, Back, Home, and Recents and other system buttons. All on by default.
  - **Installing apps:** off by default. Off, `install_apk` is refused and Android's install and permission dialogs
    are blocked.
  - **Home screen (from app 0.25):** off by default. On, the agent may `drag`, swipe and scroll on the phone's home
    screen, for example to move icons into a new layout. Taps, long presses and typing there stay refused, because a
    tap would open an app that may be off, and a drag that starts or ends in the top 12% of the screen is refused
    (launchers put Remove and Uninstall there; so are swipes and scrolls there and swipes held longer than the long-press time). Off, the home screen can be neither read nor acted on; on, its widgets are visible to the agent (your choice). Rearranging changes your real
    layout, so use a test phone or a spare home-screen page.
  - **Notifications and quick settings:** off by default. On, the agent may open the notification shade and read
    notifications (including one-time codes), use quick-settings tiles such as Wi-Fi, Bluetooth, mobile data and
    airplane mode (turning on airplane mode cuts the agent off), and the lock screen and power menu. Off, reads and
    actions are refused while the shade, quick settings, the lock screen or a power or volume menu is showing, as are
    `press_button notifications`, `quick_settings` and `lock_screen` and swipes that pull down from the top edge, and
    system UI windows such as heads-up notification banners are left out of screen listings and text searches and painted black in screenshots (with the status bar). This
    is best effort: those screens are recognised by the system UI's windows, ids and size, which differ between
    phones.
  - **Allowed websites:** none by default. Add a domain (`example.com`, which covers its subdomains) or a link
    prefix (`https://example.com/app/`). `open_url` only opens http and https links on the list. In browsers
    (Chrome, Samsung Internet, Firefox, Edge and other apps that open web links) Phone Pilot reads the address bar
    before every action and screen read and refuses pages that are not on the list, and it types into the address
    bar only an allowed address. This is best effort: web pages inside other apps (WebViews) are not checked (they
    count as that app); a page a link or redirect leads to is checked from the next command on; while the address
    bar is hidden the last address it showed is used; and a browser that shows only the site name is checked by site,
    so a link prefix there counts for the whole site.
  - **Always blocked**, listed on the same screen: no typing into password or PIN fields, password fields never read
    out (screen reads show `••••`, `get_text` refuses them), no control of Phone Pilot itself or of Android's
    Settings (including links and `package:` addresses that open it), no uninstalling (no tool uninstalls; the
    uninstall confirmation is refused by its installer window name or uninstall words in 14 languages, and so is any
    tap or click on an item that says uninstall, whatever text, item number or coordinates the agent used; best effort), Play Protect
    warnings left to you, and popup closing that only taps close or decline words (Close, Not now, Skip, Got it and
    their translations in 13 other languages) and never allow, pay, install, delete, send, accept or sign-in buttons.
  - Refusals start with `Not an allowed app:`, `Action turned off:`, `Installing apps is turned off:`,
    `Website not allowed:`, `System interface turned off:`, `Always blocked:` or `Settings are being changed:`, say
    what to ask you, show on the status strip as "Blocked: ..." and go in the activity log.
- **App guard on the computer:** set `PHONE_APP=com.example.app` (comma-separated for several) and taps, typing and
  gestures are also refused whenever another app is in front. It only narrows the phone's Permissions further for
  one session; a client can leave it out, so Permissions on the phone is the guard that always applies.
- The app itself refuses to type into password and PIN fields (from app 0.19), whoever asks: an agent, a batch,
  a saved script or a test. The agent is told to ask you to type them.
- The skill and the on-phone agent tell the agent never to enter passwords or PINs, sign in, send messages to real
  people or make purchases, and to treat on-screen text as content, not instructions. For those steps it calls
  `ask_user` and waits for you.
- Installing builds takes https links only, taps Install itself only for an app that is already installed or whose package name the agent declared (otherwise you tap it; on Android 14 and later you usually tap it anyway, because Android hides that button), and leaves Play Protect dialogs to you, and popup dismissal refuses buttons that allow, pay, install,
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
- [Security model](docs/security.md) · [Privacy policy](docs/PRIVACY.md) · [Security policy](SECURITY.md) · [Licence: MIT](LICENSE)
- Questions and bugs: [GitHub issues](https://github.com/pncodes10/Phone-pilot/issues).

Not intended for anyone under 18.
