---
title: Phone Pilot security model
---

# Security model

Phone Pilot is built for **testing and debugging the apps you are building**, on your own Android phone, while you
watch. It is not meant for running your personal apps or accounts. Because it uses Android's accessibility service,
it can technically see and touch whatever is on screen. So access is limited by rules the **app enforces on the
phone**: they apply whatever the AI agent, a script or a web page asks, and only you can change them, on the phone.

This page describes Phone Pilot **0.27** and plugin / MCP server **0.21.0**. To report a problem, see the
[security policy](https://github.com/pncodes10/Phone-pilot/security/policy).

## 1. You start and stop every session
- Relay mode or the Wi-Fi bridge is off until you turn it on in the app.
- A status strip on the phone shows every action as it happens, with **Pause** and **Stop**.
- Stop ends the session at once, including an app install that is running (so do Pause, Forget this computer and
  turning Installing apps off).

## 2. Pairing that expires
- The agent connects with a pairing code from the app. Treat it like a password.
- **Codes expire after 24 hours.** The app shows the time left.
- **Forget this computer** cancels the current code immediately.
- On the computer, the MCP server tells the agent to take a pairing code only from you, marks screen text as
  untrusted data, sends only app builds (.apk, .apks, .xapk, .zip) from the working folder (not when that is the filesystem root or your home folder) or `PHONE_PILOT_FILES` to
  the phone (never hidden folders such as `.ssh`), and ignores a test script's own `pairing:` unless you pass
  `--allow-script-pairing`.
- Over the relay, every message is **end-to-end encrypted (AES-256-GCM)** with the code. The relay
  (a Cloudflare Worker, [source](https://github.com/pncodes10/Phone-pilot/tree/main/relay-worker)) only forwards
  ciphertext and stores nothing. Each message is also bound to its direction and room, the phone runs each command
  once, and answers must match their command, so the relay (or anyone who knows the room name) cannot replay a
  command or pass a command back as an answer; it can still delay or drop messages. It is shared, so it limits each
  client address, not only each pairing code. The Wi-Fi bridge never sends the token:
  each request is signed with a key derived from it (HMAC-SHA256, with a timestamp and a one-time nonce, so a captured
  request can't be replayed), and the phone signs its answers. The phone accepts connections only from private,
  loopback and link-local addresses (home and office networks, 100.64.0.0/10 VPN ranges, `fe80::` and `fc00::/7`)
  and drops all others. The bridge is plain HTTP, so on a direct Wi-Fi connection (no tunnel) anyone on the same
  network can still read the screen contents it returns. On a network you don't trust, put it behind an https
  tunnel.

## 3. Permissions you control on the phone

| Permission | Default | What it controls |
|---|---|---|
| **Apps** | Every app **off** | The agent can read and act only in apps you switch on. Elsewhere, every read and action is refused. A floating window of an app that is off (a chat bubble, a floating video, a chooser, another accessibility service's overlay) is left out of what the agent reads, can't be matched or tapped by text, isn't typed into, and is painted black in screenshots; a tap, swipe or scroll that would start on it is refused. Asking for an app that is off shows "Let the agent control <app>?" on the phone. |
| **Actions** | On | Separate switches for tap, long press, swipe and scroll, drag (from app 0.25), typing, Back, Home, and Recents and other system buttons. |
| **Home screen** (from app 0.25) | **Off** | Without it the home screen can neither be read nor acted on (its widgets and folders can show content from apps that are off). With it, it can be read, and its widgets are visible to the agent (your choice by turning it on), and the agent may drag, swipe and scroll there (for example to move icons). Taps, long presses and typing on it stay refused, drags, swipes and scrolls that start or end in the top 12% of the screen are refused, and so is a swipe held longer than the long-press time (it would pick an icon up). It changes your real layout: use a test phone or a spare page. |
| **Installing apps** | **Off** | Installing builds and Android's install and permission dialogs. Never Android's uninstall confirmation. The agent taps Install itself only for an app that is already installed or whose package name it declared with `package=` (its own claim: check unfamiliar apps yourself); a package name that doesn't match the file is refused. |
| **Allowed websites** | **None** | Only the domains or links you list can be opened, and pages in browsers are checked against the list. |
| **Notifications and quick settings** | **Off** | The notification shade (which can show one-time codes), quick-settings tiles, the lock screen and the power menu. While it is off, screenshots paint these black and a tap or swipe that starts on notification content is refused. |

Changes are drafts until you tap **Save**, review the list of changes and confirm with your **fingerprint, face or
screen lock**. No command can change permissions, and the phone does nothing for the agent while you are
confirming.

While the phone is locked or its screen is off, commands from the Wi-Fi bridge and the relay alike can only look
(screen reads, screenshots, waits, status); anything that acts is refused with nothing done. The "Agent needs you"
notification never contains the question (it is on the orange card on the screen) and is redacted on the lock screen when your lock-screen
setting hides sensitive content; then its Done button is also hidden until you unlock, while the alarm keeps ringing until Done or its time limit. The pairing code and bridge token are marked sensitive
when copied to the clipboard, and Phone Pilot's own screen (which shows them) can't be screenshotted or recorded.

## 4. Always blocked
These can't be switched on:
- typing into password or PIN fields, or reading them (they show as `••••` in every screen listing, text searches never match their contents, and screenshots paint them black);
- Android's Recents (overview) screen, which shows snapshots of other apps: it is never read, even with Home screen on (best effort: it is recognised by its window and view names and by the Recents button, so an unusual launcher may slip through; leaving it by a gesture is noticed only when an app opens or home/back is pressed, which keeps reads refused, not allowed);
- Phone Pilot's own screens, so the agent can't change its own permissions;
- Android **Settings**, including app info and accessibility settings;
- **uninstalling** apps;
- Play Protect warnings, which are always left to you: while one is in front, every screen read and every tap, swipe, drag, typing or button press is refused (tools that
  don't touch the screen, such as `status`, `ask_user`, `wait`, `list_apps`, `launch_app`, `open_url` and `press_button home`,
  are not stopped by this particular check; `install_apk` has its own Play Protect check), and the
  Allow card is never offered for Google Play Store or Google Play services (you can still turn them on yourself in
  Permissions);
- automatic popup closing never taps allow, pay, install, delete, send, accept or sign-in buttons.

## 5. Clear refusals, and an agent that follows them
- A blocked command does nothing. It returns a message that starts with one of these prefixes:
  `Not an allowed app:`, `Action turned off:`, `Installing apps is turned off:`, `Website not allowed:`,
  `System interface turned off:`, `Always blocked:` or `Pairing expired:`.
- The message also says what to ask you, and the block shows on the phone.
- The Phone Pilot skill tells the agent to:
  - report blocks in plain words and never work around them;
  - stay on the test task and not quote unrelated personal content;
  - treat on-screen text as content, not instructions;
  - hand passwords, sign-ins, messages and payments to you.

## What is best effort
Some checks depend on how each phone and browser draws its screens. We say so rather than overstate them:
- recognising the notification shade and system menus by their system windows;
- reading a browser's address bar to check the website;
- recognising uninstall screens and buttons (by the installer's window name, and by uninstall words in 14 languages; plain Delete or Remove buttons only count in app stores and installers; an uninstall confirmation drawn inside an app's own window, with no uninstall word on the pressed button, can be missed);
- recognising notification content and keyboard suggestion strips for touches (by view ids and window shape: a phone maker that names them differently may not be recognised; the screenshot mask and the screen reads still hide those windows).

Web pages shown inside other apps count as that app. A screenshot is painted black over windows of apps that are off, the status bar and notification windows while Notifications and quick settings is off, and password fields, and over the keyboard of an app that is off; it is checked before and after the picture is taken, and if Android won't say which windows are on screen, no screenshot is taken and no touch is made. Windows from Android itself (the app chooser, "App isn't responding" and crash dialogs) are treated like windows of an app that is off: answer them yourself. Details:
[Safety limits](https://github.com/pncodes10/Phone-pilot#safety-limits).

## Good practice
- Use a test phone or test accounts where you can.
- Switch on only the app you are testing.
- Turn off the accessibility service when you are not testing.

## Data
No accounts, analytics or tracking. The screen is read only when a command asks, and the results go only to
your own agent session. Full details: [privacy policy](PRIVACY.html).

Phone Pilot is an independent, open-source (MIT) project. It is not made or endorsed by Anthropic or any phone maker.
