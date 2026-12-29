package dev.phonepilot;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Permissions: what Claude may do through Phone Pilot, set by the user on the phone (Phone Pilot > Permissions,
 * PermissionsActivity) and saved only after Confirm and the phone's fingerprint, face or screen lock. No tool can
 * change them: only PermissionsActivity calls save().
 *
 * 1. Apps: every app starts off. An app must be switched on before Claude can read or act in it, launch it, or open a
 *    link in it. Phone Pilot itself can never be switched on: none of its screens can be read or controlled (its
 *    overlay cards are not readable either; the user answers them).
 * 2. Actions: one switch per kind of action, all on by default (ACTIONS below).
 * 3. Installing apps: off by default. Off: install_apk is refused, and Android's package-installer and permission
 *    dialogs (system apps only) are blocked like any app that is off. On: install_apk works and those dialogs can
 *    be used.
 * 4. Allowed websites: empty by default, which means none. Entries are domains (example.com, covering its
 *    subdomains) or URL prefixes (https://example.com/app/). Enforced on open_url for http and https links, and,
 *    best effort, in browsers (see browserCheck): the address bar is read before every action and screen read.
 *    Not covered: pages shown in an app's own WebView (they count as that app), and pages reached by a redirect or a
 *    link until the next command reads the address bar again.
 *
 * 5. Notifications and quick settings (system interface): off by default. Off: reads and actions are refused while
 *    the notification shade, quick settings, the lock screen or a power/volume menu is showing (systemSurface, best
 *    effort by system UI window, node ids and size), as are press_button notifications / quick_settings /
 *    lock_screen and swipes that pull down from the top edge; system UI windows such as heads-up banners are left
 *    out of screen listings and text searches (PilotService). The keyboard and the plain status bar stay judged by
 *    the app behind them.
 * Always blocked, whatever the settings: Android's Settings and accessibility settings apps (settingsApp: known
 * packages, whatever answers the settings intents, and system apps named *.settings), including links and package:
 * URIs that open them; and uninstalling: the installer's uninstall confirmation (by its window class, or uninstall
 * words in 14 languages) and every click or tap on a node that says uninstall (the node, what it holds, labels up to
 * 6 levels above it, or a dialog-sized window that says so; plain Delete / Remove words in app stores and installers),
 * by text, item number or coordinates (best effort). No tool can uninstall.
 *
 * DeviceTools.runLocked asks check() before every command. Every refusal starts with a stable prefix (see the
 * constants below), says nothing was done and says what to ask the user.
 */
final class Perms {
    private Perms() { }

    static final String PREF_APPS = "allowedApps", PREF_ACTIONS_OFF = "actionsOff", PREF_INSTALL = "installApps",
            PREF_SITES = "allowedSites", PREF_SYSUI = "systemInterface", PREF_HOME = "homeScreen";

    static final String NOT_ALLOWED_APP = "Not an allowed app: ", ACTION_OFF = "Action turned off: ",
            INSTALL_OFF = "Installing apps is turned off: ", SITE_NOT_ALLOWED = "Website not allowed: ",
            CHANGING = "Settings are being changed: ", SYSUI_OFF = "System interface turned off: ",
            ALWAYS = "Always blocked: ";
    /** Google Play Store and Google Play services: where Play Protect's dialogs live. Never offered on the Allow card. */
    static boolean playStore(String pkg) {
        return "com.android.vending".equals(pkg) || "com.google.android.gms".equals(pkg);
    }

    private static final String TAIL = " Tell the user in plain words what was blocked and wait for them; don't try "
            + "to get around it.";

    /** Action switches: key, title shown on the phone, the tools it covers. */
    static final String[][] ACTIONS = {
            {"tap", "Tap", "tap, tap_id, tap_text, and closing popups in a batch (dismiss)"},
            {"long_press", "Long press", "long_press"},
            {"swipe", "Swipe and scroll", "swipe, scroll, scroll_to"},
            {"drag", "Drag", "drag"},
            {"type", "Type text", "type_text"},
            {"back", "Back button", "press_button back"},
            {"home", "Home button", "press_button home"},
            {"system", "Recents and other system buttons",
                    "press_button recents, notifications, quick_settings, lock_screen"},
    };

    /** Commands that act on the app in front. */
    static final Set<String> ACTS = new HashSet<>(Arrays.asList(
            "tap_id", "tap_element", "tap_text", "tap", "long_press", "swipe", "drag", "scroll", "scroll_to", "type_text",
            "press_button"));
    /** Commands that read the app in front. */
    static final Set<String> READS = new HashSet<>(Arrays.asList(
            "get_screen", "screenshot", "get_text", "wait_for", "wait_gone"));

    /** While PermissionsActivity asks the user to confirm a change (at most 3 min), every read and action is refused. */
    private static volatile long confirmingAt;

    static void setConfirming(boolean on) { confirmingAt = on ? SystemClock.uptimeMillis() : 0; }

    private static boolean confirming() {
        long at = confirmingAt;
        return at != 0 && SystemClock.uptimeMillis() - at < 180_000;
    }

    // ------------------------------------------------------------------ the settings

    static final class Settings {
        final TreeSet<String> apps = new TreeSet<>(), actionsOff = new TreeSet<>(), sites = new TreeSet<>();
        boolean install, systemUi, home;

        Settings copy() {
            Settings s = new Settings();
            s.apps.addAll(apps);
            s.actionsOff.addAll(actionsOff);
            s.sites.addAll(sites);
            s.install = install;
            s.systemUi = systemUi;
            s.home = home;
            return s;
        }

        boolean same(Settings o) {
            return apps.equals(o.apps) && actionsOff.equals(o.actionsOff) && sites.equals(o.sites) && install == o.install
                    && systemUi == o.systemUi && home == o.home;
        }
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("pilot", Context.MODE_PRIVATE); }

    static Settings load(Context c) {
        SharedPreferences p = prefs(c);
        Settings s = new Settings();
        Set<String> a = p.getStringSet(PREF_APPS, null), off = p.getStringSet(PREF_ACTIONS_OFF, null),
                sites = p.getStringSet(PREF_SITES, null);
        if (a != null) s.apps.addAll(a);
        if (off != null) s.actionsOff.addAll(off);
        if (sites != null) s.sites.addAll(sites);
        s.install = p.getBoolean(PREF_INSTALL, false);
        s.systemUi = p.getBoolean(PREF_SYSUI, false);
        s.home = p.getBoolean(PREF_HOME, false);
        s.apps.remove(c.getPackageName());          // Phone Pilot itself can never be controlled
        for (java.util.Iterator<String> it = s.apps.iterator(); it.hasNext(); )
            if (settingsApp(c, it.next())) it.remove();  // nor can Settings
        return s;
    }

    /** Only PermissionsActivity calls this, after Confirm and a successful BiometricPrompt. */
    static void save(Context c, Settings s) {
        s.apps.remove(c.getPackageName());
        prefs(c).edit().putStringSet(PREF_APPS, new TreeSet<>(s.apps))
                .putStringSet(PREF_ACTIONS_OFF, new TreeSet<>(s.actionsOff))
                .putStringSet(PREF_SITES, new TreeSet<>(s.sites))
                .putBoolean(PREF_INSTALL, s.install).putBoolean(PREF_SYSUI, s.systemUi).putBoolean(PREF_HOME, s.home).apply();
        if (!s.install) {                               // turning installing off ends an install that is running
            PilotService svc = PilotService.get();
            if (svc != null) svc.installer.cancel("Installing apps was turned off in Permissions.");
        }
        Log.add("Permissions saved: " + s.apps.size() + " app(s), " + s.sites.size() + " website(s), installing apps "
                + (s.install ? "on" : "off") + ", notifications and quick settings " + (s.systemUi ? "on" : "off")
                + ", home screen " + (s.home ? "on" : "off")
                + (s.actionsOff.isEmpty() ? "" : ", actions off: " + s.actionsOff) + ".");
    }

    /** One line for the main screen's Permissions card. */
    static String summary(Context c) {
        Settings s = load(c);
        if (s.apps.isEmpty()) return "Apps: none, tap to choose";
        return (s.apps.size() == 1 ? "1 app" : s.apps.size() + " apps") + " · "
                + (s.sites.isEmpty() ? "no websites" : s.sites.size() == 1 ? "1 website" : s.sites.size() + " websites")
                + " · installing " + (s.install ? "on" : "off")
                + (s.actionsOff.isEmpty() ? "" : " · " + s.actionsOff.size() + " action" + (s.actionsOff.size() == 1 ? "" : "s") + " off");
    }

    static String actionTitle(String key) {
        for (String[] a : ACTIONS) if (a[0].equals(key)) return a[1];
        return key;
    }

    /** Which action switch a command needs (null for commands that don't act). */
    static String actionOf(String tool, JSONObject in) {
        switch (tool) {
            case "tap": case "tap_id": case "tap_element": case "tap_text": return "tap";
            case "long_press": return "long_press";
            case "swipe": case "scroll": case "scroll_to": return "swipe";
            case "drag": return "drag";
            case "type_text": return "type";
            case "press_button": {
                String b = in.optString("button", "").trim().toLowerCase(Locale.US);
                return b.equals("back") ? "back" : b.equals("home") ? "home" : "system";
            }
            default: return null;
        }
    }

    /**
     * A website entry in its stored form: a domain ("example.com", lower case, no "www." needed: it covers
     * subdomains) or an http(s) URL prefix. Null when it is neither.
     */
    static String normalizeSite(String raw) {
        String t = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty() || t.contains(" ")) return null;
        if (t.contains("://")) {
            Uri u = Uri.parse(t);
            String sc = u.getScheme(), h = u.getHost();
            if (sc == null || !(sc.equals("http") || sc.equals("https")) || h == null || !h.contains(".")) return null;
            return u.getPath() == null || u.getPath().isEmpty() ? t + "/" : t;
        }
        if (t.startsWith("*.")) t = t.substring(2);
        while (t.endsWith("/")) t = t.substring(0, t.length() - 1);
        if (!t.matches("[a-z0-9-]+(\\.[a-z0-9-]+)+")) return null;
        return t;
    }

    /**
     * Whether an http(s) URL is on the list. hostOnly: the URL came from an address bar that shows only the site
     * (e.g. Chrome's "example.com"), so a URL-prefix entry can only be checked by its site.
     */
    static boolean siteAllowed(Set<String> sites, String url, boolean hostOnly) {
        Uri u = Uri.parse(url);
        String host = u.getHost();
        if (host == null) return false;
        host = host.toLowerCase(Locale.ROOT);
        String low = url.toLowerCase(Locale.ROOT);
        for (String e : sites) {
            if (e.contains("://")) {
                if (low.startsWith(e) || (low + "/").equals(e)) return true;
                String eh = Uri.parse(e).getHost();
                if (hostOnly && eh != null && host.equals(eh)) return true;
            } else if (host.equals(e) || host.endsWith("." + e)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ enforcement

    /** A refusal: the error text, a few words for the status strip, and the app the user could allow (or null). */
    static final class Refusal {
        final String text, brief, pkg;
        Refusal(String text, String brief, String pkg) { this.text = text; this.brief = brief; this.pkg = pkg; }
    }

    /** Null when the command may run now; otherwise why not (nothing was done). */
    static Refusal check(PilotService svc, String name, JSONObject in) {
        Settings st = load(svc);
        boolean act = ACTS.contains(name), read = READS.contains(name);
        boolean gated = act || read || name.equals("launch_app") || name.equals("open_url") || name.equals("install_apk");
        if (!gated) return null;
        if (confirming()) return changing();
        if (name.equals("install_apk")) {
            if (st.install) return null;
            return new Refusal(INSTALL_OFF + "install_apk can't install or update apps while Installing apps is off in "
                    + "Phone Pilot's permissions. Nothing was done. Ask the user to turn on Phone Pilot > Permissions > "
                    + "Installing apps, then try again." + TAIL, "installing apps is off", null);
        }
        if (name.equals("launch_app")) {
            String pkg = svc.appPackage(in.optString("app", ""));
            if (pkg == null) return null;                    // launch_app says no such app
            if (pkg.equals(svc.getPackageName())) return own(svc);
            if (settingsApp(svc, pkg)) return settingsBlocked(svc, pkg);
            if (st.apps.contains(pkg)) return null;
            return appOff(svc, pkg, "launch_app would open " + AllowedLabel.of(svc, pkg) + ", which");
        }
        if (name.equals("open_url")) return checkUrl(svc, st, in.optString("url", "").trim());
        String kind = actionOf(name, in);
        if (kind != null && st.actionsOff.contains(kind)) {
            String tools = "";
            for (String[] a : ACTIONS) if (a[0].equals(kind)) tools = a[2];
            return new Refusal(ACTION_OFF + actionTitle(kind) + " is turned off for Phone Pilot (it covers " + tools
                    + "). Nothing was done. Ask the user to turn it on in Phone Pilot > Permissions > Actions, then try "
                    + "again." + TAIL, actionTitle(kind) + " is off", null);
        }
        if (!st.systemUi && name.equals("press_button")) {
            String b = in.optString("button", "").trim().toLowerCase(Locale.US);
            if (b.equals("notifications") || b.equals("quick_settings") || b.equals("lock_screen"))
                return sysUiOff("press_button " + b + " opens " + (b.equals("lock_screen") ? "the lock screen" :
                        b.equals("notifications") ? "the notification shade" : "quick settings"));
        }
        if (!st.systemUi && name.equals("swipe")) {
            android.util.DisplayMetrics dm = svc.realMetrics();
            int y1 = in.optInt("y1", -1), y2 = in.optInt("y2", -1);
            if (y1 >= 0 && y1 < dm.heightPixels * 0.06f && y2 - y1 > dm.heightPixels * 0.05f)
                return sysUiOff("a swipe down from the top edge of the screen opens the notification shade");
        }
        Refusal un = uninstallTap(svc, name, in);
        if (un != null) return un;
        if ("home".equals(kind)) return null;               // leaves whatever app is in front
        // While the screen changes the front window can briefly be another one; look again for up to 2 s.
        long until = SystemClock.uptimeMillis() + 2000;
        while (true) {
            Refusal why = blocked(svc, st, name, in, act);
            if (why == null || SystemClock.uptimeMillis() >= until) return why;
            SystemClock.sleep(150);
        }
    }

    /** For a batch's popup closing (dismiss): may Phone Pilot tap in the app in front right now? No second look. */
    static Refusal tapNow(PilotService svc) {
        Settings st = load(svc);
        if (confirming()) return changing();
        if (st.actionsOff.contains("tap")) return new Refusal(ACTION_OFF + "Tap is turned off.", "Tap is off", null);
        return blocked(svc, st, "tap", new JSONObject(), true);
    }

    /** Null when the screen may be read now (with a short second look); else why not. For the screen an action returns. */
    static Refusal readBlocked(PilotService svc) {
        Settings st = load(svc);
        if (confirming()) return changing();
        long until = SystemClock.uptimeMillis() + 1000;
        while (true) {
            Refusal why = blocked(svc, st, "get_screen", new JSONObject(), false);
            if (why == null || SystemClock.uptimeMillis() >= until) return why;
            SystemClock.sleep(150);
        }
    }

    private static Refusal checkUrl(PilotService svc, Settings st, String url) {
        Uri u = Uri.parse(url);
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
        boolean web = scheme.equals("http") || scheme.equals("https");
        if (web && !siteAllowed(st.sites, url, false)) return siteOff(url, u.getHost());
        if (!web && (scheme.isEmpty() || scheme.equals("javascript") || scheme.equals("file") || scheme.equals("content")
                || scheme.equals("data") || scheme.equals("intent")))
            return new Refusal(SITE_NOT_ALLOWED + "open_url only opens http and https links to allowed websites, and "
                    + "links into enabled apps; \"" + url + "\" is neither. Nothing was done." + TAIL, "link refused", null);
        if (scheme.equals("package") || url.toLowerCase(Locale.ROOT).contains("android.settings."))
            return settingsBlocked(svc, "com.android.settings");
        String h0 = defaultHandler(svc, url);
        if (h0 != null && settingsApp(svc, h0)) return settingsBlocked(svc, h0);
        String pkg = urlPackage(svc, url, st.apps);
        if (pkg != null && settingsApp(svc, pkg)) return settingsBlocked(svc, pkg);
        if (pkg == null) {
            String h = defaultHandler(svc, url);
            if (h != null && h.equals(svc.getPackageName())) return own(svc);
            return h != null ? appOff(svc, h, "The link " + url + " would open in " + AllowedLabel.of(svc, h) + ", which")
                    : new Refusal(NOT_ALLOWED_APP + "no enabled app can open " + url + " (it would open in "
                    + urlHandlers(svc, url) + "). Nothing was done. Ask the user to turn on the app that should open it "
                    + "in Phone Pilot > Permissions > Apps, then try again." + TAIL, "no enabled app opens the link", null);
        }
        if (!web && browser(svc, pkg))
            return new Refusal(SITE_NOT_ALLOWED + "\"" + url + "\" would open in a browser (" + AllowedLabel.of(svc, pkg)
                    + "); only http and https links to allowed websites may. Nothing was done." + TAIL, "link refused", null);
        return null;
    }

    /**
     * The app open_url must use: null when no enabled app handles the link. The phone's default handler is used
     * when it is enabled; otherwise the first enabled app that can open it. Never Phone Pilot itself.
     */
    static String urlPackage(PilotService svc, String url, Set<String> allowed) {
        if (allowed.isEmpty()) return null;
        PackageManager pm = svc.getPackageManager();
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        ResolveInfo d = pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
        if (d != null && d.activityInfo != null && allowed.contains(d.activityInfo.packageName)) return d.activityInfo.packageName;
        for (ResolveInfo ri : pm.queryIntentActivities(i, 0))
            if (allowed.contains(ri.activityInfo.packageName)) return ri.activityInfo.packageName;
        return null;
    }

    /** The app that opens the link by default, or the only one that can; null when there is a choice or none. */
    private static String defaultHandler(PilotService svc, String url) {
        try {
            PackageManager pm = svc.getPackageManager();
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            ResolveInfo d = pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            if (d != null && d.activityInfo != null && !d.activityInfo.packageName.equals("android")) return d.activityInfo.packageName;
            List<ResolveInfo> all = pm.queryIntentActivities(i, 0);
            if (all.size() == 1) return all.get(0).activityInfo.packageName;
        } catch (Exception ignored) { }
        return null;
    }

    private static String urlHandlers(PilotService svc, String url) {
        List<String> out = new ArrayList<>();
        try {
            for (ResolveInfo ri : svc.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_VIEW, Uri.parse(url)), 0)) {
                String l = AllowedLabel.of(svc, ri.activityInfo.packageName);
                if (!out.contains(l)) out.add(l);
                if (out.size() == 4) break;
            }
        } catch (Exception ignored) { }
        return out.isEmpty() ? "no app" : android.text.TextUtils.join(", ", out);
    }

    /** Why the screen may not be read (act=false) or acted on (act=true) now, or null when it may. */
    private static Refusal blocked(PilotService svc, Settings st, String name, JSONObject in, boolean act) {
        String surface = systemSurface(svc);
        if (surface != null) {
            // The shade, quick settings, the lock screen or a power/volume menu covers the app behind it.
            if (!st.systemUi) return sysUiOff(surface + " is showing");
            return null;
        }
        if (svc.playProtectShowing())
            return new Refusal(ALWAYS + "Google Play Protect is showing a dialog or screen. Phone Pilot never reads or "
                    + "acts on Play Protect, so nothing was " + (act ? "done" : "read") + ". Ask the user to deal with it "
                    + "themselves on the phone (ask_user), then try again." + TAIL, "Play Protect is showing", null);
        if (!act && svc.recentsShowing())
            return new Refusal(ALWAYS + "Android's Recents (overview) screen is showing. It shows snapshots of other apps, "
                    + "so Phone Pilot never reads it, even with Home screen on. Nothing was read. Press home or back "
                    + "(press_button) or open an enabled app with launch_app, then try again." + TAIL,
                    "Recents can't be read", null);
        PilotService.Front f = svc.front();
        List<String> pkgs = new ArrayList<>();
        if (!f.active.isEmpty() && !neutral(f.active, f.activeType)) pkgs.add(f.active);
        for (String p : f.apps) if (!pkgs.contains(p) && !neutral(p, AccessibilityWindowInfo.TYPE_APPLICATION)) pkgs.add(p);
        if (pkgs.isEmpty())
            return new Refusal(NOT_ALLOWED_APP + "the app in front could not be identified (the lock screen, or a system "
                    + "screen with no app behind it). Nothing was " + (act ? "done" : "read") + ". Ask the user to unlock "
                    + "the phone and open an enabled app, then try again." + TAIL, "app in front unknown", null);
        for (String p : pkgs) {
            if (p.equals(svc.getPackageName())) return own(svc);
            if (settingsApp(svc, p)) return settingsBlocked(svc, p);
            if (systemDialog(svc, p)) {
                if (act && uninstallDialog(svc, p))
                    return new Refusal(ALWAYS + "the dialog in front is Android's uninstall confirmation, and Phone Pilot "
                            + "never uninstalls apps. Nothing was done. If an app should be uninstalled, ask the user to "
                            + "do it themselves." + TAIL, "uninstalling is always blocked", null);
                String waiting = svc.installer.awaitingPerson();
                if (act && waiting != null && p.endsWith(".packageinstaller"))
                    return new Refusal(ALWAYS + "install_apk is waiting for the person to approve a new app: "
                            + "its package name wasn't declared (package=), so only the person may tap Install. Nothing was done. Ask the user (ask_user) to check the app and "
                            + "tap Install themselves (next time, pass package= with the name you expect)." + TAIL,
                            "the person must approve this install", null);
                if (st.install) continue;
                return new Refusal(INSTALL_OFF + "the install or permission dialog in front (" + AllowedLabel.of(svc, p)
                        + ") can only be used by Phone Pilot when Installing apps is on. Nothing was done. Ask the user to "
                        + "answer the dialog themselves, or to turn on Phone Pilot > Permissions > Installing apps, then "
                        + "try again." + TAIL, "installing apps is off", null);
            }
            if (launcher(svc, p)) {
                if (!act) {
                    if (st.home) continue;
                    return new Refusal(NOT_ALLOWED_APP + "the home screen (" + AllowedLabel.of(svc, p) + ") can't be read "
                            + "while Home screen is off in Phone Pilot's permissions: its widgets and folders can show "
                            + "content from apps that are off. Nothing was read. Open an enabled app with launch_app, or "
                            + "ask the user to turn on Phone Pilot > Permissions > Home screen." + TAIL,
                            "home screen can't be read", null);
                }
                if (st.home && HOME_OK.contains(name)) {
                    Refusal top = homeTopZone(svc, name, in);
                    if (top != null) return top;
                    continue;
                }
                if (st.home)
                    return new Refusal(NOT_ALLOWED_APP + "on the home screen (" + AllowedLabel.of(svc, p) + ") Phone Pilot "
                            + "only drags, swipes and scrolls (Permissions > Home screen). Taps, long presses and typing "
                            + "stay refused because a tap would open an app that may be off. Nothing was done. Open an "
                            + "enabled app with launch_app instead." + TAIL, "home screen: drag and swipe only", null);
                return new Refusal(NOT_ALLOWED_APP + "the home screen (" + AllowedLabel.of(svc, p) + ") can't be acted on "
                        + "while Home screen is off in Phone Pilot's permissions. Nothing was done. To let the "
                        + "agent rearrange icons (drag, swipe and scroll only; taps stay refused), ask the user to turn on "
                        + "Phone Pilot > Permissions > Home screen (from app 0.25). Otherwise open an enabled app with "
                        + "launch_app instead." + TAIL, "home screen is read-only", null);
            }
            if (!st.apps.contains(p)) return appOff(svc, p, AllowedLabel.of(svc, p) + ", the app in front,");
            if (browser(svc, p)) {
                Refusal r = browserCheck(svc, st, p, name, in);
                if (r != null) return r;
            }
        }
        return act ? coveredStart(svc, name, in) : null;
    }

    /** A tap, long press, swipe, drag or scroll that starts on a window of an app that is off (a chat head, a floating video). */
    private static Refusal coveredStart(PilotService svc, String name, JSONObject in) {
        int x, y;
        if (name.equals("tap") || name.equals("long_press")) { x = in.optInt("x", -1); y = in.optInt("y", -1); }
        else if (name.equals("swipe") || name.equals("drag")) { x = in.optInt("x1", -1); y = in.optInt("y1", -1); }
        else if (name.equals("scroll") || name.equals("scroll_to")) {       // where the swipe it makes would start
            int[] st = svc.scrollStart(in.optString("direction", name.equals("scroll_to") ? "down" : ""));
            if (st == null) return null;
            x = st[0]; y = st[1];
        }
        else return null;
        if (x < 0 || y < 0) return null;
        List<ScreenGuard.Win> wins = svc.windowSnapshotWait();
        if (wins == null)
            return new Refusal(NOT_ALLOWED_APP + "Android didn't say which windows are on screen, so the touch at (" + x + ","
                    + y + ") can't be checked against apps that are off. Nothing was done. Try again in a moment." + TAIL,
                    "windows unknown: touch refused", null);
        String pkg = ScreenGuard.blockedAt(wins, policy(svc), x, y);
        if (pkg == null) return null;
        return new Refusal(NOT_ALLOWED_APP + "the spot (" + x + "," + y + ") is covered by a window of " + pkg
                + ", which is not enabled for Phone Pilot (a floating bubble, overlay or pop-up). Nothing was done. Ask "
                + "the user to close it or to turn that app on in Phone Pilot > Permissions > Apps, then try again." + TAIL,
                "that spot is covered by an app that is off", null);
    }

    /** What Phone Pilot may do on the home screen when Permissions > Home screen is on. Never taps. */
    private static final Set<String> HOME_OK = new HashSet<>(Arrays.asList("drag", "swipe", "scroll", "scroll_to"));

    /**
     * On the home screen a drag, swipe or scroll may not start or end in the top 12% of the screen (where launchers
     * show Remove and Uninstall), and a swipe held longer than the long-press time would pick an icon up and drag it,
     * so it must be a drag (which has this guard).
     */
    private static Refusal homeTopZone(PilotService svc, String name, JSONObject in) {
        int limit = (int) (svc.realMetrics().heightPixels * 0.12f);
        int y1 = Integer.MAX_VALUE, y2 = Integer.MAX_VALUE;
        if (name.equals("drag") || name.equals("swipe")) {
            y1 = in.optInt("y1", limit);
            y2 = in.optInt("y2", limit);
        } else if (name.equals("scroll") || name.equals("scroll_to")) {
            int[] ys = svc.scrollEnds(in.optString("direction", name.equals("scroll_to") ? "down" : ""));
            if (ys != null) { y1 = ys[0]; y2 = ys[1]; }
        } else return null;
        if (y1 < limit || y2 < limit)
            return new Refusal(ALWAYS + "on the home screen a " + name + " may not start or end in the top 12% of the "
                    + "screen, where launchers show Remove and Uninstall. Nothing was done. Keep it lower down." + TAIL,
                    "home screen: no gestures at the top", null);
        if (name.equals("swipe") && in.optInt("duration_ms", 300) > android.view.ViewConfiguration.getLongPressTimeout())
            return new Refusal(ALWAYS + "on the home screen a swipe longer than " + android.view.ViewConfiguration.getLongPressTimeout()
                    + " ms would pick an icon up and drag it. Nothing was done. Use drag to move an icon (it keeps clear "
                    + "of the top of the screen), or a shorter swipe." + TAIL, "home screen: use drag for slow swipes", null);
        return null;
    }

    /** System UI, the keyboard and Android's own dialogs: judged by the app behind them. */
    private static boolean neutral(String pkg, int type) {
        return pkg.equals("com.android.systemui") || pkg.equals("android")
                || type == AccessibilityWindowInfo.TYPE_INPUT_METHOD || type == AccessibilityWindowInfo.TYPE_SYSTEM
                || type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER;
    }

    /** Android's package installer or permission dialog (a system app, so no other app can pose as one). */
    private static boolean systemDialog(PilotService svc, String pkg) {
        if (!(pkg.endsWith(".packageinstaller") || pkg.endsWith(".permissioncontroller"))) return false;
        try {
            ApplicationInfo ai = svc.getPackageManager().getApplicationInfo(pkg, 0);
            return (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Which windows may be read, tapped and shown in screenshots right now (see ScreenGuard): apps switched on, the
     * system UI when Notifications and quick settings is on, Android's install and permission dialogs when
     * Installing apps is on, and the home screen (reading it is gated separately). Never Phone Pilot's own windows.
     */
    static ScreenGuard.Policy policy(final PilotService svc) {
        final Settings st = load(svc);
        final Map<String, Boolean> seen = new HashMap<>();
        return new ScreenGuard.Policy() {
            @Override public boolean allowed(String pkg) {
                Boolean b = seen.get(pkg);
                if (b == null) {
                    b = pkg.equals("com.android.systemui") ? st.systemUi
                            : pkg.equals(svc.getPackageName()) ? Boolean.FALSE
                            : st.apps.contains(pkg) || (st.install && systemDialog(svc, pkg)) || launcher(svc, pkg);
                    seen.put(pkg, b);
                }
                return b;
            }
            @Override public boolean own(String pkg) { return svc.getPackageName().equals(pkg); }
        };
    }

    /** The phone's home screen app(s). */
    static boolean launcher(PilotService svc, String pkg) {
        PackageManager pm = svc.getPackageManager();
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo d = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        if (d != null && d.activityInfo != null && !d.activityInfo.packageName.equals("android"))
            return pkg.equals(d.activityInfo.packageName);
        for (ResolveInfo ri : pm.queryIntentActivities(home, 0))     // no default chosen yet
            if (pkg.equals(ri.activityInfo.packageName) && !pkg.equals("com.android.settings")) return true;
        return false;
    }

    // ------------------------------------------------------------------ always blocked: Settings, uninstalling

    /** Android's settings and accessibility settings apps, also manufacturers' (they can never be switched on). */
    private static final Set<String> SETTINGS_PKGS = new HashSet<>(Arrays.asList(
            "com.android.settings", "com.android.settings.intelligence", "com.google.android.settings.intelligence",
            "com.samsung.android.settings", "com.samsung.android.settings.intelligence", "com.samsung.accessibility",
            "com.samsung.android.accessibility.talkback", "com.google.android.marvin.talkback",
            "com.samsung.android.lool", "com.miui.securitycenter", "com.miui.settings", "com.oplus.settings",
            "com.coloros.settings", "com.huawei.systemmanager", "com.android.tv.settings"));

    private static Set<String> settingsHandlers;

    /** Android's settings (or accessibility settings) on this phone, whatever the manufacturer calls it. */
    static synchronized boolean settingsApp(Context c, String pkg) {
        if (SETTINGS_PKGS.contains(pkg)) return true;
        if (settingsHandlers == null) {
            Set<String> h = new HashSet<>();
            String[] actions = {android.provider.Settings.ACTION_SETTINGS, android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS,
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.provider.Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS};
            for (String a : actions) {
                try {
                    Intent i = new Intent(a);
                    if (a.equals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)) i.setData(Uri.parse("package:" + c.getPackageName()));
                    for (ResolveInfo ri : c.getPackageManager().queryIntentActivities(i, 0)) h.add(ri.activityInfo.packageName);
                } catch (Exception ignored) { }
            }
            h.remove(c.getPackageName());
            settingsHandlers = h;
        }
        if (settingsHandlers.contains(pkg)) return true;
        // A system app named like a settings app (manufacturer variants).
        if (pkg.endsWith(".settings")) {
            try {
                return (c.getPackageManager().getApplicationInfo(pkg, 0).flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            } catch (Exception ignored) { }
        }
        return false;
    }

    /**
     * Best effort: the package installer also shows the uninstall confirmation. Recognised by the window class the
     * installer announced (UninstallerActivity, UninstallAlertDialogFragment: any language), or by uninstall wording
     * (14 languages, see PopupWords) or an id with "uninstall" in it on the installer's screen. An installer screen
     * that is neither (an install started elsewhere, "App installed") follows the Installing apps switch.
     */
    private static boolean uninstallDialog(PilotService svc, String pkg) {
        if (svc.uninstallClass) return true;
        try {
            for (AccessibilityWindowInfo w : svc.getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null || r.getPackageName() == null || !pkg.equals(r.getPackageName().toString())) continue;
                if (mentionsUninstall(r, 0, false)) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    /** An id with "uninstall" in it, or text or a description that says uninstall (generic words too when store is set). */
    private static boolean mentionsUninstall(AccessibilityNodeInfo n, int depth, boolean store) {
        if (n == null || depth > 30) return false;
        if (uninstallLabel(n, store)) return true;
        for (int i = 0; i < n.getChildCount(); i++) if (mentionsUninstall(n.getChild(i), depth + 1, store)) return true;
        return false;
    }

    /** This node's own id, text or description says uninstall. */
    private static boolean uninstallLabel(AccessibilityNodeInfo n, boolean store) {
        String id = n.getViewIdResourceName();
        if (id != null && id.toLowerCase(Locale.ROOT).contains("uninstall")) return true;
        return uninstallText(n.getText(), store) || uninstallText(n.getContentDescription(), store);
    }

    private static boolean uninstallText(CharSequence cs, boolean store) {
        if (cs == null) return false;
        String t = cs.toString();
        return PopupWords.isUninstall(t) || (store && PopupWords.isUninstallGeneric(t));
    }

    /** App stores and installers, where a plain "Delete" or "Remove" button uninstalls the app. */
    private static boolean storeOrInstaller(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        return p.endsWith(".packageinstaller") || p.equals("com.android.vending") || p.equals("com.sec.android.app.samsungapps")
                || p.equals("com.huawei.appmarket") || p.equals("com.xiaomi.mipicks") || p.equals("com.heytap.market")
                || p.equals("com.amazon.venezia") || p.equals("org.fdroid.fdroid") || p.equals("com.aurora.store")
                || p.contains("appstore") || p.contains("app_store") || p.contains("appmarket") || p.contains("galaxystore");
    }

    /**
     * Whether a finger touch at (x, y) would press an uninstall button or answer an uninstall confirmation: the node
     * under the point is judged by uninstallNode; with no node there, a dialog-sized window whose content says uninstall
     * counts. Plain Delete / Remove words count only in app stores and installers.
     */
    static boolean uninstallAt(PilotService svc, int x, int y) {
        try {
            List<AccessibilityWindowInfo> ws = new ArrayList<>(svc.getWindows());
            Collections.sort(ws, new Comparator<AccessibilityWindowInfo>() {
                @Override public int compare(AccessibilityWindowInfo a, AccessibilityWindowInfo b) { return b.getLayer() - a.getLayer(); }
            });
            for (AccessibilityWindowInfo w : ws) {
                android.graphics.Rect wb = new android.graphics.Rect();
                w.getBoundsInScreen(wb);
                if (!wb.contains(x, y) || w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null) return false;
                AccessibilityNodeInfo n = deepestAt(root, 0, x, y);
                if (n != null) return uninstallNode(svc, n);
                return dialogSized(svc, wb) && mentionsUninstall(root, 0, false);
            }
        } catch (Exception ignored) { }
        return false;
    }

    /**
     * Whether pressing this node would press an uninstall button or answer an uninstall confirmation, whatever the
     * agent asked for (a fragment of the label, an item number, a popup label): the node or what it holds says uninstall
     * in any of the 14 languages (plain Delete / Remove words too in an app store or installer), or one of its labels
     * up to 6 levels above does, or its window is dialog-sized and its content says uninstall.
     */
    static boolean uninstallNode(PilotService svc, AccessibilityNodeInfo n) {
        if (n == null) return false;
        try {
            String pkg = n.getPackageName() == null ? "" : n.getPackageName().toString();
            boolean store = storeOrInstaller(pkg);
            if (mentionsUninstall(n, 0, store)) return true;
            AccessibilityNodeInfo p = n.getParent();
            for (int i = 0; p != null && i < 6; i++, p = p.getParent()) if (uninstallLabel(p, store)) return true;
            AccessibilityWindowInfo w = n.getWindow();
            if (w == null) return false;
            android.graphics.Rect wb = new android.graphics.Rect();
            w.getBoundsInScreen(wb);
            return dialogSized(svc, wb) && mentionsUninstall(w.getRoot(), 0, false);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean dialogSized(PilotService svc, android.graphics.Rect wb) {
        android.util.DisplayMetrics dm = svc.realMetrics();
        return (long) wb.width() * wb.height() < 0.85 * dm.widthPixels * dm.heightPixels;
    }

    private static AccessibilityNodeInfo deepestAt(AccessibilityNodeInfo n, int depth, int x, int y) {
        if (n == null || depth > 40 || !n.isVisibleToUser()) return null;
        android.graphics.Rect b = new android.graphics.Rect();
        n.getBoundsInScreen(b);
        if (!b.contains(x, y)) return null;
        for (int i = n.getChildCount() - 1; i >= 0; i--) {
            AccessibilityNodeInfo c = deepestAt(n.getChild(i), depth + 1, x, y);
            if (c != null) return c;
        }
        return n;
    }

    /** Best effort: refuse a tap on an item labelled "Uninstall" (any of 14 languages) in any app, e.g. an app store's button. */
    private static Refusal uninstallTap(PilotService svc, String name, JSONObject in) {
        boolean hit = false;
        String front = svc.front().active;
        boolean store = storeOrInstaller(front);
        if (name.equals("tap_text")) {
            String t = in.optString("text", "");
            hit = PopupWords.isUninstall(t) || (store && PopupWords.isUninstallGeneric(t))
                    || in.optString("res_id", "").toLowerCase(Locale.ROOT).contains("uninstall");
        } else if (name.equals("tap_id") || name.equals("tap_element") || name.equals("long_press")) {
            AccessibilityNodeInfo n = svc.peekNode(in.optInt("id", in.optInt("index", -1)));
            if (n != null) hit = mentionsUninstall(n, 0, store);
            if (!hit && name.equals("long_press") && in.has("x") && in.has("y"))
                hit = uninstallAt(svc, in.optInt("x", -1), in.optInt("y", -1));
        } else if (name.equals("tap") && in.has("x") && in.has("y")) {
            hit = uninstallAt(svc, in.optInt("x", -1), in.optInt("y", -1));
        }
        if (!hit) return null;
        return new Refusal(ALWAYS + "Phone Pilot never uninstalls apps, so it doesn't tap \"Uninstall\" or answer an uninstall "
                + "confirmation. Nothing was done. If an app should be uninstalled, ask the user to do it themselves." + TAIL,
                "uninstalling is always blocked", null);
    }

    // ------------------------------------------------------------------ system interface (best effort)

    private static final String[] QS_IDS = {"quick_settings_panel", "qs_frame", "quick_qs_panel", "qs_panel",
            "quick_settings_container", "qs_detail"};
    private static final String[] MENU_IDS = {"global_actions_view", "global_actions_grid", "global_actions_container",
            "volume_dialog", "volume_dialog_container", "volume_row"};

    /**
     * What system interface covers the screen, or null: the lock screen, quick settings, the notification shade, or a
     * power or volume menu (by system UI window, node ids and size). A heads-up banner or the status and navigation
     * bars don't count: they stay judged by the app behind them (and are left out of screen reads while the switch is
     * off; see PilotService.readScreen).
     */
    static String systemSurface(PilotService svc) {
        try {
            android.app.KeyguardManager km = (android.app.KeyguardManager) svc.getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null && km.isKeyguardLocked()) return "the lock screen";
            int h = svc.realMetrics().heightPixels;
            for (AccessibilityWindowInfo w : svc.getWindows()) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD
                        || w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null || r.getPackageName() == null || !r.getPackageName().toString().equals("com.android.systemui")) continue;
                CharSequence title = w.getTitle();
                String t = title == null ? "" : title.toString().toLowerCase(Locale.ROOT);
                if (t.contains("volume") || t.contains("power") || t.contains("global actions") || visibleId(r, MENU_IDS, 0) != null)
                    return "a power or volume menu";
                if (visibleId(r, QS_IDS, 0) != null) return "quick settings";
                AccessibilityNodeInfo stack = visibleId(r, new String[]{"notification_stack_scroller", "notification_panel"}, 0);
                if (stack != null) {
                    android.graphics.Rect b = new android.graphics.Rect();
                    stack.getBoundsInScreen(b);
                    if (b.height() >= h * 0.35f) return "the notification shade";
                }
                android.graphics.Rect wb = new android.graphics.Rect();
                w.getBoundsInScreen(wb);
                if (wb.height() < h * 0.15f) continue;              // status or navigation bar
                android.graphics.Rect content = new android.graphics.Rect();
                contentBounds(r, 0, content);
                if (content.height() >= h * 0.5f) return "a system screen (the notification shade, quick settings or a system menu)";
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static AccessibilityNodeInfo visibleId(AccessibilityNodeInfo n, String[] ids, int depth) {
        if (n == null || depth > 25) return null;
        String id = n.getViewIdResourceName();
        if (id != null && n.isVisibleToUser()) for (String i : ids) if (id.endsWith("/" + i)) return n;
        for (int k = 0; k < n.getChildCount(); k++) {
            AccessibilityNodeInfo f = visibleId(n.getChild(k), ids, depth + 1);
            if (f != null) return f;
        }
        return null;
    }

    /** The area covered by visible items with text (a heads-up banner covers little; the shade, most of the screen). */
    static void contentBounds(AccessibilityNodeInfo n, int depth, android.graphics.Rect out) {
        if (n == null || depth > 25 || !n.isVisibleToUser()) return;
        if ((n.getText() != null && n.getText().length() > 0) || (n.getContentDescription() != null && n.getContentDescription().length() > 0)) {
            android.graphics.Rect b = new android.graphics.Rect();
            n.getBoundsInScreen(b);
            if (out.isEmpty()) out.set(b); else out.union(b);
        }
        for (int k = 0; k < n.getChildCount(); k++) contentBounds(n.getChild(k), depth + 1, out);
    }

    // ------------------------------------------------------------------ browsers (best effort)

    private static final Set<String> KNOWN_BROWSERS = new HashSet<>(Arrays.asList(
            "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary",
            "com.sec.android.app.sbrowser", "com.sec.android.app.sbrowser.beta",
            "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus",
            "com.microsoft.emmx", "com.brave.browser", "com.opera.browser", "com.opera.mini.native",
            "com.duckduckgo.mobile.android", "com.vivaldi.browser", "com.kiwibrowser.browser"));
    /** Resource ids of browsers' address bars (the part after "id/"). */
    private static final String[] BAR_IDS = {"url_bar", "location_bar_edit_text", "mozac_browser_toolbar_url_view",
            "mozac_browser_toolbar_edit_url_view", "url_field", "address_bar", "address_bar_edit_text", "url_edit_text"};

    private static Set<String> browsers = new HashSet<>();
    private static long browsersAt;
    /** The last page address read from each browser's address bar (it hides while a page scrolls). */
    private static final Map<String, String> lastUrl = new HashMap<>();

    /** A known browser, or any app that opens plain web links (http VIEW without a specific site). */
    static synchronized boolean browser(PilotService svc, String pkg) {
        if (KNOWN_BROWSERS.contains(pkg)) return true;
        long now = SystemClock.uptimeMillis();
        if (browsersAt == 0 || now - browsersAt > 60_000) {
            Set<String> b = new HashSet<>();
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"));
                i.addCategory(Intent.CATEGORY_BROWSABLE);
                for (ResolveInfo ri : svc.getPackageManager().queryIntentActivities(i, 0)) b.add(ri.activityInfo.packageName);
            } catch (Exception ignored) { }
            browsers = b;
            browsersAt = now;
        }
        return browsers.contains(pkg);
    }

    /**
     * Best effort, in a browser that is switched on: the page address must be on the website list for any read or
     * action, read from the address bar (or the last address it showed, while it is hidden). type_text into the
     * address bar is allowed only with an allowed address, so Claude can go to an allowed page from anywhere.
     * Limits: the address bar is matched by known resource ids; a browser that shows only the site name is checked by
     * site; a page reached by a redirect or a link is checked from the next command on.
     */
    private static Refusal browserCheck(PilotService svc, Settings st, String pkg, String name, JSONObject in) {
        String label = AllowedLabel.of(svc, pkg);
        if (name.equals("type_text") && targetsAddressBar(svc, pkg, in)) {
            String t = in.optString("text", "").trim();
            String url = t.contains("://") ? t : "https://" + t;
            Uri u = Uri.parse(url);
            boolean ok = !t.isEmpty() && !t.contains(" ") && u.getHost() != null && u.getHost().contains(".")
                    && siteAllowed(st.sites, url, false);
            if (ok) return null;
            return new Refusal(SITE_NOT_ALLOWED + "in " + label + "'s address bar Phone Pilot only types the address of "
                    + "an allowed website (a domain or URL from the list), not \"" + t + "\". Nothing was typed. Ask the "
                    + "user to add the site in Phone Pilot > Permissions > Allowed websites, then try again." + TAIL,
                    "website not allowed", null);
        }
        String page = pageUrl(svc, pkg);
        if (page == null)
            return new Refusal(SITE_NOT_ALLOWED + "Phone Pilot could not read which page " + label + " shows (a new tab, "
                    + "or the address bar is hidden), so it can't check it against the allowed websites. Nothing was done. "
                    + "Open an allowed website with open_url, then try again." + TAIL, "page address unknown", null);
        boolean hostOnly = page.endsWith("#hostonly");
        String url = hostOnly ? page.substring(0, page.length() - "#hostonly".length()) : page;
        if (siteAllowed(st.sites, url, hostOnly)) return null;
        return siteOff(url, Uri.parse(url).getHost());
    }

    private static boolean isBar(AccessibilityNodeInfo n) {
        String id = n == null ? null : n.getViewIdResourceName();
        if (id == null) return false;
        for (String b : BAR_IDS) if (id.endsWith("/" + b) || id.equals(b)) return true;
        return false;
    }

    /** Would type_text go into the address bar? When unsure (the field isn't found yet), yes. */
    private static boolean targetsAddressBar(PilotService svc, String pkg, JSONObject in) {
        String rid = in.optString("res_id", "").trim(), into = in.optString("into", "").trim();
        if (!rid.isEmpty()) {
            for (String b : BAR_IDS) if (rid.equals(b) || rid.endsWith("/" + b)) return true;
            return false;
        }
        if (!into.isEmpty()) {
            List<AccessibilityNodeInfo> found = svc.findNodes(into, "", false);
            for (AccessibilityNodeInfo n : found) if (n.isEditable()) return isBar(n);
            return true;     // not a field itself: typeInto taps it and types into whatever takes focus
        }
        int id = in.optInt("id", in.optInt("index", -1));
        if (id >= 0) return isBar(svc.peekNode(id));
        return isBar(svc.findFocus(AccessibilityNodeInfo.FOCUS_INPUT));
    }

    /** The page address in this browser ("...#hostonly" when the bar shows only the site), or null when unknown. */
    private static String pageUrl(PilotService svc, String pkg) {
        AccessibilityNodeInfo bar = null;
        for (String b : BAR_IDS) {
            for (AccessibilityNodeInfo n : svc.findNodes("", b, false))
                if (n.getPackageName() != null && pkg.equals(n.getPackageName().toString())) { bar = n; break; }
            if (bar != null) break;
        }
        synchronized (lastUrl) {
            if (bar != null && !bar.isFocused()) {       // while it is being edited it shows typed text, not the page
                CharSequence cs = bar.getText();
                String t = cs == null || bar.isShowingHintText() ? "" : cs.toString().trim();
                if (t.isEmpty() || t.contains(" ")) {   // a new tab, or a title instead of an address
                    lastUrl.remove(pkg);
                    return null;
                }
                String url = t.contains("://") ? t : "https://" + t;
                Uri u = Uri.parse(url);
                if (u.getHost() == null || !u.getHost().contains(".")) { lastUrl.remove(pkg); return null; }
                boolean hostOnly = !t.contains("/");
                String v = hostOnly ? url + "#hostonly" : url;
                lastUrl.put(pkg, v);
                return v;
            }
            return lastUrl.get(pkg);
        }
    }

    // ------------------------------------------------------------------ messages

    private static Refusal sysUiOff(String what) {
        return new Refusal(SYSUI_OFF + what + ", and Notifications and quick settings is off in Phone Pilot's "
                + "permissions. Nothing was done. Ask the user to close it (or turn on Phone Pilot > Permissions > "
                + "Notifications and quick settings, if they want you to use it), then try again." + TAIL,
                "notifications and quick settings are off", null);
    }

    private static Refusal settingsBlocked(PilotService svc, String pkg) {
        return new Refusal(ALWAYS + AllowedLabel.of(svc, pkg) + " is Android's settings, which Phone Pilot can never "
                + "open, read or control (that includes app info, accessibility and uninstall screens). Nothing was "
                + "done. If a setting must change, ask the user to change it themselves." + TAIL,
                "Settings is always blocked", null);
    }

    private static Refusal own(PilotService svc) {
        return new Refusal(NOT_ALLOWED_APP + "Phone Pilot's own screens (" + svc.getPackageName() + ") can never be read "
                + "or controlled, including its Permissions screen. Nothing was done. Ask the user to leave Phone Pilot "
                + "and open an enabled app (or use launch_app), then try again." + TAIL, "Phone Pilot itself", null);
    }

    private static Refusal changing() {
        return new Refusal(CHANGING + "the user is confirming a change to Phone Pilot's permissions on the phone, and "
                + "nothing is read or done until they finish. Nothing was done. Wait about 30 s, then try again." + TAIL,
                "settings are being changed", null);
    }

    private static Refusal appOff(PilotService svc, String pkg, String what) {
        String plain = AllowedLabel.plain(svc, pkg);
        boolean card = !playStore(pkg);       // no one-tap Allow for the Play Store or Play services (Play Protect)
        return new Refusal(NOT_ALLOWED_APP + what + " is not enabled for Phone Pilot. Nothing was done. Ask the user to "
                + "turn on " + plain + " (" + pkg + ") in Phone Pilot > Permissions > Apps"
                + (card ? " (or tap Allow on the \"Let the agent control " + plain + "?\" card now on the phone)" : "")
                + ", then try again." + TAIL, plain + " is not enabled", card ? pkg : null);
    }

    private static Refusal siteOff(String url, String host) {
        String h = host == null ? url : host.toLowerCase(Locale.ROOT);
        if (h.startsWith("www.")) h = h.substring(4);
        return new Refusal(SITE_NOT_ALLOWED + url + " is not on Phone Pilot's list of allowed websites. Nothing was done. "
                + "Ask the user to add " + h + " in Phone Pilot > Permissions > Allowed websites, then try again." + TAIL,
                h + " is not allowed", null);
    }

    /** App names for messages and the phone's screens. */
    static final class AllowedLabel {
        private AllowedLabel() { }

        /** "Calculator (com.example.calc)". */
        static String of(Context c, String pkg) {
            String p = plain(c, pkg);
            return p.equals(pkg) ? pkg : p + " (" + pkg + ")";
        }

        /** "Calculator", or the package when it has no label. */
        static String plain(Context c, String pkg) {
            try {
                PackageManager pm = c.getPackageManager();
                return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
            } catch (Exception e) {
                return pkg;
            }
        }
    }
}
