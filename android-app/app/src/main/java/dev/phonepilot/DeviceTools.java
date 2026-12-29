package dev.phonepilot;

import android.os.SystemClock;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The tool set Claude uses to drive the phone. The same definitions are used by the
 * on-phone agent (sent to the Claude API) and by the Wi-Fi bridge (served to an MCP
 * server on your computer), so both modes behave identically.
 */
public final class DeviceTools {

    private final PilotService svc;

    private final Scripts scripts;

    DeviceTools(PilotService svc) { this.svc = svc; this.scripts = new Scripts(svc); }

    // ------------------------------------------------------------------ schemas

    public static JSONArray definitions() {
        try {
            JSONArray t = new JSONArray();
            t.put(tool("get_screen",
                    "Read the current screen as a short numbered list, one item per line, e.g. "
                    + "[5] Button \"Save\" (id=save_btn) @540,1820 [click]. Use the numbers with tap_id and "
                    + "type_text; they are only valid until the next screen read (every action returns a fresh "
                    + "screen, so you rarely need this). When the app exposes almost no items (games, drawing, "
                    + "web views) a labelled screenshot with numbered boxes and grid cells is attached.",
                    props("full", "boolean", "Old detailed listing of every element, for debugging",
                          "labels", "string", "Labelled screenshot: auto (default, only when few items), true, false")));
            t.put(tool("screenshot",
                    "Take a screenshot (JPEG, scaled down). Use it to check visual layout, images and colours. "
                    + "labels=true draws the numbered boxes from a fresh screen read. Coordinates in the image are "
                    + "scaled; the result gives the factor to convert back to real screen pixels.",
                    props("labels", "boolean", "Draw numbered boxes (renumbers the screen)")));
            t.put(tool("tap_id",
                    "Tap the item with this number from the latest screen. If the screen changed since the numbers "
                    + "were given out, nothing is tapped and an error with the new screen comes back.",
                    observe(props("id", "integer", "Item number, e.g. 5 for [5]")), "id"));
            t.put(tool("tap_text",
                    "Tap the visible item whose text, description or hint matches (case-insensitive; exact "
                    + "matches and clickable items win). Pass res_id to match a resource id instead or as well. "
                    + "Waits up to wait seconds (default 2) for it to appear, e.g. while the screen loads.",
                    observe(props("text", "string", "Text to match (contains, unless exact)",
                                  "res_id", "string", "Resource id, e.g. save_btn",
                                  "exact", "boolean", "Whole text must match",
                                  "wait", "number", "Seconds to wait for it to appear (default 2, 0 = don't)"))));
            t.put(tool("tap_element", "Old name for tap_id.",
                    observe(props("index", "integer", "Item number")), "index"));
            t.put(tool("tap", "Tap at real screen pixel coordinates.",
                    observe(props("x", "integer", "x in screen pixels", "y", "integer", "y in screen pixels")), "x", "y"));
            t.put(tool("long_press", "Long-press at real screen pixel coordinates.",
                    observe(props("x", "integer", "x in screen pixels", "y", "integer", "y in screen pixels",
                          "duration_ms", "integer", "Hold time, default 800")), "x", "y"));
            t.put(tool("swipe", "Swipe from (x1,y1) to (x2,y2) in real screen pixels.",
                    observe(props("x1", "integer", "start x", "y1", "integer", "start y",
                          "x2", "integer", "end x", "y2", "integer", "end y",
                          "duration_ms", "integer", "Duration, default 300")), "x1", "y1", "x2", "y2"));
            t.put(tool("drag", "Drag from (x1,y1) to (x2,y2) in one touch: press and hold still at the start, move, "
                    + "rest at the end, then lift. For drag-and-drop (reorder a list, move a home-screen icon). "
                    + "On the home screen it needs Permissions > Home screen on; drops near the top of the screen are refused.",
                    observe(props("x1", "integer", "start x", "y1", "integer", "start y",
                          "x2", "integer", "end x", "y2", "integer", "end y",
                          "hold_ms", "integer", "Hold at the start before moving, default 700, up to 10000",
                          "move_ms", "integer", "Time to move, default 600",
                          "drop_ms", "integer", "Rest at the end before lifting, default 200")), "x1", "y1", "x2", "y2"));
            t.put(tool("scroll", "Scroll the screen. 'down' reveals content further down the page.",
                    observe(enumProp("direction", "down shows content further down the page", "up", "down", "left", "right")), "direction"));
            t.put(tool("type_text",
                    "Type into a text field. Choose the field with into (its hint, label or text, e.g. \"Title\"), "
                    + "res_id, or id (item number); otherwise the focused field is used. into/res_id wait up to "
                    + "wait seconds (default 2) for the field. Replaces the field's text unless append is true. "
                    + "submit presses Enter/Go/Search. Refuses password and PIN fields: ask the person to type those.",
                    observe(props("text", "string", "Text to type", "into", "string", "The field's hint, label or text",
                          "res_id", "string", "The field's resource id", "id", "integer", "Field item number",
                          "submit", "boolean", "Press Enter afterwards", "append", "boolean", "Keep existing text",
                          "wait", "number", "Seconds to wait for the field (default 2)")),
                    "text"));
            t.put(tool("press_button", "Press a system button.",
                    observe(enumProp("button", "System button to press", "back", "home", "recents", "notifications", "quick_settings", "lock_screen")),
                    "button"));
            t.put(tool("list_apps", "List installed apps (name and package). Optional filter text.",
                    props("filter", "string", "Part of the app name or package")));
            t.put(tool("launch_app", "Open an app by its name (e.g. \"Settings\") or package name.",
                    observe(props("app", "string", "App name or package")), "app"));
            t.put(tool("open_url", "Open a web link or deep link on the phone.",
                    observe(props("url", "string", "URL or deep link")), "url"));
            t.put(tool("wait_for",
                    "Wait until an item with this text (or res_id) is on screen, checking every 300 ms. Reports "
                    + "found or timed out and how long it took. Use it instead of fixed waits. enabled=true waits "
                    + "for the item to be enabled too, e.g. a button that greys out while the app works.",
                    observe(props("text", "string", "Text to wait for (contains, unless exact)",
                                  "res_id", "string", "Resource id to wait for",
                                  "exact", "boolean", "Whole text must match",
                                  "enabled", "boolean", "Only count it when enabled (true) or disabled (false)",
                                  "timeout", "number", "Seconds, default 5, max 60"))));
            t.put(tool("wait_gone",
                    "Wait until no item with this text (or res_id) is on screen, e.g. a \"Loading\" message. "
                    + "Checks every 300 ms; reports gone or timed out and how long it took.",
                    observe(props("text", "string", "Text that should disappear",
                                  "res_id", "string", "Resource id that should disappear",
                                  "exact", "boolean", "Whole text must match",
                                  "timeout", "number", "Seconds, default 5, max 60"))));
            t.put(tool("scroll_to",
                    "Scroll until an item with this text (or res_id) is on screen, up to max swipes; stops early "
                    + "at the end of the list. One call instead of scroll-and-look loops.",
                    observe(props("text", "string", "Text to bring on screen (contains, unless exact)",
                                  "res_id", "string", "Resource id",
                                  "exact", "boolean", "Whole text must match",
                                  "direction", "string", "down (default) or up",
                                  "max", "integer", "Most swipes, default 10"))));
            t.put(tool("get_text",
                    "Full, uncut text of one item (the screen list shortens long text), e.g. a log. Pass id "
                    + "(item number), or text / res_id to find it.",
                    props("id", "integer", "Item number", "text", "string", "Part of its text",
                          "res_id", "string", "Resource id")));
            t.put(tool("ask_user",
                    "Ask the person holding the phone to do something you can't (pick a file, unlock, sign "
                    + "in, check something by eye). Shows an orange card with a Done button and a notification, "
                    + "and by default rings like an alarm (alarm tone and vibration, even on silent) until Done "
                    + "or ring seconds. wait=N blocks up to N seconds (max 80) for Done; call again with only "
                    + "wait to keep waiting, or clear=true to withdraw the request.",
                    props("message", "string", "What you need, in plain words",
                          "alert", "string", "alarm (default), sound (one notification sound), vibrate or none",
                          "ring", "number", "Seconds the alarm rings at most (default 30, max 120)",
                          "wait", "number", "Seconds to wait for Done (0-80, default 0)",
                          "clear", "boolean", "Withdraw the current request")));
            t.put(tool("status",
                    "Set the task line shown on the phone above the current action, e.g. \"Login test 3/8\". "
                    + "Empty text clears it. steps (optional): short titles of the steps you plan to run; the "
                    + "phone shows them under Up next in its expandable status strip. The reply names the Phone Pilot version.",
                    props("text", "string", "Short task description",
                          "steps", "array", "Titles of the planned steps, e.g. [\"Open the app\", \"Log in\"]; [] clears"), "text"));
            t.put(tool("install_apk",
                    "Install an app build from a link (url), or from a file already sent to the phone (file). A .zip is "
                    + "opened and the APK inside installed (base + split APKs together); errors if there is no APK. "
                    + "Links must be https. Taps Install in Android's confirmation dialog itself only for an app that "
                    + "is already installed (an update) or whose package name you pass as package= and that matches; "
                    + "any other new app is left for the person to tap, and the result says so. Pass sha256 (hex) to "
                    + "have the file checked. Play Protect dialogs are left to the person. Stop, Pause, Forget and "
                    + "turning Installing apps off cancel a running install. Waits up to wait "
                    + "seconds (default 60, max 80); if still busy, call again with check=true.",
                    props("url", "string", "https link to an .apk or .zip",
                          "package", "string", "Expected package name of the app (e.g. com.example.app); needed for Phone Pilot to tap Install on a new app",
                          "sha256", "string", "Expected SHA-256 of the file (64 hex characters); the install is refused if it differs",
                          "file", "string", "Name of a file sent to the phone over the Wi-Fi bridge",
                          "apk", "string", "Which APK in a zip that holds several (part of its name)",
                          "confirm", "boolean", "Tap Install in the system dialog (default true)",
                          "wait", "number", "Seconds to wait for the result (0-80, default 60)",
                          "check", "boolean", "Report on the install already started")));
            t.put(tool("wait", "Fixed pause (max 10 seconds). Prefer wait_for or wait_gone.",
                    props("seconds", "number", "Seconds to wait"), "seconds"));
            JSONObject step = new JSONObject().put("type", "object")
                    .put("properties", new JSONObject()
                            .put("name", new JSONObject().put("type", "string").put("description", "Tool name, e.g. tap_text, or stop_if"))
                            .put("input", new JSONObject().put("type", "object").put("description",
                                    "That tool's input; add \"optional\": true to skip the step if it fails")))
                    .put("required", new JSONArray().put("name"));
            JSONObject stepsProp = new JSONObject().put("type", "array").put("items", step)
                    .put("description", "Steps in order, e.g. [{\"name\":\"tap_text\",\"input\":{\"text\":\"Save\"}}]");
            JSONObject dismissProp = new JSONObject().put("type", "array").put("items", new JSONObject().put("type", "string"))
                    .put("description", "Popup buttons to close whenever they show up before a step, e.g. "
                            + "[\"Not now\", \"Skip\", \"Got it\"]. Labels that allow, pay, install, delete, send, "
                            + "accept or sign in are refused.");
            JSONObject bp = new JSONObject()
                    .put("steps", stepsProp)
                    .put("dismiss", dismissProp)
                    .put("keep_going", new JSONObject().put("type", "boolean").put("description",
                            "Run every step even after a failure and list all failures (checklists)"))
                    .put("observe", new JSONObject().put("type", "boolean").put("description",
                            "Return the screen at the end (default true)"));
            t.put(tool("batch",
                    "Run several actions in one call: prefer this whenever you can already predict the next "
                    + "2-6 steps (open a menu, fill a form, save, then wait_for the result). Runs them in order "
                    + "and reports each step with its time, then returns the screen once. Stops at the first "
                    + "failure unless keep_going. Tap and type steps wait up to 2 s for their target. A step with "
                    + "\"optional\": true is skipped if it fails (a popup that may or may not show). The step "
                    + "{\"name\":\"stop_if\",\"input\":{\"text\":\"Sign in\"}} ends the batch early, as a "
                    + "success, when that text is on screen. Target by text inside a batch (tap_text, type_text "
                    + "into=): item numbers go stale once a step changes the screen. Keep it under about 80 s.",
                    bp, "steps"));
            JSONObject sp = new JSONObject()
                    .put("name", new JSONObject().put("type", "string").put("description",
                            "Short name, letters/digits/-/_/., e.g. open-dark-mode"))
                    .put("description", new JSONObject().put("type", "string").put("description",
                            "What it does and where it ends, e.g. \"Opens Notes > Settings > Appearance\""))
                    .put("app", new JSONObject().put("type", "string").put("description",
                            "Package the steps must happen in (guard; comma-separate pickers)"))
                    .put("steps", stepsProp)
                    .put("dismiss", dismissProp)
                    .put("keep_going", new JSONObject().put("type", "boolean").put("description", "Run every step even after a failure"));
            t.put(tool("save_script",
                    "Save a flow on the phone under a name, to run later with run_script in one call. Use it "
                    + "whenever you will repeat the same steps, e.g. after every build: open the app and go to the "
                    + "screen you are working on. Same steps as batch (optional, stop_if, dismiss). String "
                    + "values may contain ${var}, filled in by run_script vars. Saving an existing name replaces it.",
                    sp, "name", "steps"));
            t.put(tool("run_script",
                    "Run a saved script by name and return each step's result and time, then the screen. It runs "
                    + "on the phone; if it takes longer than wait seconds the answer is \"Still running\": call "
                    + "again with check=true. Check list_scripts first: a saved flow beats re-sending its steps.",
                    new JSONObject()
                            .put("name", new JSONObject().put("type", "string").put("description", "Script name"))
                            .put("vars", new JSONObject().put("type", "object").put("description",
                                    "Values for ${var} in the script, e.g. {\"title\": \"Shopping\"}"))
                            .put("keep_going", new JSONObject().put("type", "boolean").put("description", "Override: run every step"))
                            .put("check", new JSONObject().put("type", "boolean").put("description",
                                    "Get the result of the script already running"))
                            .put("wait", new JSONObject().put("type", "number").put("description",
                                    "Seconds to wait for it (default 70, max 80)"))
                            .put("observe", new JSONObject().put("type", "boolean").put("description",
                                    "Return the screen at the end (default true)"))));
            t.put(tool("list_scripts",
                    "List the scripts saved on the phone: name, steps, app, variables, description and last run.",
                    props("filter", "string", "Only names or descriptions containing this",
                          "steps", "boolean", "Also list each script's steps")));
            t.put(tool("delete_script", "Delete a saved script.",
                    props("name", "string", "Script name"), "name"));
            return t;
        } catch (JSONException e) {
            throw new RuntimeException(e);
        }
    }

    /** Adds the observe flag that every action takes. */
    private static JSONObject observe(JSONObject p) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("type", "boolean");
        o.put("description", "Return the new screen after the action (default true)");
        p.put("observe", o);
        return p;
    }

    private static JSONObject tool(String name, String desc, JSONObject properties, String... required)
            throws JSONException {
        JSONObject schema = new JSONObject();
        schema.put("type", "object");
        schema.put("properties", properties);
        JSONArray req = new JSONArray();
        for (String r : required) req.put(r);
        schema.put("required", req);
        JSONObject t = new JSONObject();
        t.put("name", name);
        t.put("description", desc);
        t.put("input_schema", schema);
        return t;
    }

    /** props("name","type","description", ...) */
    private static JSONObject props(String... triples) throws JSONException {
        JSONObject p = new JSONObject();
        for (int i = 0; i + 2 < triples.length; i += 3) {
            JSONObject o = new JSONObject();
            o.put("type", triples[i + 1]);
            o.put("description", triples[i + 2]);
            if ("array".equals(triples[i + 1])) o.put("items", new JSONObject().put("type", "string"));
            p.put(triples[i], o);
        }
        return p;
    }

    private static JSONObject enumProp(String name, String description, String... values) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("type", "string");
        o.put("description", description);
        JSONArray e = new JSONArray();
        for (String v : values) e.put(v);
        o.put("enum", e);
        JSONObject p = new JSONObject();
        p.put(name, o);
        return p;
    }

    // ------------------------------------------------------------------ execution

    /** A tool result: text plus an optional JPEG image. */
    public static final class Result {
        public final String text;
        public final byte[] jpeg;
        public final boolean isError;
        public Result(String text, byte[] jpeg, boolean isError) { this.text = text; this.jpeg = jpeg; this.isError = isError; }

        /** Content blocks in Claude API tool_result format. */
        public JSONArray toContent() throws JSONException {
            JSONArray c = new JSONArray();
            if (jpeg != null) {
                JSONObject src = new JSONObject();
                src.put("type", "base64");
                src.put("media_type", "image/jpeg");
                src.put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP));
                JSONObject img = new JSONObject();
                img.put("type", "image");
                img.put("source", src);
                c.put(img);
            }
            JSONObject t = new JSONObject();
            t.put("type", "text");
            t.put("text", text);
            c.put(t);
            return c;
        }
    }

    /** What a command gets while the user has paused Phone Pilot from the status strip. */
    static final String PAUSED = "Paused by the user on the phone. Nothing was done. Wait about 30 s, then "
            + "send the same command again; it runs as soon as they tap Resume. Do not ask them to resume.";
    /** How long a command waits for Resume before it answers PAUSED (tunnels drop requests at ~100 s). */
    static final long PAUSE_HOLD_MS = 50_000;

    /**
     * Run one tool. While the user has paused (status strip), a command waits up to holdMs for Resume
     * and then answers PAUSED without doing anything. status and ask_user always go through.
     */
    public Result run(String name, JSONObject in) { return run(name, in, PAUSE_HOLD_MS); }

    /** Tools that only look (or wait), so they may run while the phone is locked. */
    private static final java.util.Set<String> READ_ONLY = new java.util.HashSet<>(java.util.Arrays.asList(
            "get_screen", "screenshot", "list_apps", "wait", "wait_for", "wait_gone", "ask_user", "status", "get_text"));

    /**
     * For commands that arrive from another device (Wi-Fi bridge, relay): while the screen is locked or off, only
     * read-only tools run (their answer says the phone is locked); everything else is refused with nothing done.
     */
    public Result runUnlocked(String name, JSONObject in) {
        String problem = svc.screenProblem();
        boolean readOnly = READ_ONLY.contains(name);
        if (problem != null && !readOnly)
            return new Result(problem + " Ask the user to unlock it; nothing was done.", null, true);
        Result r = run(name, in);
        if (problem != null && !r.isError) r = new Result("[" + problem + "]\n" + r.text, r.jpeg, false);
        return r;
    }

    public Result run(String name, JSONObject in, long holdMs) {
        try {
            switch (name) {
                case "run_script": return runScript(in);
                case "save_script": return saveScript(in);
                case "list_scripts": return listScripts(in);
                case "delete_script": return deleteScript(in);
                default: break;
            }
        } catch (Exception e) {
            return err(name + " failed: " + e.getMessage());
        }
        Thread st = scriptThread;
        if (st != null && st.isAlive() && Thread.currentThread() != st && !WHILE_SCRIPT.contains(name))
            return err("The saved script \"" + scriptName + "\" is running (step " + stepNow + " of " + stepTotal
                    + (stepTitle.isEmpty() ? "" : ": " + stepTitle) + "). Nothing was done. Wait for it with "
                    + "run_script check=true, or ask the user to tap Stop on the phone.");
        boolean control = name.equals("ask_user") || name.equals("status");
        if (!control && svc.panel.paused()) {
            svc.panel.holding(describeAction(name, in));
            boolean resumed = svc.panel.awaitResume(holdMs);
            svc.panel.holding("");
            if (!resumed) return new Result(PAUSED, null, true);
        }
        return runLocked(name, in);
    }

    /** Serialised so the agent and the Wi-Fi bridge never act at the same time. */
    private synchronized Result runLocked(String name, JSONObject in) {
        actionStart = SystemClock.uptimeMillis();
        int planStep = in.optInt("_step", 0);   // phonectl run: which script step this command belongs to
        if (planStep > 0) svc.panel.planAt(planStep);
        boolean show = !name.equals("ask_user") && !name.equals("status") && !name.equals("batch");
        String what = show ? describeAction(name, in) : "";
        if (show) svc.panel.begin(what);
        Perms.Refusal no = Perms.check(svc, name, in);
        if (no != null) {
            // Permissions (set on the phone only): refuse, say so on the strip and in the log, and offer Allow
            // when an app that is off is the reason.
            Log.add("Blocked " + name + ": " + no.brief + " (Permissions).");
            if (no.pkg != null) svc.panel.offerAllow(no.pkg, Perms.AllowedLabel.plain(svc, no.pkg));
            svc.panel.end("Blocked: " + no.brief + (show ? " · " + what : ""), false);
            return err(no.text);
        }
        Result r = wrongApp(name, in);
        if (r == null) r = runInner(name, in);
        if (show) svc.panel.end(what, !r.isError);
        return r;
    }

    /** Short titles of batch steps from index from on, for the status strip's "Up next". */
    private java.util.List<String> titles(JSONArray steps, int from) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (int i = from; steps != null && i < steps.length(); i++) {
            JSONObject st = steps.optJSONObject(i);
            if (st == null) continue;
            JSONObject a = st.optJSONObject("input");
            out.add(describeAction(st.optString("name", "?"), a == null ? new JSONObject() : a));
        }
        return out;
    }

    private static final java.util.Set<String> ACTIONS = new java.util.HashSet<>(java.util.Arrays.asList(
            "tap_id", "tap_element", "tap_text", "tap", "long_press", "swipe", "drag", "scroll", "scroll_to", "type_text",
            "press_button"));

    /**
     * in_app="com.a,com.b": refuse an action (nothing done) when another app is in front, e.g. the
     * user switched to their chat. Returns null when it is fine to go ahead.
     */
    private Result wrongApp(String name, JSONObject in) {
        String want = in.optString("in_app", "").trim();
        if (want.isEmpty() || !ACTIONS.contains(name)) return null;
        // During a screen change the front window can briefly be unknown or a system overlay, so look
        // again for up to 2 s before refusing; only an app that stays in front blocks the action.
        String fg = "";
        long until = SystemClock.uptimeMillis() + 2000;
        while (true) {
            fg = svc.activePackage();
            for (String w : want.split(",")) if (w.trim().equals(fg)) return null;
            if (SystemClock.uptimeMillis() >= until) break;
            SystemClock.sleep(150);
        }
        return act(in, PilotService.Outcome.fail("The app in front is " + (fg.isEmpty() ? "unknown" : fg)
                + ", not " + want + ". Nothing was done; ask the user to go back to the app (ask_user)."), false);
    }

    /** What the status strip says while a command runs. */
    private String describeAction(String name, JSONObject in) {
        String text = clip(in.optString("text", ""));
        switch (name) {
            case "get_screen": return "Reading the screen";
            case "screenshot": return "Taking a screenshot";
            case "tap_id": return "Tapping " + svc.peekLabel(in.optInt("id", -1));
            case "tap_element": return "Tapping " + svc.peekLabel(in.optInt("index", in.optInt("id", -1)));
            case "tap_text": return "Tapping " + (text.isEmpty() ? in.optString("res_id", "") : "\"" + text + "\"");
            case "tap": return "Tapping at " + in.optInt("x") + "," + in.optInt("y");
            case "long_press": return "Long-pressing at " + in.optInt("x") + "," + in.optInt("y");
            case "swipe": return "Swiping";
            case "drag": return "Dragging";
            case "scroll": return "Scrolling " + in.optString("direction", "");
            case "type_text": return "Typing \"" + text + "\"";
            case "press_button": return "Pressing " + in.optString("button", "");
            case "list_apps": return "Listing apps";
            case "launch_app": return "Opening " + appLabel(in.optString("app", ""));
            case "open_url": return "Opening a link";
            case "wait_for": return "Waiting for \"" + (text.isEmpty() ? in.optString("res_id", "") : text) + "\"";
            case "wait_gone": return "Waiting for \"" + (text.isEmpty() ? in.optString("res_id", "") : text) + "\" to go";
            case "get_text": return "Reading text";
            case "scroll_to": return "Scrolling to \"" + (text.isEmpty() ? in.optString("res_id", "") : text) + "\"";
            case "batch": {
                JSONArray st = in.optJSONArray("steps");
                return "Running " + (st == null ? 0 : st.length()) + " steps";
            }
            case "install_apk": return in.optBoolean("check", false) ? "Checking the install" : "Installing an app";
            case "wait": return "Waiting " + in.optDouble("seconds", 1) + " s";
            default: return name;
        }
    }

    private String appLabel(String app) {
        try {
            android.content.pm.PackageManager pm = svc.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(app, 0)).toString();
        } catch (Exception e) {
            return app;
        }
    }

    private static String clip(String s) { return clip(s, 24); }

    private static String clip(String s, int max) {
        s = s.replace('\n', ' ').trim();
        return s.length() > max ? s.substring(0, max - 1) + "…" : s;
    }

    private Result runInner(String name, JSONObject in) {
        try {
            switch (name) {
                case "get_screen": {
                    Observed v = view(in.optBoolean("full", false), labelsMode(in.opt("labels"), "auto"));
                    return new Result(v.text, v.jpeg, false);
                }
                case "screenshot": {
                    if (labelsMode(in.opt("labels"), "false").equals("true")) {
                        Observed v = view(false, "true");
                        return new Result(v.text, v.jpeg, v.jpeg == null);
                    }
                    PilotService.Shot s = svc.screenshot(1280);
                    if (s.error != null) return err(s.error);
                    return new Result(shotNote(s), s.jpeg, false);
                }
                case "tap_id":
                    return act(in, svc.tapId(in.getInt("id")), true);
                case "tap_element":
                    return act(in, svc.tapId(in.has("index") ? in.getInt("index") : in.getInt("id")), true);
                case "tap_text": {
                    long waited = awaitTarget(in.optString("text", ""), in.optString("res_id", ""),
                            in.optBoolean("exact", false), in);
                    PilotService.Outcome o = svc.tapText(in.optString("text", ""), in.optString("res_id", ""),
                            in.optBoolean("exact", false));
                    return act(in, waitedNote(o, waited), true);
                }
                case "tap":
                    return act(in, outcome(svc.tap(in.getInt("x"), in.getInt("y")), "Tapped"), true);
                case "long_press":
                    return act(in, outcome(svc.longPress(in.getInt("x"), in.getInt("y"),
                            in.optInt("duration_ms", 800)), "Long-pressed"), true);
                case "swipe":
                    return act(in, outcome(svc.swipe(in.getInt("x1"), in.getInt("y1"), in.getInt("x2"), in.getInt("y2"),
                            in.optInt("duration_ms", 300)), "Swiped"), true);
                case "drag":
                    return act(in, outcome(svc.drag(in.getInt("x1"), in.getInt("y1"), in.getInt("x2"), in.getInt("y2"),
                            in.optInt("hold_ms", 700), in.optInt("move_ms", 600), in.optInt("drop_ms", 200)), "Dragged"), true);
                case "scroll":
                    return act(in, outcome(svc.scroll(in.getString("direction")), "Swiped"), true);
                case "type_text": {
                    String into = in.optString("into", "").trim(), rid = in.optString("res_id", "").trim();
                    if (!into.isEmpty() || !rid.isEmpty()) {
                        long waited = awaitTarget(into, rid, false, in);
                        return act(in, waitedNote(svc.typeInto(in.getString("text"), into, rid,
                                in.optBoolean("submit", false), in.optBoolean("append", false)), waited), true);
                    }
                    return act(in, svc.typeText(in.getString("text"), in.optInt("id", in.optInt("index", -1)),
                            in.optBoolean("submit", false), in.optBoolean("append", false)), true);
                }
                case "press_button":
                    return act(in, outcome(svc.pressButton(in.getString("button")), "Pressed"), true);
                case "list_apps":
                    return ok(svc.listApps(in.optString("filter", "")));
                case "launch_app": {
                    PilotService.Outcome o = outcome(svc.launchApp(in.getString("app")), "Launched");
                    if (o.ok) {
                        String pkg = o.msg.substring("Launched ".length()).replaceAll("\\.$", "");
                        long t0 = SystemClock.uptimeMillis();
                        while (SystemClock.uptimeMillis() - t0 < 8000) {
                            if (pkg.equals(svc.activePackage())) break;
                            PilotService.sleep(150);
                        }
                        svc.waitForIdle(300, 500, 4000);
                        o = PilotService.Outcome.ok(o.msg + " In front after " + (SystemClock.uptimeMillis() - t0) + " ms.");
                    }
                    return act(in, o, false);
                }
                case "open_url": {
                    // Permissions: open the link in an enabled app (check() already refused when there is none).
                    String via = Perms.urlPackage(svc, in.getString("url"), Perms.load(svc).apps);
                    PilotService.Outcome o = outcome(svc.openUrl(in.getString("url"), via), "Opened");
                    if (o.ok) svc.waitForIdle(400, 500, 4000);
                    return act(in, o, false);
                }
                case "get_text":
                    return getText(in);
                case "ask_user":
                    return askUser(in);
                case "status":
                    svc.panel.setTask(in.optString("text", ""));
                    if (in.has("steps")) {
                        java.util.List<String> plan = new java.util.ArrayList<>();
                        JSONArray ps = in.optJSONArray("steps");
                        for (int i = 0; ps != null && i < ps.length(); i++) plan.add(clip(ps.optString(i, ""), 40));
                        svc.panel.setPlan(plan);
                    }
                    return ok("Status set. (Phone Pilot " + Updater.installed(svc) + " on the phone)");
                case "wait_for":
                    return waitFor(in, false);
                case "wait_gone":
                    return waitFor(in, true);
                case "scroll_to":
                    return scrollTo(in);
                case "batch": {
                    // Several actions in one round trip. The new screen is returned once at the end
                    // (observe=false or the old screen=false turns that off).
                    StepOpts o = new StepOpts();
                    o.dismiss = dismissList(in.optJSONArray("dismiss"));
                    o.keepGoing = in.optBoolean("keep_going", false);
                    o.inApp = in.optString("in_app", "").trim();
                    // Stop on the phone cancels the batch that is running then, not every later one.
                    // (No script can be running here: other commands are refused while one is.)
                    scriptCancel = false;
                    Steps r = runSteps(in.optJSONArray("steps"), o);
                    return finish(r, "", in.optBoolean("observe", in.optBoolean("screen", true)));
                }
                case "install_apk": {
                    String[] r = svc.installer.run(in.optString("url", "").trim(), in.optString("file", "").trim(),
                            in.optString("apk", "").trim(), in.optBoolean("confirm", true),
                            Math.min(80, Math.max(0, in.optDouble("wait", 60))), in.optBoolean("check", false),
                            in.optString("sha256", "").trim(), in.optString("package", "").trim());
                    return new Result(r[1], null, r[0].equals("1"));
                }
                case "wait": {
                    double s = Math.min(10, Math.max(0, in.optDouble("seconds", 1)));
                    PilotService.sleep((long) (s * 1000));
                    return ok("Waited " + s + "s.");
                }
                default:
                    return err("Unknown tool " + name);
            }
        } catch (Exception e) {
            return err(name + " failed: " + e);
        }
    }

    // ------------------------------------------------------------------ batches and saved scripts

    /** Commands that may run while a saved script is running (they don't change the screen). */
    private static final java.util.Set<String> WHILE_SCRIPT = new java.util.HashSet<>(java.util.Arrays.asList(
            "status", "ask_user", "get_screen", "screenshot", "get_text", "list_apps"));

    private static final class StepOpts {
        List<String> dismiss = new ArrayList<>();
        boolean keepGoing;
        String inApp = "";
        boolean background;   // a saved script: wait out a pause, and stop when the user taps Stop
    }

    private static final class Steps {
        final StringBuilder log = new StringBuilder();
        byte[] img;
        int total, ran, failed, skipped, stoppedAt;
        String stopNote = "";
        long ms;
    }

    private volatile Thread scriptThread;
    private volatile String scriptName = "", stepTitle = "";
    private volatile int stepNow, stepTotal;
    private volatile boolean scriptCancel;
    private volatile Result scriptResult;
    private final Object scriptDone = new Object();

    /** Stop button on the phone: a running saved script stops before its next step. */
    void cancelScript() { scriptCancel = true; }

    /**
     * dismiss= is an allowlist: only close/decline words (PopupWords.isSafe, in 14 languages) are accepted,
     * and anything that grants, pays, installs, deletes, sends, agrees or answers "OK/yes" is refused too.
     */
    private static List<String> dismissList(JSONArray a) {
        List<String> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            String l = a.optString(i, "").trim();
            if (l.isEmpty()) continue;
            if (PopupWords.isRisky(l)) throw new IllegalArgumentException("dismiss can't include \"" + l + "\": labels "
                    + "that allow, pay, install, delete, send, accept, confirm, answer OK/yes or sign in are never "
                    + "tapped automatically. Use an optional tap_text step if the task really needs it.");
            if (!PopupWords.isSafe(l)) throw new IllegalArgumentException("dismiss can't include \"" + l + "\": only "
                    + "close or decline buttons (Close, Dismiss, No thanks, Not now, Later, Cancel, Skip, Got it, X "
                    + "and their translations) are tapped automatically. Use an optional tap_text step for any "
                    + "other label.");
            out.add(l);
        }
        return out;
    }

    /** Close any listed popup that is on screen (whole-label match, clickable items only). */
    private void dismissPopups(List<String> labels, StringBuilder log) {
        if (labels.isEmpty()) return;
        Perms.Refusal no = Perms.tapNow(svc);      // Permissions: no tapping in an app (or with Tap) that is off
        if (no != null) { log.append("   popups not checked: ").append(no.brief).append('\n'); return; }
        for (String l : labels) {
            for (android.view.accessibility.AccessibilityNodeInfo n : svc.findNodes(l, "", true)) {
                android.view.accessibility.AccessibilityNodeInfo p = n.getParent();
                if (!(n.isClickable() || (p != null && p.isClickable())) || !n.isEnabled()) continue;
                if (svc.clickNode(n, "\"" + l + "\"").ok) {
                    log.append("   closed \"").append(l).append("\"\n");
                    Log.add("Closed \"" + l + "\" (dismiss list).");
                    svc.waitForIdle(200, 300, 1500);
                }
                break;
            }
        }
    }

    /**
     * Run steps in order: [{"name": tool, "input": {...}}]. A step's input may say optional=true (a
     * failure is skipped). The pseudo-step stop_if {text|res_id} ends the run early, as a success,
     * when that is on screen. Stops at the first failure unless keepGoing.
     */
    private Steps runSteps(JSONArray steps, StepOpts o) throws JSONException {
        Steps r = new Steps();
        r.total = steps == null ? 0 : steps.length();
        stepTotal = r.total;
        long t0 = SystemClock.uptimeMillis();
        try {
            for (int i = 0; i < r.total; i++) {
                stepNow = i + 1;
                svc.panel.setBatchLeft(titles(steps, i + 1));
                JSONObject st = steps.getJSONObject(i);
                String n = st.optString("name", "");
                JSONObject a = st.optJSONObject("input");
                a = a == null ? new JSONObject() : new JSONObject(a.toString());
                boolean optional = a.optBoolean("optional", false);
                a.remove("optional");
                // A popup that isn't there: give up as soon as the screen has settled without it (at most 1 s).
                if (optional && !a.has("wait")) { a.put("wait", 1); a.put("_settled_skip", true); }
                a.put("observe", false);
                if (!o.inApp.isEmpty() && !a.has("in_app")) a.put("in_app", o.inApp);
                stepTitle = describeAction(n, a);
                if (o.background) {
                    while (svc.panel.paused() && !scriptCancel) svc.panel.awaitResume(1000);
                }
                if (scriptCancel) {
                    r.stopNote = "Stopped from the phone before step " + (i + 1) + ".";
                    r.failed++;
                    break;
                }
                dismissPopups(o.dismiss, r.log);
                long s0 = SystemClock.uptimeMillis();
                Result res;
                Perms.Refusal hidden = n.equals("stop_if") ? Perms.readBlocked(svc) : null;
                if (hidden != null) {
                    res = err(hidden.text);
                } else if (n.equals("stop_if")) {
                    String text = a.optString("text", "").trim(), rid = a.optString("res_id", "").trim();
                    if (present(text, rid, a.optBoolean("exact", false), null)) {
                        String what = text.isEmpty() ? "id=" + rid : "\"" + text + "\"";
                        r.log.append(i + 1).append(". stop_if: ").append(what).append(" is on screen; stopped here.\n");
                        r.stoppedAt = i + 1;
                        r.stopNote = "Stopped at step " + (i + 1) + " (stop_if " + what + ").";
                        break;
                    }
                    res = ok("not on screen, carrying on.");
                } else if (n.equals("batch") || n.endsWith("_script")) {
                    res = err(n + " can't be a step of a batch or saved script.");
                } else {
                    res = run(n, a);
                }
                long ms = SystemClock.uptimeMillis() - s0;
                String text = res.text.trim();
                if (res.isError && optional) {
                    int nl = text.indexOf('\n');
                    r.log.append(i + 1).append(". ").append(n).append(": skipped (optional): ")
                     .append(nl < 0 ? text : text.substring(0, nl)).append(" [").append(ms).append(" ms]\n");
                    r.skipped++;
                    continue;
                }
                r.ran++;
                r.log.append(i + 1).append(". ").append(n).append(": ").append(res.isError ? "FAILED: " : "")
                 .append(text).append(" [").append(ms).append(" ms]\n");
                if (res.jpeg != null) r.img = res.jpeg;
                if (res.isError) {
                    r.failed++;
                    if (!o.keepGoing) break;
                }
            }
            if (!o.dismiss.isEmpty()) dismissPopups(o.dismiss, r.log);
        } finally {
            svc.panel.setBatchLeft(new ArrayList<String>());
            r.ms = SystemClock.uptimeMillis() - t0;
        }
        return r;
    }

    /** Summary line + step log (+ the screen) for a batch or a saved script. */
    private Result finish(Steps r, String title, boolean observe) {
        StringBuilder sb = new StringBuilder();
        String head = r.failed > 0 ? "error: " : "ok: ";
        head += (title.isEmpty() ? "" : title + " ") + (r.failed > 0 ? r.failed + " step" + (r.failed == 1 ? "" : "s")
                + " failed" : r.stoppedAt > 0 ? "stopped early" : "all steps passed")
                + " (" + r.ran + " ran" + (r.skipped > 0 ? ", " + r.skipped + " skipped" : "") + " of " + r.total
                + ", " + r.ms + " ms).";
        sb.append(head);
        if (!r.stopNote.isEmpty()) sb.append(' ').append(r.stopNote);
        sb.append('\n').append(r.log);
        byte[] img = r.img;
        if (observe) {
            Observed v = view(false, "auto");
            sb.append("\nscreen:\n").append(v.text);
            if (v.jpeg != null) img = v.jpeg;
        }
        return new Result(sb.toString(), img, r.failed > 0);
    }

    private Result saveScript(JSONObject in) throws Exception {
        String name = Scripts.checkName(in.optString("name", ""));
        JSONArray steps = in.optJSONArray("steps");
        if (steps == null || steps.length() == 0) return err("Pass steps: [{\"name\": \"tap_text\", \"input\": {...}}, ...].");
        for (int i = 0; i < steps.length(); i++) {
            JSONObject st = steps.optJSONObject(i);
            String n = st == null ? "" : st.optString("name", "");
            if (n.isEmpty()) return err("Step " + (i + 1) + " has no name.");
            if (n.equals("batch") || n.endsWith("_script")) return err("Step " + (i + 1) + ": " + n + " can't be a step.");
            JSONObject a = st.optJSONObject("input");
            if (n.equals("install_apk") && a != null && a.has("file"))
                return err("Step " + (i + 1) + ": a saved script can install from a url, not an uploaded file.");
        }
        dismissList(in.optJSONArray("dismiss"));    // refuse risky labels now, not at run time
        boolean existed = scripts.exists(name);
        JSONObject s = existed ? scripts.load(name) : new JSONObject();
        s.put("name", name);
        s.put("description", in.optString("description", s.optString("description", "")));
        s.put("app", in.optString("app", in.optString("in_app", "")).trim());
        s.put("dismiss", in.has("dismiss") ? in.getJSONArray("dismiss") : new JSONArray());
        s.put("keep_going", in.optBoolean("keep_going", false));
        s.put("steps", steps);
        s.put("vars", new JSONArray(Scripts.varsIn(steps)));
        s.put("saved_at", System.currentTimeMillis());
        scripts.save(s);
        Log.add((existed ? "Updated" : "Saved") + " script \"" + name + "\" (" + steps.length() + " steps).");
        List<String> vars = Scripts.varsIn(steps);
        return ok((existed ? "Updated" : "Saved") + " script \"" + name + "\" (" + steps.length() + " steps"
                + (vars.isEmpty() ? "" : ", variables: " + android.text.TextUtils.join(", ", vars)) + "). Run it with "
                + "run_script name=" + name + (vars.isEmpty() ? "" : " vars={...}") + ".");
    }

    private Result listScripts(JSONObject in) throws Exception {
        List<String> names = scripts.names();
        if (names.isEmpty()) return ok("No saved scripts yet. Save a flow you'll repeat with save_script.");
        String f = in.optString("filter", "").trim().toLowerCase(java.util.Locale.ROOT);
        boolean steps = in.optBoolean("steps", false);
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (String n : names) {
            JSONObject s = scripts.load(n);
            if (s == null) continue;
            String desc = s.optString("description", "");
            if (!f.isEmpty() && !(n.toLowerCase(java.util.Locale.ROOT).contains(f)
                    || desc.toLowerCase(java.util.Locale.ROOT).contains(f))) continue;
            shown++;
            JSONArray st = s.optJSONArray("steps");
            sb.append(n).append(" (").append(st == null ? 0 : st.length()).append(" steps");
            if (!s.optString("app", "").isEmpty()) sb.append(", ").append(s.optString("app"));
            JSONArray vars = s.optJSONArray("vars");
            if (vars != null && vars.length() > 0) sb.append(", vars: ").append(vars.join(", ").replace("\"", ""));
            sb.append(')');
            if (!desc.isEmpty()) sb.append(": ").append(desc);
            JSONObject last = s.optJSONObject("last_run");
            if (last != null) sb.append(" [last run ").append(ago(last.optLong("at"))).append(": ")
                    .append(last.optBoolean("ok") ? "passed" : "failed").append(", ").append(last.optLong("ms")).append(" ms]");
            sb.append('\n');
            if (steps && st != null) {
                for (int i = 0; i < st.length(); i++) {
                    JSONObject x = st.getJSONObject(i);
                    sb.append("   ").append(i + 1).append(". ").append(x.optString("name")).append(' ')
                      .append(x.has("input") ? x.optJSONObject("input").toString() : "{}").append('\n');
                }
            }
        }
        return ok(shown == 0 ? "No saved script matches \"" + f + "\"." : sb.toString().trim());
    }

    private static String ago(long at) {
        long s = Math.max(0, (System.currentTimeMillis() - at) / 1000);
        if (s < 120) return s + " s ago";
        if (s < 7200) return s / 60 + " min ago";
        if (s < 172800) return s / 3600 + " h ago";
        return s / 86400 + " days ago";
    }

    private Result deleteScript(JSONObject in) {
        String name = Scripts.checkName(in.optString("name", ""));
        if (!scripts.delete(name)) return err("No saved script called \"" + name + "\".");
        Log.add("Deleted script \"" + name + "\".");
        return ok("Deleted script \"" + name + "\".");
    }

    /**
     * Start a saved script on its own thread and wait up to wait seconds (default 70, max 80, so it fits
     * a tunnel's time limit) for the result. If it is still running, check=true waits again.
     */
    private Result runScript(JSONObject in) throws Exception {
        double wait = Math.min(80, Math.max(0, in.optDouble("wait", 70)));
        Thread running = scriptThread;
        if (in.optBoolean("check", false)) {
            if (running == null && scriptResult == null) return err("No saved script has been started.");
            return awaitScript(wait);
        }
        if (running != null && running.isAlive())
            return err("The saved script \"" + scriptName + "\" is still running (step " + stepNow + " of " + stepTotal
                    + "). Call run_script check=true for its result.");
        final String name = Scripts.checkName(in.optString("name", ""));
        JSONObject s = scripts.load(name);
        if (s == null) {
            List<String> all = scripts.names();
            return err("No saved script called \"" + name + "\". " + (all.isEmpty() ? "None are saved yet."
                    : "Saved: " + android.text.TextUtils.join(", ", all) + "."));
        }
        java.util.Set<String> missing = new java.util.LinkedHashSet<>();
        final JSONArray steps = (JSONArray) Scripts.fill(s.getJSONArray("steps"), in.optJSONObject("vars"), missing);
        if (!missing.isEmpty())
            return err("Script \"" + name + "\" needs vars: " + android.text.TextUtils.join(", ", missing)
                    + ", e.g. vars={\"" + missing.iterator().next() + "\": \"...\"}. Nothing was run.");
        if (svc.panel.paused()) {
            // Like any other command: hold for Resume, then report Paused so the caller tries again.
            if (!svc.panel.awaitResume(PAUSE_HOLD_MS)) return new Result(PAUSED, null, true);
        }
        final StepOpts o = new StepOpts();
        JSONArray d = in.has("dismiss") ? in.getJSONArray("dismiss") : s.optJSONArray("dismiss");
        o.dismiss = dismissList(d);
        o.keepGoing = in.optBoolean("keep_going", s.optBoolean("keep_going", false));
        o.inApp = in.optString("in_app", s.optString("app", "")).trim();
        o.background = true;
        final boolean observe = in.optBoolean("observe", true);
        final JSONObject saved = s;
        scriptName = name;
        scriptCancel = false;
        scriptResult = null;
        stepNow = 0;
        stepTotal = steps.length();
        svc.panel.setTask("Script: " + name);
        svc.panel.setPlan(new ArrayList<String>());
        Log.add("Running script \"" + name + "\" (" + steps.length() + " steps).");
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                Result res;
                try {
                    Steps r = runSteps(steps, o);
                    res = finish(r, "Script \"" + name + "\":", observe);
                    JSONObject last = new JSONObject();
                    last.put("at", System.currentTimeMillis());
                    last.put("ok", r.failed == 0);
                    last.put("ms", r.ms);
                    saved.put("last_run", last);
                    try { scripts.save(saved); } catch (Exception ignored) { }
                    Log.add("Script \"" + name + "\" " + (r.failed == 0 ? "passed" : "failed") + " in " + r.ms + " ms.");
                } catch (Exception e) {
                    res = err("Script \"" + name + "\" failed: " + e);
                }
                svc.panel.setTask("");
                synchronized (scriptDone) {
                    scriptResult = res;
                    scriptDone.notifyAll();
                }
            }
        }, "script-" + name);
        scriptThread = t;
        t.start();
        return awaitScript(wait);
    }

    private Result awaitScript(double waitSec) {
        long end = SystemClock.uptimeMillis() + (long) (waitSec * 1000);
        synchronized (scriptDone) {
            while (scriptResult == null) {
                long left = end - SystemClock.uptimeMillis();
                if (left <= 0) break;
                try { scriptDone.wait(left); } catch (InterruptedException e) { break; }
            }
            if (scriptResult != null) return scriptResult;
        }
        return ok("Still running: script \"" + scriptName + "\", step " + stepNow + " of " + stepTotal
                + (stepTitle.isEmpty() ? "" : " (" + stepTitle + ")") + ". Call run_script check=true to keep waiting.");
    }

    /**
     * Before tapping or typing by text: wait up to wait seconds (default 2, max 30) for the target to be on
     * screen, so a step right after a screen change doesn't fail while it loads. Returns the ms waited.
     */
    private long awaitTarget(String text, String rid, boolean exact, JSONObject in) {
        text = text == null ? "" : text.trim();
        rid = rid == null ? "" : rid.trim();
        if (text.isEmpty() && rid.isEmpty()) return 0;
        long t0 = SystemClock.uptimeMillis();
        long end = t0 + (long) (Math.min(30, Math.max(0, in.optDouble("wait", 2))) * 1000);
        boolean settledSkip = in.optBoolean("_settled_skip", false);
        while (!present(text, rid, exact, null)) {
            long now = SystemClock.uptimeMillis();
            long left = end - now;
            if (left <= 0) break;
            // Optional step: the screen has been still for 400 ms and the target isn't on it, so it isn't coming.
            if (settledSkip && now - t0 >= 150 && now - svc.lastUiEvent >= 400) break;
            PilotService.sleep(Math.min(settledSkip ? 100 : 250, left));
        }
        return SystemClock.uptimeMillis() - t0;
    }

    private static PilotService.Outcome waitedNote(PilotService.Outcome o, long waited) {
        if (waited < 300) return o;
        String note = o.ok ? " (waited " + waited + " ms for it to appear)" : " (waited " + waited + " ms)";
        return o.ok ? PilotService.Outcome.ok(o.msg + note) : PilotService.Outcome.fail(o.msg + note);
    }

    // ------------------------------------------------------------------ helpers

    private long actionStart;

    /** A trimmed (or full) screen, plus a labelled screenshot when asked or when the screen is unreadable. */
    private static final class Observed { String text; byte[] jpeg; }

    private Observed view(boolean full, String labels) {
        Perms.Refusal hidden = Perms.readBlocked(svc);
        if (hidden != null) {
            // An action can end in an app that is not allowed (Back, a link): its screen is not read.
            Observed v = new Observed();
            v.text = "(screen not read) " + hidden.text + "\n";
            return v;
        }
        PilotService.Screen s = svc.readScreen(full);
        for (int i = 0; i < 3 && s.appItems < PilotService.SPARSE_LIMIT && !labels.equals("false"); i++) {
            // Often just a screen that hasn't drawn yet; look again before falling back to a screenshot.
            PilotService.sleep(400);
            s = svc.readScreen(full);
        }
        Observed v = new Observed();
        StringBuilder sb = new StringBuilder(s.text);
        boolean sparse = s.appItems < PilotService.SPARSE_LIMIT;
        boolean draw = labels.equals("true") || (labels.equals("auto") && sparse);
        if (draw) {
            List<PilotService.Elem> boxes = new ArrayList<>(s.items);
            if (sparse) {
                List<PilotService.Elem> cells = svc.addGridCells(6);
                if (!cells.isEmpty()) {
                    PilotService.Elem a = cells.get(0), z = cells.get(cells.size() - 1);
                    sb.append("Few readable items here (game, drawing or web view?). [").append(a.num).append("]-[")
                      .append(z.num).append("] are grid cells of about ").append(a.b.width()).append('x')
                      .append(a.b.height()).append(" px, numbered left to right, top to bottom on the labelled "
                      + "screenshot; tap_id on a cell taps its centre. For exact spots use tap x y.\n");
                }
                boxes.addAll(cells);
            }
            PilotService.Shot shot = svc.screenshot(1280, boxes);
            if (shot.error != null) {
                sb.append("(labelled screenshot failed: ").append(shot.error).append(")\n");
            } else {
                v.jpeg = shot.jpeg;
                sb.append("Labelled screenshot attached. ").append(shotNote(shot)).append('\n');
            }
        }
        v.text = sb.toString();
        return v;
    }

    private static String shotNote(PilotService.Shot s) {
        float f = (float) s.screenWidth / s.width;
        return String.format(java.util.Locale.US,
                "Screenshot %dx%d of a %dx%d screen. Multiply image coordinates by %.3f to get "
                + "screen pixels for tap/swipe.", s.width, s.height, s.screenWidth, s.screenHeight, f);
    }

    private static String labelsMode(Object o, String dflt) {
        if (o == null || JSONObject.NULL.equals(o)) return dflt;
        String v = o.toString().trim().toLowerCase(java.util.Locale.US);
        if (v.equals("true") || v.equals("yes") || v.equals("1")) return "true";
        if (v.equals("false") || v.equals("no") || v.equals("0")) return "false";
        return "auto";
    }

    /**
     * Finish an action: let the UI settle, then (unless observe=false) attach the new trimmed screen,
     * so the caller sees the result without another round trip. Format:
     *   ok: <message>\n\nscreen:\n<trimmed layout>      (or "error: ..." when it failed)
     */
    private Result act(JSONObject in, PilotService.Outcome o, boolean settle) {
        String msg = o.msg;
        if (o.ok && settle) msg += " (UI settled in " + svc.settleAfter(actionStart) + " ms)";
        if (!in.optBoolean("observe", true)) return new Result(msg, null, !o.ok);
        Observed v = view(false, "auto");
        return new Result((o.ok ? "ok: " : "error: ") + msg + "\n\nscreen:\n" + v.text, v.jpeg, !o.ok);
    }

    private static PilotService.Outcome outcome(String msg, String okPrefix) {
        return msg.startsWith(okPrefix) ? PilotService.Outcome.ok(msg) : PilotService.Outcome.fail(msg);
    }

    private Result askUser(JSONObject in) {
        StatusPanel p = svc.panel;
        if (in.optBoolean("clear", false)) {
            p.clearAsk();
            return ok("Request withdrawn.");
        }
        String msg = in.optString("message", "").trim();
        if (!msg.isEmpty()) {
            p.ask(msg, in.optString("alert", "alarm").toLowerCase(java.util.Locale.US), in.optInt("ring", 30));
            Log.add("Asked the user (" + msg.length() + " characters).");
        } else if (!p.asking() && !p.answered()) {
            return err("No request is open. Pass message.");
        }
        double secs = Math.min(80, Math.max(0, in.optDouble("wait", 0)));
        if (secs > 0 && !p.answered()) p.waitAnswer((long) (secs * 1000));
        if (p.answered()) return ok("The user tapped Done (" + (p.askAgeMs() / 1000) + " s after the request).");
        if (secs > 0) return ok("No answer yet after " + (long) secs + " s; the request is still showing. "
                + "Call ask_user wait=N again to keep waiting.");
        return ok("Request shown on the phone with " + in.optString("alert", "alarm") + ". Call ask_user wait=N "
                + "to wait for Done, or check the screen.");
    }

    private Result getText(JSONObject in) throws JSONException {
        android.view.accessibility.AccessibilityNodeInfo n;
        if (in.has("id")) {
            StringBuilder why = new StringBuilder();
            PilotService.Elem e = svc.resolve(in.getInt("id"), why);
            if (e == null) return err(why.toString());
            if (e.node == null) return err("[" + in.getInt("id") + "] is a grid cell; it has no text.");
            n = e.node;
        } else {
            awaitTarget(in.optString("text", ""), in.optString("res_id", ""), false, in);
            List<android.view.accessibility.AccessibilityNodeInfo> f =
                    svc.findNodes(in.optString("text", ""), in.optString("res_id", ""), false);
            if (f.isEmpty()) return err("Nothing matching that is on screen.");
            n = f.get(0);
        }
        // Safety rule: a password or PIN field is never read out, whoever asks.
        if (n.isPassword()) return err("This is a password or PIN field; Phone Pilot never reads those out.");
        CharSequence t = n.getText();
        if (t == null || t.length() == 0) t = n.getContentDescription();
        String text = t == null ? "" : t.toString();
        if (text.length() > 200000) text = text.substring(0, 200000) + "\n[cut at 200000 characters]";
        return ok(text.length() + " characters:\n" + text);
    }

    /** wait_for / wait_gone: poll every 300 ms until the text is there (or gone) or the time runs out. */
    private Result waitFor(JSONObject in, boolean gone) {
        String text = in.optString("text", "").trim();
        String rid = in.optString("res_id", "").trim();
        if (text.isEmpty() && rid.isEmpty()) return err("Pass text or res_id.");
        boolean exact = in.optBoolean("exact", false);
        Boolean enabled = in.has("enabled") ? in.optBoolean("enabled") : null;
        double secs = Math.min(60, Math.max(0, in.optDouble("timeout", 5)));
        String what = (text.isEmpty() ? "" : "\"" + text + "\"") + (rid.isEmpty() ? "" : " (id=" + rid + ")")
                + (enabled == null ? "" : enabled ? " (enabled)" : " (disabled)");
        what = what.trim();
        long start = SystemClock.uptimeMillis();
        long deadline = start + (long) (secs * 1000);
        boolean hit;
        long now;
        while (true) {
            boolean present = present(text, rid, exact, enabled);
            if (gone && !present) {
                // Screens are briefly empty during transitions; make sure it is really gone.
                PilotService.sleep(150);
                present = present(text, rid, exact, enabled);
            }
            hit = gone != present;
            now = SystemClock.uptimeMillis();
            if (hit || now >= deadline) break;
            PilotService.sleep(Math.min(300, deadline - now));
        }
        long took = now - start;
        String msg = hit
                ? (gone ? what + " is gone after " : "Found " + what + " after ") + took + " ms."
                : "Timed out after " + took + " ms: " + what + (gone ? " is still on screen." : " did not appear.");
        return act(in, hit ? PilotService.Outcome.ok(msg) : PilotService.Outcome.fail(msg), false);
    }

    private boolean present(String text, String rid, boolean exact, Boolean enabled) {
        for (android.view.accessibility.AccessibilityNodeInfo n : svc.findNodes(text, rid, exact))
            if (enabled == null || n.isEnabled() == enabled) return true;
        return false;
    }

    /** scroll_to: swipe until the item is on screen, the list stops moving, or max swipes. */
    private Result scrollTo(JSONObject in) {
        String text = in.optString("text", "").trim();
        String rid = in.optString("res_id", "").trim();
        if (text.isEmpty() && rid.isEmpty()) return err("Pass text or res_id.");
        boolean exact = in.optBoolean("exact", false);
        String dir = in.optString("direction", "down");
        int max = Math.max(0, Math.min(30, in.optInt("max", 10)));
        String what = (text.isEmpty() ? "" : "\"" + text + "\"") + (rid.isEmpty() ? "" : " (id=" + rid + ")");
        String last = null;
        for (int i = 0; ; i++) {
            if (present(text, rid, exact, null))
                return act(in, PilotService.Outcome.ok("Found " + what.trim() + " after " + i + " swipe" + (i == 1 ? "" : "s") + "."), false);
            String sig = svc.readScreen(false).text;
            sig = sig.substring(sig.indexOf('\n') + 1);     // drop the "Screen #n" header
            if (i >= max) return act(in, PilotService.Outcome.fail(what.trim() + " not found after " + i + " swipes."), false);
            if (sig.equals(last)) return act(in, PilotService.Outcome.fail(what.trim()
                    + " not found: reached the end of the list after " + i + " swipes."), false);
            last = sig;
            String r = svc.scroll(dir);
            if (!r.startsWith("Swiped")) return act(in, PilotService.Outcome.fail(r), false);
            svc.waitForIdle(300, 300, 1500);
        }
    }

    private static Result ok(String s) { return new Result(s, null, false); }
    private static Result err(String s) { return new Result(s, null, true); }
}
