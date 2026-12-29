---
title: Phone Pilot
---

# Phone Pilot

Phone Pilot lets an AI agent you choose open, tap through, time and test the apps you are building
on your own Android phone. It is an open-source Android app plus an MCP server, a command-line tool (`phonectl`)
and a Claude Code plugin with a testing skill.

<img src="listing/img/demo.gif" width="300" alt="An AI agent taps 12 × 7 = 84 in Calculator, asks the person to check it, then a saved script replays the same steps">

- **Download the app:** [PhonePilot.apk (latest release)](https://github.com/pncodes10/Phone-pilot/releases/latest/download/PhonePilot.apk).
  Coming from 0.26 or older? Uninstall it first: 0.27 has a new signing key and can't install over it (needed once).
- **Source, setup and docs:** [github.com/pncodes10/Phone-pilot](https://github.com/pncodes10/Phone-pilot)
- **Claude Code plugin:** `/plugin install phone-pilot --marketplace pncodes10/Phone-pilot`

## How it works

The app uses Android's accessibility service to read the screen and perform taps, swipes and typing when your
paired agent asks. Commands travel over your Wi-Fi network or through an encrypted relay that cannot read them. You
start every session on the phone and can stop it at any time.

## Built for testing, with access you control

Phone Pilot is made for testing and debugging your own apps. Every app and website starts blocked until you allow it
on the phone, confirmed with your fingerprint or screen lock. Pairing codes expire after 24 hours. Passwords, Android
Settings and uninstalling are always blocked. Read the [security model](security.html).

## Policies

- [Security model](security.html)
- [Privacy policy](PRIVACY.html)
- [Security policy and reporting](https://github.com/pncodes10/Phone-pilot/security/policy)
- [Licence (MIT)](https://github.com/pncodes10/Phone-pilot/blob/main/LICENSE)

Phone Pilot is an independent project. It is not made or endorsed by Anthropic or any phone maker.

Not intended for anyone under 18.
