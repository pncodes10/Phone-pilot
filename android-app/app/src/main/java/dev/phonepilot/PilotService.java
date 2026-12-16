package dev.phonepilot;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.hardware.HardwareBuffer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The accessibility service is the part that actually controls the phone.
 * It can read every on-screen element, tap/swipe with gestures, type into fields,
 * press Back/Home, take screenshots (Android 11+), and launch apps.
 *
 * Every method here is blocking and must be called from a background thread.
 */
public class PilotService extends AccessibilityService {

    private static volatile PilotService instance;

    public static PilotService get() { return instance; }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService screenshotExecutor = Executors.newSingleThreadExecutor();

    /** Status strip (current action) and the "Claude needs you" card and notification. */
    final StatusPanel panel = new StatusPanel(this);

    final DeviceTools tools = new DeviceTools(this);
    final AgentRunner agent = new AgentRunner(this);
    final RemoteServer remote = new RemoteServer(this);
    final Installer installer = new Installer(this);
    final RelayClient relay = new RelayClient(this);

    @Override
    protected void onServiceConnected() {
        instance = this;
        Log.init(this);
        panel.register();
        Log.add("Accessibility service connected.");
        Pairing.ensure(this);        // codes from before expiry existed count as made now
        resumeAfterUpdate();
    }

    /**
     * Called just before Phone Pilot installs an update of itself. Remembers whether relay mode and the Wi-Fi bridge
     * were on, so they come back by themselves once the updated app starts, instead of silently staying off.
     */
    static void noteUpdate(android.content.Context c) {
        PilotService s = instance;
        c.getSharedPreferences("pilot", MODE_PRIVATE).edit()
                .putBoolean("resumeRelay", s != null && s.relay.isRunning())
                .putBoolean("resumeBridge", s != null && s.remote.isRunning())
                .putLong("resumeAt", System.currentTimeMillis()).apply();
    }

    /**
     * Turns relay mode / the bridge back on after a self-update, only if they were on when the update started (the
     * person had already turned them on), the app really was updated since then, and it was less than 15 minutes ago.
     */
    private void resumeAfterUpdate() {
        android.content.SharedPreferences p = getSharedPreferences("pilot", MODE_PRIVATE);
        long at = p.getLong("resumeAt", 0);
        if (at == 0) return;
        boolean relayWas = p.getBoolean("resumeRelay", false), bridgeWas = p.getBoolean("resumeBridge", false);
        p.edit().remove("resumeAt").remove("resumeRelay").remove("resumeBridge").apply();
        long updated;
        try { updated = getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime; }
        catch (Exception e) { return; }
        if (updated < at || System.currentTimeMillis() - at > 15 * 60 * 1000L) return;
        if (relayWas && !relay.isRunning()) {
            try {
                relay.start(p.getString("relayServer", RelayClient.DEFAULT_SERVER).trim(), p.getString("pairing", ""),
                        p.getString("relayToken", "").trim());
                Log.add("Relay mode was on before the update: turned it back on.");
            } catch (Exception e) { Log.add("Could not turn relay mode back on after the update: " + e.getMessage()); }
        }
        if (bridgeWas && !remote.isRunning()) {
            try {
                remote.start(p.getString("token", ""));
                Log.add("The Wi-Fi bridge was on before the update: turned it back on.");
            } catch (Exception e) { Log.add("Could not turn the bridge back on after the update: " + e.getMessage()); }
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Remember when the UI last changed, so actions can wait just until it settles.
        CharSequence pkg = event.getPackageName();
        if (pkg == null || !getPackageName().contentEquals(pkg)) {
            lastUiEvent = android.os.SystemClock.uptimeMillis();
            undimIfNeeded();
        }
        if (pkg != null && event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && !getPackageName().contentEquals(pkg)) {
            String p = pkg.toString();
            if (!p.equals(fgPkg)) { fgPkg = p; main.post(syncAwakeView); panel.onForeground(p); }
            // Recents / Overview: remember when it opens, forget it when an app comes to the front.
            // Which installer screen is up: the uninstall confirmation is recognised by its class name, in any language.
            if (p.endsWith(".packageinstaller")) {
                String cn = event.getClassName() == null ? "" : event.getClassName().toString().toLowerCase(java.util.Locale.ROOT);
                if (cn.contains("uninstall")) uninstallClass = true;
                else if (cn.contains("install")) uninstallClass = false;
            } else if (!p.equals("com.android.systemui") && !p.equals("android") && !p.endsWith(".permissioncontroller")) {
                uninstallClass = false;
            }
            boolean sys = p.equals("com.android.systemui") || Perms.launcher(this, p);
            if (sys && ScreenGuard.looksLikeRecents(event.getClassName())) recents = true;
            else if (!sys && !p.equals("android")) recents = false;
        }
    }

    /** The system package installer last announced an uninstall screen (by class name, so not language dependent). */
    volatile boolean uninstallClass;

    private volatile boolean recents;      // Android's Recents (overview) screen is probably showing

    /**
     * Is Android's Recents (overview) screen showing? It shows snapshots of other apps, so it is never read. Detected
     * three ways: a window-state event from the system UI or the home app whose class names Recents or Overview; a
     * flag set when press_button recents succeeds (cleared by home, back or an app coming to the front); and, while
     * the home app or system UI is in front, a visible window title or view id for Recents/Overview. Gaps: a launcher
     * that names none of these, and leaving Recents with a gesture the phone doesn't report (the flag then stays until
     * press_button home/back or an app opens, so reads are refused, never wrongly allowed).
     */
    boolean recentsShowing() {
        String act = front().active;
        boolean homeOrSys = act.isEmpty() || act.equals("com.android.systemui") || Perms.launcher(this, act);
        if (recents && homeOrSys) return true;
        if (!homeOrSys) { recents = false; return false; }
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null || r.getPackageName() == null) continue;
                String p = r.getPackageName().toString();
                if (!(p.equals("com.android.systemui") || Perms.launcher(this, p))) continue;
                if (ScreenGuard.looksLikeRecents(w.getTitle()) || hasRecentsView(r, 0)) { recents = true; return true; }
            }
        } catch (Exception ignored) { }
        return false;
    }

    private static boolean hasRecentsView(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 40 || !n.isVisibleToUser()) return false;
        String id = n.getViewIdResourceName();
        if (id != null && (id.endsWith("/overview_panel") || id.endsWith("/recents_view") || id.endsWith("/recents_container")
                || id.endsWith("/overview_actions_view") || id.endsWith("/task_view"))) return true;
        for (int i = 0; i < n.getChildCount(); i++) if (hasRecentsView(n.getChild(i), depth + 1)) return true;
        return false;
    }

    /** The visible windows with their packages and bounds, or null when Android doesn't say (callers then fail closed). */
    List<ScreenGuard.Win> windowSnapshot() {
        try {
            List<AccessibilityWindowInfo> ws = getWindows();
            if (ws == null || ws.isEmpty()) return null;
            boolean sysOff = !Perms.policy(this).allowed("com.android.systemui");
            DisplayMetrics dm = realMetrics();
            List<ScreenGuard.Win> out = new ArrayList<>();
            Rect b = new Rect();
            for (AccessibilityWindowInfo w : ws) {
                AccessibilityNodeInfo r = w.getRoot();
                String pkg = r == null || r.getPackageName() == null ? "" : r.getPackageName().toString();
                w.getBoundsInScreen(b);
                List<int[]> hot = new ArrayList<>();
                if (sysOff && pkg.equals("com.android.systemui")) {
                    addNotificationRects(r, 0, hot);
                    // A panel or dialog (not a status or navigation bar): whatever it shows is off limits, so its content
                    // area counts too (a transparent full-screen shade window has none outside its rows).
                    if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION
                            && !ScreenGuard.isBar(b.left, b.top, b.right, b.bottom, dm.widthPixels, dm.heightPixels)) {
                        Rect c = new Rect();
                        Perms.contentBounds(r, 0, c);
                        if (!c.isEmpty()) hot.add(new int[] { c.left, c.top, c.right, c.bottom });
                    }
                }
                out.add(new ScreenGuard.Win(pkg, w.getType(), w.getLayer(), b.left, b.top, b.right, b.bottom, hot));
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    /** Like windowSnapshot, but looks again for up to ~300 ms: the list is briefly empty while windows change. */
    List<ScreenGuard.Win> windowSnapshotWait() {
        List<ScreenGuard.Win> wins = windowSnapshot();
        for (int i = 0; wins == null && i < 3; i++) {
            sleep(100);
            wins = windowSnapshot();
        }
        return wins;
    }

    /**
     * Bounds of the notification content in a system UI window: heads-up banners, notification rows, the notification
     * list and quick-settings panels, found by their view ids. The status and navigation bars have none of these, so a
     * gesture that starts on a bar (Back, Home, pull-down) is not caught. Best effort: a phone maker that names these
     * views differently is not recognised here (the screenshot mask and the screen reads still hide the whole window).
     */
    private static void addNotificationRects(AccessibilityNodeInfo n, int depth, List<int[]> out) {
        if (n == null || depth > 40 || !n.isVisibleToUser()) return;
        String id = n.getViewIdResourceName();
        if (id != null) {
            String low = id.toLowerCase(Locale.ROOT);
            int slash = low.indexOf('/');
            if (slash >= 0) low = low.substring(slash + 1);
            boolean row = low.contains("expandablenotificationrow") || low.contains("heads_up") || low.contains("headsup")
                    || low.contains("notification_stack") || low.contains("notification_panel")
                    || low.contains("notification_shade") || low.startsWith("qs_") || low.contains("quick_settings")
                    || low.contains("quick_qs") || (low.contains("notification") && !low.contains("icon") && !low.contains("chip"));
            if (row) {
                Rect r = new Rect();
                n.getBoundsInScreen(r);
                if (r.width() > 0 && r.height() > 0) out.add(new int[] { r.left, r.top, r.right, r.bottom });
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) addNotificationRects(n.getChild(i), depth + 1, out);
    }

    volatile long lastUiEvent = 0;

    private android.os.PowerManager.WakeLock awake;
    private View awakeView;           // invisible 1x1 window with FLAG_KEEP_SCREEN_ON
    private volatile long awakeUntil = 0;
    private volatile String fgPkg = "";

    /** System screens that ignore taps while any other app draws a window on top (tapjacking protection). */
    static boolean sensitive(String pkg) {
        return pkg.contains("documentsui") || pkg.contains("permissioncontroller")
                || pkg.contains("packageinstaller") || pkg.contains("photopicker") || pkg.contains("mediaprovider");
    }

    /**
     * Keep the screen on for 5 minutes after each remote command (bridge or relay), without the visible bar. It is
     * dimmed while nothing happens (see DIM_AFTER_MS), so it doesn't sit at full brightness during a long run.
     */
    @SuppressWarnings("deprecation")
    void keepAwake() {
        lastCommand = android.os.SystemClock.uptimeMillis();
        awakeUntil = lastCommand + AWAKE_MS;
        try {
            synchronized (this) {
                if (awake == null) {
                    android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
                    awake = pm.newWakeLock(android.os.PowerManager.SCREEN_DIM_WAKE_LOCK
                            | android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP, "phonepilot:remote");
                    awake.setReferenceCounted(false);
                }
                awake.acquire(AWAKE_MS);
            }
        } catch (Exception e) { Log.add("Could not take a wake lock: " + e); }
        // Cancel the previous timer first, then add the window now and remove it when the time is up.
        main.removeCallbacks(syncAwakeView);
        main.post(syncAwakeView);
        main.postDelayed(syncAwakeView, AWAKE_MS + 500);
    }

    /** How long the screen stays on after the last remote command; long enough for Claude to think between steps. */
    static final long AWAKE_MS = 5 * 60 * 1000L;
    /** Dim the screen after this long with no command and no change on screen (and no "Claude needs you" card). */
    static final long DIM_AFTER_MS = 10 * 1000L;
    /** Brightness while dimmed, 0..1 (the system's own minimum is about 0.0-0.02). */
    static final float DIM_LEVEL = 0.04f;
    private volatile long lastCommand = 0;
    private volatile boolean dimmed = false;   // changed on the main thread only

    /** Adds or removes the keep-awake window to match the current state. Runs on the main thread. */
    private final Runnable syncAwakeView = new Runnable() {
        @Override public void run() {
            boolean want = android.os.SystemClock.uptimeMillis() < awakeUntil && !sensitive(fgPkg);
            WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            long now = android.os.SystemClock.uptimeMillis();
            long idleSince = Math.max(lastCommand, lastUiEvent);
            boolean dim = want && now - idleSince >= DIM_AFTER_MS && !panel.asking();
            main.removeCallbacks(dimCheck);
            if (want && !dim) main.postDelayed(dimCheck, Math.max(200, idleSince + DIM_AFTER_MS - now + 50));
            if (want && awakeView != null && dim != dimmed) {
                WindowManager.LayoutParams lp = (WindowManager.LayoutParams) awakeView.getLayoutParams();
                lp.screenBrightness = dim ? DIM_LEVEL : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
                try { wm.updateViewLayout(awakeView, lp); dimmed = dim; } catch (Exception e) { Log.add("Dimming failed: " + e); }
            }
            if (want && awakeView == null) {
                View v = new View(PilotService.this);
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(1, 1,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                        PixelFormat.TRANSPARENT);
                lp.gravity = Gravity.TOP | Gravity.START;
                if (dim) lp.screenBrightness = DIM_LEVEL;
                try { wm.addView(v, lp); awakeView = v; dimmed = dim; } catch (Exception e) { Log.add("Keep-awake window failed: " + e); }
            } else if (!want && awakeView != null) {
                try { wm.removeView(awakeView); } catch (Exception ignored) { }
                awakeView = null;
                dimmed = false;
            }
        }
    };

    /** Re-checks whether the screen should be dimmed; scheduled by syncAwakeView. */
    private final Runnable dimCheck = new Runnable() { @Override public void run() { syncAwakeView.run(); } };

    /** Called when the screen changes or a "Claude needs you" card appears: undim right away if dimmed. */
    void undimIfNeeded() {
        if (dimmed) { main.removeCallbacks(syncAwakeView); main.post(syncAwakeView); }
    }

        /** Null when the screen is usable, otherwise a short reason. */
    String screenProblem() {
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        if (!pm.isInteractive()) return "The phone's screen is off.";
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (km.isKeyguardLocked()) return "The phone is on the lock screen.";
        return null;
    }

    /** Wait until the UI has been quiet for quietMs (at least minMs, at most maxMs). Returns ms waited. */
    long waitForIdle(long minMs, long quietMs, long maxMs) {
        long start = android.os.SystemClock.uptimeMillis();
        sleep(minMs);
        while (true) {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - start >= maxMs || now - lastUiEvent >= quietMs) return now - start;
            sleep(50);
        }
    }

    /**
     * Settle after an action that started at actionStart (uptime ms): wait for the screen to start
     * changing (up to 1 s; some transitions begin 300-600 ms after the tap or key), then until it has
     * been quiet for 300 ms. Returns ms waited since actionStart.
     */
    long settleAfter(long actionStart) {
        long now;
        while (true) {
            now = android.os.SystemClock.uptimeMillis();
            if (lastUiEvent > actionStart || now - actionStart >= 1000) break;
            sleep(50);
        }
        while (true) {
            now = android.os.SystemClock.uptimeMillis();
            if (now - actionStart >= 3000 || (now - lastUiEvent >= 300 && now - actionStart >= 300)) break;
            sleep(50);
        }
        return now - actionStart;
    }

    @Override
    public void onInterrupt() { }

    @Override
    public void onDestroy() {
        agent.stop();
        remote.stop();
        relay.stop();
        panel.unregister();
        instance = null;
        super.onDestroy();
    }

    // ------------------------------------------------------------------ screen reading

    /** Full screen size including the navigation bar (the app-area metrics leave it out). */
    @SuppressWarnings("deprecation")
    DisplayMetrics realMetrics() {
        DisplayMetrics dm = new DisplayMetrics();
        try {
            ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
            if (dm.widthPixels > 0 && dm.heightPixels > 0) return dm;
        } catch (Exception ignored) { }
        return getResources().getDisplayMetrics();
    }

    /** Package of the active window, or "" while switching. */
    String activePackage() {
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                if (!w.isActive()) continue;
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && r.getPackageName() != null) return r.getPackageName().toString();
            }
        } catch (Exception ignored) { }
        return "";
    }

    /**
     * True while a Play Protect dialog or screen is in front: a Google Play Store or Google Play services window
     * that mentions Play Protect. Phone Pilot never acts on or reads those (the person decides), and install_apk
     * waits for them.
     */
    boolean playProtectShowing() {
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null || r.getPackageName() == null) continue;
                String p = r.getPackageName().toString();
                if (!Perms.playStore(p)) continue;
                List<AccessibilityNodeInfo> hit = new ArrayList<>();
                find(r, 0, "play protect", "", false, hit);
                if (!hit.isEmpty()) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    /** Who is on screen, for Permissions: the active window, and the visible app windows (top first). */
    static final class Front {
        String active = "";             // package of the active window ("" while switching)
        int activeType;                 // its AccessibilityWindowInfo type
        final List<String> apps = new ArrayList<>();   // packages of the visible application windows
    }

    Front front() {
        Front f = new Front();
        try {
            List<AccessibilityWindowInfo> sorted = new ArrayList<>(getWindows());
            Collections.sort(sorted, new Comparator<AccessibilityWindowInfo>() {
                @Override public int compare(AccessibilityWindowInfo a, AccessibilityWindowInfo b) {
                    return b.getLayer() - a.getLayer();
                }
            });
            for (AccessibilityWindowInfo w : sorted) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
                AccessibilityNodeInfo r = w.getRoot();
                String pkg = r == null || r.getPackageName() == null ? "" : r.getPackageName().toString();
                if (pkg.isEmpty()) continue;
                if (w.isActive()) { f.active = pkg; f.activeType = w.getType(); }
                if (w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION && !f.apps.contains(pkg)) f.apps.add(pkg);
            }
        } catch (Exception ignored) { }
        return f;
    }

    /** One numbered item from the latest screen read. Grid cells have no node, only a position. */
    static final class Elem {
        int num;
        AccessibilityNodeInfo node;     // null for screenshot grid cells
        String pkg = "", cls = "View", text = "", desc = "", hint = "", resId = "", label = "";
        final Rect b = new Rect();
        boolean click, longClick, edit, scroll, checkable, checked, focused, enabled = true, password, selected;
        boolean cell;
        boolean childLabel;             // label was taken from the text inside it
    }

    public static final class Screen {
        public String text;
        public String packageName;
        public int seq;
        /** Numbered items that belong to the foreground app (grid cells not counted). */
        public int appItems;
        /** Snapshot of the numbered items, for drawing labelled screenshots. */
        List<Elem> items = new ArrayList<>();
    }

    /** Number -> item, rebuilt on every screen read. tap_id and type_text look items up here. */
    private final Map<Integer, Elem> numbered = new LinkedHashMap<>();
    private int screenSeq = 0;

    /** Fewer app items than this and the screen counts as unreadable (games, canvases, web views). */
    static final int SPARSE_LIMIT = 2;

    /**
     * Reads every visible window (skipping our own overlay) and numbers the useful items.
     * full=false: hidden, tiny, off-screen and empty layout items are dropped, one short line each.
     * full=true: the older detailed listing of everything with text or an action, for debugging.
     */
    public synchronized Screen readScreen(boolean full) {
        numbered.clear();
        screenSeq++;
        DisplayMetrics dm = realMetrics();
        Rect screenRect = new Rect(0, 0, dm.widthPixels, dm.heightPixels);
        int minPx = Math.max(4, Math.round(4 * dm.density));

        String activePkg = "";
        int keyboardTop = -1;
        // Permissions > Notifications and quick settings off: system UI windows (heads-up banners, the shade, system
        // dialogs) are left out of the listing. Best effort: a screenshot image still shows whatever is on screen.
        final ScreenGuard.Policy policy = Perms.policy(this);   // windows of apps that are off are left out
        List<AccessibilityNodeInfo> roots = new ArrayList<>();
        List<AccessibilityWindowInfo> sorted = new ArrayList<>(getWindows());
        // Draw order: higher layer is on top. List the top-most windows first.
        Collections.sort(sorted, new Comparator<AccessibilityWindowInfo>() {
            @Override public int compare(AccessibilityWindowInfo a, AccessibilityWindowInfo b) {
                return b.getLayer() - a.getLayer();
            }
        });
        for (AccessibilityWindowInfo w : sorted) {
            if (w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
            AccessibilityNodeInfo r = w.getRoot();
            if (r == null) continue;
            String pkg = r.getPackageName() == null ? "" : r.getPackageName().toString();
            if (w.isActive() && !pkg.isEmpty()) activePkg = pkg;
            if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD
                    && (!full || ScreenGuard.imeHidden(pkg, w.getType(), policy))) {
                // The keyboard's keys are noise for app testing: one line instead of dozens. A keyboard of an app
                // that is off is never listed (its suggestion strip can show codes and text from other apps).
                Rect wb = new Rect();
                w.getBoundsInScreen(wb);
                keyboardTop = wb.top;
                continue;
            }
            if (!ScreenGuard.windowAllowed(pkg, w.getType(), policy)) continue;   // an app that is off, or system UI while off
            if (!full && pkg.equals("com.android.systemui")) {
                // Status and navigation bars are noise for app testing; keep the shade and system dialogs.
                Rect wb = new Rect();
                w.getBoundsInScreen(wb);
                if (wb.height() < dm.heightPixels * 0.15f) continue;
            }
            roots.add(r);
        }
        if (roots.isEmpty()) {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null && ScreenGuard.windowAllowed(String.valueOf(r.getPackageName()), AccessibilityWindowInfo.TYPE_APPLICATION, policy)) {
                roots.add(r);
                if (r.getPackageName() != null) activePkg = r.getPackageName().toString();
            }
        }

        List<Elem> out = new ArrayList<>();
        Set<AccessibilityNodeInfo> consumed = new HashSet<>();
        for (AccessibilityNodeInfo r : roots) {
            String pkg = r.getPackageName() == null ? "" : r.getPackageName().toString();
            walk(r, 0, out, full, screenRect, minPx, consumed, pkg, "");
        }

        Screen s = new Screen();
        s.packageName = activePkg;
        s.seq = screenSeq;
        StringBuilder sb = new StringBuilder();
        if (full) {
            sb.append("Foreground app: ").append(activePkg)
              .append("\nScreen #").append(screenSeq).append(", size ").append(dm.widthPixels).append('x')
              .append(dm.heightPixels).append(" px (tap/swipe coordinates use these pixels)\nElements:\n");
        } else {
            sb.append("Screen #").append(screenSeq).append("  app=").append(activePkg)
              .append("  size=").append(dm.widthPixels).append('x').append(dm.heightPixels).append('\n');
            if (keyboardTop >= 0) sb.append("Keyboard open from y=").append(keyboardTop)
                    .append(" (type_text doesn't need it; press back to hide it)\n");
        }
        int n = 1;
        for (Elem e : out) {
            e.num = n++;
            numbered.put(e.num, e);
            sb.append(full ? fullLine(e) : shortLine(e)).append('\n');
            if (e.pkg.equals(activePkg)) s.appItems++;
        }
        if (out.isEmpty()) sb.append("(no readable items: the app may draw its own UI)\n");
        s.items.addAll(out);
        s.text = sb.toString();
        return s;
    }

    /** Back-compat: the trimmed layout. */
    public Screen readScreen() { return readScreen(false); }

    private void walk(AccessibilityNodeInfo n, int depth, List<Elem> out, boolean full, Rect screen,
                      int minPx, Set<AccessibilityNodeInfo> consumed, String pkg, String parentLabel) {
        if (n == null || depth > 60) return;
        if (!n.isVisibleToUser()) return;
        Elem e = new Elem();
        e.node = n;
        e.pkg = pkg;
        n.getBoundsInScreen(e.b);
        e.text = str(n.getText());
        e.desc = str(n.getContentDescription());
        e.hint = str(n.getHintText());
        String id = n.getViewIdResourceName();
        e.resId = id == null ? "" : id.substring(id.indexOf('/') + 1);
        String cls = n.getClassName() == null ? "View" : n.getClassName().toString();
        e.cls = cls.substring(cls.lastIndexOf('.') + 1);
        e.click = n.isClickable();
        e.longClick = n.isLongClickable();
        e.edit = n.isEditable();
        e.scroll = n.isScrollable();
        e.checkable = n.isCheckable();
        e.checked = n.isChecked();
        e.focused = n.isFocused();
        e.enabled = n.isEnabled();
        e.password = n.isPassword();
        e.selected = n.isSelected();
        if (e.edit && n.isShowingHintText()) e.text = "";

        boolean tappable = e.click || e.longClick || e.checkable;
        boolean kept = false;
        boolean actionable = tappable || e.edit || e.scroll;
        boolean hasText = !e.text.isEmpty() || !e.desc.isEmpty();

        if (full) {
            if (actionable || hasText) out.add(e);
        } else {
            boolean tiny = e.b.width() < minPx || e.b.height() < minPx;
            boolean offScreen = !Rect.intersects(e.b, screen);
            if (!tiny && !offScreen) {
                e.label = !e.text.isEmpty() ? e.text : e.desc;
                if (tappable && e.label.isEmpty()) {
                    // A clickable row or card: name it after the text inside it, and don't list that text again.
                    e.label = descendantText(n, 6, 3, consumed);
                    e.childLabel = !e.label.isEmpty();
                }
                if (actionable) {
                    // Drop empty layout items: clickable containers with nothing to identify them by.
                    if (!e.label.isEmpty() || e.edit || e.scroll || e.checkable || !e.resId.isEmpty()) { out.add(e); kept = true; }
                } else if (hasText && !consumed.contains(n)
                        && !(parentLabel.equals(e.text.isEmpty() ? e.desc : e.text))) {
                    out.add(e);
                    kept = true;
                }
            }
        }
        String passLabel = kept && !e.label.isEmpty() ? e.label : parentLabel;
        for (int i = 0; i < n.getChildCount(); i++)
            walk(n.getChild(i), depth + 1, out, full, screen, minPx, consumed, pkg, passLabel);
    }

    /** Text of up to max visible descendants, joined, for naming a clickable container. */
    private static String descendantText(AccessibilityNodeInfo n, int depthLeft, int max,
                                         Set<AccessibilityNodeInfo> consumed) {
        List<String> parts = new ArrayList<>();
        collectText(n, depthLeft, max, parts, consumed);
        StringBuilder sb = new StringBuilder();
        for (String p : parts) { if (sb.length() > 0) sb.append(" | "); sb.append(p); }
        return sb.toString();
    }

    private static void collectText(AccessibilityNodeInfo n, int depthLeft, int max, List<String> parts,
                                    Set<AccessibilityNodeInfo> consumed) {
        for (int i = 0; i < n.getChildCount() && parts.size() < max; i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null || !c.isVisibleToUser()) continue;
            String t = str(c.getText());
            if (t.isEmpty()) t = str(c.getContentDescription());
            boolean ownAction = c.isClickable() || c.isEditable() || c.isCheckable();
            if (ownAction) continue;   // listed on its own line
            if (!t.isEmpty()) { parts.add(t); consumed.add(c); }
            else if (depthLeft > 0) collectText(c, depthLeft - 1, max, parts, consumed);
        }
    }

    /** [5] Button "Save" (id=save_btn) @540,1820 [click] */
    private static String shortLine(Elem e) {
        StringBuilder sb = new StringBuilder();
        sb.append('[').append(e.num).append("] ").append(e.cls);
        if (e.edit) {
            sb.append(" \"").append(e.password && !e.text.isEmpty() ? "••••" : clip(e.text)).append('"');
            if (!e.hint.isEmpty()) sb.append(" hint=\"").append(clip(e.hint)).append('"');
        } else if (!e.label.isEmpty()) {
            sb.append(" \"").append(clip(e.label)).append('"');
        }
        if (!e.desc.isEmpty() && !e.desc.equals(e.label)) sb.append(" desc=\"").append(clip(e.desc)).append('"');
        if (!e.resId.isEmpty()) sb.append(" (id=").append(e.resId).append(')');
        sb.append(" @").append(e.b.centerX()).append(',').append(e.b.centerY());
        List<String> f = new ArrayList<>();
        if (e.click) f.add("click");
        if (e.longClick) f.add("long");
        if (e.edit) f.add("edit");
        if (e.scroll) f.add("scroll");
        if (e.checkable) f.add(e.checked ? "checked" : "unchecked");
        if (e.selected) f.add("selected");
        if (e.focused) f.add("focused");
        if (!e.enabled) f.add("disabled");
        if (e.password) f.add("password");
        if (!f.isEmpty()) sb.append(" [").append(join(f)).append(']');
        return sb.toString();
    }

    /** The older, detailed format (get_screen full=true). */
    private static String fullLine(Elem e) {
        StringBuilder sb = new StringBuilder();
        sb.append('[').append(e.num).append("] ").append(e.cls);
        if (!e.text.isEmpty()) sb.append(" text=\"").append(e.password ? "••••" : clip(e.text)).append('"');
        if (!e.desc.isEmpty()) sb.append(" desc=\"").append(clip(e.desc)).append('"');
        if (!e.hint.isEmpty() && e.edit) sb.append(" hint=\"").append(clip(e.hint)).append('"');
        if (!e.resId.isEmpty()) sb.append(" id=").append(e.resId);
        sb.append(" @(").append(e.b.centerX()).append(',').append(e.b.centerY()).append(')');
        sb.append(" bounds=[").append(e.b.left).append(',').append(e.b.top).append("][")
          .append(e.b.right).append(',').append(e.b.bottom).append(']');
        if (!e.pkg.isEmpty()) sb.append(" pkg=").append(e.pkg);
        List<String> flags = new ArrayList<>();
        if (e.click) flags.add("clickable");
        if (e.longClick) flags.add("long-clickable");
        if (e.edit) flags.add("editable");
        if (e.scroll) flags.add("scrollable");
        if (e.checkable) flags.add(e.checked ? "checked" : "unchecked");
        if (e.selected) flags.add("selected");
        if (e.focused) flags.add("focused");
        if (!e.enabled) flags.add("disabled");
        if (e.password) flags.add("password");
        if (!flags.isEmpty()) sb.append(' ').append(join(flags));
        return sb.toString();
    }

    private static String str(CharSequence c) { return c == null ? "" : c.toString().trim(); }

    private static String clip(CharSequence c) {
        String s = c.toString().replace('\n', ' ');
        return s.length() > 80 ? s.substring(0, 77) + "..." : s;
    }

    private static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) { if (sb.length() > 0) sb.append(','); sb.append(s); }
        return sb.toString();
    }

    /**
     * Adds numbered grid cells to the current numbering, so screens with no readable items can
     * still be tapped by number (tap_id on a cell taps its centre). Returns the cells added.
     */
    synchronized List<Elem> addGridCells(int cols) {
        DisplayMetrics dm = realMetrics();
        int cw = dm.widthPixels / cols;
        int rows = Math.max(1, Math.round((float) dm.heightPixels / cw));
        int ch = dm.heightPixels / rows;
        int n = numbered.size() + 1;
        List<Elem> cells = new ArrayList<>();
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                Elem e = new Elem();
                e.cell = true;
                e.cls = "Cell";
                e.num = n++;
                e.b.set(c * cw, r * ch, c == cols - 1 ? dm.widthPixels : (c + 1) * cw,
                        r == rows - 1 ? dm.heightPixels : (r + 1) * ch);
                numbered.put(e.num, e);
                cells.add(e);
            }
        }
        return cells;
    }

    synchronized int currentSeq() { return screenSeq; }

    /** A short name for item num of the latest screen, for the status strip. */
    synchronized String peekLabel(int num) {
        Elem e = numbered.get(num);
        if (e == null) return "[" + num + "]";
        String d = describe(e);
        return d.length() > 30 ? d.substring(0, 29) + "…" : d;
    }

    /**
     * Looks up a number from the latest screen read and checks the item is still there and
     * unchanged. On a problem returns null and puts the reason in why.
     */
    /** The node behind item [num] of the latest screen read, without checking it is still there (or null). */
    synchronized AccessibilityNodeInfo peekNode(int num) {
        Elem e = numbered.get(num);
        return e == null ? null : e.node;
    }

    synchronized Elem resolve(int num, StringBuilder why) {
        Elem e = numbered.get(num);
        if (e == null) {
            why.append("No item [").append(num).append("] on screen #").append(screenSeq)
               .append(" (it has ").append(numbered.size()).append(" items). Nothing was done.");
            return null;
        }
        if (e.cell) return e;
        String changed = null;
        AccessibilityNodeInfo n = e.node;
        if (!n.refresh() || !n.isVisibleToUser()) {
            changed = "it is no longer on screen";
        } else {
            Rect b = new Rect();
            n.getBoundsInScreen(b);
            int tol = Math.max(4, Math.round(8 * getResources().getDisplayMetrics().density));
            String id = n.getViewIdResourceName();
            id = id == null ? "" : id.substring(id.indexOf('/') + 1);
            String text = str(n.getText());
            if (n.isEditable() && n.isShowingHintText()) text = "";
            if (!id.equals(e.resId)) changed = "a different item is there now";
            else if (Math.abs(b.centerX() - e.b.centerX()) > tol || Math.abs(b.centerY() - e.b.centerY()) > tol)
                changed = "it moved from " + e.b.centerX() + "," + e.b.centerY() + " to " + b.centerX() + "," + b.centerY();
            else if (!e.edit && !text.equals(e.text)) changed = "its text changed to \"" + clip(text) + "\"";
            else if (!str(n.getContentDescription()).equals(e.desc)) changed = "its description changed";
            else if (e.childLabel && !descendantText(n, 6, 3, new HashSet<AccessibilityNodeInfo>()).equals(e.label))
                changed = "its text changed";  // e.g. a recycled list row now showing another item
        }
        if (changed != null) {
            why.append("The screen has changed since screen #").append(screenSeq).append(" was read: item [")
               .append(num).append("] ").append(describe(e)).append(' ').append(changed)
               .append(". Nothing was tapped; read the screen again and use the new numbers.");
            return null;
        }
        return e;
    }

    static String describe(Elem e) {
        if (e.cell) return "cell @" + e.b.centerX() + "," + e.b.centerY();
        String l = !e.label.isEmpty() ? e.label : !e.text.isEmpty() ? e.text : !e.desc.isEmpty() ? e.desc
                : !e.hint.isEmpty() ? e.hint : e.resId;
        return e.cls + (l.isEmpty() ? "" : " \"" + clip(l) + "\"");
    }

    /**
     * Visible nodes whose text, description or hint contains text (case-insensitive; equal when exact),
     * and whose resource id ends with resId when given. Top-most windows first.
     */
    public List<AccessibilityNodeInfo> findNodes(String text, String resId, boolean exact) {
        List<AccessibilityNodeInfo> found = new ArrayList<>();
        String want = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        String rid = resId == null ? "" : resId.trim();
        if (want.isEmpty() && rid.isEmpty()) return found;
        List<AccessibilityWindowInfo> sorted = new ArrayList<>(getWindows());
        Collections.sort(sorted, new Comparator<AccessibilityWindowInfo>() {
            @Override public int compare(AccessibilityWindowInfo a, AccessibilityWindowInfo b) {
                // System bars (Back/Home/Recents, status bar) come after the apps' windows, so a label
                // like "Home" or "Search" means the app's button, not Android's own.
                boolean sa = a.getType() == AccessibilityWindowInfo.TYPE_SYSTEM;
                boolean sb = b.getType() == AccessibilityWindowInfo.TYPE_SYSTEM;
                if (sa != sb) return sa ? 1 : -1;
                return b.getLayer() - a.getLayer();
            }
        });
        List<AccessibilityNodeInfo> roots = new ArrayList<>();
        ScreenGuard.Policy policy = Perms.policy(this);   // no matching, tapping or waiting on windows of apps that are off
        for (AccessibilityWindowInfo w : sorted) {
            if (w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
            AccessibilityNodeInfo r = w.getRoot();
            if (r == null) continue;
            String rp = r.getPackageName() == null ? "" : r.getPackageName().toString();
            if (!ScreenGuard.windowAllowed(rp, w.getType(), policy) || ScreenGuard.imeHidden(rp, w.getType(), policy)) continue;
            roots.add(r);
        }
        if (roots.isEmpty()) {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null && ScreenGuard.windowAllowed(String.valueOf(r.getPackageName()), AccessibilityWindowInfo.TYPE_APPLICATION, policy))
                roots.add(r);
        }
        for (AccessibilityNodeInfo r : roots) find(r, 0, want, rid, exact, found);
        return found;
    }

    private static void find(AccessibilityNodeInfo n, int depth, String want, String rid, boolean exact,
                             List<AccessibilityNodeInfo> found) {
        if (n == null || depth > 60 || !n.isVisibleToUser()) return;
        boolean ok = true;
        if (!rid.isEmpty()) {
            String id = n.getViewIdResourceName();
            ok = id != null && (id.equals(rid) || id.endsWith("/" + rid));
        }
        if (ok && !want.isEmpty()) {
            // A password field's own text is never matched (that would let wait_for / tap_text guess it): only its
            // label (description or hint) can be.
            ok = (!n.isPassword() && matches(n.getText(), want, exact)) || matches(n.getContentDescription(), want, exact)
                    || (n.isEditable() && matches(n.getHintText(), want, exact));
        }
        if (ok) found.add(n);
        for (int i = 0; i < n.getChildCount(); i++) find(n.getChild(i), depth + 1, want, rid, exact, found);
    }

    private static boolean matches(CharSequence c, String want, boolean exact) {
        if (c == null) return false;
        String s = c.toString().trim().toLowerCase(Locale.ROOT);
        return exact ? s.equals(want) : s.contains(want);
    }

    // ------------------------------------------------------------------ actions

    /** Tap the item with this number from the latest screen read (tap_id). */
    public Outcome tapId(int num) {
        StringBuilder why = new StringBuilder();
        Elem e = resolve(num, why);
        if (e == null) return Outcome.fail(why.toString());
        String what = "[" + num + "] " + describe(e);
        if (e.cell) {
            String r = tap(e.b.centerX(), e.b.centerY());
            return r.startsWith("Tapped") ? Outcome.ok("Tapped " + what + ".") : Outcome.fail(r);
        }
        return clickNode(e.node, what);
    }

    /** Click a node (or its nearest clickable parent), falling back to a finger tap at its centre. */
    Outcome clickNode(AccessibilityNodeInfo n, String what) {
        // The one place every node click passes (tap_text, tap_id, dismiss, batch steps): never press an uninstall button.
        if (Perms.uninstallNode(this, n)) {
            Log.add("Refused a click: uninstall button.");
            return Outcome.fail("Always blocked: Phone Pilot never uninstalls apps, so it doesn't tap \"Uninstall\" or answer an "
                    + "uninstall confirmation. Nothing was done. If an app should be uninstalled, ask the user to do it themselves.");
        }
        Rect b = new Rect();
        n.getBoundsInScreen(b);
        AccessibilityNodeInfo c = n;
        for (int i = 0; c != null && i < 5; i++) {
            if (c.isClickable() && c.isEnabled()) {
                if (c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return Outcome.ok("Clicked " + what + ".");
                break;
            }
            c = c.getParent();
        }
        String r = tap(b.centerX(), b.centerY());
        return r.startsWith("Tapped") ? Outcome.ok(r + " (finger tap on " + what + ")") : Outcome.fail(r);
    }

    /** Tap the best visible match for text/resId: exact text first, then clickable, then anything. */
    public Outcome tapText(String text, String resId, boolean exact) {
        List<AccessibilityNodeInfo> found = findNodes(text, resId, exact);
        String what = (text == null || text.isEmpty() ? "" : "\"" + text + "\"")
                + (resId == null || resId.isEmpty() ? "" : " (id=" + resId + ")");
        if (found.isEmpty()) return Outcome.fail("Nothing matching " + what.trim() + " is on screen. Nothing was tapped.");
        AccessibilityNodeInfo best = null;
        int bestScore = -1;
        String want = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        for (AccessibilityNodeInfo n : found) {
            int score = 0;
            if (!want.isEmpty() && (matches(n.getText(), want, true) || matches(n.getContentDescription(), want, true))) score += 2;
            if (n.isClickable() || (n.getParent() != null && n.getParent().isClickable())) score += 1;
            if (score > bestScore) { best = n; bestScore = score; }
        }
        return clickNode(best, what.trim());
    }

    /** Result of an action: whether it worked, and a message. */
    public static final class Outcome {
        public final boolean ok;
        public final String msg;
        private Outcome(boolean ok, String msg) { this.ok = ok; this.msg = msg; }
        static Outcome ok(String m) { return new Outcome(true, m); }
        static Outcome fail(String m) { return new Outcome(false, m); }
    }

    public String tap(int x, int y) {
        String covered = coveredAt(x, y, "tapped");
        if (covered != null) return covered;
        return gesture(x, y, x, y, 60) ? "Tapped (" + x + "," + y + ")." : "Tap failed.";
    }

    /**
     * Why a finger tap at (x, y) would land on a window of an app that is off, or null. Covers the taps that don't go
     * through Perms' coordinate check: tap_id on a screenshot grid cell, clickNode's fallback tap at a node's centre, and
     * each swipe of scroll / scroll_to (whose start point is only known when it is made).
     */
    private String coveredAt(int x, int y, String what) {
        List<ScreenGuard.Win> wins = windowSnapshotWait();
        if (wins == null)
            return "Not " + what + ": Android didn't say which windows are on screen, so a touch at (" + x + "," + y
                    + ") can't be checked against apps that are off. Nothing was done. Try again in a moment.";
        if ("tapped".equals(what) && Perms.uninstallAt(this, x, y)) {
            Log.add("Refused a tap at (" + x + "," + y + "): uninstall button.");
            return "Always blocked: Phone Pilot never uninstalls apps, so it doesn't tap \"Uninstall\" or answer an "
                    + "uninstall confirmation. Nothing was done. If an app should be uninstalled, ask the user to do it themselves.";
        }
        String pkg = ScreenGuard.blockedAt(wins, Perms.policy(this), x, y);
        if (pkg == null) return null;
        Log.add("Refused a touch at (" + x + "," + y + "): covered by " + pkg + ".");
        return "Not " + what + ": (" + x + "," + y + ") is covered by a window of " + pkg + ", which is not enabled for Phone "
                + "Pilot (a floating bubble, overlay or pop-up). Nothing was done. Ask the user to close it.";
    }

    public String longPress(int x, int y, int ms) {
        return gesture(x, y, x, y, Math.max(ms, 600)) ? "Long-pressed (" + x + "," + y + ")." : "Long press failed.";
    }

    public String swipe(int x1, int y1, int x2, int y2, int ms) {
        return gesture(x1, y1, x2, y2, Math.max(ms, 100)) ? "Swiped." : "Swipe failed.";
    }

    /**
     * Swipes inside the largest scrollable area of the app, and never over the keyboard (a swipe
     * that starts on a key types it).
     */
    public String scroll(String direction) {
        int[] g = scrollGesture(direction, scrollArea());
        if (g == null) return "direction must be up, down, left or right";
        String covered = coveredAt(g[0], g[1], "scrolled");
        if (covered != null) return covered;
        return swipe(g[0], g[1], g[2], g[3], g[4]);
    }

    /** {x1, y1, x2, y2, ms} of the swipe scroll(direction) makes in this area, or null for a bad direction. */
    private static int[] scrollGesture(String direction, Rect a) {
        int w = a.width(), h = a.height();
        int cx = a.centerX(), cy = a.centerY();
        switch (direction.toLowerCase(Locale.US)) {
            case "down":  return new int[]{cx, a.top + (int) (h * 0.80), cx, a.top + (int) (h * 0.25), 350};  // reveal content below
            case "up":    return new int[]{cx, a.top + (int) (h * 0.25), cx, a.top + (int) (h * 0.80), 350};
            case "left":  return new int[]{a.left + (int) (w * 0.20), cy, a.left + (int) (w * 0.80), cy, 300};
            case "right": return new int[]{a.left + (int) (w * 0.80), cy, a.left + (int) (w * 0.20), cy, 300};
            default: return null;
        }
    }

    /** {start x, start y} of the swipe scroll(direction) would make right now, or null for a bad direction (guards). */
    int[] scrollStart(String direction) {
        int[] g = scrollGesture(direction, scrollArea());
        return g == null ? null : new int[]{g[0], g[1]};
    }

    /** {start y, end y} of the swipe scroll(direction) would make right now, or null for a bad direction (guards). */
    int[] scrollEnds(String direction) {
        int[] g = scrollGesture(direction, scrollArea());
        return g == null ? null : new int[]{g[1], g[3]};
    }

    private Rect scrollArea() {
        DisplayMetrics dm = realMetrics();
        Rect screen = new Rect(0, (int) (dm.heightPixels * 0.06f), dm.widthPixels, (int) (dm.heightPixels * 0.92f));
        int keyboardTop = Integer.MAX_VALUE;
        Rect best = null;
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                Rect wb = new Rect();
                w.getBoundsInScreen(wb);
                if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) { keyboardTop = Math.min(keyboardTop, wb.top); continue; }
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                Rect r = largestScrollable(w.getRoot(), 0);
                if (r != null && (best == null || r.width() * r.height() > best.width() * best.height())) best = r;
            }
        } catch (Exception ignored) { }
        Rect a = new Rect(best != null && best.width() > 100 && best.height() > 150 ? best : screen);
        if (!a.intersect(screen)) a.set(screen);
        if (keyboardTop < a.bottom) a.bottom = Math.max(a.top + 100, keyboardTop - 10);
        return a;
    }

    private static Rect largestScrollable(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 40 || !n.isVisibleToUser()) return null;
        Rect best = null;
        if (n.isScrollable()) { best = new Rect(); n.getBoundsInScreen(best); }
        for (int i = 0; i < n.getChildCount(); i++) {
            Rect r = largestScrollable(n.getChild(i), depth + 1);
            if (r != null && (best == null || r.width() * r.height() > best.width() * best.height())) best = r;
        }
        return best;
    }

    private boolean rawGesture(int x1, int y1, int x2, int y2, int ms) {
        Path p = new Path();
        p.moveTo(x1, y1);
        if (x1 != x2 || y1 != y2) p.lineTo(x2, y2);
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, ms))
                .build();
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicBoolean ok = new AtomicBoolean(false);
        boolean sent = dispatchGesture(g, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription d) { ok.set(true); done.countDown(); }
            @Override public void onCancelled(GestureDescription d) { done.countDown(); }
        }, main);
        if (!sent) return false;
        try { done.await(ms + 3000, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
        return ok.get();
    }

    /**
     * One touch that holds at the start, moves, then rests at the end before lifting (a drag-and-drop, e.g. moving
     * a home-screen icon). It is a single stroke, like long_press: chained strokes (willContinue) end the hold
     * at once on some phones. Android spreads a stroke's time over its path length, so the hold and the rest are
     * drawn as tiny back-and-forth wiggles (a few pixels, well inside the touch slop) whose length matches their
     * share of the time; to the app it is a finger resting in place. Returns "Dragged ..." or "Drag failed: ...",
     * with the time the gesture really took on the phone.
     */
    public String drag(final int x1, final int y1, final int x2, final int y2, int holdMs, int moveMs, int dropMs) {
        final int hold = Math.min(10000, Math.max(300, holdMs)), move = Math.min(10000, Math.max(100, moveMs)),
                drop = Math.min(3000, Math.max(50, dropMs));
        final int total = hold + move + drop;
        double dist = Math.hypot(x2 - x1, y2 - y1);
        // Path length per millisecond. A real move sets it; a hold in place uses a slow, fixed pace.
        double speed = dist >= 1 ? dist / move : 0.05;
        double holdLen = speed * hold, dropLen = speed * drop;
        // Wiggle size: 2 px, larger (up to 6 px) only to keep the path under ~20000 segments.
        double amp = Math.min(6, Math.max(2, (holdLen + dropLen) / 40000.0));
        Path p = new Path();
        p.moveTo(x1, y1);
        wiggle(p, x1, y1, holdLen, amp);
        if (dist >= 1) p.lineTo(x2, y2);
        wiggle(p, x2, y2, dropLen, amp);
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicBoolean ok = new AtomicBoolean(false);
        GestureDescription g;
        try {
            g = new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(p, 0, total)).build();
        } catch (IllegalArgumentException e) {
            return "Drag failed: the phone would not accept the gesture (" + e.getMessage() + ").";
        }
        long t0 = SystemClock.uptimeMillis();
        panel.passThrough(true);
        try {
            if (!dispatchGesture(g, new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription d) { ok.set(true); done.countDown(); }
                @Override public void onCancelled(GestureDescription d) { done.countDown(); }
            }, main)) return "Drag failed: the phone would not accept the gesture.";
            try { done.await(total + 4000, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
        } finally { panel.passThrough(false); }
        long took = SystemClock.uptimeMillis() - t0;
        String timing = " Asked: hold " + hold + " ms, move " + move + " ms, rest " + drop + " ms; the touch lasted "
                + took + " ms on the phone.";
        if (ok.get()) return "Dragged (" + x1 + "," + y1 + ") to (" + x2 + "," + y2 + ")." + timing;
        return "Drag failed: " + (took >= total + 3900 ? "it did not finish in time." : "it was cancelled (someone touched the screen?).") + timing;
    }

    /** Adds back-and-forth segments around (x, y) with the given total length: a finger resting in place. */
    private static void wiggle(Path p, int x, int y, double len, double amp) {
        int n = (int) Math.round(len / amp);
        for (int i = 0; i < n; i++) p.lineTo((float) (i % 2 == 0 ? x + amp : x), y);
        p.lineTo(x, y);
    }

    /** A gesture that passes through Phone Pilot's own status strip and request card. */
    private boolean gesture(int x1, int y1, int x2, int y2, int ms) {
        panel.passThrough(true);
        try { return rawGesture(x1, y1, x2, y2, ms); }
        finally { panel.passThrough(false); }
    }

    /** Type into item [num] from the latest screen read, or into the focused field when num < 0. */
    public Outcome typeText(String text, int num, boolean submit, boolean append) {
        AccessibilityNodeInfo target;
        if (num >= 0) {
            StringBuilder why = new StringBuilder();
            Elem e = resolve(num, why);
            if (e == null) return Outcome.fail(why.toString());
            if (e.cell) return Outcome.fail("[" + num + "] is a screenshot grid cell, not a text field. Tap it, then type without a number.");
            target = e.node;
            if (!target.isEditable())
                return Outcome.fail("[" + num + "] " + describe(e) + " is not a text field. Nothing was typed.");
        } else {
            target = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        }
        if (target == null) return Outcome.fail("No text field is focused. Tap a field first or pass its number.");
        return typeNode(target, text, submit, append);
    }

    /**
     * Type into the field found by its text, hint or description (into) and/or resource id. A matching
     * item that isn't itself a field (e.g. a label or a search icon) is tapped first, then the focused
     * field is used.
     */
    public Outcome typeInto(String text, String into, String resId, boolean submit, boolean append) {
        List<AccessibilityNodeInfo> found = findNodes(into, resId, false);
        String what = ((into == null || into.isEmpty() ? "" : "\"" + into + "\"")
                + (resId == null || resId.isEmpty() ? "" : " (id=" + resId + ")")).trim();
        if (found.isEmpty()) return Outcome.fail("No field matching " + what + " is on screen. Nothing was typed.");
        for (AccessibilityNodeInfo n : found) if (n.isEditable()) return typeNode(n, text, submit, append);
        for (AccessibilityNodeInfo n : found) {          // an editable child, e.g. a wrapper with the hint
            AccessibilityNodeInfo f = n.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (f != null && f.isEditable()) return typeNode(f, text, submit, append);
        }
        Outcome c = clickNode(found.get(0), what);
        if (!c.ok) return c;
        waitForIdle(200, 300, 1500);
        AccessibilityNodeInfo f = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (f == null || !f.isEditable()) return Outcome.fail("Tapped " + what + " but no text field took focus. Nothing was typed.");
        return typeNode(f, text, submit, append);
    }

    private Outcome typeNode(AccessibilityNodeInfo target, String text, boolean submit, boolean append) {
        // Safety rule: never type into password or PIN fields, whoever asks (agent, script or batch).
        if (target.isPassword()) {
            Log.add("Refused to type into a password field.");
            return Outcome.fail("This is a password or PIN field. Phone Pilot never types into those: ask the person "
                    + "to type it themselves (ask_user), then carry on. Nothing was typed.");
        }
        // The focused field may be in a window of an app that is off (a chat bubble's reply box): Perms judges such
        // overlays by the app behind them, so check the field's own window here, like reads and taps do.
        AccessibilityWindowInfo tw = target.getWindow();
        String tp = target.getPackageName() == null ? "" : target.getPackageName().toString();
        if (!ScreenGuard.windowAllowed(tp, tw == null ? AccessibilityWindowInfo.TYPE_APPLICATION : tw.getType(), Perms.policy(this))) {
            Log.add("Refused to type into a field of " + (tp.isEmpty() ? "an unknown window" : tp) + ".");
            return Outcome.fail("The text field is in a window of " + (tp.isEmpty() ? "an unknown app" : tp) + ", which is "
                    + "not enabled for Phone Pilot (a floating bubble, overlay or pop-up). Nothing was typed. Tap a field "
                    + "in the app you are testing first, or ask the user to close that window.");
        }
        if (!target.isFocused()) target.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        String value = text;
        if (append && target.getText() != null && !target.isShowingHintText()) value = target.getText() + text;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
        boolean ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        if (!ok) return Outcome.fail("This field did not accept text.");
        String r = "Typed \"" + text + "\".";
        if (submit) {
            boolean entered = target.performAction(
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
            r += entered ? " Pressed Enter." : " Enter was not accepted; tap the submit button instead.";
        }
        return Outcome.ok(r);
    }

    public String pressButton(String button) {
        int action;
        switch (button.toLowerCase(Locale.US)) {
            case "back": action = GLOBAL_ACTION_BACK; break;
            case "home": action = GLOBAL_ACTION_HOME; break;
            case "recents": action = GLOBAL_ACTION_RECENTS; break;
            case "notifications": action = GLOBAL_ACTION_NOTIFICATIONS; break;
            case "quick_settings": action = GLOBAL_ACTION_QUICK_SETTINGS; break;
            case "lock_screen": action = GLOBAL_ACTION_LOCK_SCREEN; break;
            default: return "Unknown button. Use back, home, recents, notifications, quick_settings or lock_screen.";
        }
        boolean did = performGlobalAction(action);
        if (did) {
            if (action == GLOBAL_ACTION_RECENTS) recents = true;
            else if (action == GLOBAL_ACTION_HOME || action == GLOBAL_ACTION_BACK) recents = false;
        }
        return did ? "Pressed " + button + "." : "Could not press " + button + ".";
    }

    // ------------------------------------------------------------------ apps

    public String listApps(String filter) {
        PackageManager pm = getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(i, 0);
        List<String> rows = new ArrayList<>();
        String f = filter == null ? "" : filter.toLowerCase(Locale.US);
        for (ResolveInfo ri : apps) {
            String label = ri.loadLabel(pm).toString();
            String pkg = ri.activityInfo.packageName;
            if (f.isEmpty() || label.toLowerCase(Locale.US).contains(f) || pkg.toLowerCase(Locale.US).contains(f)) {
                rows.add(label + "  (" + pkg + ")");
            }
        }
        Collections.sort(rows, String.CASE_INSENSITIVE_ORDER);
        if (rows.isEmpty()) return "No apps match \"" + filter + "\".";
        StringBuilder sb = new StringBuilder();
        for (String r : rows) sb.append(r).append('\n');
        return sb.toString();
    }

    /** The package launch_app would open for a package or app name ("WhatsApp"), or null if none matches. */
    String appPackage(String app) {
        PackageManager pm = getPackageManager();
        if (pm.getLaunchIntentForPackage(app) != null) return app;
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        String want = app.toLowerCase(Locale.US).trim();
        ResolveInfo best = null;
        for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
            String label = ri.loadLabel(pm).toString().toLowerCase(Locale.US);
            if (label.equals(want)) { best = ri; break; }
            if (best == null && label.contains(want)) best = ri;
        }
        return best == null ? null : best.activityInfo.packageName;
    }

    /** Launch by package name, or by app name ("WhatsApp"). */
    public String launchApp(String app) {
        PackageManager pm = getPackageManager();
        String pkg = appPackage(app);
        if (pkg == null) return "No app called \"" + app + "\". Use list_apps.";
        Intent launch = pm.getLaunchIntentForPackage(pkg);
        if (launch == null) return "App " + pkg + " has no launch screen.";
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        startActivity(launch);
        return "Launched " + pkg + ".";
    }

    public String openUrl(String url) { return openUrl(url, null); }

    /** Open a link; pkg (when not null) is the app that must handle it (Permissions). */
    public String openUrl(String url, String pkg) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (pkg != null) i.setPackage(pkg);
        try {
            startActivity(i);
            return "Opened " + url + ".";
        } catch (Exception e) {
            return "Nothing on the phone can open " + url + ".";
        }
    }

    // ------------------------------------------------------------------ screenshots

    public static final class Shot {
        public byte[] jpeg;
        public int width, height, screenWidth, screenHeight;
        public String error;
    }

    public Shot screenshot(int maxSide) { return screenshot(maxSide, null); }

    /**
     * Screenshot as a JPEG scaled so the longest side is at most maxSide. Android 11+.
     * When labels is given, each item is drawn as a numbered box (the numbers tap_id uses).
     */
    public Shot screenshot(int maxSide, List<Elem> labels) {
        final Shot shot = new Shot();
        // What must be hidden is read before the capture and again after it, and both are painted over: a banner or
        // bubble that is on screen when the frame is taken but gone when the list is read is still covered.
        List<int[]> before = privateRects();
        if (before == null) { shot.error = PRIVACY_FAIL; return shot; }
        final AtomicReference<Bitmap> bmp = new AtomicReference<>();
        final AtomicReference<String> err = new AtomicReference<>();
        for (int attempt = 0; attempt < 3 && bmp.get() == null; attempt++) {
            final CountDownLatch done = new CountDownLatch(1);
            err.set(null);
            takeScreenshot(Display.DEFAULT_DISPLAY, screenshotExecutor, new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult r) {
                    HardwareBuffer hb = r.getHardwareBuffer();
                    Bitmap hw = Bitmap.wrapHardwareBuffer(hb, r.getColorSpace());
                    if (hw != null) bmp.set(hw.copy(Bitmap.Config.ARGB_8888, true));
                    hb.close();
                    done.countDown();
                }
                @Override public void onFailure(int code) {
                    err.set("screenshot error code " + code
                            + (code == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT ? " (too frequent)" : "")
                            + (code == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW ? " (this screen blocks screenshots)" : ""));
                    done.countDown();
                }
            });
            try { done.await(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            if (bmp.get() == null) sleep(1100); // Android allows about one screenshot per second
        }
        Bitmap b = bmp.get();
        if (b == null) { shot.error = err.get() == null ? "screenshot timed out" : err.get(); return shot; }
        List<int[]> after = privateRects();
        if (after == null) { shot.error = PRIVACY_FAIL; return shot; }
        before.addAll(after);
        maskPrivate(b, before);
        shot.screenWidth = b.getWidth();
        shot.screenHeight = b.getHeight();
        float scale = Math.min(1f, (float) maxSide / Math.max(b.getWidth(), b.getHeight()));
        Bitmap scaled = scale < 1f
                ? Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * scale), Math.round(b.getHeight() * scale), true)
                : b;
        if (labels != null && !labels.isEmpty()) {
            if (!scaled.isMutable()) scaled = scaled.copy(Bitmap.Config.ARGB_8888, true);
            drawLabels(new Canvas(scaled), labels, (float) scaled.getWidth() / b.getWidth());
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        scaled.compress(Bitmap.CompressFormat.JPEG, 70, out);
        shot.jpeg = out.toByteArray();
        shot.width = scaled.getWidth();
        shot.height = scaled.getHeight();
        return shot;
    }

    private static final String PRIVACY_FAIL = "couldn't tell which windows are on screen (or check it for password "
            + "fields), so no screenshot was taken: it might show an app that is off. Try again in a moment, or use get_screen.";

    /**
     * The screen rectangles that must be black in a screenshot right now: windows of apps that are off (chat heads,
     * floating video, heads-up banners and the status bar while Notifications and quick settings is off, choosers,
     * a keyboard of an app that is off) and every password field. Null when the window list is missing (fail closed).
     */
    private List<int[]> privateRects() {
        List<ScreenGuard.Win> wins = windowSnapshot();
        if (wins == null) return null;
        List<int[]> rects = ScreenGuard.hiddenRects(wins, Perms.policy(this));
        try {
            for (AccessibilityWindowInfo w : getWindows()) addPasswordRects(w.getRoot(), 0, rects);
        } catch (Exception e) {
            return null;
        }
        return rects;
    }

    /** Paints the rectangles black, before the picture is scaled or encoded. */
    private void maskPrivate(Bitmap b, List<int[]> rects) {
        DisplayMetrics dm = realMetrics();
        float fx = (float) b.getWidth() / Math.max(1, dm.widthPixels), fy = (float) b.getHeight() / Math.max(1, dm.heightPixels);
        Canvas c = new Canvas(b);
        Paint black = new Paint();
        black.setColor(Color.BLACK);
        black.setStyle(Paint.Style.FILL);
        for (int[] r : rects) c.drawRect(r[0] * fx, r[1] * fy, r[2] * fx, r[3] * fy, black);
    }

    private static void addPasswordRects(AccessibilityNodeInfo n, int depth, List<int[]> out) {
        if (n == null || depth > 60 || !n.isVisibleToUser()) return;
        if (n.isPassword()) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            out.add(new int[] { r.left, r.top, r.right, r.bottom });
        }
        for (int i = 0; i < n.getChildCount(); i++) addPasswordRects(n.getChild(i), depth + 1, out);
    }

    private static final int[] BOX_COLORS = {
            Color.rgb(230, 25, 75), Color.rgb(0, 130, 200), Color.rgb(60, 180, 75), Color.rgb(245, 130, 48),
            Color.rgb(145, 30, 180), Color.rgb(0, 150, 150), Color.rgb(200, 20, 160), Color.rgb(120, 90, 0)};

    /** Numbered boxes: items get a coloured outline and tag, grid cells a faint outline and centred number. */
    private static void drawLabels(Canvas c, List<Elem> items, float f) {
        float density = Math.max(1f, c.getWidth() / 400f);
        Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
        box.setStyle(Paint.Style.STROKE);
        Paint tagBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        txt.setColor(Color.WHITE);
        txt.setTypeface(Typeface.DEFAULT_BOLD);
        Paint.FontMetrics fm;
        for (Elem e : items) {
            RectF r = new RectF(e.b.left * f, e.b.top * f, e.b.right * f, e.b.bottom * f);
            String label = String.valueOf(e.num);
            if (e.cell) {
                box.setColor(Color.argb(110, 255, 255, 255));
                box.setStrokeWidth(1f);
                c.drawRect(r, box);
                txt.setTextSize(9f * density);
                float w = txt.measureText(label) + 4 * density;
                fm = txt.getFontMetrics();
                float h = fm.descent - fm.ascent + 2 * density;
                tagBg.setColor(Color.argb(150, 0, 0, 0));
                RectF t = new RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2);
                c.drawRoundRect(t, 3 * density, 3 * density, tagBg);
                c.drawText(label, t.left + 2 * density, t.top + density - fm.ascent, txt);
                continue;
            }
            int col = BOX_COLORS[e.num % BOX_COLORS.length];
            box.setColor(col);
            box.setStrokeWidth(2f * density / 2);
            c.drawRect(r, box);
            txt.setTextSize(10f * density);
            fm = txt.getFontMetrics();
            float w = txt.measureText(label) + 4 * density;
            float h = fm.descent - fm.ascent + 2 * density;
            float top = r.top - h >= 0 ? r.top - h : r.top;  // above the box if there is room
            RectF t = new RectF(r.left, top, r.left + w, top + h);
            tagBg.setColor(col);
            c.drawRect(t, tagBg);
            c.drawText(label, t.left + 2 * density, t.top + density - fm.ascent, txt);
        }
    }

    static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }

    // ------------------------------------------------------------------ status strip

    /** Shows the status strip with this task line (used by the on-phone agent). */
    public void showOverlay(String status) { panel.setTask(status); }

    public void hideOverlay() { panel.hide(); }
}
