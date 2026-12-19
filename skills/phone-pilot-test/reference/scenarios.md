# Worked scenarios and timing

Part of the phone-pilot-test skill. `$C` is the phonectl command set up in SKILL.md (`C="timeout 100 phonectl"`).

## Scenarios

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
$C install_apk app/build/outputs/apk/debug/app-debug.apk package=com.example.app   # your applicationId
$C launch_app com.example.notes + tap_text "Shopping" + tap_text Edit | head -30
# It worked: save exactly that path, made robust, so later rounds skip the navigation.
$C launch_app com.example.notes + tap_text "What's new" optional=true + tap_text "Shopping" + tap_text Edit \
   + wait_for text="Title" --save-as notes-open-editor --description "Notes: opens the Shopping note in the editor"
```

Every later round needs no navigation thinking (`run_script` is its own call; it can't be part of a `+` chain):

```bash
$C install_apk app/build/outputs/apk/debug/app-debug.apk package=com.example.app   # your applicationId
$C run_script notes-open-editor observe=false
$C type_text text="one two three" into=Body + wait_for text="3 words" timeout=3 | head -30
```

If `run_script` fails at a step after a UI change (e.g. "Edit" became a pencil icon), fix that step, check it once by hand, and save the script again under the same name. Report: what you checked each round and the script name, so the user (or the next agent) can reuse it.

## Timing and performance checks

When asked to time steps:
- Wrap each call and log elapsed wall time, e.g.
  `t(){ l=$1; shift; s=$(date +%s%3N); $C "$@" > /tmp/last.txt; echo "$l: $(( $(date +%s%3N)-s )) ms"; cat /tmp/last.txt; }`
- Use `observe=false` / `labels=false` for steps whose screen you don't need, so you time the app, not screenshots.
- For long work in the app (a button greys out while it runs), tap it with `observe=false`, then time one `wait_for text=<button> exact=true enabled=true timeout=60 observe=false` call: it returns as soon as the button is back. Also quote the app's own reported duration if its log has one.
- Report a table: step, time, result. Say which part is the app and which is the connection and settle overhead (each Phone Pilot call costs about 0.6-1 s through the relay).
- For reference: a three-screen flow with checks took 6.3 s and 5 calls the new way (actions return the screen, `wait_for`), against 14.5 s and 10 calls with fixed waits and a full `get_screen` after each action.
