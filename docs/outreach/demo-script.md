# Demo video and screenshots (step 5.1 / 4.2)

Record on a test phone or with test data only: nothing private on screen (no notifications from real chats, no
real accounts). Turn on Do Not Disturb. Claude can drive the phone while you record; you only start/stop recording.

## 60-second video: "I asked Claude to test my app on my phone"
Split screen: the phone's screen recording (Android's built-in recorder) on one side, the Claude Code terminal on
the other. Or record them separately and put them side by side.

| Time | Phone | Claude |
|---|---|---|
| 0-5 s | Phone Pilot home screen, relay mode on | Prompt typed: "Install app-debug.apk, open it, add a note called Groceries and tell me how long each screen takes." |
| 5-15 s | Install dialog handled, app opens | `install_apk` → "Installed com.example.notes 1.2" |
| 15-35 s | Taps through: + → type title → Save; status strip shows each action | Batch of 4 steps, each with its time |
| 35-45 s | Note visible in the list | `wait_for "Groceries"` found after 300 ms |
| 45-55 s | (phone idle) | Short report: screen timings, nothing broken, "saved as script `add-note`" |
| 55-60 s | Title card: "Phone Pilot · open source · github.com/pncodes10/Phone-pilot" | |

Use your own small app or an open-source demo app, not a third-party commercial app.

## Screenshots for the listing (3-5, portrait, from the phone at full resolution)
1. Phone Pilot home screen with relay mode on and the pairing code **hidden** (crop or blur it).
2. Your app with the status strip showing "Claude: Tapping "Save"… ✓" and Pause/Stop.
3. The expanded status panel (last actions + up next).
4. The orange `ask_user` card ("Please pick a photo, then tap Done").
5. Terminal: a YAML test run's PASS/FAIL table with timings.

Save to `docs/listing/img/` as PNG. Check every image for pairing codes, tokens, notifications and personal data
before committing.

## GIFs for README / landing page (5-10 s each, ≤ 5 MB)
- Batch: one prompt, four steps run, screen settles.
- Test script: PASS/FAIL table scrolling in the terminal.
- Hand-off: `ask_user` rings, person taps Done, Claude continues.
