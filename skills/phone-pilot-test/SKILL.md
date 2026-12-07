---
name: "phone-pilot-test"
description: "Drive the user's Android phone through the Phone Pilot app (shared Cloudflare relay, Wi-Fi bridge + tunnel, or MCP server) to open, tap through, time and test apps being built, run replayable YAML test scripts and saved scripts, install builds and read app logs."
---

# Testing apps on the phone with Phone Pilot

Phone Pilot is an Accessibility Service app on the user's Android phone. In **relay mode** (the default) it polls the shared Phone Pilot relay, a Cloudflare Worker at `https://phonepilot-relay.ppilot-2702dc.workers.dev`; every command is end-to-end encrypted with the pairing code. The other way in is the Wi-Fi bridge (port 8765, Bearer token), on the same Wi-Fi or from anywhere through a Cloudflare quick tunnel running in Termux. You control the phone with `phonectl`, about 0.6-2 s per round trip; join several commands with `+` to send them in one round trip (section 3).

Source: https://github.com/pncodes10/Phone-pilot. The newest app is always at https://github.com/pncodes10/Phone-pilot/releases/latest/download/PhonePilot.apk (built and signed by the repo's "Build APK" workflow; releases install over each other). This skill is written for **Phone Pilot 0.14+**; with an older app newer tools answer "Unknown tool": ask the user to install the current app from that link.

**Getting `phonectl`:** `pip install phone-pilot-mcp` installs it as a command. Without that, use `phonectl.py` from a checkout of the repo (`git clone https://github.com/pncodes10/Phone-pilot`, or find an existing one with `ls -d /home/user/*/phonectl.py /home/user/*/*/phonectl.py`) and set `C="timeout 100 python3 /path/to/phonectl.py"` instead of `C="timeout 100 phonectl"` below.

**If you already have phone tools** (from the Phone Pilot MCP server, e.g. `get_screen`, `tap_text`, `batch`, `set_pairing`), call them directly instead of `phonectl`: same names and arguments, `batch` takes `steps=[{"name":"tap_text","input":{"text":"Save"}}, ...]`, and `set_pairing` takes the pairing code or bridge address the user gives you. Everything below applies the same way.

**Save what you may need again.** Whenever there is any possibility that you (or another agent) will need the same steps again (the task will be repeated, you'll check the same screen after each build, the user may ask for it again), group the commands into a script and save it on the phone: once a chain works, send the same chain again with `--save-as NAME --description "..."` added (that saves it instead of running it), and from then on use `$C run_script NAME` (one call) instead of sending the steps again. Start with `$C list_scripts`, because a script for the flow may already exist. **If a saved script fails**, don't just finish the task by hand: fix the failing step, check the fixed chain once, and save it again under the same name, so the next run (yours or another agent's) works. Details in section 3b.

## 0. Tell the user the process first

Before you start (and whenever you don't yet have a working pairing code), tell the user these steps in plain words, as a short numbered list:

1. On the phone, open Phone Pilot, tap **Start relay mode**, then **Share pairing code** (or **Copy pairing code**) and send it here. It starts with `phonepilot:cf:https://`. The code stays the same between sessions unless they tap "New pairing code".
2. **Follow the chat from another device (laptop or tablet), not the phone.** Leave the phone unlocked, on the app being tested, and untouched while it works. Opening the Claude app on the phone moves the foreground app under the agent, and its taps land in the chat instead. The strip at the top left of the phone shows what the agent is doing, and when it needs you, the phone rings like an alarm and shows an orange "Claude needs you" card: do what it says, then tap **Done**.

Then wait for the pairing code before sending any command. If the user already gave it in this conversation, skip straight to connecting. If they give a tunnel address and token instead (`https://<words>.trycloudflare.com` + hex token), use the bridge form below.

## 1. Get connected

1. Never save the pairing code or a token to memory or commit them.
2. On the phone the user must have Phone Pilot's accessibility service on and relay mode started (or, for the bridge, **Start Wi-Fi bridge** and `cloudflared` running in Termux).
3. The cloud environment must allow the relay's host, `phonepilot-relay.ppilot-2702dc.workers.dev` (or `*.workers.dev`), under Allowed domains; for the bridge, `*.trycloudflare.com`. A proxy `403` on CONNECT, or "Could not reach the relay", means it doesn't; send the user to the environment settings.
4. Set the pairing once and test it:

```bash
export PHONE_PAIRING="phonepilot:cf:https://phonepilot-relay.ppilot-2702dc.workers.dev#HEXKEY"   # relay (as the app shows it)
# or: export PHONE_PAIRING="bridge:https://ADDRESS.trycloudflare.com#TOKEN"                     # Wi-Fi bridge + tunnel
C="timeout 70 phonectl"                        # or: timeout 70 python3 /path/to/phonectl.py
$C get_screen --timeout 60
```

With `PHONE_PAIRING` set, the pairing argument can be left out. Needs Python 3.9+ and, for relay mode, `pip install cryptography`.

Error meanings (relay): `503 phone not connected` = relay mode is off, or the phone is offline or asleep; `429 relay busy` = more than 120 commands in a minute, wait 30 s; `504` = the phone didn't answer in time. (Bridge: `401` = wrong/changed token; `502 Bad Gateway` = tunnel up but the bridge is off or busy, wait 5-10 s and retry, then ask the user to restart the bridge.) A response starting `[The phone's screen is off.]` or `[The phone is on the lock screen.]` = ask the user to unlock; you cannot unlock it.

### Quick start (copy this)

```bash
export PHONE_PAIRING="phonepilot:cf:https://phonepilot-relay.ppilot-2702dc.workers.dev#HEXKEY"
export PHONE_APP="com.example.notes"          # guard: taps refuse when another app is in front
C="timeout 100 phonectl"
$C status "Notes: add a note"                 # task line on the phone
$C launch_app com.example.notes               # returns the screen, numbered
# one round trip for the whole sequence: join commands with a lone +
$C tap_text "New note" + type_text text="Shopping" into=Title + tap_text Save + wait_for text="Shopping" timeout=5
$C ask_user "Please sign in, then tap Done" wait=80   # ring the person when blocked
$C list_scripts                               # flows saved on the phone earlier (section 3b)
```

## 2. Reading the screen

`get_screen` returns a short numbered list, one item per line:

```
Screen #12  app=com.example.notes  size=1080x2400
Keyboard open from y=1332 (type_text doesn't need it; press back to hide it)
[5] Button "Save" (id=save_btn) @540,1820 [click]
[6] EditText "" hint="Title" (id=title) @540,1521 [click,long,edit,focused]
```

- The header's `app=` is the foreground app. **Check it before acting**; if it is not the app under test (e.g. `com.anthropic.claude`), stop and tell the user (section 7). `PHONE_APP` makes the phone refuse actions in the wrong app for you.
- Coordinates (`@x,y`) are real screen pixels; use them directly with `tap`.
- Hidden, tiny, off-screen and empty layout items, the status and navigation bars, and the keyboard's keys are left out. A clickable row is named after the text inside it.
- Text is cut at 80 characters. Use `get_text` (section 3) for the full text, e.g. logs.
- `get_screen full=true` gives the old detailed listing (bounds, package, every element) for debugging.
- If the app shows fewer than 2 readable items (games, canvases, a screen still loading), a **labelled screenshot** is attached with numbered boxes and a 6-column grid of numbered cells; `tap_id` on a cell taps its centre. Add `labels=false` to any call to turn this off (do this in scripted loops: screenshots cost about 1 s). `get_screen labels=true` forces it.

## 3. Commands

Arguments are `key=value` pairs or JSON; a bare value fills the main parameter.

| Command | Does |
|---|---|
| `get_screen` | Numbered screen list (above) |
| `tap_id 5` | Tap item 5 of the latest screen. **Refuses** (nothing tapped, new screen returned) if the item moved or changed since it was numbered. |
| `tap_text "Save"` / `tap_text text=Save exact=true` / `tap_text res_id=save_btn` | Tap the best visible match: exact text first, then clickable. Matches text, description and hint, **in every window, including other apps and the nav bar** (e.g. `"Back"` exact matches the system Back key). Waits up to 2 s for it to appear (`wait=5` for slow screens, `wait=0` not at all). |
| `type_text text="Box A" into=Title` / `res_id=title` / `id=6` | Type into the field with that hint or label (or resource id, or item number); replaces its text (`append=true` keeps it, `submit=true` presses Enter). `into`/`res_id` wait up to 2 s for the field. Without any of them, types into the focused field. |
| `wait_for text="Saved" timeout=5` | Poll every 300 ms until the text is on screen; an error on timeout. Reports how long it took. |
| `wait_for text="Run" exact=true enabled=true timeout=60` | Wait **on the phone** for a button to come back after the app's work (no polling over the connection). `enabled=false` waits for it to grey out. |
| `wait_gone text="Loading" timeout=10` | Same as `wait_for`, until the text disappears. |
| `scroll_to text="Result log"` | Swipe until the item is on screen (`direction=up`, `max=10`), stopping at the end of the list. One call instead of scroll-and-look loops. |
| `get_text 4` / `get_text text="Compress 2026"` | **Full, uncut** text of one item (up to 200,000 chars). The first line of the output is a `<n> characters:` header: save with `$C get_text ... \| tail -n +2 > log.txt`. Only finds items currently on screen: scroll to them first. |
| `scroll down` | Swipes inside the app's largest scrollable area, above the keyboard. |
| `tap 540 1820`, `long_press 540 1820`, `swipe 100 1800 100 600` | Gestures in real pixels |
| `press_button back` (home, recents, notifications) | System buttons |
| `launch_app com.example.notes` / `launch_app Settings` | Open an app; waits until it is in front |
| `screenshot` (then Read the jpg whose path it prints; `--out file.jpg` to choose where) | Visual check. Without `--out` it goes to `phonepilot-screenshot.jpg` in the system temp folder, never into the project. `labels=true` draws the numbered boxes. Multiply image coords by the printed factor for taps. |
| `ask_user "Please pick a photo in the picker" wait=60` | **Ask the person for help** (pick a file, unlock, sign in, confirm by eye). Rings like an alarm until Done (alarm tone and vibration, even on silent; at most `ring=30` s). `alert=sound` (one notification sound), `alert=vibrate` or `alert=none` are quieter: use them for low-priority notes. It shows an orange card with **Done** and a notification with **Done** (works on the lock screen and in system screens). `wait=N` (max 80) blocks until Done; `ask_user wait=60` keeps waiting; `ask_user clear=true` withdraws it. |
| `status "Login test 3/8"` | Task line shown on the phone above the current action. Set it at the start of each test; `status ""` clears it at the end. Add `steps='["Open the app","Log in"]'` to show your planned steps under "Up next" (`steps='[]'` clears them). |
| `in_app=com.example.notes` on any tap/type/gesture, or `export PHONE_APP=...` once | **Guard**: the action is refused (nothing done, new screen returned) when another app is in front. Comma-separate extra packages: **include the file picker (`com.google.android.documentsui`) whenever the task opens it**, or the guard refuses the steps around it, e.g. `PHONE_APP=com.example.notes,com.google.android.documentsui`. |
| `list_apps "storage"` | Find an app's package from its name: prints `Storage Planner  (com.example.storage)`, one app per line. `launch_app` also takes the plain name. |
| `install_apk app-debug.apk` / `install_apk build.zip` / `install_apk https://.../app.apk` | **Install a build** (Phone Pilot 0.11+). A local file is sent over the bridge first (up to 500 MB; about 100 MB through a quick tunnel); a link is downloaded by the phone. A `.zip` is opened and the APK inside installed (base + split APKs together); `apk=release` picks one when it holds several. It errors with `No APK file found` and the zip's contents when there is none. Phone Pilot taps Install in Android's dialog itself and prints `Installed <package> <version>` or `Updated <old> -> <new>`. `phonectl` keeps waiting through long downloads. |
| `open_url`, `wait seconds=1` | Misc. Prefer `wait_for` over fixed `wait`. |
| `tap_text Edit + type_text x + tap_text Save` | **Batch**: any commands joined with a lone `+` run on the phone in one round trip and return one screen at the end, with each step's result and time (section "Batch by default"). JSON form: `batch '[["tap_id",{"id":5}],["type_text",{"text":"hi"}]]'` |
| `run_script open-editor` / `list_scripts` / `--save-as NAME` | **Saved scripts** on the phone: run a saved flow by name in one call (section 3b). |

**The phone shows what you are doing.** Every command updates a small strip at the top left of the phone ("Claude: Tapping \"Save\"…", then ✓ or ✗) with Pause and Stop buttons. Tapping it expands a panel with the last 5 actions, the current one and what is next. Your taps pass through it, it hides itself on system screens (file picker, permission and install dialogs) and after 60 s without commands, and `get_screen` never lists it. Stop ends relay mode (and the bridge): if commands suddenly answer `503 phone not connected` (or fail to connect), the user may have pressed it; ask them to tap **Start relay mode** again (the pairing code stays the same).

**Paused by the user.** If a command answers `Paused by the user on the phone`, nothing was done: the user pressed Pause. Wait about 30 s and send the same command again; keep going once it runs. Don't ask them to resume and don't treat it as a failure. `phonectl run` waits for Resume by itself.

**Show your plan.** Before a multi-step check, `$C status "Login test" steps='["Open the app","Log in","Check the home screen"]'` lists the steps under "Up next" in the expanded strip, so the user can see what's coming and pause before a step. `phonectl run` does this for scripts.

**Every action returns the new screen** after it settles, as `ok: <message>` (or `error: ...`), a blank line, `screen:`, then the screen list. So you rarely need a separate `get_screen`. Add `observe=false` to get only the first line (faster when you don't need the screen, e.g. inside loops).

### Batch by default

Every round trip costs tunnel time and, worse, one of your turns: reading the result and deciding the next tap. So **send what you already know in one batch**, and only come back to read the screen where you genuinely need to decide something.

```bash
$C tap_text Settings + tap_text "Dark mode" + press_button back + wait_for text="Home" timeout=5
```

- **Plan the sequence from the screen you have.** After reading a screen, write out every step you can already predict (open a menu, fill a form, save, check the result) and send them as one `+` chain, usually 2-6 steps. One reply tells you whether all of it worked.
- **End the batch with a check**: `wait_for text=... timeout=5` (or `wait_gone`) as the last step proves the sequence landed, so you don't need a separate look.
- **It stops at the first error** and tells you which step failed (`3. tap_text: FAILED: ...`), with the screen at that point. Fix that one step and send the rest again; nothing after it ran.
- **Don't add waits between steps.** Tap and type steps already wait up to 2 s for their target while the next screen loads. Add `wait=6` to a step only after a slow load (network, big list).
- **A popup that may or may not show:** make its step optional, e.g. `+ tap_text "Not now" optional=true +`. If it isn't there the step is skipped (`skipped (optional)`) and the batch carries on.
- **Popups that can show up anywhere** ("Rate this app", "What's new", tooltips): `--dismiss "Not now,Skip,Got it"` closes any of them before each step. It only taps those exact labels and refuses ones that allow, pay, install, delete, send, accept or sign in; handle those yourself or `ask_user`.
- **A screen that changes the plan:** `+ stop_if text="Sign in" +` ends the batch there, as a success, when that text is on screen (e.g. the app logged out). Read the screen and decide.
- **Checklists:** `--keep-going` runs every step even after a failure and lists all failures, e.g. "check these 6 labels exist" (`wait_for` steps).
- Each step reports its time (`[840 ms]`), so timing runs can be batched too.
- **Inside a batch, target by text** (`tap_text`, `type_text ... into=`, `wait_for`). Screens change between steps, so `tap_id` numbers are only safe for the first step(s), before anything navigates. If a step's target only becomes known after seeing the next screen, end the batch there.
- `observe=false` on the last step skips the closing screen (you get one line per step).
- **Keep the waits short**: the whole batch must finish in about 80 s, the tunnel's limit. Put long waits (`install_apk`, `wait_for ... timeout=60`) in their own call.
- **Only break the batch** when the next step depends on what appears (a result you must read, an unknown list, a choice). That is where you think; everything else goes in one go.
- Add `status "Task" steps='[...]'` first for longer flows, so the user sees what's coming.

### 3b. Saved scripts: save any flow you'll repeat

The phone can keep named scripts (lists of steps) and run one by name in a single call. The steps run on the phone, so a saved flow costs one short command instead of re-sending (and re-thinking) every step.

**Save one on your own initiative, without being asked, whenever you will do the same steps again.** The usual case: you are developing a feature and after every build you open the app and tap through to the screen you're working on (open the app, tap the tab, open the item, go to the editor). Do it by hand once; as soon as it works, save it; from then on each check starts with `run_script NAME`. Also save login-free setup flows, "reset to a known screen" flows and the checks you repeat every round. Don't save one-off exploration.

```bash
$C list_scripts                               # at the start: maybe the flow is already saved
# The chain you just ran successfully, saved under a name instead of run (add --save-as to the same line):
$C launch_app com.example.notes + tap_text Notes + tap_text "Shopping" + tap_text Edit + wait_for text="Title" \
   --save-as open-editor --description "Notes: opens the Shopping note in the editor" --dismiss "Not now,Got it"
$C run_script open-editor                     # every later round: one call, then test the new feature
```

- **Make it robust before saving**: target by text, add `optional=true` to popups that may not show, `--dismiss` for random popups, and end with a `wait_for` that proves you arrived. A flaky script wastes every later round.
- **Variables:** write `${name}` in any value and pass values when running: save `type_text text="${title}" into=Title + tap_text Save`, then `$C run_script add-note vars='{"title":"Shopping"}'`. `list_scripts` shows which vars a script needs.
- **Names and descriptions**: a short name (`open-editor`, `login-test-user`, `reset-cart`) and a description that says what it does and **where it ends**, so the next agent can pick it from `list_scripts`. `list_scripts steps=true` shows the steps.
- **When the app changes** and a script fails at a step (it says which one), fix that step and save it again under the same name (saving replaces it). `delete_script NAME` removes one.
- `run_script` answers with every step's result and time, then the screen. Long scripts keep running on the phone: `phonectl` (and the MCP server) wait for them; with raw calls, `run_script check=true` gets the result. While a script runs, other actions are refused; screen reads still work.
- A YAML test (section 4) can go on the phone too: `phonectl save test.yaml` (name = file name; `--name` to change), then `run_script test`.
- With MCP tools, the same: `save_script {name, description, steps:[{"name":...,"input":{...}}], dismiss}` and `run_script {name, vars}`.

### Go fast

Each `phonectl` call costs about 0.6-1 s of connection time (relay or tunnel), plus the time the screen takes to settle. Most of a run is spent on calls you didn't need:
- **Batch** (above) instead of one call per command.
- **Read the returned screen.** Every action already returns it; don't follow an action with `get_screen`.
- **Tap by text** (`tap_text Save`) when you know the label: no need to read the screen first. Use `tap_id` for items without a unique label.
- **Let the phone wait.** `wait_for ... enabled=true`, `wait_gone` and `scroll_to` loop on the phone, every 300 ms, in one call. A Bash loop of `get_screen` calls costs a second per check.
- **`observe=false labels=false`** for steps whose screen you don't need (fixed navigation you have done before, timing runs).
- **Write a test script** (section 4) for anything you'll run twice. It runs with no thinking between steps.
- **Ask early.** If a step needs the person (picker, sign-in, unlock), `ask_user` at once instead of trying taps that can't work.

### How text matching works

`tap_text`, `wait_for`, `wait_gone`, `scroll_to` and `get_text text=` all match the same way: **case-insensitive "contains"** against an item's text, its description, and (for fields) its hint. So a short word can hit the wrong item: `scroll_to text="Compress"` also matches a button whose description says "compress", and returns at once. Use the full visible label, add `exact=true` (all five commands take it), or match `res_id=` instead.

### Numbers are only valid for the screen that gave them out

- Any screen read renumbers: every action's returned screen, `get_screen`, and `get_screen full=true` (whose numbers differ from the short list). Always take numbers from the **latest** output.
- If `tap_id` says "The screen has changed since screen #N was read", that is the safety check working: read the numbers from the screen it returned and try again. Don't fall back to raw coordinates.
- When a page can scroll between your read and your tap, prefer `tap_text` for named buttons.

## 4. Replayable test scripts

`phonectl run test.yaml` runs a YAML step file with no Claude involvement and prints PASS/FAIL with the time for each step. It stops at the first failure (`--keep-going` to continue), saves the failing step's screenshot and screen text next to the script (`--out-dir` to change), and exits 1 on failure.

```yaml
app: com.example.notes
timeout: 4          # seconds each assert_visible / assert_gone may wait (default 3)
steps:
  - launch
  - wait_gone: "Loading"
  - tap: "New note"
  - type: {text: "Shopping", into: "Title"}
  - back                         # hide the keyboard before tapping things under it
  - tap: "Save"
  - assert_visible: "Shopping"
```

Steps: `launch`, `tap: "text"` / `tap: {text, id, exact}` / `tap: [x, y]`, `tap_id: 5`, `type: "text"` / `type: {text, into, submit}`, `assert_visible`, `assert_gone`, `wait_for`, `wait_gone`, `back`, `home`, `press: back`, `scroll: down`, `swipe: [x1, y1, x2, y2]`, `long_press: [x, y]`, `wait: 1.5`, `open_url`, `screenshot`, `install: path-or-url`, `stop_if: "Sign in"` (ends the run there, as a pass). Any tap or type step takes `optional: true` (`tap: {text: "Not now", optional: true}`: skipped if it fails). Top-level `dismiss: ["Not now", "Got it"]` closes those popups before every step; `keep_going: true` is the same as `--keep-going`.

Write a script whenever a flow will be repeated (regression checks, before/after comparisons). Use plain commands for exploring a new screen. A YAML file lives on your side and leaves a record in the repo; `phonectl save test.yaml` also puts it on the phone, so any later agent can `run_script test` without the file.

## 5. Timing and performance checks

When asked to time steps:
- Wrap each call and log elapsed wall time, e.g.
  `t(){ l=$1; shift; s=$(date +%s%3N); $C "$@" > /tmp/last.txt; echo "$l: $(( $(date +%s%3N)-s )) ms"; cat /tmp/last.txt; }`
- Use `observe=false` / `labels=false` for steps whose screen you don't need, so you time the app, not screenshots.
- For long work in the app (a button greys out while it runs), tap it with `observe=false`, then time one `wait_for text=<button> exact=true enabled=true timeout=60 observe=false` call: it returns as soon as the button is back. Also quote the app's own reported duration if its log has one.
- Report a table: step, time, result. Say which part is the app and which is the connection and settle overhead (each Phone Pilot call costs about 0.6-1 s through the relay).
- For reference: a three-screen flow with checks took 6.3 s and 5 calls the new way (actions return the screen, `wait_for`), against 14.5 s and 10 calls with fixed waits and a full `get_screen` after each action.

## 6. Worked scenarios

### Scenario A: check a new build of an app, then leave a regression script

The user: "I installed the new Notes build. Check that adding a note works, and keep a test I can rerun."

```bash
export PHONE_PAIRING="phonepilot:cf:https://phonepilot-relay.ppilot-2702dc.workers.dev#HEXKEY" PHONE_APP=com.example.notes
C="timeout 100 phonectl"

# 1. Explore: everything you can predict goes in one batch.
$C status "Notes: add-a-note check" + launch_app com.example.notes + tap_text "New note" | head -30
```

Read the screen that came back, pick the title field's number, then finish in one more batch:

```bash
$C type_text text="Shopping" id=6 + press_button back + tap_text Save + wait_for text="Shopping" timeout=5 | head -30
```

```bash
# 2. Turn what worked into a script, and run it to prove it passes.
cat > notes-add.yaml <<'YAML'
app: com.example.notes
steps:
  - launch
  - tap: "New note"
  - type: {text: "Shopping", into: "Title"}
  - back
  - tap: "Save"
  - assert_visible: "Shopping"
YAML
phonectl run notes-add.yaml
$C status ""
```

Report: the PASS/FAIL table and the time for each step, what you saw, and the script's path, so the user can rerun it with `phonectl run notes-add.yaml`.

### Scenario B: run a long in-app job that needs a file, time it, and collect the log

The user: "Run the compress test on a camera photo, time each step, and send me the log."

```bash
export PHONE_PAIRING=... PHONE_APP=com.example.app,com.google.android.documentsui
C="timeout 100 phonectl"
t(){ l=$1; shift; s=$(date +%s%3N); $C "$@" > /tmp/last.txt; echo "$l: $(( $(date +%s%3N)-s )) ms"; }

# Batch what doesn't need its own time; time the steps the user asked about separately.
t "open picker"   status "Compress test" + launch_app com.example.app + tap_text "Algorithm Lab" + tap_text "Pick pictures"
```

The system file picker ignores automated taps, so ring the person and wait:

```bash
t "user picks"    ask_user "Please tap one camera photo in the picker (or the file you want tested), then tap Done" wait=80
t "check"         get_screen labels=false; grep "1 of 1" /tmp/last.txt     # which file was picked?
t "start"         scroll_to text="Compress (test copy)" + tap_text "Compress (test copy)" exact=true observe=false
t "job runs"      wait_for text="Compress (test copy)" exact=true enabled=true timeout=60 observe=false
t "find log"      scroll_to text="Compress 2026" observe=false
$C get_text text="Compress 2026" | tail -n +2 > compress-log.txt   # full text; drop the "<n> characters:" header
$C status ""
```

Report: a table of step times (say which part was the app's own work: the job's time also appears in its log), the result lines from the log, the log file, and anything odd (e.g. the app picked a different file than expected).

### Scenario C: developing a feature, checking it after every build

The user: "I'm adding a word count under the note editor. After each change, install the build and check it."

First round: get to the screen once, then save the way there.

```bash
export PHONE_PAIRING=... PHONE_APP=com.example.notes
C="timeout 100 phonectl"
$C list_scripts notes                                    # anything saved for this app already?
$C install_apk app/build/outputs/apk/debug/app-debug.apk
$C launch_app com.example.notes + tap_text "Shopping" + tap_text Edit | head -30
# It worked: save exactly that path, made robust, so later rounds skip the navigation.
$C launch_app com.example.notes + tap_text "What's new" optional=true + tap_text "Shopping" + tap_text Edit \
   + wait_for text="Title" --save-as notes-open-editor --description "Notes: opens the Shopping note in the editor"
```

Every later round needs no navigation thinking (`run_script` is its own call; it can't be part of a `+` chain):

```bash
$C install_apk app/build/outputs/apk/debug/app-debug.apk
$C run_script notes-open-editor observe=false
$C type_text text="one two three" into=Body + wait_for text="3 words" timeout=3 | head -30
```

If `run_script` fails at a step after a UI change (e.g. "Edit" became a pencil icon), fix that step, check it once by hand, and save the script again under the same name. Report: what you checked each round and the script name, so the user (or the next agent) can reuse it.

## 7. Known pitfalls

- **The user watching on the phone.** If `app=` shows `com.anthropic.claude` (or anything other than the app under test and its pickers), stop immediately. Don't tap: `tap_text` searches every window and can hit buttons in the user's chat. Tell the user what happened and ask them to watch from another device. To get their attention on the phone instead, use `ask_user` (it notifies over any app).
- **Long-running work in an app.** Buttons often show `disabled` while it runs: `wait_for text=<button> exact=true enabled=true timeout=60`. Results shown in one long text block need `scroll_to`, then `get_text`.
- **Samsung DeX or a second screen.** If the phone shows a black touchpad (items with ids like `touchpad_close_image_button`) or `app=` is empty after launching, the app opened on the other display. Don't tap the touchpad's close button: `ask_user` the person to end DeX and open the app on the phone. Right after switching, a screen read can come back empty once; read it again.
- **Leftover keyboard.** A field focused in an earlier run keeps the keyboard open, which hides buttons near the bottom (the header shows `Keyboard open from y=...`). `press_button back` hides it. `press_button back` on an app's root screen exits the app.
- **The relaunch resets the app.** `launch_app` can bring an app back on its main screen, losing in-app state such as a log on screen. Read logs with `get_text` before switching away.
- **System file picker (`com.google.android.documentsui`).** It ignores automated taps and accessibility clicks on files (seen on Android 11-15 by other automation tools too; Edge panels off didn't help). Opening it from the app (e.g. tapping **Pick pictures**) is fine; it is taps on files *inside* the picker that are ignored, and they can stall for about 15 s and cause a timeout (a `504` on the relay, a `502` on the bridge). Its search and toolbar work. Ask for it with `ask_user "Please pick <file> in the picker, then tap Done" wait=80`. If the task needs a particular kind of file, name it in the message (e.g. "a plain photo, not a Motion Photo", or the file name the user gave you) (the notification's Done works there; the card is hidden on that screen), then check the app's screen and continue.
- `type_text` with `submit=true` (IME Enter) can hang about 30 s in some fields (seen in the file picker search). Type without submit, then tap the result or the app's button.
- **Needing the user.** Whenever you are blocked on something only the person can do (lock screen, sign-in, a picker, a permission prompt, a physical check), use `ask_user` with one short, specific instruction instead of only writing in chat: they may not be looking at the chat. Keep waiting with `ask_user wait=...` calls; after about 5 minutes without Done, stop and report.
- Never type passwords, PINs, or sign in to accounts for the user; never send messages or make purchases.
- **Installing builds.** The first `install_apk` may fail with "isn't allowed to install apps yet" and open the settings page: `ask_user "Turn on Allow from this source for Phone Pilot, then tap Done" wait=80`, then run it again. A Play Protect dialog ("Blocked by Play Protect", "Scan app?") is left for the person: `ask_user` them to decide; never tap "Install anyway" yourself. `failed: it conflicts with the app already installed` means a build signed with another key is on the phone: ask the user to uninstall it (don't do it yourself). Private links (GitHub artifacts, sign-in pages) can't be downloaded by the phone: download them in your sandbox and pass the file instead. In a test script: `- install: build/app-debug.apk` (path relative to the script).
- **Relay connection drops ("phone not connected" while the app says Listening).** Check the room's status page, which shows only times: `https://phonepilot-relay.ppilot-2702dc.workers.dev/status/<id>`, where `<id>` is `python3 -c "import sys,hashlib;print('pp'+hashlib.sha256(b'phonepilot-topic'+bytes.fromhex(sys.argv[1])).hexdigest()[:30])" HEXKEY`. `"polls": 0` means the phone isn't reaching the relay: ask the user for the last lines of Phone Pilot's log. `Software caused connection abort` there means Android cut the app's network in the background: Phone Pilot must be exempt from battery optimisation (0.13+ asks when relay mode starts; otherwise App info > Battery > Unrestricted) and allowed background data (App info > Mobile data). A phone that polled within 45 s counts as connected; after an outage the app reconnects within 10 s.
- **A new pairing code after reinstalling Phone Pilot.** Uninstalling clears it (and turns the accessibility service off), so ask for the new code. Updates from the release link (same signing key) keep the code and settings.
- **Updating Phone Pilot itself.** From 0.15 the app checks for a new release when it's opened and offers **Install** on its home screen; if a tool answers "Unknown tool", ask the user to open Phone Pilot and tap Install (or install from the link). The newest signed app is always at https://github.com/pncodes10/Phone-pilot/releases/latest/download/PhonePilot.apk; a new version is released by bumping `versionName` in `android-app/app/build.gradle` on main and running the "Build APK" workflow there by hand.
- Phone Pilot keeps the screen on for 3 minutes after each command (removed automatically in the file picker). It can't stop the power button.

## 8. Report

For each test, say what you did, what the screen showed (quote on-screen text, attach or describe screenshots), the time per step when asked, and anything that failed, with the exact error. Distinguish app bugs from Phone Pilot or connection problems. Save long logs to a file and send it.

**Last step, once every instruction is done: open the Claude app on the phone** so the user lands on the chat with your results:

```bash
$C launch_app com.anthropic.claude observe=false
```

Do this only at the very end (after any `ask_user` alert is cleared and all logs are collected): it moves the app under test to the background, and you send no taps after it. If the task stopped early because you were blocked, still open Claude last, after the `ask_user` that explains why.

