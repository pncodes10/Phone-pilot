package dev.phonepilot;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityWindowInfo;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Allowed apps: the apps the user lets Phone Pilot act in, chosen on the phone (main screen > Allowed apps,
 * or Allow on the "Let Claude control ...?" card) and stored in SharedPreferences. Every app starts blocked:
 * an empty list means no app (also for installs updated from a version without the setting). No tool can
 * change the list; only taps on the phone do.
 *
 * The tool dispatcher (DeviceTools.runLocked) asks check() before every command:
 * - actions (tap, type, swipe, scroll, press_button...) and reads (get_screen, screenshot, get_text,
 *   wait_for, wait_gone) are refused while an app that is not allowed is on screen;
 * - launch_app and open_url are refused when the app they would open is not allowed;
 * - everything else (status, ask_user, wait, list_apps, install_apk, scripts) is not checked here; the
 *   steps of a batch or saved script are each checked on their own.
 *
 * Always fine, whatever the list: Phone Pilot itself, Android's package installer and permission dialogs
 * (system apps only, so install_apk keeps working), and press_button home. The home screen (launcher)
 * may be read but not acted on. The system UI (status bar, shade, navigation), the keyboard and Android's
 * own "android" dialogs are judged by the app behind them.
 */
final class AllowedApps {
    private AllowedApps() { }

    static final String PREF = "allowedApps";

    /** Commands that act on the app in front. */
    static final Set<String> ACTS = new HashSet<>(Arrays.asList(
            "tap_id", "tap_element", "tap_text", "tap", "long_press", "swipe", "scroll", "scroll_to", "type_text",
            "press_button"));
    /** Commands that read the app in front. */
    static final Set<String> READS = new HashSet<>(Arrays.asList(
            "get_screen", "screenshot", "get_text", "wait_for", "wait_gone"));

    // ------------------------------------------------------------------ the setting (phone UI only)

    static Set<String> get(Context c) {
        Set<String> s = c.getSharedPreferences("pilot", Context.MODE_PRIVATE).getStringSet(PREF, null);
        return s == null ? new TreeSet<String>() : new TreeSet<>(s);
    }

    /** Only from the phone's own UI (the picker, or Allow on the card). */
    static void set(Context c, Set<String> pkgs) {
        c.getSharedPreferences("pilot", Context.MODE_PRIVATE).edit().putStringSet(PREF, new TreeSet<>(pkgs)).apply();
        Log.add(pkgs.isEmpty() ? "Allowed apps: none." : "Allowed apps: " + pkgs.size() + " ("
                + android.text.TextUtils.join(", ", new TreeSet<>(pkgs)) + ").");
    }

    /** Allow on the "Let Claude control ...?" card. */
    static void add(Context c, String pkg) {
        Set<String> s = get(c);
        if (s.add(pkg)) set(c, s);
    }

    /** "none, tap to choose", "1 app" or "N apps". */
    static String summary(Context c) {
        int n = get(c).size();
        return n == 0 ? "none, tap to choose" : n == 1 ? "1 app" : n + " apps";
    }

    /** A refusal: the error text, and the app the user could allow (null when there is none to offer). */
    static final class Refusal {
        final String text, pkg;
        Refusal(String text, String pkg) { this.text = text; this.pkg = pkg; }
    }

    // ------------------------------------------------------------------ enforcement

    /** Null when the command may run now; otherwise why not (nothing was done). */
    static Refusal check(PilotService svc, String name, JSONObject in) {
        Set<String> allowed = get(svc);
        if (name.equals("launch_app")) {
            String pkg = svc.appPackage(in.optString("app", ""));
            if (pkg == null || pkg.equals(svc.getPackageName()) || allowed.contains(pkg)) return null;   // unknown: launch_app says so
            return refusal(svc, allowed, pkg, "launch_app would open " + label(svc, pkg) + ", which the user has not "
                    + "allowed.");
        }
        if (name.equals("open_url")) {
            String url = in.optString("url", "");
            if (urlPackage(svc, url, allowed) != null) return null;
            String h = defaultHandler(svc, url);
            return refusal(svc, allowed, h, "No allowed app opens " + url + " (it would open in "
                    + urlHandlers(svc, url) + ").");
        }
        boolean act = ACTS.contains(name);
        if (!act && !READS.contains(name)) return null;
        if (name.equals("press_button") && in.optString("button", "").trim().equalsIgnoreCase("home")) return null;
        // While the screen changes the front window can briefly be another one; look again for up to 2 s.
        long until = SystemClock.uptimeMillis() + 2000;
        while (true) {
            Refusal why = blocked(svc, allowed, act);
            if (why == null || SystemClock.uptimeMillis() >= until) return why;
            SystemClock.sleep(150);
        }
    }

    /** Null when the screen may be read now (with a short second look); else why not. For the screen an action returns. */
    static Refusal readBlocked(PilotService svc) {
        Set<String> allowed = get(svc);
        long until = SystemClock.uptimeMillis() + 1000;
        while (true) {
            Refusal why = blocked(svc, allowed, false);
            if (why == null || SystemClock.uptimeMillis() >= until) return why;
            SystemClock.sleep(150);
        }
    }

    /**
     * The app open_url must use: null when no allowed app handles the link. The phone's default handler
     * is used when it is allowed; otherwise the first allowed app that can open it.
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
                String l = label(svc, ri.activityInfo.packageName);
                if (!out.contains(l)) out.add(l);
                if (out.size() == 4) break;
            }
        } catch (Exception ignored) { }
        return out.isEmpty() ? "no app" : android.text.TextUtils.join(", ", out);
    }

    /** Why the screen may not be read (act=false) or acted on (act=true) now, or null when it may. */
    private static Refusal blocked(PilotService svc, Set<String> allowed, boolean act) {
        PilotService.Front f = svc.front();
        List<String> pkgs = new ArrayList<>();
        if (!f.active.isEmpty() && !neutral(f.active, f.activeType)) pkgs.add(f.active);
        for (String p : f.apps) if (!pkgs.contains(p) && !neutral(p, AccessibilityWindowInfo.TYPE_APPLICATION)) pkgs.add(p);
        if (pkgs.isEmpty())
            return refusal(svc, allowed, null, "The app in front could not be identified (the lock screen, or a "
                    + "system screen with no app behind it), so nothing is " + (act ? "done" : "read") + ".");
        for (String p : pkgs) {
            if (allowed.contains(p) || p.equals(svc.getPackageName()) || systemDialog(svc, p)) continue;
            if (launcher(svc, p)) {
                if (!act) continue;
                return refusal(svc, allowed, null, "The home screen (" + label(svc, p) + ") can be read but not "
                        + "tapped. Open an allowed app with launch_app.");
            }
            return refusal(svc, allowed, p, "The app in front is " + label(svc, p) + ", which the user has not allowed.");
        }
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

    /** The phone's home screen app(s). */
    private static boolean launcher(PilotService svc, String pkg) {
        PackageManager pm = svc.getPackageManager();
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo d = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        if (d != null && d.activityInfo != null && !d.activityInfo.packageName.equals("android"))
            return pkg.equals(d.activityInfo.packageName);
        for (ResolveInfo ri : pm.queryIntentActivities(home, 0))     // no default chosen yet
            if (pkg.equals(ri.activityInfo.packageName) && !pkg.equals("com.android.settings")) return true;
        return false;
    }

    static String label(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)) + " (" + pkg + ")";
        } catch (Exception e) {
            return pkg;
        }
    }

    /** The error text: names the app (with its package), the allowed apps, and what to do. */
    private static Refusal refusal(PilotService svc, Set<String> allowed, String pkg, String why) {
        List<String> names = new ArrayList<>();
        for (String p : allowed) names.add(label(svc, p));
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        if (names.size() > 12) { int more = names.size() - 12; names = new ArrayList<>(names.subList(0, 12)); names.add(more + " more"); }
        String list = names.isEmpty() ? "none yet" : android.text.TextUtils.join(", ", names);
        String text = "Not an allowed app: " + why + " Nothing was done. Every app starts blocked; Phone Pilot only "
                + "works in the apps the user switched on, on the phone (allowed now: " + list + "). ";
        text += pkg != null
                ? "The phone now shows \"Let Claude control " + plainLabel(svc, pkg) + "?\" with Allow and Not now. Ask "
                  + "the user (ask_user) to tap Allow, or to switch on " + pkg + " in Phone Pilot > Allowed apps, then "
                  + "send the command again."
                : "Open an allowed app (launch_app), or ask the user (ask_user) to switch on the app they want in "
                  + "Phone Pilot > Allowed apps, then send the command again.";
        return new Refusal(text + " Only the user can change the list, on the phone.", pkg);
    }

    static String plainLabel(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg;
        }
    }
}
