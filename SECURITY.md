# Security policy

Phone Pilot lets an AI agent read the screen of an Android phone and act on it, so security reports are very
welcome and are handled first.

How Phone Pilot protects users (permissions enforced on the phone, always-blocked areas, expiring encrypted
pairing) is described in the [security model](docs/security.md).

## Reporting a vulnerability

Please report privately through GitHub:
**[Report a vulnerability](https://github.com/pncodes10/Phone-pilot/security/advisories/new)**
(Security tab → "Report a vulnerability").

Please don't open a public issue, pull request or discussion for a security problem. Include what you found, the
version (the app version shown in the app, or the plugin/package version), steps to reproduce, and what an
attacker could do with it.

What to expect:
- A first reply within **7 days**.
- A fix or a plan within 30 days for confirmed issues, sooner for serious ones.
- Credit in the release notes and the advisory, if you want it.

## In scope

- **Android app** (`android-app/`): the accessibility service, the Wi-Fi bridge (signed requests, replay protection, source-address limits), relay mode, pairing and its expiry,
  Permissions (apps, actions, installing, websites, notifications, always-blocked areas, biometric confirmation), app guard,
  the in-app updater, saved scripts.
- **Relay** (`relay-worker/`): the Cloudflare Worker that forwards encrypted messages between the agent and the phone.
- **Build and release** (`.github/workflows/`): actions are pinned to commit SHAs (checked in CI); ordinary builds are signed with a separate non-release key and a read-only token; the release key lives in a protected `release` GitHub Environment used only by the manual release job on main.
- **MCP server and CLI** (`phone_app_mcp.py`, `phonectl.py`): pairing, encryption, tool handling, test scripts.
- **Plugin and skill** (`.claude-plugin/`, `skills/`): anything that could make the agent act outside what the user
  asked, such as instructions that bypass the safety limits.

Examples of what we want to hear about: commands reaching the phone without the pairing code, reading relay
traffic, bypassing Permissions (acting in an app or website that is off, changing them without the user's confirmation, reaching an always-blocked area), using an expired pairing code, bypassing the app guard or the Stop button, the updater installing something not built from this repo.

## Out of scope

- Problems that need someone who already has the pairing code, physical access to the unlocked phone, or control
  of the computer running the MCP server.
- Denial of service against the shared relay by flooding (it is rate-limited per room; report bypasses of that).
- Bugs in Android, Cloudflare, Claude or other third-party software (report those to their owners).

## Supported versions

Only the latest release of the app and the latest plugin/package version get security fixes.
