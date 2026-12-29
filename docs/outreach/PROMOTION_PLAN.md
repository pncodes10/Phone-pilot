# Phone Pilot: promotion plan

Written 2026-12-09. Planning only: nothing here has been posted, submitted or sent.

**How to use this file.** Each numbered step is a self-contained task for one later session. Steps marked
**🔒 GATE** are outward-facing (posting, submitting, opening a PR on someone else's repo, paying, changing repo
settings). Each one needs the owner's explicit "yes" for that specific action, as in `docs/LAUNCH_PLAN.md`. After a
step, tick its box, add a one-line dated note, and add a line to the LAUNCH_PLAN progress log.

Step IDs (`A3`, `C2`, ...) are used in the sequencing in section 4. "(check)" marks a fact this session could not
verify, usually because the site was not reachable from the sandbox. Check it on the live page before acting on it.
Verified sources are listed at the end.

The security model runs through every section, as the lead message. Section 1.4 has the claims we may and may not
make.

---

## 0. Where we are (baseline, checked 2026-12-09)

| Item | State |
|---|---|
| App | 0.24 (versionCode 28), `PhonePilot.apk` 265 KB, GitHub Releases, signed by CI (cert SHA-256 `4ea4dedb…d007`) |
| Plugin / MCP server in the repo | 0.20.2 (`plugin.json`, `directory-plugin/`, `pyproject.toml`, `server.json`) |
| **PyPI `phone-pilot-mcp`** | **0.19.0 only.** 0.20.x has not been published. See step A1. |
| **MCP Registry `io.github.pncodes10/phone-pilot`** | **Listed and active, but at 0.19.0** (published 2026-12-08). It needs the same republish. |
| Claude directory | 0.19.0 refused (open-ended automation, plus an undeclared server). 0.20.1's check no longer flagged automation. 0.20.2 resubmitted 2026-12-09; result pending. |
| GitHub repo | Created 2026-11-03. **0 stars, 0 forks, no description, no website, no topics, Discussions off.** |
| Traffic (14 days) | 24 views, 17 unique visitors (`gh api repos/pncodes10/Phone-pilot/traffic/views`) |
| Downloads | 3 per release for 0.22, 0.23 and 0.24 (the owner's own updates, most likely) |
| Pages | Enabled 2026-12-08 at https://pncodes10.github.io/Phone-pilot/ (not reachable from this sandbox, so re-check it) |

This is a cold start. The first job is to make the project findable and credible (GitHub metadata, an up-to-date
PyPI and Registry, a download page, a security screenshot). Only then is it worth asking communities to look.

---

## 1. Goal, audience and positioning

### 1.1 Goal (first 4-5 weeks)
- People who build Android apps can find Phone Pilot when they search for "AI agent test Android app",
  "Android MCP server" or "Claude Code Android testing". They can install it from a trusted source in a few minutes,
  and they understand the security model before they install.
- Rough targets to judge the effort by, not promises: 100 GitHub stars; 50 APK downloads a week across sources;
  PyPI downloads that are visible on pypistats; listings live on the MCP Registry (current version), Glama,
  awesome-mcp-servers, awesome-claude-code and IzzyOnDroid; one Show HN; a directory decision either way.
- Also collect real feedback from developers about testing (Flutter, Compose and WebView apps, flaky waits). That is
  worth more than reach.

### 1.2 Audience
1. **Android developers using an AI coding agent** (Claude Code, Cursor, VS Code with Copilot or Cline, Claude
   Desktop). They want the agent to tap through the app it just changed, on a real device, without ADB set-up. This
   is the core audience.
2. **QA and test engineers.** They want exploratory runs plus YAML scripts that replay without AI in CI, with timings
   and failure screenshots.
3. **MCP builders and tinkerers.** They are interested in the tool design (numbered screen items, batches, the
   encrypted relay).
4. **Open-source Android users** (IzzyOnDroid, Obtainium, F-Droid). They care about MIT, no trackers, no accounts and
   reproducibility. They are a secondary audience: the app is a developer tool, not a consumer assistant.

Not the audience: people looking for a general "AI does things on my phone" assistant. We don't court them, and
reviewers treat that framing as a red flag (see the directory history in LAUNCH_PLAN 4.3).

### 1.3 One-line pitch and three key messages
**Pitch:** *Phone Pilot lets your AI coding agent test the Android app you're building, on your own phone, with
access you control on the phone.*

Short version (≤ 80 characters, for fields such as IzzyOnDroid's short description):
*Let an AI agent test your Android app on your phone, with on-device permissions* (79 chars)

**Key messages** (use all three, in this order):
1. **Real-device testing from your agent, without ADB.** The agent installs your debug build, taps through flows,
   times screens and saves replayable YAML tests that run without AI in CI. It works with any MCP client.
2. **Access is enforced on the phone, not by the agent.**
   - Every app and website is blocked until you allow it.
   - Changes need your fingerprint, face or screen lock.
   - Pairing codes expire after 24 hours.
   - Password fields, Android Settings, Phone Pilot itself and uninstalling are always blocked.
   - You start every session and can Pause or Stop it.
3. **Open and agent-neutral.**
   - MIT licence, no accounts, analytics or tracking.
   - The relay is end-to-end encrypted (AES-256-GCM) and you can host it yourself.
   - Works with Claude Code, Cursor, VS Code, Claude Desktop or any MCP client.
   - The best-effort limits are documented, not hidden.

### 1.4 Claims ledger (what we say, and what we never say)

| Say (true, checkable) | Never say |
|---|---|
| "Deny by default: every app and website starts blocked" | "Secure", "safe", "can't be misused", "sandboxed", "zero risk" |
| "Changes need your fingerprint, face or screen lock (Android BiometricPrompt)" | "Military-grade", "bank-level" |
| "Pairing codes expire after 24 hours; Forget this computer revokes one at once" | "Official", "Anthropic's", "Claude's phone app", "by Google", "approved by Google/Anthropic" |
| "The relay sees only ciphertext and stores nothing" (source linked) | "Listed/verified by Anthropic" (unless it is; even then only "listed in the Claude directory as a community plugin") |
| "Some checks are best effort" (name them: notification shade, browser address bar, English uninstall wording, WebViews) | "Works with any app" (thin accessibility trees in games, Flutter and WebViews) |
| "Built for testing your own apps" | "Automate your phone", "AI does anything on your phone", "control any app" |
| "Sideloaded from GitHub; Google Play restricts automation through accessibility" | "Play Store coming soon", "Play Protect approved" |
| "Works with Claude Code, Cursor, VS Code and other MCP clients" | Anything implying the app is tied to one vendor. The app says "AI agent", not "Claude". |

Rule of thumb: every security claim in a post must be one line in `docs/security.md`. Link to it, and mention the
best-effort section in the same post.

---

## 2. Assets checklist

| # | Asset | Exists? | Owner action | Effort |
|---|---|---|---|---|
| 1 | Demo GIF (`docs/listing/img/demo.gif`, 31.5 s, Calculator) | Yes | None. It predates the 0.23 Permissions screen but is still accurate. | – |
| 2 | Demo MP4 (277 KB) | Owner keeps it (not committed) | Upload where a video is wanted (YouTube Short, PH, X) | 10 min |
| 3 | Screenshots 01-03 (status strip, ask_user card, saved script) | Yes | Fine for listings. They show older strip wording; check whether "Claude:" is still shown (check). | – |
| 4 | **Screenshot: Permissions screen** (apps off, search, switches) | **No** | Take on the phone. This is the security headline image. | 15 min |
| 5 | **Screenshot: the change review plus BiometricPrompt** | **No** | Take on the phone (some phones block screenshots of the biometric sheet; then photograph it or show the change list only) | 15 min |
| 6 | **Screenshot: "Let the agent control Clock?" card and a refusal on the strip** ("Blocked: Not an allowed app") | **No** | Take on the phone | 15 min |
| 7 | **Social preview image** 1280×640 PNG, < 1 MB | **No** | Claude makes it (icon, pitch line, "deny by default · biometric-confirmed · 24 h pairing"); owner uploads it in Settings | 1 h |
| 8 | **60-90 s narrated video** (YouTube) | **No** | Record. Script in step G1 extends `demo-script.md` with a 15 s permissions segment. | 3-4 h |
| 8b | **40 s vertical clip** (YouTube Shorts and Instagram Reels, 1080×1920, burned-in captions) | **No** | Claude cuts it from the demo plus assets 4-6 (step G4); owner reviews | 2 h |
| 9 | **Download page** (`docs/download.md` on Pages) | **No** | Claude writes it (step B1) | 1-2 h |
| 10 | **Fastlane metadata** (`fastlane/metadata/android/en-US/`) for IzzyOnDroid and F-Droid | **No** | Claude writes it (step B2) | 1-2 h |
| 11 | **Tutorial article** ("Testing my Android app with an AI agent, no ADB") | Outline only (`launch-posts.md`) | Claude drafts; owner edits and publishes (step G2) | 3 h |
| 12 | README, `docs/security.md`, `docs/index.md`, PRIVACY, SECURITY.md | Yes | Add badges and the download-page link (A4) | 30 min |
| 13 | Launch post drafts (`docs/outreach/launch-posts.md`) | Yes, **outdated** | Refresh around the security model (step E0; list in section 7) | 1-2 h |
| 14 | Community list lines (`docs/outreach/community-lists.md`) | Yes, **partly outdated** | Fix per steps C3 and D3 | 30 min |
| 15 | Directory listing text (`docs/listing/portal-answers.md`) | Yes | Appeal text needs a version update if 0.20.2 is refused (D1) | 15 min |
| 16 | FAQ (section 5.2) | Seed in this file | Post as a pinned Discussion (A5) | 30 min |
| 17 | Release-note template with a "Security" heading and checksums | Partial (`docs/releases/*.md`) | Add the APK SHA-256 and certificate fingerprint lines (A6) | 20 min |

---

## 3. Platforms

Seven sections, A to G. Inside each one, steps are in the order to do them.

### A. GitHub (the home for everything)

**Why:** every other channel links here. Right now the repo has no description, topics or preview image, so GitHub
search and topic pages can't surface it, and links shared on social sites show a generic card.
**Audience:** everyone, and especially developers who arrive from search, lists and Hacker News.
**Prerequisites:** none. Claude can apply A2 and A3 through the GitHub API if the owner approves; otherwise the owner
clicks through Settings.

- [ ] **A1. Republish PyPI and the MCP Registry at 0.20.2** 🔒 GATE (release)
  1. Confirm that `main` holds 0.20.2 everywhere (`python3 scripts/check_versions.py`).
  2. Dispatch `.github/workflows/publish.yml` on `main`. It publishes to PyPI, then to the Registry.
  3. Verify that https://pypi.org/pypi/phone-pilot-mcp/json shows 0.20.2, and that
     `https://registry.modelcontextprotocol.io/v0/servers?search=phone-pilot` shows 0.20.2 with `isLatest: true`.
  4. Fresh check: `uvx --from "phone-pilot-mcp[relay]" phone-pilot-mcp` answers `initialize`.
  - Why first: the README, the r/mcp draft and every MCP directory point to `uvx phone-pilot-mcp`. Today that
    installs 0.19.0, which predates the security wording in the server instructions.
  - Effort: 20 min. Measure: PyPI version page; registry API.
- [ ] **A2. Description, website and topics** 🔒 GATE (repo settings)
  1. **Description** (paste):
     `Let an AI agent test the Android app you're building, on your own phone. Deny-by-default permissions enforced on the device, biometric-confirmed changes, 24 h pairing, encrypted relay. Android app + MCP server + CLI + Claude Code plugin. MIT.`
  2. **Website:** `https://pncodes10.github.io/Phone-pilot/` (switch to `/download.html` after B1).
  3. **Topics** (GitHub allows up to 20): `android`, `android-testing`, `mobile-testing`, `test-automation`,
     `ui-testing`, `accessibility-service`, `mcp`, `mcp-server`, `model-context-protocol`, `claude-code`,
     `claude-code-plugin`, `agent-skills`, `ai-agents`, `cursor`, `qa`, `yaml`, `android-app`, `sideload`.
     (`claude-code` and `cursor` describe compatibility, not endorsement.)
  4. With approval, Claude can do it in one call:
     `gh api -X PATCH repos/pncodes10/Phone-pilot -f description=... -f homepage=...` and
     `gh api -X PUT repos/pncodes10/Phone-pilot/topics -f names[]=...`. Otherwise use the gear icon next to
     "About".
  - Effort: 10 min. Measure: the repo appears on https://github.com/topics/android-testing and similar pages (check
    after a day).
- [ ] **A3. Social preview image** 🔒 GATE (repo settings)
  1. Claude makes `docs/listing/img/social-preview.png`, 1280×640, under 1 MB: the paper-plane icon, "Phone Pilot",
     the pitch line, and three chips ("deny by default", "biometric-confirmed", "24 h pairing"). Dark background,
     with text readable at 400 px wide.
  2. Owner: Settings → General → Social preview → Edit → Upload.
  3. Check how the card renders by pasting the repo link into a private X or LinkedIn draft (don't post).
  - Effort: 1 h.
- [ ] **A4. README badges and links** (repo change, no gate beyond the normal commit)
  1. Add one badge row under the title: latest release
     (`https://img.shields.io/github/v/release/pncodes10/Phone-pilot`), PyPI version, licence MIT, the Glama score
     badge (after C2; required for C3), "Get it on Obtainium" (after B3), the IzzyOnDroid badge (after B4).
  2. Link the download page (B1) and `docs/security.md` from the first screen of the README.
  3. Keep the "independent project, not made or endorsed by Anthropic" line where it is.
  - Effort: 20 min.
- [ ] **A5. Discussions plus a pinned FAQ** 🔒 GATE (repo settings, public post)
  1. Owner: Settings → General → Features → Discussions.
  2. Categories: Announcements, Q&A, Show and tell, Ideas. Keep bug reports in Issues (the issue forms already
     exist).
  3. Post "Welcome: what Phone Pilot is, and the security model" with the FAQ from section 5.2, then pin it.
  4. Link Discussions from the README "More" section.
  - Effort: 30 min. Measure: Discussion views and questions a week.
- [ ] **A6. Release notes that sell trust** (repo change; editing existing releases is the owner's job)
  1. Add to `docs/releases/<ver>.md` (template for every release): a "Security" section (what changed and what is
     enforced), the APK SHA-256, the signing-certificate SHA-256 (from 0.27: `7E:50:8A:2A…50:B7:6A:5E`, the new release key; up to 0.26: `4ea4dedb…d007`) and
     a link to `docs/security.md`.
  2. Owner, optional: paste the 0.24 notes with checksums into the existing 0.24 release.
  3. Keep the asset name `PhonePilot.apk` stable. Obtainium, IzzyOnDroid and the README link all depend on it.
  - Effort: 20 min.
- [ ] **A7. Good first issues** (optional, after launch week): label 3-5 small issues (`good first issue`, `help
  wanted`), for example "test on a Pixel or Xiaomi and report the notification-shade check". Contributors from
  launch threads need somewhere to start.

**Pitfalls:** don't buy stars or join "star for star" schemes. Topics must describe the project; stuffing them can
look like spam. Don't put "Claude" in the repo name or description in a way that suggests a product of Anthropic.
**Measure (weekly):**
- `gh api repos/pncodes10/Phone-pilot --jq .stargazers_count`
- `gh api repos/pncodes10/Phone-pilot/traffic/views`
- `.../traffic/popular/referrers` (which site sent people)
- `.../traffic/clones`
- `gh api repos/pncodes10/Phone-pilot/releases --jq '.[]|[.tag_name,.assets[0].download_count]'`

Traffic data covers only 14 days, so record it weekly (section 5.3).
**Effort:** about 3 h in total.

---

### B. Android app channels (and Google's developer verification)

**Why:** "download an APK from a GitHub release" is the step where Android users hesitate most. Trusted channels
add credibility and automatic updates. IzzyOnDroid shows its own security scan results (check), which suits our
security story. **Audience:** open-source Android users, privacy-minded developers, F-Droid-client users.
**Prerequisites:** fastlane metadata (B2), the stable APK name, a stable signing key (already the case).

- [ ] **B1. Download page on GitHub Pages** (repo change, then a 🔒 GATE to merge to `main`)
  1. Claude writes `docs/download.md` (`title: Download Phone Pilot`):
     - The big button: `https://github.com/pncodes10/Phone-pilot/releases/latest/download/PhonePilot.apk`.
     - "Get it on Obtainium" (B3) and, later, "Get it on IzzyOnDroid" (B4).
     - **Verify your download:** the signing-certificate SHA-256 and how to check it (`apksigner verify
       --print-certs`, or AppVerifier (check)).
     - **Only official sources:** GitHub Releases, IzzyOnDroid, or Obtainium pointing at GitHub. "Don't install
       Phone Pilot from APK mirror sites."
     - Install steps, including "Allow restricted settings" on Android 13 and later (copy the README wording).
     - "Before you install": a five-line security summary linking `security.html`, including the best-effort
       limits.
     - A placeholder for the 2027 developer-verification note (B6).
  2. Link it from `docs/index.md`, the README and the repo's Website field (A2).
  3. Ship it to `main` (it goes live on Pages); check the URL loads without sign-in.
  - Effort: 1-2 h. Measure: referrers to the repo from `pncodes10.github.io`; release download counts.
- [ ] **B2. Fastlane metadata in the repo** (repo change, no outward action)
  1. Create `fastlane/metadata/android/en-US/`:
     - `title.txt`: `Phone Pilot`
     - `short_description.txt` (≤ 80 characters): the short pitch from section 1.3
     - `full_description.txt`: adapt the long description in `portal-answers.md`, make it agent-neutral ("an AI
       agent", not "Claude"), and include the security model and its best-effort limits
     - `images/icon.png` (512×512 from `.claude-plugin/icon.png`)
     - `images/phoneScreenshots/1.png` and onwards (assets 4, 5, 6, then 01-03)
     - `changelogs/28.txt` (0.24 notes, ≤ 500 characters (check))
  2. Run `scripts/check_plugin_files.py`: images are allowed in the plugin folder, but confirm the file count stays
     under 512.
  - Effort: 1-2 h.
- [ ] **B3. Obtainium link** (repo change; testing on the phone needs the owner)
  1. Obtainium can add any GitHub-release app directly. Raw link:
     `obtainium://add/https://github.com/pncodes10/Phone-pilot`. Clickable web redirect:
     `https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/pncodes10/Phone-pilot`.
     Badge image: `https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png`
     (verified to exist).
  2. Owner tests on the phone: install Obtainium, open the link, and check it finds 0.24 and `PhonePilot.apk`.
     Note whether the in-app updater and Obtainium clash. Suggest Obtainium users turn off the in-app auto-update
     (check how the two behave together).
  3. Add the badge to the README (A4) and the download page (B1).
  4. **Later (not before about 2027-03-03):** the crowdsourced list at apps.obtainium.imranr.dev only accepts apps
     whose repo has **at least 35 stars** and is **at least 4 months old** (repo created 2026-11-03). Then open a
     PR adding `public/data/apps/simple/dev.phonepilot.json`
     (`{"id":"dev.phonepilot","url":"https://github.com/pncodes10/Phone-pilot","author":"pncodes10","name":"Phone Pilot"}`)
     🔒 GATE.
  - Effort: 30 min now, plus 30 min later.
- [ ] **B4. IzzyOnDroid inclusion request** 🔒 GATE (public request)
  - Requirements as reported for the IzzyOnDroid policy. izzyondroid.org and codeberg.org were not reachable from
    this sandbox, so read the live policy first (check):
    - The app must be open source under a free licence (MIT: yes).
    - The APK must come from the project's own releases (GitHub Releases: yes).
    - Size about 30 MB at most (265 KB: yes).
    - Fastlane metadata in the repo: short and full description, icon, screenshots (B2).
    - No proprietary trackers or ads (none).
    - Their scanner flags Google's encrypted "dependency info" signing block. Our CI builds without Gradle
      (`aapt`/`dx`/`apksigner`), so the block should be absent; confirm with a signing-block check on the 0.24
      APK.
  1. Read https://izzyondroid.org/docs/general/AppInclusionPolicy/ and
     https://izzyondroid.org/contributing/NewAppInclusions/ (check the current tracker; reports point to
     https://codeberg.org/IzzyOnDroid/repodata/issues with an "[AppRequest]" template, which needs a Codeberg
     account).
  2. Fill in the template:
     - app name and repo URL;
     - that the owner is the developer;
     - licence MIT;
     - where the APK is (`releases/latest/download/PhonePilot.apk`);
     - short description from B2;
     - the policy checklist.
  3. Disclose up front, in the request:
     - "Uses an AccessibilityService to let a paired AI agent operate the apps the user allows, for testing their
       own apps.";
     - the network destinations (relay, GitHub updater, optional api.anthropic.com with the user's key);
     - the in-app updater, which can be switched off.
     Expect possible anti-feature labels and accept them without arguing. Likely "NonFreeNet" for the
     maintainer-run relay (check), and maybe one for the optional Anthropic API.
  4. Answer the maintainer's questions within 48 h. After inclusion, add the badge (A4, B1) and the "Download from
     IzzyOnDroid" line to the README.
  - Pitfalls: don't argue about labels. Don't ask for a faster review. Make sure the metadata matches the app
    ("AI agent" wording).
  - Measure: IzzyOnDroid shows download stats for its repo (check); referrers.
  - Effort: 1 h to file, plus follow-ups. Review takes days to weeks (check).
- [ ] **B5. F-Droid (later, not this month)** 🔒 GATE. Assessment as in LAUNCH_PLAN 5.3, plus:
  - F-Droid builds from source on its own servers with Gradle (`android-app/` has Gradle files; our CI uses
    `build_apk.sh`, so the Gradle build needs a test).
  - **Signing-key issue:** by default F-Droid signs with *its* key, so its APK can't update over the GitHub one and
    vice versa. It also creates a second certificate to register for developer verification (B6). The better path
    is **reproducible builds with the developer's signature**:
    - F-Droid rebuilds the app and compares it with our signed APK;
    - when the two match, it publishes ours (metadata `Binaries:` plus `AllowedAPKSigningKeys:`).
    That keeps one key everywhere. It needs a deterministic build (pinned build tools, no timestamps).
  - The self-updater has to be turned off in the F-Droid build (a build flag) or labelled.
  - Submit through a merge request to `fdroiddata` on GitLab (check the current process).
  - When: after IzzyOnDroid, and only if users ask. Effort: 1-2 days.
- [ ] **B6. Android developer verification: register before enforcement reaches India** 🔒 GATE (identity, $25)
  - **What Google has announced** (developer.android.com, checked 2026-12-09):
    - Enforcement began **30 Sep 2026** in **Brazil, Indonesia, Singapore and Thailand**, for apps from
      *participating stores* on certified devices running Android 8 or later.
    - It expands "globally for all apps on certified Android devices in **2027**". No India date is published
      (check monthly).
    - Sideloaded apps and non-participating stores are **not yet** affected, but Google recommends registering
      before the global rollout.
  - **What it means for our users once it applies:**
    - An app from an *unregistered* developer can be installed or updated only through ADB, or after the user
      turns on the **advanced flow**: a one-time set-up with Developer options on, a check that nobody is coaching
      them, a restart, a 24-hour wait and biometric confirmation.
    - Updates to an unregistered app fail if the advanced flow is off.
    - Most of our users are developers and could cope. But it is real friction, and an "unverified developer"
      warning hurts a security-first pitch.
  - **Account options:**
    - **Android Developer Console, full distribution:** $25 one-off (about ₹2,100-2,400 depending on the rate
      (check)), with government ID. Register package name `dev.phonepilot` with the CI signing-certificate SHA-256.
      This is the right one for a public app.
    - **Limited distribution:** free, no government ID, but **up to 50 devices** (the official page says 50, not
      20), installed by QR code or link handshake. It doesn't fit a public download. A limited account can later be
      upgraded to full, but not the reverse.
    - The Play Console can also register apps, but keep verification separate from any Play experiment (risk R4).
  - **Steps:**
    1. Owner creates an account at https://android.google.com/developerconsole (2-Step Verification, payments
       profile, ID).
    2. Register package name `dev.phonepilot` and add the certificate SHA-256 (full value from
       `apksigner verify --print-certs` on the 0.24 APK, shown in the CI log).
    3. If F-Droid later re-signs (B5), add its certificate too; IzzyOnDroid ships our APK, so no extra key.
    4. Check status in the console's Package names tab.
    5. Update the download page (B1): "Phone Pilot is registered with Android developer verification."
  - **Date:** do it in **January 2027** (target: by **2027-01-31**). In any case it must be done before Google
    announces an India date or a global date, whichever comes first. Re-check https://developer.android.com/developer-verification
    on the first of each month (section 5.3).
  - **Why not wait:** registration is cheap, and Google warns that losing the signing key makes registration
    impossible. Before registering, confirm the CI keystore is backed up offline by the owner.
- [ ] **B7. Google Play: an optional later experiment, not part of the launch.**
  - Play's AccessibilityService policy says that use of the API that lets an app "autonomously initiate, plan and
    execute actions or decisions is strictly prohibited". The only exemption is for genuine accessibility tools
    (`isAccessibilityTool`) helping people with disabilities.
  - Phone Pilot is exactly an agent acting through accessibility, so a Play listing is very likely to be refused.
    A violation can suspend the app or the developer account.
  - The policy summary was clarified on **29 Oct 2026** (check the full text; support.google.com was not reachable
    from this sandbox).
  - New personal Play accounts also need a closed test with **at least 12 testers opted in for 14 days in a row**
    before production (Google help page, via search).
  - Recommendation: don't. If the owner still wants to try, use a separate Play account from the ADC identity in
    B6. Read the full policy first, and treat a closed test as the only real check.
- [ ] **B8. Galaxy Store: maybe, later** (check Samsung's accessibility-app rules). **Avoid APK mirror sites**
  (APKMirror, APKPure and similar): we can't control the signing there, and they confuse the "only official
  sources" message. If a mirror lists the app, don't promote it; the download page says which sources are ours.

**Pitfalls:**
- Every channel must ship the **same** signed APK.
- Never post a debug-signed build.
- Keep the APK name and package name stable.
- The Android 13+ "restricted settings" step can differ for apps installed by store clients that use the session
  installer (check). Update the install steps per channel if so.

**Effort (total for B1-B4 and B6):** about 1 day of work spread over 3 weeks, plus waiting time.

---

### C. MCP ecosystem

**Why:** developers using Cursor, VS Code or Claude Desktop find servers through the Registry and directories.
These listings are permanent and searchable, unlike posts. **Audience:** MCP users and builders.
**Prerequisites:** A1 (registry and PyPI at 0.20.2), A2 (description).

- [ ] **C1. Official MCP Registry: verify after A1**
  - Already listed as `io.github.pncodes10/phone-pilot` (verified via
    `https://registry.modelcontextprotocol.io/v0/servers?search=phone-pilot`). It is at 0.19.0 and needs A1.
  - Next release, repo change: make the `server.json` description match the positioning. Proposed:
    "Test the Android app you're building on your own phone through the Phone Pilot app, with on-phone permissions."
    Check the registry's length limit (it is a short field) (check).
  - Several directories (PulseMCP, Glama and others) are reported to import from the Registry. That makes it the
    most useful single listing.
- [ ] **C2. Glama: find or claim the listing** 🔒 GATE (account)
  1. Search https://glama.ai/mcp/servers for "phone-pilot" (glama.ai was not reachable from this sandbox). Glama
     indexes public GitHub servers by itself (check).
  2. If it isn't listed, use "Add Server". If it is, owner signs in with GitHub and claims it.
  3. Check the score page. Its checks (licence, README, tool descriptions, a working start-up) are mostly covered
     already (check).
  4. Copy the score badge markdown into the README (A4). **awesome-mcp-servers requires a Glama backlink** (C3).
  - Effort: 30 min.
- [ ] **C3. awesome-mcp-servers (punkpeye) PR** 🔒 GATE (PR on another repo)
  - Verified rules (CONTRIBUTING.md):
    - fork, then edit `README.md`;
    - one line, in the right category;
    - keep alphabetical order within the category;
    - **the PR must include a backlink to the Glama listing** (a README badge counts), and the PR description must
      say where it is.
  - Category: there is **no "Mobile / Device control" section** (the old draft guessed it). Android device servers
    (mobile-mcp, adb-mcp, android-mcp-server, droidmind) are under **💻 Developer Tools**. Put ours there, placed
    alphabetically by `owner/repo`.
  - Line (current format, verified):
    ```
    - [pncodes10/Phone-pilot](https://github.com/pncodes10/Phone-pilot) [![pncodes10/Phone-pilot MCP server](https://glama.ai/mcp/servers/pncodes10/Phone-pilot/badges/score.svg)](https://glama.ai/mcp/servers/pncodes10/Phone-pilot) 🐍 🏠 🍎 🪟 🐧 - Test the Android app you're building on your own phone without ADB: an accessibility-service app with deny-by-default, biometric-confirmed permissions, plus an MCP server with numbered screen reads, batches, YAML tests and build installs. Encrypted relay or Wi-Fi bridge.
    ```
    (Use the exact Glama URL from C2.)
  - PR title: `Add pncodes10/Phone-pilot (Android app testing on a real phone, no ADB)`. PR body: what it is, the
    Glama listing URL, and "the README carries the Glama badge".
  - Pitfalls: one server per PR; follow the punctuation; don't ping maintainers. A merge can take weeks (check).
  - Effort: 30 min.
- [ ] **C4. PulseMCP: no action unless submissions reopen.** Several sources say PulseMCP paused direct
  submissions in Sept 2026 and imports from the official Registry (check on https://www.pulsemcp.com/submit). After
  A1, search pulsemcp.com for "Phone Pilot" each week. If the submit form is open, submit the GitHub URL and the
  short description 🔒 GATE.
- [ ] **C5. mcp.so** 🔒 GATE (account)
  - Submit at https://mcp.so/submit (check): name, GitHub URL, and the description from C3 without the badge.
  - Use the **free** listing. Don't pay for "verified" or featured slots: there's no evidence it helps a developer
    tool, and it looks bad if noticed.
  - Effort: 15 min.
- [ ] **C6. Smithery: skip unless it is confirmed live.**
  - Several reports from Oct 2026 say Smithery stopped listing local stdio servers from `smithery.yaml` and that
    its accounts, API and CLI shut down on **31 Oct 2026** (check https://smithery.ai).
  - If it is still running, local servers reportedly need an MCPB bundle (`smithery mcp publish ./server.mcpb`).
    That is a new build artefact; decide then.
- [ ] **C7. Watch for others, don't chase them.** Many "submit your MCP server" sites are SEO farms. Only list where
  the site shows real traffic or developers actually use it. Ignore anything that charges for a listing.

**Measure:** GitHub referrers (glama.ai, mcp.so, github.com/punkpeye), PyPI downloads (pypistats.org/packages/
phone-pilot-mcp (check)), Glama score.
**Effort:** about 2 h plus waiting.

---

### D. Claude ecosystem

**Why:** Claude Code users are the largest group of agent-using developers we can reach directly, and the plugin
installs in one command. **Audience:** Claude Code and Claude Desktop users.
**Prerequisites:** the directory result (D1) decides how we describe the plugin in D3 and in section E posts.

- [ ] **D1. Claude directory: follow the 0.20.2 result** (portal actions are the owner's 🔒 GATE)
  - Status: 0.19.0 refused (automation scope, plus an undeclared server). 0.20.1 no longer flagged automation, only
    sandbox-widening advice and an install line. Both were fixed in 0.20.2, which was resubmitted 2026-12-09.
  - Verified from the submission docs:
    - A refusal stops one version.
    - An appeal is possible **once per decision**, from **Submissions → the plugin → Appeal this decision**.
    - "A new commit replaces the version, and the appeal no longer applies."
    - A *rejected* submission can be appealed only before you edit or resubmit it.
  - **Outcomes:**
    1. **Passes:** select **Publish** (by default a reviewer publishes the first version). Record the date in
       LAUNCH_PLAN 4.3. Check the **Usage** tab weekly (installs, runs, errors).
    2. **Held for a reviewer:** wait. Don't push changes to `directory-plugin/` on `main` meanwhile (a new commit
       starts a new scan).
    3. **Refused again:** send the appeal from `portal-answers.md`, after changing its heading and first line to the
       refused version (0.20.2). Add one sentence: "The earlier automated finding about open-ended automation was
       no longer raised for 0.20.1, and the remaining two findings were fixed in 0.20.2." Then **freeze
       `directory-plugin/` on `main`** until the appeal is answered, because a new commit voids the appeal.
  - Pitfall: a refused or held plugin is not "in the directory". Until it is live, posts say "install from GitHub".
  - Effort: 15 min per check.
- [ ] **D2. After listing:** add one line to the README and the download page: "Also available in the Claude
  directory as a community plugin (skill only; the MCP server installs from GitHub or PyPI)". Never write "verified"
  or "official". Update the r/ClaudeAI and r/ClaudeCode drafts with the listing link.
- [ ] **D3. awesome-claude-code (hesreallyhim)** 🔒 GATE (owner's own submission)
  - Verified rules:
    - **no PRs**: use the web issue form "Recommend a Resource" (`recommend-resource.yml`);
    - **a human must submit it**, not Claude and not `gh`;
    - the repo must be at least 14 days old with continued development (ours: created 2026-11-03, active), or have
      at least 100 stars;
    - one resource per submission;
    - the description is 1-3 sentences, 10-500 characters, with no sales language, no "you" and no emojis.
  - Fields:
    - **Display name:** `Phone Pilot`
    - **Category:** `Testing` (alternative: `Remote Control, Notifications & Voice I/O`; Testing fits the
      positioning better)
    - **Link:** `https://github.com/pncodes10/Phone-pilot`
    - **Author name:** `pncodes10`; **Author link:** `https://github.com/pncodes10`
    - **Description:**
      `Claude Code plugin, MCP server and Android app for testing apps under development on a real Android phone without ADB. Claude installs debug builds, taps through flows, times screens and saves YAML tests that replay without AI. Access is set on the phone: apps and websites are blocked until allowed, changes need biometric confirmation, and pairing codes expire after 24 hours.`
    - Tick the checklist honestly. Leave the trap box unticked.
  - Timing: after D1 has a result (either way), so that the README states the directory status correctly.
  - Effort: 15 min.
- [ ] **D4. Agent-skills lists** 🔒 GATE (each)
  1. **heilcheng/awesome-agent-skills** (verified to exist; it links agent-skill.co): read its CONTRIBUTING first
     (check), then add the `phone-pilot-test` line from `community-lists.md`, reworded as in section 7.
  2. **skills.sh** (Vercel's `skills` CLI directory): it is unclear how skills get listed (possibly from install
     counts) (check). Test locally whether `npx skills add pncodes10/Phone-pilot` finds `skills/phone-pilot-test`.
     If it does, add that install line to the README.
  - Pitfall: the skill on its own doesn't work. Every listing must say it needs the Phone Pilot app and the MCP
    server.

**Measure:** directory Usage tab; referrers from github.com/hesreallyhim; plugin installs aren't counted elsewhere.
**Effort:** about 1 h plus waiting.

---

### E. Developer communities

**Why:** this is where the core audience talks, and where honest feedback comes from. It is also where
self-promotion is policed hardest. **Audience:** see each item.
**Prerequisites for all of them:**
- A1 and A2 done.
- The launch drafts refreshed (E0).
- At least the Permissions screenshot (asset 4).
- The owner free for 3-4 hours after posting, to answer comments.
- Post from the owner's **own, established accounts** only. Never create new accounts to post, and never ask
  friends to upvote.

- [ ] **E0. Refresh `docs/outreach/launch-posts.md`** (repo change, no outward action)
  - Rewrite each draft around section 1.3 (the list of what is outdated is in section 7).
  - Every post gets:
    - the "built for testing your own apps" line;
    - the permissions paragraph;
    - one best-effort sentence;
    - "independent project".
  - Add new drafts: r/ClaudeCode, r/SideProject, Cursor forum, XDA, plus a "QA engineers" variant.
  - Effort: 1-2 h.
- [ ] **E1. r/mcp** 🔒 GATE. Audience: MCP builders, who are the most tolerant of tool posts.
  1. Read the sidebar rules and pinned posts (reddit.com was not reachable from this sandbox, so the rules are
     unverified (check)).
  2. Post the refreshed r/mcp draft. Lead with the tool design and the "permissions enforced server-side on the
     device" angle. Include the `uvx` line and the Registry name.
  3. Stay in the thread for 2 h.
  - Measure: upvotes and comments; referrers from reddit.com. Effort: 30 min plus replies.
- [ ] **E2. r/ClaudeCode** 🔒 GATE (check rules; showcase posts with a flair are reportedly common (check)).
  - Draft: the plugin install line, one prompt example, the security paragraph, the GIF.
  - Post after D1 has a result, so the post can say "in the directory" or plainly "install from GitHub".
- [ ] **E3. r/ClaudeAI** 🔒 GATE.
  - Third-party summaries disagree on whether project posts are allowed freely, need a flair, or go in designated
    threads. One mentions a karma minimum of about 100 (check all of this on the sidebar; ask the mods if it's
    unclear).
  - Use the "Built with Claude" or showcase-type flair if one exists. Say how Claude was used, and that it works
    with other MCP clients too.
  - Post 3-4 days after E2, not the same day (cross-posting the same text looks like spam).
- [ ] **E4. r/androiddev** 🔒 GATE. Audience: the core Android devs. The most sceptical of AI and of accessibility
  apps.
  - The old draft assumes a weekly self-promotion thread or an "I made this" flair (check the current rules).
  - Use the technical r/androiddev draft: limits first, then the permissions model, then known gaps (FLAG_SECURE,
    Flutter, WebViews).
  - Expect "accessibility apps are malware vectors". Answer with the security model, the open source and the
    best-effort list (FAQ 5.2). Don't argue.
  - Post only after B1 (download page with checksum) and ideally B4 (IzzyOnDroid), so the APK is credible.
- [ ] **E5. r/SideProject** 🔒 GATE (check rules). Light audience, easy to post to. Use it as a softer warm-up the
  week before HN, not as a main channel.
- [ ] **E5b. QA communities (added after research):** r/QualityAssurance and r/softwaretesting (check both sets of
  rules; many ban tool promotion outside designated threads). They reach audience 2. The angle: "YAML tests that
  replay without AI; the agent writes them for you". If promotion is banned, skip them.
- [ ] **E6. Hacker News: Show HN** 🔒 GATE. Audience: broad, technical and security-literate. One shot.
  - Verified rules (showhn.html, via search):
    - it must be something people can try (no landing pages, sign-up walls or plain blog posts);
    - don't ask for upvotes;
    - if it isn't ready to try, don't post.
    We qualify: the APK and `uvx` work without an account.
  - **Title:** `Show HN: Phone Pilot – let an AI agent test your Android app on your own phone`
    (agent-neutral; mention Claude Code, Cursor and others in the text).
  - **Link:** the GitHub repo (not the Pages site).
  - **Text:** the refreshed Show HN draft, with this order:
    - the problem;
    - how it works (accessibility service, numbered screen, batches, YAML);
    - **the security model in 5 lines, plus the best-effort limits in 1 line**;
    - "MIT, no accounts";
    - what feedback we want.
  - **When:** a weekday morning US Eastern time (common advice (check)), and **not** between 22 Dec and 2 Jan.
    Planned for week 4.
  - Prerequisites: A1-A4, B1, E0, the Permissions screenshot in the README, and the owner free for the whole day.
  - Pitfalls:
    - HN is quick to punish overclaiming ("secure") and marketing tone. Answer the hard security questions
      straight, and admit limits.
    - Don't repost if it sinks. A repost is allowed only after significant changes (check the FAQ).
  - Measure: referrers from news.ycombinator.com; stars that day.
  - Effort: 1 h prep, plus a day of replies.
- [ ] **E7. XDA Forums** 🔒 GATE. Audience: Android power users and developers.
  - Post a [DEV]-style thread in the Android apps section. The rules page found is from 2012 (check the current
    "read first" sticky). The rules expect screenshots and ban placeholder threads.
  - Body: the Izzy- or F-Droid-style description from B2, screenshots, the download-page link, the security model,
    and a changelog section to keep up to date.
  - Pitfall: XDA readers will try it on unusual ROMs. Be ready for "doesn't work on MIUI/HyperOS" reports (the
    troubleshooting notes cover Xiaomi).
  - Effort: 1 h plus upkeep.
- [ ] **E8. Discord communities** 🔒 GATE (each)
  - Candidates (check each server's #showcase or #self-promo rules): the Anthropic/Claude developers Discord, the
    MCP community Discord, and Android dev servers.
  - Post once in the showcase channel only, with a 3-line summary, the GIF and the link. Never DM people.
  - Effort: 15 min each.
- [ ] **E9. Cursor forum, Showcase category** 🔒 GATE
  - https://forum.cursor.com/c/showcase/9 is for "what you've built using Cursor or to share with other Cursor
    users", and the forum FAQ allows posting "only your own stuff" (via search).
  - Draft: the Cursor MCP config (`uvx --from "phone-pilot-mcp[relay]" phone-pilot-mcp` with `PHONE_PAIRING`), one
    prompt, the security paragraph.
  - This post proves the agent-neutral claim, so do it.
  - Effort: 30 min.

**Rules and pitfalls for all of E:**
- One post per community per launch.
- Space them out (section 4).
- Write each one natively for its community; don't paste the same text everywhere.
- Answer every top-level comment.
- Disclose that you are the author in the first line.
- Reddit communities often expect members to take part beyond their own posts (the "9:1" guideline is cited
  widely (check)). In the week before, the owner comments helpfully in r/androiddev and r/mcp threads, without
  linking.

**Measure:** referrers per site, stars per day, issues opened by new users, quality of feedback (record it in
section 5.3).

---

### F. Launch platforms

**Why:** a one-day spike plus a permanent listing page that ranks in search. They matter less than HN and Reddit for
a developer tool, but are cheap once the assets exist. **Audience:** early adopters, tool collectors, search.
**Prerequisites:** B1 (download page), B4 filed (ideally accepted), D1 result, assets 4-8 (the video helps PH most),
E6 done or scheduled. Don't launch here first.

- [ ] **F1. Product Hunt** 🔒 GATE
  - Prepare (field limits are not verified (check in the PH launch form)):
    - name;
    - tagline, about 60 characters: `Let an AI agent test your Android app on your own phone`;
    - description: pitch + 3 key messages;
    - topics: Android, Developer Tools, Artificial Intelligence, Open Source;
    - gallery: social preview, Permissions screenshot, status strip, ask_user card, saved script;
    - the YouTube video (G1);
    - links: GitHub and the download page;
    - "Free and open source".
  - **First comment (maker):** why it exists, how it works, the security model, the best-effort limits, what
    feedback is wanted.
  - Schedule: Product Hunt lets you schedule ahead (check). Pick a Tuesday to Thursday in **week 5 or later**, not
    the same day as Show HN.
  - Pitfalls:
    - Asking for upvotes breaks PH rules and gets penalised. Tell people "we're live", never "please upvote".
    - Paid "hunter" or upvote services: no.
    - Don't use "Claude" in the name or tagline.
  - Measure: PH referrers, stars, downloads. Effort: 3 h prep, plus a day of replies.
- [ ] **F2. DevHunt** 🔒 GATE. A developer-tools-only launch site, with GitHub sign-in.
  - Reports say a free listing is permanent and a weekly launch slot may be paid (check). Use the free listing.
  - Effort: 20 min.
- [ ] **F3. AlternativeTo** 🔒 GATE. Add Phone Pilot as an alternative to Appium, Maestro and mobile-mcp (check the
  current "suggest an application" process; it needs an account). Licence: Free / Open Source. Platforms: Android,
  macOS, Windows, Linux (the MCP server side). Tags: android-testing, ui-automation. This is a slow but long-lived
  search referrer. Effort: 20 min.
- [ ] **F4. Others: skip** unless one of the above shows strong results. That covers paid "submit to 100
  directories" services and launch sites that charge for listing.

---

### G. Content and social

**Why:** posts disappear in days; a good video and tutorial keep bringing search traffic ("AI agent test Android
app", "Android automation with Claude/MCP", "Claude Code Android emulator alternative"). **Audience:** developers
searching for how to do this.
**Prerequisites:** assets 4-6 (security screenshots), A1.

- [ ] **G1. YouTube demo, 60-90 s, narrated** 🔒 GATE (publishing)
  - Script (it extends `demo-script.md`):
    1. 0-10 s: "I build Android apps. Here's my coding agent testing one on my real phone."
    2. 10-25 s: **Permissions:** every app is off; switch on just my app; Save → review the changes →
       fingerprint.
    3. 25-55 s: the agent installs a debug build, taps through, the status strip shows each step, and the
       `ask_user` card rings.
    4. 55-70 s: a blocked request ("Let the agent control Clock?") → refused on the strip.
    5. 70-85 s: the saved script replays without AI; the YAML PASS table.
    6. 85-90 s: title card with the GitHub URL, "open source, independent project".
  - Record on a test phone with Do Not Disturb on. Check every frame for pairing codes and notifications.
  - YouTube fields:
    - **title:** "Let an AI agent test your Android app on your own phone (open source, no ADB)";
    - **description:** the pitch, the security summary, links (GitHub, download page, security model), chapters,
      "Not affiliated with Anthropic or Google";
    - **tags:** android testing, mcp, claude code, cursor, ai agent.
  - The vertical short version is step G4 (YouTube Shorts plus Instagram Reels).
  - Embed the video in the README and the download page.
  - Measure: views; referrers from youtube.com. Effort: 3-4 h.
- [ ] **G2. Tutorial article: "Testing my Android app with an AI agent, no ADB"** 🔒 GATE (publishing)
  1. Claude drafts it from the dev.to outline in `launch-posts.md`, with the order changed so the **security model
     is section 3**, before the walkthrough. Readers ask "what can it touch?" before "how fast is it?".
  2. Publish on **dev.to** first (the canonical copy; up to 4 tags (check): `android`, `testing`, `ai`, `mcp`).
     Cross-post to Hashnode and Medium with the canonical URL set to dev.to (check how each sets it).
  3. Include the "compare: ADB / Appium / Maestro / mobile-mcp / Phone Pilot" table from `docs/advanced.md`.
     Name competitors fairly (ADB-based tools can read logcat, we can't).
  - Effort: 3 h. Measure: article views; referrers.
- [ ] **G3. X and LinkedIn** 🔒 GATE
  - Refresh the 5-post thread in `launch-posts.md`: post 4 becomes the permissions post, with the Permissions
    screenshot.
  - LinkedIn: a single post (not a thread) with the video, aimed at QA and Android leads.
  - Post on the same day as G1 or G2, never on HN day (a different audience; a spread is better).
  - Pitfall: no tagging of @AnthropicAI or @Android implying a relationship. Hashtags are fine (#AndroidDev, #MCP).
- [ ] **G4. Instagram Reels and YouTube Shorts (one vertical clip, two platforms)** 🔒 GATE (publishing, each)
  - **Why:** the phone recording is already vertical (1080×2340), so one 30-45 s clip suits both feeds at almost no
    extra cost.
    - Shorts are indexed by YouTube search and show on the channel next to the G1 video.
    - Reels reach developers and students who follow Android and AI-tooling creators (check how much dev content
      the Reels feed shows; expect a small audience at first).
    - This is a reach-and-recognition channel, not where installs come from. Keep the effort small.
  - **Audience:** Android developers and CS students, AI-tool followers, people who saw a post elsewhere and want
    a 30-second look.
  - **Prerequisites:**
    - the trimmed demo MP4 (asset 2) and the new security screenshots or recording (assets 4-6);
    - B1 download page live (the bio link points there);
    - the G1 long video (Shorts can link to it as the related video (check the current Shorts linking
      feature));
    - an Instagram account. Use a **project account** ("phonepilot.dev" or similar, if free (check)) rather than
      the owner's personal one, set up as a Creator or Business account to get Insights (check).
  - **Vertical script, about 40 s** (cut from the existing demo plus a new 8-10 s permissions clip; no new UI
    needed):

    | Time | Picture (phone screen, full frame) | On-screen caption (burned in) |
    |---|---|---|
    | 0-2 s | **Hook:** the status strip appears and the agent's first tap lands in the app | "My AI agent is testing my Android app. On my real phone." |
    | 2-10 s | Permissions screen: the list of apps all **off**; switch on one test app; Save → change list → fingerprint | "Every app starts blocked until you allow it. Changes need my fingerprint." |
    | 10-24 s | Calculator demo: taps 12 × 7 = 84, the strip shows each action with Pause / Stop | "It reads the screen, taps and types. Each step shows here, with Pause and Stop." |
    | 24-30 s | The orange `ask_user` card rings; the person taps Done | "When a human is needed, it rings me and waits." |
    | 30-36 s | The saved script replays the same steps by itself | "Then it replays the flow after every build, without the AI." |
    | 36-42 s | End card: icon, "Phone Pilot · open source (MIT)", "Link in bio" (Reels) / "Full demo ↗" (Shorts) | "Built for testing your own apps. Independent project." |

    - Optional 3-4 s insert at 30 s: "Let the agent control Clock?" then "Blocked: Not an allowed app" on the strip
      (from asset 6). It is the strongest security moment if the clip still fits in 45 s.
    - Captions: burn them in (many people watch muted), high contrast, kept out of the bottom fifth and the right
      edge where the app's buttons sit. Also turn on the platform's auto-captions and correct them.
    - Audio: no voice needed. Use quiet royalty-free music from each app's own library, or none. Avoid trending
      copyrighted tracks (they can mute the clip on one platform but not the other).
    - Privacy check every frame as in `demo-script.md`: no pairing code, no notifications, no personal apps.
  - **Steps:**
    1. Claude makes the cut from the demo MP4 and the new clips, adds captions, and exports 1080×1920 (9:16) MP4,
       H.264. The 1080×2340 recording is cropped or letterboxed to 9:16 so the status strip stays visible. Under
       45 s.
    2. Owner reviews the clip on a phone screen, muted.
    3. **YouTube Short:** upload from the YouTube app or Studio.
       - Title: "AI agent tests my Android app on a real phone (every app blocked until I allow it)".
       - Description: the pitch, the GitHub link, the download page, the security model link, "Not affiliated
         with Anthropic or Google".
       - Link the G1 video as the related video.
       - Tags/hashtags: `#androiddev #shorts #opensource`.
    4. **Instagram Reel:** post from the project account.
       - Caption, first line: "My AI agent tests the Android app I'm building, on my own phone. Every app starts
         blocked until I allow it."
       - Then 2 lines (open source, works with Claude Code, Cursor and other MCP clients), then "Link in bio", then
         hashtags.
       - Cover frame: the Permissions screen with the caption.
       - Share to the feed: yes. Cross-post to Facebook: no.
    5. **Hashtags** (5-8; more looks spammy): `#androiddev #androiddevelopment #mobiletesting #qa #opensource
       #aiagents #mcp #claudecode`. `#claudecode` describes compatibility; never use tags or wording that suggest
       an Anthropic or Google account.
    6. **Bio link (Instagram):** one link to the **download page** (`https://pncodes10.github.io/Phone-pilot/download.html`).
       That page links GitHub, the security model and the APK checksum, so it serves both curious viewers and
       people ready to install. Bio text: "Open-source Android app testing with an AI agent · on-device
       permissions · MIT · not affiliated with Anthropic or Google". Don't use link-in-bio services that add
       tracking.
    7. Pin the clip on the Instagram profile. Add it to a "Demos" playlist on YouTube.
  - **Posting frequency and promotion rules:**
    - Launch: one clip in week 3 or 4 (same day as G1 or the article), then **at most one new clip a week**, and
      only when there's something new to show: a release feature, a user's use case, a "how the permissions work"
      explainer. Don't re-upload the same clip.
    - Each clip must stand alone as a useful demo, with no "follow for more" begging. No giveaways, no paid boosts,
      no buying followers or views. No mass-following, mass-commenting or DMing other accounts (both platforms
      restrict accounts for this (check the current community guidelines)).
    - Paid promotion of an accessibility-service app could trigger ad-policy review; it isn't needed. Don't boost.
    - Same honesty rules as everywhere (section 1.4): show the real app at real speed (or say "sped up"), and no
      "secure"/"safe" claims in captions.
    - Reply to comments within a day in launch week. Move detailed security questions to GitHub Discussions with
      a link.
  - **Measure (platform numbers only):** the app has no analytics and won't get any (owner's decision: no usage
    tracking). Use only:
    - views, watch time and retention from YouTube Studio and Instagram Insights;
    - GitHub traffic referrers (youtube.com, instagram.com / l.instagram.com);
    - GitHub release download counts;
    - PyPI downloads.
    A clip "worked" if referrers from these sites appear in the GitHub traffic in the week after posting. Views
    alone don't count.
  - **Effort:** 2 h for the first clip (cut, captions, two uploads, account set-up), then about 1 h per later clip.

- [ ] **G5. Newsletters** 🔒 GATE (each is one short email or form). Pitch: 2 sentences, the link, the security
  line. All of these are (check) for current submission routes:
  - **Android Weekly** (androidweekly.net): its site invites content submissions (check the form or email).
  - **Kotlin Weekly**: it took article submissions by email in the past. Better to pitch the G2 article than the
    app, since the app is Java.
  - **Console.dev** (developer tools newsletter; open-source tools welcome (check)).
  - **Changelog News** (changelog.com/news/submit (check)).
  - **PulseMCP's newsletter** or other MCP and AI-agent newsletters (check which take tips).
  - Send after G2 is published (newsletters prefer articles to repo links). One email each, no follow-up nagging.
- [ ] **G6. Keep it fresh.**
  - Each release with a user-visible change: release notes (A6), one X/LinkedIn post, and a Discussions
    Announcement.
  - Each month, consider a short article from real feedback ("What broke when an agent tested 5 open-source
    apps").

---

## 4. Sequencing (about 4 weeks, plus a launch tail)

Today is Wednesday 2026-12-09. The holiday fortnight (22 Dec - 2 Jan) has little traffic on HN, Reddit and PH, so
it is used for building content, not launching.

**Week 1, 10-16 Dec: foundations (mostly no audience yet)**
1. A1: republish PyPI and the Registry at 0.20.2.
2. A2 and A3: description, topics, social preview.
3. Assets 4-6: security screenshots (owner, on the phone).
4. B1 download page, B2 fastlane metadata, A4 badges, A6 release-note template, merged to `main`.
5. C2: Glama find or claim. C5: mcp.so.
6. D1: watch the directory result. Appeal only if 0.20.2 is refused (then freeze `directory-plugin/`).
7. E0: refresh the launch drafts (repo-only).

**Week 2, 17-21 Dec: listings and soft posts**
1. B3 Obtainium link tested; badge added.
2. B4: IzzyOnDroid request filed (it needs B2 on `main`).
3. C3: awesome-mcp-servers PR (needs the C2 badge in the README).
4. D3: awesome-claude-code form (after D1 has a result). D4: agent-skills lists.
5. A5: Discussions plus FAQ.
6. E1 r/mcp (Tue or Wed), E9 Cursor forum (a different day).

**Week 3, 22 Dec - 3 Jan: content (quiet period)**
1. G1: record and publish the video (publishing right after the holidays is fine too).
2. G2: draft the article; publish it around 30 Dec - 2 Jan, or hold it for week 4.
3. G4: cut the 40 s vertical clip and set up the project Instagram account (post it in week 4, with G1/G3).
4. Answer issues and Discussions; fix the first-user bugs.
5. Owner takes part in r/androiddev and r/ClaudeCode without linking.

**Week 4, 4-10 Jan 2027: main launch**
1. Tue 5 Jan: E6 Show HN (owner available all day).
2. Thu 7 Jan: E4 r/androiddev (if IzzyOnDroid is live or pending, say so).
3. Fri 8 Jan: E2 r/ClaudeCode; G3 X and LinkedIn thread with the video; G4 YouTube Short and Instagram Reel.
4. Same week: G5 newsletters (with the article link), E7 XDA thread.

**Week 5 onwards (tail)**
- E3 r/ClaudeAI (spaced 3-4 days after E2).
- E5 r/SideProject, E8 Discord showcases.
- F1 Product Hunt (Tue-Thu, mid-January, once the video and IzzyOnDroid are live).
- F2 DevHunt, F3 AlternativeTo.
- **B6 developer verification: register by 2027-01-31.**
- Around 2027-03-03, if ≥ 35 stars: B3 step 4 (Obtainium crowdsourced list).
- B5 F-Droid, only if users ask.

**Dependencies (must exist first):**
- A1 → C1, C3, E1, E9 (`uvx` must install the current version).
- B2 → B4 → (E4, F1).
- B1 → (E4, E6, F1, G1 description).
- C2 → A4 Glama badge → C3.
- D1 result → (D2, D3, E2, E3).
- Security screenshots → (A3, B2, E*, F1, G1).
- G2 article → G5 newsletters.
- E6 Show HN ≠ F1 Product Hunt on the same day.

---

## 5. Responses and maintenance

### 5.1 Replying to comments and issues
- **Speed:** on launch days, reply within 1 hour; otherwise within 48 h (issues) or 7 days (security reports, as in
  SECURITY.md).
- **Tone:** thank them, answer the actual question, link the exact doc section, admit limits. Never argue about
  whether accessibility apps are risky: agree that they are, and explain what we do about it.
- **Security reports in public threads:** thank the person, ask them to use private vulnerability reporting, and
  don't discuss details publicly until it's fixed.
- **Feature requests that widen the scope** ("let it run my banking app", "remove the biometric step"): decline
  politely. It's a testing tool and the guardrails are the point.
- **Never** paste a pairing code or ask for one. If a user posts theirs, tell them to tap **Forget this computer**
  and edit their comment.
- Turn good questions into FAQ entries (Discussions) and fixes into release notes.

### 5.2 FAQ seed (for the pinned Discussion, the download page and replies)
1. **Is this made or endorsed by Anthropic or Google?** No. It's an independent MIT project by pncodes10. It works
   with Claude Code and with other MCP clients (Cursor, VS Code, Claude Desktop).
2. **Do I need Claude?** No. Any MCP client works, as does the `phonectl` CLI. The optional on-phone agent uses your
   own Anthropic API key.
3. **Why does it need the accessibility service? Isn't that what malware uses?**
   - It's the only way an Android app can read the screen and tap in other apps without ADB, and yes, that power is
     why malware abuses it.
   - That's why Phone Pilot is open source and acts only in apps you switch on, confirmed with biometrics.
   - It can never touch Android Settings, password fields, uninstalling or itself.
   - Turn the service off when you aren't testing.
4. **What can the agent see?**
   - Only the screens of apps you allowed, and only when a command asks.
   - Password fields show as `••••`.
   - A screenshot shows whatever is on screen in an allowed app.
   - Some checks are best effort: the notification shade, the browser address bar, English uninstall wording.
     WebViews count as their host app. See docs/security.md.
5. **Can the agent change its own permissions?** No. Permissions change only on the phone, after you review the
   changes and confirm with fingerprint, face or screen lock. The agent can't read or control Phone Pilot's
   screens, and nothing runs while you confirm.
6. **What if my pairing code leaks?** It expires after 24 hours. **Forget this computer** cancels it at once. It only
   works while relay mode or the bridge is on, and even then only within your Permissions.
7. **Can the relay read my screen?** No. Messages are end-to-end encrypted with AES-256-GCM, keyed by the pairing
   code. The relay forwards ciphertext and stores nothing (source in `relay-worker/`). You can run your own relay or
   use the Wi-Fi bridge.
8. **What about prompt injection from on-screen text?** The agent is told to treat screen text as content, never
   instructions. More importantly, the phone's blocks apply whatever the agent decides.
9. **Why not on the Play Store?** Google Play's accessibility policy prohibits apps that use the accessibility API
   to act autonomously, unless they are accessibility tools for people with disabilities. Phone Pilot is a testing
   tool, so it ships as a signed APK from GitHub, IzzyOnDroid and Obtainium.
10. **Will Android's developer verification block it?** We plan to register as a verified developer before it
    reaches users outside the first four countries (rolling out globally in 2027). Until then, sideloading works as
    before. (Update this once B6 is done.)
11. **How do I know the APK is genuine?** Check the signing-certificate SHA-256 on the download page. Install only
    from GitHub Releases, IzzyOnDroid or Obtainium pointing at GitHub.
12. **How is it different from ADB, Appium, Maestro or mobile-mcp?**
    - No cable or wireless debugging, and it works away from your computer.
    - Access is limited on the device.
    - The cost: no logcat and no iOS.
    - ADB tools are better for emulators and CI farms.
    - See the comparison table in docs/advanced.md.
13. **iOS?** No. Apple doesn't let an app control other apps.
14. **Flutter, games, Compose?** Compose and normal views work well. Flutter and games can expose thin
    accessibility trees; then the agent uses labelled screenshots.
15. **Does it collect data?** No accounts, analytics or tracking. See PRIVACY.

### 5.3 Weekly metrics check (every Monday, 15 min; Claude can run it and append a row here)

| Week of | Stars | Views / uniques (14 d) | Top referrers | APK downloads (latest + all) | PyPI downloads (week) | Directory installs | Izzy | Issues / Discussions | Notes |
|---|---|---|---|---|---|---|---|---|---|
| 2026-12-07 | 0 | 24 / 17 | – | 3 (0.24) | n/a (0.19.0 only) | not listed | – | 0 | baseline |

Commands:
- `gh api repos/pncodes10/Phone-pilot --jq .stargazers_count`
- `gh api repos/pncodes10/Phone-pilot/traffic/views`
- `gh api repos/pncodes10/Phone-pilot/traffic/popular/referrers`
- `gh api repos/pncodes10/Phone-pilot/releases --jq '[.[].assets[0].download_count]|add'`
- `curl -s https://pypistats.org/api/packages/phone-pilot-mcp/recent` (not reachable from this sandbox (check))
- Directory: the portal's Usage tab.

Measurement stays platform-side only: GitHub, PyPI, the directory portal and each site's own post views. The
app gets no analytics or usage tracking (owner's decision).

Monthly additions:
- re-check https://developer.android.com/developer-verification for an India or global date (B6);
- re-check Play policy changes;
- prune dead listings.

---

## 6. Risks and mitigations

| # | Risk | Likelihood | Mitigation |
|---|---|---|---|
| R1 | **Negative security reaction** ("an AI that controls your phone = malware") on HN, r/androiddev or XDA | High | Lead with the permissions model and the testing scope. Publish the best-effort limits ourselves. Link the code. Recommend a test phone. Never use "secure/safe". Answer calmly; a sceptical thread that ends with "fair, they thought about it" is a win. |
| R2 | **Self-promotion removals or bans** on Reddit and Discord | Medium | Read each rulebook the day of posting. Use designated threads and flairs. Space posts days apart. Use the owner's established account; join in beforehand; disclose authorship. If removed, ask the mods politely once; never repost. |
| R3 | **Account bans / shadowbans** from new or low-karma accounts | Medium | No new accounts for promotion. No vote rings. No mass DMs. One post per community. |
| R4 | **Google Play policy:** a listing attempt leads to suspension of the app or the developer account | High if attempted | Don't publish on Play (B7). If ever tried, use a separate account from the developer-verification identity (B6). |
| R5 | **Android developer verification** blocks or warns on installs when enforcement reaches India or globally in 2027 | Certain to arrive; date unknown | Register with the ADC (full distribution) by 2027-01-31 (B6). Keep one signing key across channels (Izzy uses our APK; F-Droid only with reproducible builds). Back the keystore up offline. Explain it in the FAQ. |
| R6 | **Signing-key loss or a split** (F-Droid re-signing, a CI secret lost) | Low | Offline keystore backup (owner). Publish the certificate fingerprint on the download page and in releases. Reproducible builds before any F-Droid listing. |
| R7 | **Endorsement confusion** (posts read as "Anthropic's phone app") | Medium | Claims ledger (1.4). "Independent project" line in every post. Agent-neutral titles. Correct community posts that call it official, politely. |
| R8 | **Overclaiming leads to a credibility hit** (someone finds a bypass of a best-effort check) | Medium | Only claim what `docs/security.md` says. Name the best-effort parts. Have the private reporting route ready. Fix fast and credit the reporter in release notes. |
| R9 | **Claude directory refusal sticks** | Medium | Don't depend on it: GitHub, PyPI and the Registry stay the main install routes. Appeal once with the facts (D1). Never criticise the review publicly. Revisit if the project gets Verified status. |
| R10 | **A launch spike exposes bugs** on unusual phones (MIUI, ColorOS, old Samsungs) | High | Issue forms already collect app, Android and client versions. Triage daily in launch week. Patch releases. Add a "tested on" table to the README from reports. |
| R11 | **Relay abuse or cost spike** after launch (the shared Cloudflare Worker) | Low-medium | Per-room rate limits exist. Watch the Cloudflare dashboard in launch week. Document self-hosting the relay. Be ready to explain that the relay sees only ciphertext. |
| R12 | **Pairing codes leaked in public** (users pasting them in issues or posts) | Medium | The issue forms already warn. Reply template: "tap Forget this computer". Moderators can edit Discussions. |
| R13 | **Smithery, PulseMCP or other directories change rules or shut down** | Medium | Rely on the official Registry plus GitHub; treat the others as extras. |
| R14 | **Owner burnout or slow replies** after posting | Medium | One big launch per week at most. Claude drafts replies for the owner to approve. |

---

## 7. Outdated items in existing drafts (fix in E0, or as noted)

- **`launch-posts.md`, all drafts:**
  - Written before 0.23. The safety paragraphs mention only Stop/Pause, the password refusal and the skill's rules.
    Lead with **Permissions (deny by default, biometric-confirmed), 24 h pairing expiry and always-blocked areas**,
    and add a best-effort line.
  - Show HN says "plain Java, ~200 KB". The 0.24 APK is **265 KB**: write "under 300 KB".
  - r/ClaudeAI says "works from ... the Claude app via the relay". The on-phone tile is now **"AI agent"**, and the
    app is agent-neutral. Write "through the encrypted relay (the 'AI agent' switch in the app)".
  - Show HN title "let Claude test ...": use "let an AI agent test ..." and name Claude Code in the text.
  - r/mcp says "`uvx phone-pilot-mcp`". For relay pairing, the README uses
    `uvx --from "phone-pilot-mcp[relay]" phone-pilot-mcp`. Match the README, and only after A1 (PyPI is still at
    0.19.0).
  - The X thread, post 4: add permissions; post 1 "I let Claude test" → "my AI agent".
  - dev.to outline: move "Safety design" to section 3 and rename it "Security model".
- **`community-lists.md`:**
  - awesome-mcp-servers: the category "Mobile / Device control" doesn't exist. Use **Developer Tools**.
  - The line format now needs the **Glama score badge**, and the PR needs a Glama backlink.
  - Add the OS emojis 🍎 🪟 🐧.
  - Add "with on-phone permissions" to the description.
  - awesome-claude-code: it's an **issue form, not a PR**, and must be submitted by a human. Use category
    **Testing**, and no "Claude ... lets Claude" sales tone (see D3 text).
  - The "MCP Registry-based directories" note: Smithery may be shut down and PulseMCP submissions paused (C4, C6).
- **`demo-script.md`:**
  - The screenshot list lacks the **Permissions screen, the biometric confirmation and a refusal**, now the most
    important images.
  - The status-strip text "Claude: Tapping 'Save'…" may no longer match the app's wording (check on the phone).
  - "Claude rings the phone" → "the agent".
- **`directory-scope-email.md`:**
  - Historical (sent 2026-12-07). Its safety section predates 0.23 (it mentions only the `PHONE_APP` guard). Don't
    reuse it as a template.
- **`portal-answers.md`:**
  - The appeal heading says "for the 0.19.0 refusal". Per the directory docs, an appeal applies to one decision
    and a new commit replaces the version. If 0.20.2 is refused, retarget it to 0.20.2 (D1).
  - The screenshot captions say "Claude is tapping": fine for the Claude directory, but use agent-neutral captions
    elsewhere.
- **`docs/advanced.md`** (not a draft, but linked from posts):
  - "Tap **Start relay mode**, then **Share pairing code**".
  - "The pairing code stays the same until you tap 'New pairing code'". Codes now expire after 24 h; the button is
    **Forget this computer**; the tile is **AI agent**.
  - Fix before E6, since HN readers click through. (A separate repo task; not changed in this step.)
- **Owner brief vs sources:**
  - The brief said PyPI is at 0.20.2. PyPI and the Registry both still show **0.19.0** (A1).
  - The brief said a free hobbyist account covers 20 devices. Google's page says **50 devices**.

---

## 8. Sources verified on 2026-12-09

Fetched directly:
- MCP Registry API, Phone Pilot entry: https://registry.modelcontextprotocol.io/v0/servers?search=phone-pilot
- PyPI JSON for `phone-pilot-mcp` (0.19.0 only): https://pypi.org/pypi/phone-pilot-mcp/json
- GitHub API for the repo metadata, releases and traffic (`gh api repos/pncodes10/Phone-pilot...`)
- Android developer verification overview: https://developer.android.com/developer-verification
- Limited distribution accounts (50 devices, free, no ID): https://developer.android.com/developer-verification/guides/limited-distribution
- Register an app on an open-source registry: https://developer.android.com/developer-verification/guides/open-source-app-registration
- Verification FAQ ($25 full account, the advanced flow, ADB exempt, 2027 global): https://developer.android.com/developer-verification/guides/faq
- Claude directory, submit, appeal and publish docs: https://claude.com/docs/plugins/submit.md
- awesome-mcp-servers CONTRIBUTING (Glama backlink rule): https://github.com/punkpeye/awesome-mcp-servers/blob/main/CONTRIBUTING.md
- awesome-mcp-servers README (legend, Developer Tools section with Android servers): https://github.com/punkpeye/awesome-mcp-servers
- awesome-claude-code CONTRIBUTING (issue form, human-submitted, 14 days or 100 stars): https://github.com/hesreallyhim/awesome-claude-code/blob/main/CONTRIBUTING.md
- awesome-claude-code issue form fields and categories: https://github.com/hesreallyhim/awesome-claude-code/blob/main/.github/ISSUE_TEMPLATE/recommend-resource.yml
- Obtainium crowdsourced configs, contributing (35 stars, 4 months): https://github.com/ImranR98/apps.obtainium.imranr.dev/blob/main/CONTRIBUTING.md
- Obtainium badge image: https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png

Seen through search results only (the page itself was not reachable; details marked "(check)" above):
- IzzyOnDroid App Inclusion Policy: https://izzyondroid.org/docs/general/AppInclusionPolicy/ and requests: https://izzyondroid.org/contributing/NewAppInclusions/ , https://codeberg.org/IzzyOnDroid/repodata/issues
- Google Play AccessibilityService policy: https://support.google.com/googleplay/android-developer/answer/10964491 and the 29 Oct 2026 announcement: https://support.google.com/googleplay/android-developer/answer/18100766
- Play testing requirement for new personal accounts (12 testers, 14 days): https://support.google.com/googleplay/android-developer/answer/14151465
- Show HN rules: https://news.ycombinator.com/showhn.html
- GitHub social preview (1280×640, < 1 MB): https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/customizing-your-repositorys-social-media-preview
- F-Droid reproducible builds and developer signatures: https://f-droid.org/docs/Reproducible_Builds/ and https://f-droid.org/2023/09/03/reproducible-builds-signing-keys-and-binary-repos.html
- Cursor forum Showcase: https://forum.cursor.com/c/showcase/9 and its FAQ: https://forum.cursor.com/faq
- XDA forum rules (old page): https://forum.xda-developers.com/t/read-first-forum-section-rules-updated-9th-september-2012.1633868/
- PulseMCP and Smithery status (third-party reports): https://linklyhq.com/blog/mcp-server-directories , https://www.apideck.com/blog/mcp-server-directories
- awesome-agent-skills: https://github.com/heilcheng/awesome-agent-skills ; skills CLI: https://vercel.com/changelog/introducing-skills-the-open-agent-skills-ecosystem
- Android Weekly: https://androidweekly.net/

Not reachable and not verified at all: reddit.com subreddit rules (r/ClaudeAI, r/ClaudeCode, r/mcp, r/androiddev,
r/SideProject, r/QualityAssurance, r/softwaretesting), glama.ai, mcp.so, smithery.ai, pulsemcp.com, producthunt.com,
devhunt.org, alternativeto.net, pypistats.org, pncodes10.github.io. To check them in a later session, allow those
hosts in the environment's network settings, or check them by hand.
