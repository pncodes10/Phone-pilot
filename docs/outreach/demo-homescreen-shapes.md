# Demo: the agent arranges the home-screen icons into a picture

A short, surprising clip. The AI agent moves the app icons on the phone's home screen until they form a smiley
face. No API can do this. It only works by touching the screen, which is what Phone Pilot does.

This is one demo for every platform (Reels, Shorts, X, LinkedIn, README GIF, long YouTube video). Each platform
gets a different cut and different text. See `PROMOTION_PLAN.md` section G (G1 and G4) for where it is used.

**Status: the `drag` tool and the Permissions > Home screen switch are now in the dev branch (app 0.25, not
released, not yet tested on a phone).** Section 3 describes why they were needed. Do not record or publish until a
real phone run works. Never publish a mock-up as if it were real.

Contents: 1 Shapes · 2 Demo flow · 3 Technical feasibility · 4 Reset and backup · 5 Claims check

---

## 1. Shapes

### Grid size first
The home-screen grid is a launcher setting, not a fixed number. On Samsung One UI it is under
**Settings > Home screen > Home screen grid**. Typical choices are 4x5, 4x6, 5x5 and 5x6 (columns x rows). The
options differ by phone and One UI version, so check on the actual phone.

- Pick the grid **before filming** and keep it for the whole clip.
- The shapes below are drawn as columns across, rows down. `X` is an icon. `.` is an empty cell.
- The dock (the bottom row of 4 or 5 icons) and the page dots are not part of the grid. Do not use them.
- Remove or move any widget or search bar from the page you use. A widget takes cells.
- Plain wallpaper (one solid colour, or a soft blur) makes the shape read at phone size.
- Use icons with strong, different colours. Two matching dark icons make good eyes.

### 1a. Smiley (the hero shape)
Needs a grid of at least 4 columns by 5 rows. Use the 5x6 drawing if the phone has it; it looks rounder.

**Smiley, 4x5 grid, 6 icons**
```
 c1 c2 c3 c4
 .  .  .  .     row 1
 .  X  X  .     row 2   eyes
 .  .  .  .     row 3
 X  .  .  X     row 4   mouth corners
 .  X  X  .     row 5   mouth curve
```

**Smiley, 5x6 grid, 7 icons (preferred)**
```
 c1 c2 c3 c4 c5
 .  .  .  .  .     row 1
 .  X  .  X  .     row 2   eyes (one empty cell between)
 .  .  .  .  .     row 3
 X  .  .  .  X     row 4   mouth corners
 .  X  X  X  .     row 5   mouth curve
 .  .  .  .  .     row 6
```
Why it works: seven icons are few enough that the agent finishes in under a minute of phone time. Eyes plus a
curved mouth are read as a face by everyone in under a second.

### 1b. Heart (outline), 5x5 grid, 10 icons
```
 .  X  .  X  .
 X  .  X  .  X
 X  .  .  .  X
 .  X  .  X  .
 .  .  X  .  .
```
Good second shape. Fits a 5x6 grid. Also reads well as an outline.

### 1c. Skyline, 4x5 grid, 14 icons
```
 .  X  .  .
 .  X  X  .
 X  X  X  .
 X  X  X  X
 X  X  X  X
```
Three buildings of different heights. Needs many moves, so use it only in the long cut, sped up.

### 1d. Ladder, 4x5 grid, 14 icons
```
 X  X  X  X
 X  .  .  X
 X  X  X  X
 X  .  .  X
 X  .  .  X
```
Two rails (10 icons) and two rungs (4 icons). Rungs at rows 1 and 3 keep the picture clear. Put a third rung
in row 5 only if the grid has room.

### 1e. T-shirt, 5x4 area of a 5-column grid, 15 icons
```
 X  X  .  X  X     sleeves and shoulders, gap = neck
 X  X  X  X  X     sleeve bottoms
 .  X  X  X  .     body
 .  X  X  X  .     body
```
Needs 5 columns. Does not fit a 4-column grid.

### Which shape for which cut
| Cut | Shapes |
|---|---|
| Reels / Shorts (30-45 s) | Smiley only. Optionally a 3 s teaser of the heart at the end. |
| 90 s (YouTube, X, README GIF) | Smiley, then heart or skyline sped up. |
| README GIF (5-10 s) | Smiley, last 4 icons only, then the reveal. |

---

## 2. Demo flow

### Setup (do this before recording)
1. Use a **test phone**, or a spare home-screen page (section 4). Do not film a real person's home screen.
2. Do Not Disturb on. No notification badges on icons (Settings > Notifications > App icon badges: off for the
   shoot). No pairing code on screen.
3. Home-screen settings: **Lock Home screen layout: off.** Home screen grid: the one you chose. Apps screen
   button: whatever you like, but keep it the same all shoot.
4. Make the page for the clip:
   - Page 2 is empty of widgets, with plain wallpaper.
   - **Messy start:** place the shape's icons (6 or 7 for the smiley) scattered in a mess: some in a clump at the
     top, some at the sides, one in each corner. Add 3-4 decoy icons that are *not* part of the shape and leave
     them in place, away from the target cells. This makes the finish clearly different from the start.
   - Also leave the four corners occupied. They give the agent the edges of the grid (section 3.4).
5. Pair the phone and enable the home-screen control (section 3). Run the agent once off camera and note how
   long it takes and where it goes wrong. Then reset the page and film.
6. Take a screenshot of the finished smiley and of the messy start. They are your cover frame and your
   before/after.

### The prompt (one sentence)
Type it in the Claude Code terminal (or whatever agent you use). Keep it visible for 3 s.

> Rearrange the icons on my home-screen page 2 so they form a smiley face: two eyes and a smiling mouth.
> The grid is 4 columns by 5 rows.

Say the grid size in the prompt. The agent then does not have to guess.

### Filming
Best choice: **phone and laptop in one shot**, locked-off on a tripod, phone on the left, terminal on the right
(or above, in portrait). Why: viewers see the agent type and the phone move at the same time. That is the proof
that it is real. It needs good light and no glare on the phone screen.

Second choice: a **screen recording of the phone** (Samsung screen recorder from the quick panel) cropped to
9:16, with the terminal recorded separately and added as a small picture-in-picture. Cleaner picture, less
proof. Make sure the recorder does not show touches in a way that looks like a person is pressing.

Either way:
- Record the whole run once, in real time. Cut from that one take.
- Show the status strip at the top left of the phone. It is Phone Pilot's own indicator and shows each action.
- Check every frame for private data before posting (`demo-script.md` rules).

### Speed-up rules (be honest)
- The real run takes 2-4 minutes with the agent thinking (section 3.6). Nobody watches that.
- Speed-ups are fine **if the clip says so**. Burn a small corner label into every sped-up part: "4x speed" or
  "8x speed". Never show a sped-up part without the label.
- Show **at least two drops in real time** (the press-and-hold, the icon lifting, the drop). This proves the
  motion is real and not an animation.
- Never cut out a failure that the viewer would otherwise see. If one icon dropped into a folder and the agent
  fixed it, either keep it (it is charming) or say "edited for length" in the caption.
- If the clip is a replay of a **saved script** and not a live run, say "replayed from a saved script". Do not
  say "the AI figured it out just now".
- Do not add animation or effects to the icons. Only cuts, speed-ups, zooms and captions.

### Cut A: vertical, 30-45 s (Reels and Shorts)
Target 38 s. 1080x1920, H.264, captions burned in, kept out of the bottom fifth and the right edge.

| Time | Picture | On-screen text |
|---|---|---|
| 0-2 s | **Hook.** Messy home-screen page, full frame. The prompt line appears typed over it. | "I told my AI to turn my phone's home screen into a smiley." |
| 2-6 s | Terminal with the prompt, then the phone. The status strip appears: "Dragging Chrome...". | "No app does this. It has to touch the screen." |
| 6-10 s | **Real time.** Close-up: a finger-less drag. The icon lifts, glides, drops into a cell. Two drops, real speed. | "Real speed." |
| 10-26 s | Time-lapse of the remaining icons moving. Terminal list of moves scrolls in a corner. | "4x speed" (corner), "It picks up each icon like a finger would." |
| 26-29 s | Last icon drops. Short pause. | |
| 29-35 s | **Reveal.** Full-frame still of the finished smiley, held 3 s, slow zoom out to show the dock and status bar. | "Two eyes. One smile. Zero hands." |
| 35-38 s | Flash of before/after, side by side. | "Before / After" |
| 38-42 s | **End card:** app icon, "Phone Pilot", "open source (MIT)", "Link in bio" (Reels) or "Full demo above" (Shorts). | "Built for testing your own apps. This one is just for fun. Independent project." |

Hook options to test (one per post, not both):
- A: "I told my AI to turn my phone's home screen into a smiley."
- B: "Your phone has no 'arrange icons into a smiley' API. So I gave an AI fingers."

"Gave an AI fingers" is playful, but check that it does not read as "automate your phone". The end card
corrects it.

**Reels caption**
> My AI agent just rearranged my home screen into a smiley. It touches the screen like a person, one icon at a
> time. (Sped up 4x.)
> Phone Pilot is an open-source Android app that lets an AI agent drive a phone through the accessibility
> service. It is built for testing apps you are building, and every app is off until you allow it. This clip is a
> fun showcase of screen-level control.
> Link in bio. Not affiliated with Anthropic, Google or Samsung.
> #androiddev #opensource #aiagents #mcp #androidhomescreen

**Shorts title:** "AI agent arranges my Android home screen into a smiley (sped up)". Description: the caption,
the GitHub link, the security-model link, "Not affiliated with Anthropic, Google or Samsung."

### Cut B: about 90 s (YouTube, X, LinkedIn, README GIF source)
Landscape or square for YouTube and X (phone left, terminal right). Vertical for the README GIF.

| Time | Picture | Text or voice-over |
|---|---|---|
| 0-6 s | Smiley, finished, then jump-cut to the messy page. | "This home screen was messy a minute ago." |
| 6-14 s | Phone Pilot **Permissions** screen. Every app off. The new **Home screen** switch off. Turn it on, Save, fingerprint. | "Everything starts off. I switch this on myself, on the phone, with my fingerprint." |
| 14-22 s | The prompt typed in the terminal. | The same one sentence. |
| 22-30 s | `get_screen` output scrolls: icons with their positions. Agent writes its plan (which icon goes to which cell). | "It reads where every icon is, then plans the moves." |
| 30-38 s | Real-time drag, close-up, twice. | "It holds, lifts, moves, drops." |
| 38-62 s | Time-lapse, "8x speed". Terminal shows `drag` lines. One icon misses; the agent notices and fixes it. | "It checks the screen after each batch." |
| 62-70 s | Reveal, still, 4 s. | |
| 70-80 s | Second shape sped up: heart (or skyline). Only the first and last 3 s are real time. | "Same trick, different shape." |
| 80-84 s | **The point:** a split screen. Left: the agent testing a normal app (taps, status strip, `ask_user` card). Right: the smiley. | "Phone Pilot is for testing your own apps. This showcases that it works at screen level." |
| 84-90 s | End card with GitHub URL and the line "Open source. Independent project. Not affiliated with Anthropic, Google or Samsung." | |

**README GIF (5-10 s, 5 MB or less):** the last four icons dropping and the reveal, vertical, 300 px wide, like
the existing `docs/listing/img/demo.gif`. Alt text: "An AI agent drags four app icons into place until the
home screen shows a smiley face."

**X post (single, with video):**
> An AI agent rearranging my Android home screen into a smiley, one icon at a time. It only works because it
> touches the screen. (4x speed.) Open source, built for testing your own apps: <link>

Do not tag Anthropic, Google or Samsung accounts.

---

## 3. Technical feasibility

Checked against `android-app/app/src/main/java/dev/phonepilot/` (Phone Pilot 0.24).

### 3.1 Verdict
**It cannot be done today.** Two things are missing:
1. **A gesture that holds and then moves.** The current gestures cannot pick up an icon (3.2).
2. **Permission to act on the home screen.** Today the home screen is read-only (3.3). This is a deliberate
   rule, in `README.md` and `docs/security.md`.

The first is a small code change. The second is a security-model change, so the user should decide it.

### 3.2 Why swipe and long_press cannot drag
Every gesture goes through `rawGesture` in `PilotService.java`:

```java
Path p = new Path();
p.moveTo(x1, y1);
if (x1 != x2 || y1 != y2) p.lineTo(x2, y2);
new GestureDescription.Builder()
    .addStroke(new GestureDescription.StrokeDescription(p, 0, ms))
```
- It builds **one stroke** that starts at time 0. The finger lifts when the stroke ends (`willContinue` is
  never set).
- `long_press(x, y)` is a stroke that stays still for at least 600 ms, then lifts. The launcher may pick the icon up, but the
  finger leaves before anything can move it, so it drops back in place.
- `swipe(x1, y1, x2, y2, ms)` starts moving at once. The launcher sees an icon touched and moved quickly, so it
  scrolls the page. It never waits for the hold to count as a long press.
- Two separate calls cannot be joined. Between two `dispatchGesture` calls the finger has lifted.

A very slow swipe could in theory move less than the touch slop (about 8 dp) during the long-press delay
(about 0.5 s). That would need roughly 10 seconds of movement for a 500 px move, would not be reliable across
launchers, and gives a drag in a straight, slow line. It is a hack, not a plan. Do not use it for the demo.

### 3.3 The permission block (Perms.java)
Do not assume "just enable the launcher in Permissions". That is not how it works today.
- `Perms.launcher()` finds the home app (on Samsung, `com.sec.android.app.launcher`).
- In `Perms.blocked()` the launcher branch runs **before** the allowed-apps check. If the command is an
  action, it returns: `Not an allowed app: the home screen (...) can be read but not tapped. Nothing was done.
  Open an enabled app with launch_app instead.`
- So the launcher is not a switch in the Apps list and cannot be turned on. Reads (`get_screen`) are allowed,
  so the agent *can* see icon positions today. Every tap, long press and swipe on it is refused.
- `press_button home` is allowed (the Home action), so the agent can reach the home screen.
- The "System interface" switch (notifications, quick settings, lock screen, power menu) is a different thing and
  does not unlock the launcher.

So the demo needs a new, narrow, default-off permission. Suggested design:
- A new switch in Permissions: **"Home screen: let the agent rearrange icons"**. Off by default. Changed only on
  the phone, with the same fingerprint / screen-lock confirm as every other change.
- When on, the launcher accepts **`drag`, `swipe` and `scroll`** (page changes) and `get_screen`. It still
  **refuses taps and typing**. Reason: tapping an icon on the home screen would launch any app, even one that is
  off, because it does not go through the `launch_app` check. Keeping taps blocked keeps the "apps are off by
  default" claim true.
- `drag` also refuses a drop point in the top part of the screen (say, the top 12%) while the launcher is in
  front. One UI and other launchers put "Remove" and "Uninstall" drop areas there. Android's uninstall
  confirmation dialog is already always blocked (`Perms.uninstallTap`), but do not rely on that alone.
- It keeps the same rules: Settings, Phone Pilot's own screens and password fields stay blocked.
- Update, in the same change: `README.md` (the line "The home screen can be read, not tapped"),
  `docs/security.md`, `skills/phone-pilot-test/reference/security.md` and its copy under `directory-plugin/`.
  Every security claim in a post must be a line in `docs/security.md` (ledger rule).

Use the same switch for the launcher on any phone (`Perms.launcher()` already resolves the default home app).
Also set `PHONE_APP` (or `in_app`) to include the launcher package, or leave it unset. The `in_app` guard
otherwise refuses the drag because the launcher is "another app".

### 3.4 The minimal new tool: `drag`
**Signature:** `drag(x1, y1, x2, y2, hold_ms=700, move_ms=600, drop_ms=200)`, in real screen pixels, with the
same `observe` option as the other action tools. It is also useful in normal testing: drag-to-reorder lists,
sliders, bottom sheets, map pans, pull-to-refresh. That is the honest product reason for building it.

**How (in `PilotService.java`, next to `rawGesture`).** Three strokes chained with `continueStroke`
(`StrokeDescription.continueStroke`, API 26; `minSdk` is 30, so fine):
1. **Hold:** `new StrokeDescription(pathAt(x1,y1), 0, hold_ms, true)`. The finger stays down.
2. **Move:** `s1.continueStroke(pathLine(x1,y1,x2,y2), 0, move_ms, true)`. The path must start where the last
   one ended.
3. **Drop:** `s2.continueStroke(pathAt(x2,y2), 0, drop_ms, false)`. A short stay at the target lets the
   launcher register the drop cell. Then the finger lifts.

Each stroke is sent with its own `dispatchGesture`. Dispatch the next one from the previous one's
`onCompleted` callback, so the gap is a few milliseconds. The existing `CountDownLatch` pattern in `rawGesture`
can wait for the last one. About 40-60 lines. Wrap it in `gesture()`-style `panel.passThrough(true/false)` so the
status strip does not catch the touch.

**Where it goes (all small):**
- `DeviceTools.java`: the tool definition next to `swipe` (line ~63), the `case "drag"` in `runInner` (~line
  478), `describeAction` ("Dragging"), and the `ACTIONS` set (~line 373).
- `Perms.java`: add `"drag"` to `ACTS` (line 84) and to `actionOf()`. Either a new `{"drag", "Drag", "drag"}` row
  in `ACTIONS`, or make it follow both Long press and Swipe. Plus the home-screen switch (3.3) and the top-zone
  check.
- `PermissionsActivity.java`: the new switch row (and a Drag row if added).
- `phone_app_mcp.py`: a `TOOL_HINTS` entry (the phone sends its tool list at run time, so the MCP server needs
  nothing else). `phonectl.py`: `POSITIONAL["drag"] = ("x1","y1","x2","y2")` and, if wanted, a `drag: [..]` YAML
  step (near line 686). Docs: `docs/advanced.md`, `commands.md` and `saved-scripts.md` (both copies).
- Version bump in `android-app/app/build.gradle` (0.24 to 0.25) and a release.

**Size:** the tool is small (about half a day). The home-screen permission, its UI, the docs and the checks are
about a day. Tuning on a real Samsung phone is the unknown (see 3.5): allow another half to one day.
Overall: **small to medium, around two days**, mostly because of the permission and docs rather than the drag.

### 3.5 Finding icon positions and empty cells
- `get_screen` on the launcher lists each icon as an item with its label and a centre point `@x,y` (real
  pixels), for example `[7] TextView "Chrome" @270,640 [click,long]`. Reading the launcher is allowed today.
  **Not yet checked on a real One UI phone.** Verify that icons appear as items, that the labels are present,
  and that a hidden label (labels off) does not remove them.
- Empty cells have no item. So compute them from the grid:
  - The prompt gives the grid (4 columns x 5 rows).
  - Calibrate the lattice from icons that are already on screen. Column x = the x values of icons; row pitch =
    the difference between two rows' y values. The four corner icons in the setup (2.4) give the outer
    edges exactly, so every other cell centre follows.
  - Cell centre `x_c = x_left + (c-1) * pitch_x`, `y_r = y_top + (r-1) * pitch_y`.
- Take a `screenshot` once to check the plan before the first drag.
- Plan the moves so a target cell is empty at the moment of the drop. If an icon sits in a target cell, move it
  out first. Move the corner icons last, because they define the lattice.
- After each batch of drags, read the screen again and compare. Fix any icon that landed one cell off.

### 3.6 Edge cases
- **Dropping on an icon makes a folder.** Never drop on an occupied cell. Drop at the cell centre, keep
  `drop_ms` short (200 ms), and make the target empty first.
- **Dropping near the page edge scrolls to the next page** (after about 0.5-1 s at the edge). Keep targets at
  least half an icon width away from the left and right screen edges. The cell centres of these shapes already
  are.
- **Multi-page drag.** To move an icon to another page, drag to the edge and wait. That needs a longer `drop_ms`
  at the edge. Avoid it. Keep the whole demo on one page.
- **Lock Home screen layout** (One UI: Settings > Home screen). When on, nothing can be moved. The drag is
  refused by the launcher with no error, and the icon just wobbles. Turn it off and check at the start.
- **Auto-arrange.** One UI's home screen normally allows gaps, so icons stay where they are dropped. The
  **Apps screen** has "Sort" and auto-arrange; do not use the Apps screen. If a launcher compacts icons toward
  the top-left after each move, the shape cannot be made on that launcher. Test this first.
- **Quick-options popup.** A long press on One UI opens a small menu next to the icon. A drag that starts in
  the same touch normally dismisses it. If it stays, `hold_ms` may be too long or too short. Tune
  (see below).
- **Widgets and the search bar** take cells. Remove them from the page.
- **Dock icons** do not count as grid cells.
- **Screen-reader or "Touch and hold delay"** settings change the hold time. Keep the default.
- **Notification badges** and **app labels** change the icon's size slightly. Keep labels on, badges off.
- **Remove / Uninstall drop areas** at the top during a drag. See 3.3.
- **Pause and Stop** on the status strip still work. If the user presses Stop in the middle, the finger lifts
  and the icon drops where it is.

### 3.7 Rough run time
Per drag on the phone: about 0.7 s hold + 0.6 s move + 0.2 s drop + settle ≈ 2 s. A batch has a limit of about
80 s, so up to 8-10 drags can go in one batch. Round trips cost 0.6-2 s each.

| Shape | Icons | Phone time | With agent thinking |
|---|---|---|---|
| Smiley 4x5 / 5x6 | 6 / 7 | 15-25 s | about 1-2 min |
| Heart | 10 | 25-40 s | about 2 min |
| Skyline / ladder | 14 | 35-55 s | about 2-3 min |
| T-shirt | 15 | 40-60 s | about 2-3 min |

The first run is slower because the agent reads the screen, plans, and tries one drag before batching. The
second run, from a **saved script** (`run_script`), has no thinking time and is the best one to film.
These are estimates until the tool exists.

---

## 4. Reset and backup

The demo changes the home screen. A real person's layout must not be lost without warning.

- **Best:** use a **test phone**, or a phone that has nothing you care about. Then there is nothing to restore.
- **Next best:** use one **spare home-screen page** and keep everything else untouched. Add a page by dragging
  an icon to the right edge, or by pinching the home screen and tapping the plus. Delete the spare page after.
  The drag tool should never move icons across pages, so other pages stay as they are.
- **Back up the layout first.** On One UI: Settings > Accounts and backup > Back up data (Samsung Cloud) and
  include **Home screen**, or use Smart Switch to a computer. Restore from the same place. Menu names change
  between One UI versions, so check on your phone.
- **Take screenshots** of every page before you start. If all else fails, you can rebuild it by hand.
- **Know that the agent cannot undo reliably.** It can put icons back from a saved list of positions, but a
  folder or a lost cell can confuse it. Plan the reset yourself.
- **Warn anyone else.** If you show this to other people, tell them clearly: "this rearranges your real home
  screen; use a test phone or a spare page."
- **After the shoot:** switch the home-screen permission off, turn **Lock Home screen layout** back on if you
  use it, and turn off the accessibility service.

Add the same warning to the docs when the feature ships (one line next to the new switch in Permissions, and in
`docs/security.md`).

---

## 5. Claims check

Against the claims ledger (`PROMOTION_PLAN.md` section 1.4). Rule of thumb: every security claim is one line in
`docs/security.md`.

**Say**
- "Phone Pilot is built for testing and debugging your own apps."
- "This clip is a fun showcase of screen-level control: the agent touches the screen like a person."
- "Every app starts off; the home-screen switch is off by default and changes need your fingerprint, face or
  screen lock." (Only after the switch exists and is in `docs/security.md`.)
- "Sped up 4x" or "8x" on every sped-up part. "Replayed from a saved script" if it was.
- "Open source (MIT), independent project. Not affiliated with Anthropic, Google or Samsung."
- Say which phone and One UI version it ran on. "Tested on a Samsung Galaxy ... with One UI ..."

**Never say**
- "Automate your phone", "AI does anything on your phone", "control any app", "your AI can use your phone".
  The ledger forbids these. This clip comes closest to them, so the end card and the caption must carry the
  testing line.
- "Works on any phone or launcher". It was tried on one launcher.
- "Secure", "safe", "can't be misused", "sandboxed".
- Anything that suggests Anthropic, Google or Samsung made, approved or sponsor it. No Samsung, Google or
  Anthropic logos. Use a generic "AI agent". If the terminal shows Claude Code, that is fine as a fact about the
  tool used, but do not use Anthropic branding in the thumbnail or end card. `#claudecode` is for compatibility
  only.
- "The AI worked it out live" if it was a replay or an edited run.

**Other points**
- Do not publish a mock-up, animation or After Effects version as the real thing. If a mock-up is ever shown, it
  must say "mock-up".
- The home-screen switch widens what the agent can do on the phone. Say so in the docs and keep it off by
  default. Do not hide it in the demo: show the switch (Cut B, 6-14 s).
- Best-effort note: how icons are read and where they land depends on the launcher. Say so in the long cut or
  the description ("worked on One UI x; other launchers may differ").
- Check every frame for private data: app names that identify the person, notifications, the pairing code.
- Platform rules in G4 apply: no giveaways, no boosts, no "follow for more". A clip stands alone.
