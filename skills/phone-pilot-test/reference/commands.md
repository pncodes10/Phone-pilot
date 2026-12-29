# Phone Pilot commands: full reference

Part of the phone-pilot-test skill. `$C` is the phonectl command set up in SKILL.md (`C="timeout 100 phonectl"`).

## Reading the screen

`get_screen` returns a short numbered list, one item per line:

```
Screen #12  app=com.example.notes  size=1080x2400
Keyboard open from y=1332 (type_text doesn't need it; press back to hide it)
[5] Button "Save" (id=save_btn) @540,1820 [click]
[6] EditText "" hint="Title" (id=title) @540,1521 [click,long,edit,focused]
```

- The header's `app=` is the foreground app. **Check it before acting**; if it is not the app under test (e.g. `com.anthropic.claude`), stop and tell the user (troubleshooting.md). `PHONE_APP` makes the phone refuse actions in the wrong app for you.
- Coordinates (`@x,y`) are real screen pixels; use them directly with `tap`.
- Hidden, tiny, off-screen and empty layout items, the status and navigation bars, and the keyboard's keys are left out. A clickable row is named after the text inside it.
- Text is cut at 80 characters. Use `get_text` (below) for the full text, e.g. logs.
- `get_screen full=true` gives the old detailed listing (bounds, package, every element) for debugging.
- If the app shows fewer than 2 readable items (games, canvases, a screen still loading), a **labelled screenshot** is attached with numbered boxes and a 6-column grid of numbered cells; `tap_id` on a cell taps its centre. Add `labels=false` to any call to turn this off (do this in scripted loops: screenshots cost about 1 s). `get_screen labels=true` forces it.

## Commands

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
| `drag 300 900 700 1200` / `drag x1=300 y1=900 x2=700 y2=1200 hold_ms=700 move_ms=600 drop_ms=200` | **One touch** (app 0.25+): hold still at the start, move, rest at the end, lift. For drag-and-drop: reorder a list, move a home-screen icon. On the home screen it works only when the user turned on Permissions > Home screen (then only drag, swipe and scroll; no taps), and a drag that starts or ends in the top 12% of the screen is refused. Drop on an empty cell: dropping on an icon makes a folder. From 0.26 it is one continuous touch, `hold_ms` goes up to 10000, and the reply says how long the touch really lasted. |
| `press_button back` (home, recents, notifications) | System buttons |
| `launch_app com.example.notes` / `launch_app Settings` | Open an app; waits until it is in front |
| `screenshot` (then Read the jpg whose path it prints; `--out file.jpg` to choose where) | Visual check. Without `--out` it goes to a new random `.jpg` in a private `phonepilot-<user>` folder in the system temp folder (the printed path), never into the project. `labels=true` draws the numbered boxes. Multiply image coords by the printed factor for taps. |
| `ask_user "Please pick a photo in the picker" wait=60` | **Ask the person for help** (pick a file, unlock, sign in, confirm by eye). Rings like an alarm until Done (alarm tone and vibration, even on silent; at most `ring=30` s). `alert=sound` (one notification sound), `alert=vibrate` or `alert=none` are quieter: use them for low-priority notes. It shows an orange card with the question and **Done**, and a notification with **Done** that never contains the question (if the user's lock-screen setting hides sensitive content, the notification and its Done button are hidden until the phone is unlocked; the alarm keeps ringing). `wait=N` (max 80) blocks until Done; `ask_user wait=60` keeps waiting; `ask_user clear=true` withdraws it. |
| `status "Login test 3/8"` | Task line shown on the phone above the current action. Set it at the start of each test; `status ""` clears it at the end. Add `steps='["Open the app","Log in"]'` to show your planned steps under "Up next" (`steps='[]'` clears them). |
| `in_app=com.example.notes` on any tap/type/gesture, or `export PHONE_APP=...` once | **Guard**: the action is refused (nothing done, new screen returned) when another app is in front. Comma-separate extra packages: **include the file picker (`com.google.android.documentsui`) whenever the task opens it**, or the guard refuses the steps around it, e.g. `PHONE_APP=com.example.notes,com.google.android.documentsui`. |
| `list_apps "storage"` | Find an app's package from its name: prints `Storage Planner  (com.example.storage)`, one app per line. `launch_app` also takes the plain name. |
| `install_apk app-debug.apk` / `install_apk build.zip` / `install_apk https://.../app.apk package=com.example.app` | **Install a build** (Phone Pilot 0.11+). A local file is sent over the bridge first (up to 500 MB; about 100 MB through a quick tunnel); a link is downloaded by the phone. A `.zip` is opened and the APK inside installed (base + split APKs together); `apk=release` picks one when it holds several. It errors with `No APK file found` and the zip's contents when there is none. Links must be https (`http://` is refused). **Always pass `package=<the app's package name>`**: Phone Pilot taps Install itself only for an app that is already installed (an update) or whose declared package matches the APK; for any other new app it leaves the dialog for the person (`ask_user` them) and the result says so. Only .apk/.apks/.xapk/.zip files in the working folder (or a folder listed in the `PHONE_PILOT_FILES` environment variable) are sent, never hidden folders like `.ssh`; if refused, tell the user to set `PHONE_PILOT_FILES` rather than copying files around. `sha256=<hex>` checks the file (`phonectl` adds it for local files). Stop, Pause and Forget on the phone cancel a running install. Phone Pilot prints `Installed <package> <version>` or `Updated <old> -> <new>`. `phonectl` keeps waiting through long downloads. |
| `open_url`, `wait seconds=1` | Misc. Prefer `wait_for` over fixed `wait`. |
| `tap_text Edit + type_text x + tap_text Save` | **Batch**: any commands joined with a lone `+` run on the phone in one round trip and return one screen at the end, with each step's result and time (see "Batch by default" below). JSON form: `batch '[["tap_id",{"id":5}],["type_text",{"text":"hi"}]]'` |
| `run_script open-editor` / `list_scripts` / `--save-as NAME` | **Saved scripts** on the phone: run a saved flow by name in one call (saved-scripts.md). |

**The phone shows what you are doing.** Every command updates a small strip at the top left of the phone ("Tapping \"Save\"…", then ✓ or ✗) with Pause and Stop buttons. Tapping it expands a panel with the last 5 actions, the current one and what is next. Your taps pass through it, it hides itself on system screens (file picker, permission and install dialogs) and after 60 s without commands, and `get_screen` never lists it. Stop ends relay mode (and the bridge): if commands suddenly answer `503 phone not connected` (or fail to connect), the user may have pressed it; ask them to tap **Start relay mode** again (the pairing code stays the same).

**Paused by the user.** If a command answers `Paused by the user on the phone`, nothing was done: the user pressed Pause. Wait about 30 s and send the same command again; keep going once it runs. Don't ask them to resume and don't treat it as a failure. `phonectl run` waits for Resume by itself.

**Show your plan.** Before a multi-step check, `$C status "Login test" steps='["Open the app","Log in","Check the home screen"]'` lists the steps under "Up next" in the expanded strip, so the user can see what's coming and pause before a step. `phonectl run` does this for scripts.

**Every action returns the new screen** after it settles, as `ok: <message>` (or `error: ...`), a blank line, `screen:`, then the screen list. So you rarely need a separate `get_screen`. Add `observe=false` to get only the first line (faster when you don't need the screen, e.g. inside loops).

### Batch by default

Every round trip costs connection time and, worse, one of your turns: reading the result and deciding the next tap. So **send what you already know in one batch**, and only come back to read the screen where you genuinely need to decide something.

```bash
$C tap_text Settings + tap_text "Dark mode" + press_button back + wait_for text="Home" timeout=5
```

- **Plan the sequence from the screen you have.** After reading a screen, write out every step you can already predict (open a menu, fill a form, save, check the result) and send them as one `+` chain, usually 2-6 steps. One reply tells you whether all of it worked.
- **End the batch with a check**: `wait_for text=... timeout=5` (or `wait_gone`) as the last step proves the sequence landed, so you don't need a separate look.
- **It stops at the first error** and tells you which step failed (`3. tap_text: FAILED: ...`), with the screen at that point. Fix that one step and send the rest again; nothing after it ran.
- **Don't add waits between steps.** Tap and type steps already wait up to 2 s for their target while the next screen loads. Add `wait=6` to a step only after a slow load (network, big list).
- **A popup that may or may not show:** make its step optional, e.g. `+ tap_text "Not now" optional=true +`. If it isn't there the step is skipped (`skipped (optional)`) and the batch carries on.
- **Popups that can show up anywhere** ("Rate this app", "What's new", tooltips): `--dismiss "Not now,Skip,Got it"` closes any of them before each step. It only taps those exact labels, and only if they are close/decline words (Close, Dismiss, No thanks, Not now, Later, Cancel, Skip, Got it, X, and their translations in 13 other languages); anything else, and any label that allows, pays, installs, deletes, sends, accepts, confirms (OK/Yes) or signs in, is rejected with an error. Use an optional `tap_text` step or `ask_user` for those.
- **A screen that changes the plan:** `+ stop_if text="Sign in" +` ends the batch there, as a success, when that text is on screen (e.g. the app logged out). Read the screen and decide.
- **Checklists:** `--keep-going` runs every step even after a failure and lists all failures, e.g. "check these 6 labels exist" (`wait_for` steps).
- Each step reports its time (`[840 ms]`), so timing runs can be batched too.
- **Inside a batch, target by text** (`tap_text`, `type_text ... into=`, `wait_for`). Screens change between steps, so `tap_id` numbers are only safe for the first step(s), before anything navigates. If a step's target only becomes known after seeing the next screen, end the batch there.
- `observe=false` on the last step skips the closing screen (you get one line per step).
- **Keep the waits short**: the whole batch must finish in about 80 s (the connection's limit). Put long waits (`install_apk`, `wait_for ... timeout=60`) in their own call.
- **Only break the batch** when the next step depends on what appears (a result you must read, an unknown list, a choice). That is where you think; everything else goes in one go.
- Add `status "Task" steps='[...]'` first for longer flows, so the user sees what's coming.

### Go fast

Each `phonectl` call costs about 0.6-1 s of connection time, plus the time the screen takes to settle. Most of a run is spent on calls you didn't need:
- **Batch** (above) instead of one call per command.
- **Read the returned screen.** Every action already returns it; don't follow an action with `get_screen`.
- **Tap by text** (`tap_text Save`) when you know the label: no need to read the screen first. Use `tap_id` for items without a unique label.
- **Let the phone wait.** `wait_for ... enabled=true`, `wait_gone` and `scroll_to` loop on the phone, every 300 ms, in one call. A Bash loop of `get_screen` calls costs a second per check.
- **`observe=false labels=false`** for steps whose screen you don't need (fixed navigation you have done before, timing runs).
- **Save a script** (saved-scripts.md) for anything you may run again. It runs with no thinking between steps.
- **Ask early.** If a step needs the person (picker, sign-in, unlock), `ask_user` at once instead of trying taps that can't work.

### How text matching works

`tap_text`, `wait_for`, `wait_gone`, `scroll_to` and `get_text text=` all match the same way: **case-insensitive "contains"** against an item's text, its description, and (for fields) its hint. So a short word can hit the wrong item: `scroll_to text="Compress"` also matches a button whose description says "compress", and returns at once. Use the full visible label, add `exact=true` (all five commands take it), or match `res_id=` instead.

### Numbers are only valid for the screen that gave them out

- Any screen read renumbers: every action's returned screen, `get_screen`, and `get_screen full=true` (whose numbers differ from the short list). Always take numbers from the **latest** output.
- If `tap_id` says "The screen has changed since screen #N was read", that is the safety check working: read the numbers from the screen it returned and try again. Don't fall back to raw coordinates.
- When a page can scroll between your read and your tap, prefer `tap_text` for named buttons.
