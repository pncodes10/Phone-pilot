# phone-pilot-mcp

Let an AI agent (Claude Code, Claude Desktop, Cursor, VS Code or any other MCP client) drive an Android phone to open, tap
through and test the apps you build. No USB cable, ADB or root: the phone runs the
[Phone Pilot](https://github.com/pncodes10/Phone-pilot) app, and this package connects to it.

<!-- mcp-name: io.github.pncodes10/phone-pilot -->

## Set up

1. Install the [newest `PhonePilot.apk`](https://github.com/pncodes10/Phone-pilot/releases/latest/download/PhonePilot.apk)
   on the phone, open it, and turn on its accessibility service. This package (0.21.0 or newer) needs app 0.27 or newer.
   Coming from app 0.26 or older? Uninstall it first: 0.27 has a new signing key and can't install over it (needed once).
2. Either turn on **AI agent** (relay mode, works from anywhere) and tap **Share** to get the pairing code
   (`phonepilot:cf:https://...#KEY`), or turn on **Computer** (the Wi-Fi
   bridge) and copy the address it shows (`bridge:http://192.168.1.23:8765#TOKEN`).
3. In Phone Pilot, open **Permissions**, switch on the app(s) you're testing (every app starts off) and tap **Save**.
4. Add the server to your MCP client:

```bash
claude mcp add phone -e PHONE_PAIRING="bridge:http://192.168.1.23:8765#TOKEN" -- uvx phone-pilot-mcp
```

or in a JSON config (Claude Desktop, Cursor, VS Code):

```json
{ "mcpServers": { "phone": {
    "command": "uvx", "args": ["phone-pilot-mcp"],
    "env": { "PHONE_PAIRING": "bridge:http://192.168.1.23:8765#TOKEN" } } } }
```

`PHONE_PAIRING` can be left out: the agent then asks you for it and calls `set_pairing`. Treat the token
like a password: anyone with it can control the phone, within its Permissions, while the bridge is on. Codes
expire after 24 hours.

## What the agent gets

Every tool the phone offers (read the screen as a numbered list, tap by text or number, type, swipe,
wait for text, scroll to an item, read long text, screenshots, launch apps, install builds, ask you for
help with a ringing card, run several steps in one `batch`), plus:

- `set_pairing`: switch to a new address without restarting
- `run_script`: run a replayable YAML test script and get a PASS/FAIL table with timings
- `install_apk` with a file on your computer: it is sent to the phone first

Optional settings: `PHONE_APP=com.example.app` (the phone refuses taps while another app is in front),
`PHONE_TIMEOUT` (seconds per call, default 90), `PHONE_PAUSE_WAIT` (how long to wait while you have paused
Phone Pilot, default 600). Relay encryption is built in; the optional `relay` extra only adds the faster `cryptography` package.

## Security

Phone Pilot is for testing and debugging your own apps, with access you control on the phone. Every app and website
starts blocked until you allow it there (confirmed with your fingerprint or screen lock). Installing apps and the
notification shade are off by default. Passwords, Android Settings and uninstalling are always blocked, and pairing
codes expire after 24 hours. A blocked call does nothing and returns a message saying what to ask the user. Full
model: [security model](https://github.com/pncodes10/Phone-pilot/blob/main/docs/security.md).

The package also installs `phonectl`, the same tools as a command line:
`phonectl tap_text Edit + type_text x + tap_text Save` or `phonectl run test.yaml`.
