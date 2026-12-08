---
title: Phone Pilot
---

# Phone Pilot

Phone Pilot lets Claude, or another AI agent you choose, open, tap through, time and test the apps you are building
on your own Android phone. It is an open-source Android app plus an MCP server, a command-line tool (`phonectl`)
and a Claude Code plugin with a testing skill.

<img src="listing/img/demo.gif" width="300" alt="Claude taps 12 × 7 = 84 in Calculator, asks the person to check it, then a saved script replays the same steps">

- **Download the app:** [PhonePilot.apk (latest release)](https://github.com/pncodes10/Phone-pilot/releases/latest/download/PhonePilot.apk)
- **Source, setup and docs:** [github.com/pncodes10/Phone-pilot](https://github.com/pncodes10/Phone-pilot)
- **Claude Code plugin:** `/plugin install phone-pilot --marketplace pncodes10/Phone-pilot`

## How it works

The app uses Android's accessibility service to read the screen and perform taps, swipes and typing when your
paired agent asks. Commands travel over your Wi-Fi network or through an encrypted relay that cannot read them. You
start every session on the phone and can stop it at any time.

## Policies

- [Privacy policy](PRIVACY.html)
- [Security policy and reporting](https://github.com/pncodes10/Phone-pilot/security/policy)
- [Licence (MIT)](https://github.com/pncodes10/Phone-pilot/blob/main/LICENSE)

Phone Pilot is an independent project. It is not made or endorsed by Anthropic or any phone maker.

Not intended for anyone under 18.
