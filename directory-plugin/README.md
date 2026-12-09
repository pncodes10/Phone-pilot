# Phone Pilot (directory edition)

Phone Pilot lets Claude open, tap through, time and test the apps you are building, on your own Android phone.
It is made for **testing and debugging your own apps** while you watch, not for running your personal apps or
accounts.

## Controlled access

What the agent may do is set and enforced **on the phone**, by the Phone Pilot app:
- **You start and stop every session.** A status strip shows each action with Pause and Stop.
- **Every app and website starts blocked** until you allow it. Installing apps and the notification shade are off
  by default too.
- **Changes need you.** Permissions change only on the phone, confirmed with your fingerprint, face or screen lock.
  No command can change them.
- **Always blocked:** password and PIN fields, Phone Pilot itself, Android Settings and uninstalling apps.
- **Pairing codes expire after 24 hours.** Relay messages are end-to-end encrypted.
- **The skill tells Claude** never to work around a block, to stay on the test, and to hand passwords, sign-ins,
  messages and payments back to you.

Full security model: https://pncodes10.github.io/Phone-pilot/security.html

This edition holds only the `phone-pilot-test` skill: how to drive the phone well (batching steps, waiting for
results, saved scripts, handing control back to you) and troubleshooting. It contains no server or code. The
phone's tools come from the Phone Pilot Android app together with the full **`phone-pilot` plugin** by the same
publisher (project page: https://github.com/pncodes10/Phone-pilot).

Phone Pilot is an independent, MIT-licensed project. It is not made or endorsed by Anthropic.

## What it reads and where data goes

This plugin contains only instructions (a skill); it runs no code of its own. When Claude follows it with the Phone
Pilot tools:

- **Read:** the phone's screen text and layout, screenshots, the installed-app list and the results of actions, only
  when a command asks. The screen can show personal data, so Phone Pilot reads and acts only in the apps you
  switch on in its Permissions (all start off). Password fields are never typed into or read out.
- **Sent to:** `phonepilot-relay.ppilot-2702dc.workers.dev` (relay mode, a Cloudflare Worker run by the maintainer).
  Messages are end-to-end encrypted with AES-256-GCM using your pairing code, so the relay sees only ciphertext. It
  holds each message in memory only until it is delivered (at most minutes) and stores nothing. Or, with the Wi-Fi
  bridge, only your phone on your own network. Links you ask Claude to install builds from are downloaded by the
  phone.
- **No** accounts, analytics or tracking. Full details: [privacy policy](https://pncodes10.github.io/Phone-pilot/PRIVACY.html).

Not intended for anyone under 18.
