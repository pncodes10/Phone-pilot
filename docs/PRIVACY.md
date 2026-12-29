# Phone Pilot privacy policy

_Last updated: 9 December 2026_

Phone Pilot is an open-source Android app, MCP server, command-line tool (`phonectl`) and Claude Code plugin/skill that
lets an AI agent you choose read and operate your own Android phone, mostly to test apps you are building. This page
explains what it reads, where that goes, and what is kept. Phone Pilot is a personal project by the maintainer of
[github.com/pncodes10/Phone-pilot](https://github.com/pncodes10/Phone-pilot); it is not made or endorsed by
Anthropic or any phone maker.

**In short:** Phone Pilot has no accounts, no analytics, no ads and no tracking. The maintainer does not receive your
screens or commands. Data goes from your phone to the agent you connected, and from there to the AI service that
agent uses.

## What the app reads on your phone

Phone Pilot uses Android's accessibility service. It reads only when a command from your paired agent asks for it:
- the text and layout of what is on screen (labels, buttons, text fields);
- screenshots;
- the list of installed apps (to launch them);
- the results of actions it performed (taps, swipes, typing).

The accessibility service has to stay switched on for commands to work, but the app does not record or upload your
screen in the background. You start each session on the phone, and the Stop button ends it.

From version 0.23 the app reads and acts only in the apps you switch on in its **Permissions** (every app starts
off), and only on the websites you list. It never reads password or PIN fields, its own screens or Android Settings,
and it leaves the notification shade alone unless you turn that on. Permissions change only on the phone, after
your fingerprint, face or screen lock. See the [security model](security.html).

## Where it goes

Commands and their results travel between the phone and **your** computer or agent in one of these ways, which you
choose in the app:

1. **Wi-Fi bridge.** The phone runs a small server on your local network (port 8765). The token shown in the app is
   never sent: each request is signed with a key derived from it (with a timestamp and a one-time nonce, so a
   captured request can't be replayed) and the phone signs its replies. The phone only accepts connections from
   private, loopback and link-local addresses. On a direct connection the traffic is still plain HTTP, so people on
   the same Wi-Fi can read the screen contents it carries; on a network you don't trust, use an https tunnel.
   If you put it behind a tunnel (for example Cloudflare Tunnel), the tunnel provider carries that traffic under
   its own terms.
2. **Relay mode (default relay).** The phone and your agent both talk to a small Cloudflare Worker run by the
   maintainer. Every message is encrypted and authenticated with AES-256-GCM using the pairing code, which is never
   sent to the relay (it stays on your phone and with whoever you give it to; if you paste it into a cloud chat, it
   is stored in that chat's history, so use Forget this computer or New code when you are done). The relay sees only encrypted bytes, a room id derived from the pairing code, the time
   and size of each message and, like any web server, the IP address each device connects from. It keeps messages only in memory until they are delivered (at most a few minutes) and
   counts requests per room and per client IP address (as seen by Cloudflare) to apply rate limits. It stores nothing on disk.
   Cloudflare processes these requests as the hosting provider
   ([Cloudflare privacy policy](https://www.cloudflare.com/privacypolicy/)).
3. **Relay mode with an ntfy server.** If you set the relay to an ntfy server (such as ntfy.sh or your own), the same
   encrypted messages go through that server instead. ntfy servers cache messages and attachments for a few hours
   ([ntfy.sh privacy](https://ntfy.sh/docs/privacy/)); they still cannot read them.

Once results reach your agent, they are handled by that agent and the AI service it uses, such as Claude, under
that service's own privacy terms (for Claude: [Anthropic privacy policy](https://www.anthropic.com/legal/privacy)).
Phone Pilot has no control over that part.

**On-phone agent (optional).** If you enter your own Claude API key in the app and start a task there, the app
sends the task, the screen contents and screenshots it reads to the Claude API (`api.anthropic.com`) using your
key, under your agreement with Anthropic.

## What is stored

On the phone (app-private storage, removed when you uninstall):
- settings: pairing code, bridge token, relay server, and, if you use the on-phone agent, your API key, model and
  last task;
- scripts you or your agent save;
- app builds you send to the phone (deleted after a successful install, otherwise within a day) and the latest
  downloaded Phone Pilot update (older ones are deleted);
- an activity log of the last 400 lines, kept in memory only and cleared when the app stops. It records what ran (tool names and the names of their inputs, never typed text or other values; task, reply, result and question text appears only as a length) and is copied to Android's system log (logcat) only in a debuggable build, never in the release app;
- the last 50 actions, in memory only, for the status strip and the Activity list on the main screen. These say what was done in plain words, including the first 24 characters of text the agent typed, tapped or waited for.

On your computer, `phonectl` and the MCP server save screenshots and test-script results where you ask them to (by
default the system temp folder). Nothing is sent to the maintainer.

## Updates and downloads

- **Update check:** when you open the app (unless you turn auto-update off), it asks GitHub for the latest release
  and, if there is a newer one, downloads it from GitHub. This is a normal HTTPS request to github.com. GitHub sees
  your IP address and the request
  ([GitHub privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement)).
  The app checks the download's package name and version before offering it, Android installs it only if it is
  signed with the same key as the installed app, and you confirm the install.
- **Installing your builds:** if your agent asks the phone to install an app from a link, the phone downloads it
  from that link.

## Other people's information

Your screen can show other people's messages, contacts or data. When you connect an agent, it can see whatever is on
screen in the apps you have allowed. You are responsible for what you let it see. The skill tells agents never to enter passwords or PINs, sign
in, send messages or make purchases, and to hand control back to you for anything sensitive. Keep only the app
you are testing switched on in Permissions; the app guard (`PHONE_APP`) can narrow that further for one session.

## Children

Phone Pilot is a developer tool and is not intended for anyone under 18.

## Your choices

- Turn the accessibility service off, or press Stop, at any time.
- Use the Wi-Fi bridge instead of a relay, or run your own relay (`relay-worker/` or your own ntfy server).
- Pairing codes expire after 24 hours; **Forget this computer** in the app cuts off any agent that has the current one.
- Switch apps, actions, installing, websites and notifications on or off in **Permissions**.
- Turn off automatic update checks in the app.
- Uninstall the app to delete everything it stored.

## Changes and contact

Changes to this policy are made in this file, and its history is public on GitHub. Questions: open an
[issue](https://github.com/pncodes10/Phone-pilot/issues). For security or private concerns, use
[private reporting](https://github.com/pncodes10/Phone-pilot/security/advisories/new) (see `SECURITY.md`).
