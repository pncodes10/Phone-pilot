# phone-pilot-mcp

Let an AI agent (Claude Code, Claude Desktop, Cursor, VS Code or any other MCP client) drive an Android phone to open, tap
through and test the apps you build. No USB cable, ADB or root: the phone runs the
[Phone Pilot](https://github.com/pncodes10/Phone-pilot) app, and this package connects to it.

<!-- mcp-name: io.github.pncodes10/phone-pilot -->

## Set up

1. Install the [newest `PhonePilot.apk`](https://github.com/pncodes10/Phone-pilot/releases/latest/download/PhonePilot.apk)
   on the phone, open it, and turn on its accessibility service.
2. Either turn on **AI agent** (relay mode, works from anywhere) and tap **Share** to get the pairing code
   (`phonepilot:cf:https://...#KEY`; needs `pip install "phone-pilot-mcp[relay]"`), or turn on **Computer** (the Wi-Fi
   bridge) and copy the address it shows (`bridge:http://192.168.1.23:8765#TOKEN`).
3. Add the server to your MCP client:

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
like a password: anyone with it can control the phone while the bridge is on.

## What the agent gets

Every tool the phone offers (read the screen as a numbered list, tap by text or number, type, swipe,
wait for text, scroll to an item, read long text, screenshots, launch apps, install builds, ask you for
help with a ringing card, run several steps in one `batch`), plus:

- `set_pairing`: switch to a new address without restarting
- `run_script`: run a replayable YAML test script and get a PASS/FAIL table with timings
- `install_apk` with a file on your computer: it is sent to the phone first

Optional settings: `PHONE_APP=com.example.app` (the phone refuses taps while another app is in front),
`PHONE_TIMEOUT` (seconds per call, default 90), `PHONE_PAUSE_WAIT` (how long to wait while you have paused
Phone Pilot, default 600). Relay mode (`phonepilot:...` codes) needs the `relay` extra: `uvx --from "phone-pilot-mcp[relay]" phone-pilot-mcp`.

The package also installs `phonectl`, the same tools as a command line:
`phonectl tap_text Edit + type_text x + tap_text Save` or `phonectl run test.yaml`.
