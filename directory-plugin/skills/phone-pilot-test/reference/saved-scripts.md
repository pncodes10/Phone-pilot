# Saved scripts and YAML test scripts

Part of the phone-pilot-test skill. `$C` is the phonectl command set up in SKILL.md (`C="timeout 100 phonectl"`).

## Saved scripts on the phone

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
- A YAML test (below) can go on the phone too: `phonectl save test.yaml` (name = file name; `--name` to change), then `run_script test`.
- With MCP tools, the same: `save_script {name, description, steps:[{"name":...,"input":{...}}], dismiss}` and `run_script {name, vars}`.

## YAML test scripts (on your side)

`phonectl run test.yaml` runs a YAML step file with no AI agent involvement and prints PASS/FAIL with the time for each step. It stops at the first failure (`--keep-going` to continue), saves the failing step's screenshot and screen text next to the script (`--out-dir` to change), and exits 1 on failure.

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

Steps: `launch`, `tap: "text"` / `tap: {text, id, exact}` / `tap: [x, y]`, `tap_id: 5`, `type: "text"` / `type: {text, into, submit}`, `assert_visible`, `assert_gone`, `wait_for`, `wait_gone`, `back`, `home`, `press: back`, `scroll: down`, `swipe: [x1, y1, x2, y2]`, `drag: [x1, y1, x2, y2]` (app 0.25+), `long_press: [x, y]`, `wait: 1.5`, `open_url`, `screenshot`, `install: path-or-url` (or `install: {source: path-or-url, package: com.example.app, sha256: HEX}`; local files must be .apk/.apks/.xapk/.zip in the script's folder, the working folder or a folder in `PHONE_PILOT_FILES`), `stop_if: "Sign in"` (ends the run there, as a pass). Any tap or type step takes `optional: true` (`tap: {text: "Not now", optional: true}`: skipped if it fails). Top-level `dismiss: ["Not now", "Got it"]` closes those popups before every step; `keep_going: true` is the same as `--keep-going`.

Write a script whenever a flow will be repeated (regression checks, before/after comparisons). Use plain commands for exploring a new screen. A YAML file lives on your side and leaves a record in the repo; `phonectl save test.yaml` also puts it on the phone, so any later agent can `run_script test` without the file.
