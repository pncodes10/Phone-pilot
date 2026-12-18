package dev.phonepilot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * What the user sees while Claude controls the phone:
 *  - a small strip over the left half of the status bar with the task and the current action, and
 *    Pause and Stop buttons (the right half stays free, so the notification shade can still be pulled
 *    down). Tapping the text expands it: the last 5 actions, the current one and what is queued
 *    (batch steps, or the steps a script announced with status steps=[...]);
 *  - when Claude needs the user, an orange card with the message and a Done button, plus a
 *    notification that rings and vibrates and has its own Done button (it works on the lock screen
 *    and in system screens where the card is hidden).
 * Both windows let Claude's own gestures pass through them.
 */
final class StatusPanel {

    static final String ACTION_DONE = "dev.phonepilot.ASK_DONE";
    private static final int NOTIFY_ID = 7001;
    private static final long IDLE_HIDE_MS = 60_000;

    private final PilotService svc;
    private final Handler main = new Handler(Looper.getMainLooper());

    private View bar, card, panel, allowCard;
    private TextView taskView, actionView, cardText, pauseBtn;
    private LinearLayout panelBody;
    private WindowManager.LayoutParams barLp, cardLp, panelLp, allowLp;
    private TextView allowText;
    private volatile String allowPkg, allowLabel;   // the "Let the agent control ...?" card, or null
    private boolean expanded;        // main thread only

    // Aurora palette (matches the app).
    static final int ACCENT = Color.rgb(167, 139, 250), BG = Color.argb(246, 18, 15, 30),
            CHIP = Color.rgb(52, 46, 74), MUTED = Color.rgb(150, 144, 170), STOP = Color.rgb(200, 44, 60),
            TASK = Color.rgb(196, 181, 253), OK = Color.rgb(134, 239, 172), BAD = Color.rgb(252, 129, 129);

    /** One finished action, for the expanded strip and the app's Activity list. */
    static final class Entry {
        final String title; final boolean ok; final long at;
        Entry(String title, boolean ok, long at) { this.title = title; this.ok = ok; this.at = at; }
    }
    private final ArrayList<Entry> recent = new ArrayList<>();   // oldest first, at most 50
    private volatile String current = "", held = "";
    private volatile List<String> plan = new ArrayList<>(), batchLeft = new ArrayList<>();
    private volatile int planStep;                                // 1-based plan step running; 0 = none yet
    private volatile boolean paused;
    private final Object pauseLock = new Object();

    private volatile String task = "", action = "";
    private volatile String askMessage;          // null when not asking
    private volatile long askId, answeredId, askStart;
    private volatile long lastActivity;
    private volatile boolean sensitive, passThrough;
    private final Object askLock = new Object();
    private BroadcastReceiver doneReceiver;
    private volatile String doneAction = ACTION_DONE;

    StatusPanel(PilotService svc) { this.svc = svc; }

    // ------------------------------------------------------------------ public API (any thread)

    /** The task line, e.g. "Testing login (3/8)". Empty to clear. */
    void setTask(String t) {
        task = t == null ? "" : t.trim();
        touch();
    }

    /** The current action, e.g. "Tapping \"Save\"…". */
    void setAction(String a) {
        action = a == null ? "" : a;
        touch();
    }

    /** A command starts. */
    void begin(String what) {
        current = what;
        action = "▶ " + what;
        touch();
    }

    /** A command finished. */
    void end(String what, boolean ok) {
        synchronized (recent) {
            recent.add(new Entry(what, ok, System.currentTimeMillis()));
            while (recent.size() > 50) recent.remove(0);
        }
        current = "";
        action = (ok ? "✓ " : "✗ ") + what;
        touch();
    }

    /** The last n finished actions, newest first. */
    List<Entry> recent(int n) {
        List<Entry> out = new ArrayList<>();
        synchronized (recent) {
            for (int i = recent.size() - 1; i >= 0 && out.size() < n; i--) out.add(recent.get(i));
        }
        return out;
    }

    void clearRecent() { synchronized (recent) { recent.clear(); } refresh(); }

    /** Titles of the steps a script will run (status steps=[...]); empty clears. */
    void setPlan(List<String> titles) {
        plan = titles == null ? new ArrayList<String>() : titles;
        planStep = 0;
        touch();
    }

    void planAt(int step) { planStep = step; }

    /** Batch steps still to run after the current one. */
    void setBatchLeft(List<String> left) { batchLeft = left; refresh(); }

    /** A command waiting for Resume (shown first under Up next). */
    void holding(String what) { held = what == null ? "" : what; refresh(); }

    List<String> upcoming() {
        List<String> out = new ArrayList<>(batchLeft);
        List<String> p = plan;
        for (int i = Math.max(0, planStep); i < p.size(); i++) out.add(p.get(i));
        return out;
    }

    boolean paused() { return paused; }

    /** The command running now, or "". */
    String current() { return current; }

    void setPaused(boolean p) {
        synchronized (pauseLock) {
            if (paused == p) return;
            paused = p;
            pauseLock.notifyAll();
        }
        if (p) svc.installer.cancel("Paused from the status strip.");
        Log.add(p ? "Paused from the status strip." : "Resumed.");
        touch();
    }

    /** Wait up to ms while paused. Returns true when not paused (any more). */
    boolean awaitResume(long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        synchronized (pauseLock) {
            while (paused) {
                long left = end - SystemClock.uptimeMillis();
                if (left <= 0) return false;
                try { pauseLock.wait(left); } catch (InterruptedException e) { return !paused; }
            }
            return true;
        }
    }

    /** Stop everything: the on-phone agent, relay and bridge; clears pause and the queue. */
    void stopAll(String why) {
        Log.add(why);
        svc.tools.cancelScript();
        svc.installer.cancel(why);
        setPaused(false);
        svc.agent.stop();
        svc.relay.stop();
        svc.remote.stop();
        plan = new ArrayList<>();
        batchLeft = new ArrayList<>();
        hide();
    }

    /**
     * Show a request to the user; returns its id. alert: alarm (looping alarm tone and vibration
     * until Done, at most ringSeconds), sound (one notification sound), vibrate or none.
     */
    long ask(String message, String alert, int ringSeconds) {
        synchronized (askLock) {
            askId++;
            askMessage = message;
            askStart = SystemClock.uptimeMillis();
        }
        svc.undimIfNeeded();   // the person must be able to read the card
        stopAlarm();
        notifyUser(message, alert);
        if ("alarm".equals(alert)) startAlarm(ringSeconds);
        touch();
        return askId;
    }

    /** Wait up to ms for the user to tap Done on the current request. Returns true if they did. */
    boolean waitAnswer(long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        synchronized (askLock) {
            while (!answered()) {
                long left = end - SystemClock.uptimeMillis();
                if (left <= 0) return false;
                try { askLock.wait(left); } catch (InterruptedException e) { return answered(); }
            }
            return true;
        }
    }

    boolean asking() { return askMessage != null; }
    boolean answered() { return askId > 0 && answeredId == askId; }
    long askAgeMs() { return SystemClock.uptimeMillis() - askStart; }

    /**
     * Permissions: a command was refused in (or for) an app that is off. Shows "Let Claude control <label>?" with
     * Allow and Not now. Allow opens Phone Pilot's Permissions screen, which asks to confirm and for the
     * fingerprint or screen lock before it adds the app. Claude's own gestures can't reach the card (it ignores
     * touches while one runs, and no tool can read or tap overlays or Phone Pilot's screens).
     */
    void offerAllow(String pkg, String label) {
        if (pkg == null || pkg.equals(allowPkg) || Perms.playStore(pkg)) return;
        allowPkg = pkg;
        allowLabel = label;
        svc.undimIfNeeded();
        touch();
    }

    private void answerAllow(boolean yes) {
        String pkg = allowPkg;
        if (pkg == null || passThrough) return;
        if (yes) {
            Log.add("The user tapped Allow for " + allowLabel + " (" + pkg + "); asking to confirm.");
            try {
                svc.startActivity(new Intent(svc, PermissionsActivity.class)
                        .putExtra(PermissionsActivity.EXTRA_ALLOW, pkg)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
            } catch (Exception e) {
                Log.add("Could not open Permissions: " + e);
            }
        } else {
            Log.add("The user chose Not now for " + allowLabel + " (" + pkg + ").");
        }
        allowPkg = null;
        touch();
    }

    /** Remove the request (card and notification) without it counting as answered. */
    void clearAsk() {
        askMessage = null;
        stopAlarm();
        cancelNotification();
        refresh();
    }

    /** Called when the foreground app changes. System screens ignore taps while we draw on top. */
    void onForeground(String pkg) {
        sensitive = PilotService.sensitive(pkg);
        refresh();
    }

    /** Make both windows ignore touches while Claude's gesture runs, so it reaches the app below. */
    void passThrough(final boolean on) {
        passThrough = on;
        if (bar == null && card == null && panel == null && allowCard == null) return;
        final CountDownLatch done = new CountDownLatch(1);
        main.post(new Runnable() {
            @Override public void run() {
                applyTouchable(bar, barLp);
                applyTouchable(card, cardLp);
                applyTouchable(panel, panelLp);
                applyTouchable(allowCard, allowLp);
                done.countDown();
            }
        });
        try { done.await(300, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
    }

    void hide() {
        task = "";
        action = "";
        expanded = false;
        lastActivity = 0;
        allowPkg = null;
        clearAsk();
    }

    void register() {
        doneReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { markAnswered(); }
        };
        doneAction = ACTION_DONE + "." + Installer.randomSuffix();      // not guessable by other apps
        Installer.registerInternal(svc, doneReceiver, new IntentFilter(doneAction));
    }

    void unregister() {
        try { if (doneReceiver != null) svc.unregisterReceiver(doneReceiver); } catch (Exception ignored) { }
        hide();
    }

    // ------------------------------------------------------------------ internals

    private void markAnswered() {
        synchronized (askLock) {
            answeredId = askId;
            askMessage = null;
            askLock.notifyAll();
        }
        Log.add("The user tapped Done.");
        stopAlarm();
        cancelNotification();
        refresh();
    }

    private void touch() {
        lastActivity = SystemClock.uptimeMillis();
        refresh();
        main.removeCallbacks(idleCheck);
        main.postDelayed(idleCheck, IDLE_HIDE_MS + 500);
    }

    private final Runnable idleCheck = new Runnable() {
        @Override public void run() { refresh(); }
    };

    private void refresh() { main.post(sync); }

    private final Runnable sync = new Runnable() {
        @Override public void run() {
            boolean active = lastActivity > 0 && SystemClock.uptimeMillis() - lastActivity < IDLE_HIDE_MS;
            boolean want = !sensitive && (active || paused || svc.agent.isRunning() || askMessage != null);
            boolean wantPanel = want && expanded;
            if (want && !wantPanel) {
                ensureBar();
                taskView.setText(paused ? (task.isEmpty() ? "Paused" : task + " · paused") : task);
                taskView.setVisibility(task.isEmpty() && !paused ? View.GONE : View.VISIBLE);
                actionView.setText(action.isEmpty() ? "An AI agent is controlling this phone" : action);
                pauseBtn.setText(paused ? "▶" : "❚❚");
                pauseBtn.setBackground(round(paused ? ACCENT : CHIP, dp(13)));
                pauseBtn.setTextColor(paused ? Color.rgb(30, 20, 60) : Color.WHITE);
            } else {
                removeView(bar);
                bar = null;
            }
            if (wantPanel) {
                ensurePanel();
                fillPanel();
            } else {
                removeView(panel);
                panel = null;
                if (!want) expanded = false;
            }
            boolean wantAllow = !sensitive && allowPkg != null;
            if (wantAllow) {
                ensureAllowCard();
                allowText.setText("Let the agent control " + allowLabel + "?");
            } else {
                removeView(allowCard);
                allowCard = null;
            }
            boolean wantCard = !sensitive && askMessage != null;
            if (wantCard) {
                ensureCard();
                cardText.setText(askMessage);
            } else {
                removeView(card);
                card = null;
            }
        }
    };

    private final Runnable autoCollapse = new Runnable() {
        @Override public void run() { expanded = false; refresh(); }
    };

    /** Keep the expanded strip open another 30 s (it closes by itself so it doesn't hide the app). */
    private void keepOpen() {
        main.removeCallbacks(autoCollapse);
        main.postDelayed(autoCollapse, 30_000);
    }

    private void setExpanded(boolean on) {
        expanded = on;
        if (on) keepOpen(); else main.removeCallbacks(autoCollapse);
        sync.run();
    }

    private static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    private TextView text(String t, float sp, int color, boolean bold) {
        TextView v = new TextView(svc);
        v.setText(t);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(color);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return v;
    }

    private TextView circleButton(String t, int color) {
        TextView b = text(t, 10, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(round(color, dp(13)));
        return b;
    }

    private WindowManager wm() { return (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE); }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, svc.getResources().getDisplayMetrics()));
    }

    private int statusBarHeight() {
        int id = svc.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? svc.getResources().getDimensionPixelSize(id) : dp(28);
    }

    private WindowManager.LayoutParams params(int width) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(width,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        return lp;
    }

    private void applyTouchable(View v, WindowManager.LayoutParams lp) {
        if (v == null || lp == null) return;
        if (passThrough) lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        else lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        try { wm().updateViewLayout(v, lp); } catch (Exception ignored) { }
    }

    private void ensureBar() {
        if (bar != null) return;
        DisplayMetrics dm = svc.getResources().getDisplayMetrics();
        int sb = statusBarHeight();
        LinearLayout row = new LinearLayout(svc);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(4), 0);
        row.setMinimumHeight(sb);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG);
        bg.setCornerRadii(new float[]{0, 0, 0, 0, dp(14), dp(14), 0, 0});
        row.setBackground(bg);

        LinearLayout texts = new LinearLayout(svc);
        texts.setOrientation(LinearLayout.VERTICAL);
        taskView = text("", 10, TASK, false);
        actionView = text("", 11, Color.WHITE, false);
        texts.addView(taskView);
        texts.addView(actionView);
        // Stay left of a centre camera hole and leave the right half for pulling down the shade.
        int maxText = dm.widthPixels / 2 - dp(24) - dp(64);
        taskView.setMaxWidth(maxText);
        actionView.setMaxWidth(maxText);
        texts.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setExpanded(true); }
        });
        row.addView(texts, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        int size = Math.max(dp(22), Math.min(dp(26), sb - dp(4)));
        pauseBtn = circleButton("❚❚", CHIP);
        pauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setPaused(!paused); }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(size, size);
        plp.leftMargin = dp(8);
        row.addView(pauseBtn, plp);

        TextView stop = circleButton("■", STOP);
        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stopAll("Stopped from the status strip."); }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(size, size);
        slp.leftMargin = dp(6);
        row.addView(stop, slp);

        barLp = params(WindowManager.LayoutParams.WRAP_CONTENT);
        barLp.gravity = Gravity.TOP | Gravity.START;
        barLp.x = 0;
        barLp.y = 0;
        if (passThrough) barLp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        try { wm().addView(row, barLp); bar = row; }
        catch (Exception e) { Log.add("Status strip failed: " + e); }
    }

    /** The expanded strip: header, Pause/Resume and Stop, Done (last 5), Now, Up next. */
    private void ensurePanel() {
        if (panel != null) return;
        LinearLayout box = new LinearLayout(svc);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), statusBarHeight() + dp(8), dp(18), dp(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG);
        bg.setCornerRadii(new float[]{0, 0, 0, 0, dp(26), dp(26), dp(26), dp(26)});
        box.setBackground(bg);
        box.setElevation(dp(8));
        panelBody = box;
        // Tapping outside closes it.
        box.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_OUTSIDE) { setExpanded(false); return true; }
                keepOpen();
                return false;
            }
        });
        panelLp = params(WindowManager.LayoutParams.MATCH_PARENT);
        panelLp.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        panelLp.gravity = Gravity.TOP | Gravity.START;
        if (passThrough) panelLp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        try { wm().addView(box, panelLp); panel = box; }
        catch (Exception e) { Log.add("Status panel failed: " + e); }
    }

    private void fillPanel() {
        LinearLayout box = panelBody;
        if (box == null) return;
        box.removeAllViews();
        View.OnClickListener collapse = new View.OnClickListener() {
            @Override public void onClick(View v) { setExpanded(false); }
        };

        // header: task / current + progress
        LinearLayout hd = new LinearLayout(svc);
        hd.setGravity(Gravity.CENTER_VERTICAL);
        hd.setOnClickListener(collapse);
        LinearLayout tt = new LinearLayout(svc);
        tt.setOrientation(LinearLayout.VERTICAL);
        if (!task.isEmpty()) tt.addView(text(task, 12, TASK, false));
        String now = paused ? "Paused" : !current.isEmpty() ? current
                : action.isEmpty() ? "Waiting for the agent" : action.replaceFirst("^[▶✓✗] ", "");
        LinearLayout nowRow = new LinearLayout(svc);
        nowRow.setGravity(Gravity.CENTER_VERTICAL);
        nowRow.addView(text(now, 16, Color.WHITE, true));
        if (paused) {
            TextView chip = text("PAUSED", 10, Color.rgb(30, 20, 60), true);
            chip.setBackground(round(ACCENT, dp(8)));
            chip.setPadding(dp(7), dp(2), dp(7), dp(2));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
            clp.leftMargin = dp(8);
            nowRow.addView(chip, clp);
        }
        tt.addView(nowRow);
        hd.addView(tt, new LinearLayout.LayoutParams(0, -2, 1f));
        List<String> p = plan;
        String prog = p.isEmpty() ? "" : "step " + Math.max(1, Math.min(planStep, p.size())) + " of " + p.size() + "  ";
        hd.addView(text(prog + "▴", 12, MUTED, false));
        box.addView(hd);

        // buttons
        LinearLayout btns = new LinearLayout(svc);
        TextView pz = text(paused ? "▶  Resume" : "❚❚  Pause", 14, paused ? Color.rgb(30, 20, 60) : Color.WHITE, true);
        pz.setGravity(Gravity.CENTER);
        pz.setBackground(round(paused ? ACCENT : CHIP, dp(14)));
        pz.setPadding(0, dp(11), 0, dp(11));
        pz.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { keepOpen(); setPaused(!paused); }
        });
        TextView st = text("■  Stop", 14, Color.WHITE, true);
        st.setGravity(Gravity.CENTER);
        st.setBackground(round(STOP, dp(14)));
        st.setPadding(0, dp(11), 0, dp(11));
        st.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { expanded = false; stopAll("Stopped from the status strip."); }
        });
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, -2, 1f);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, -2, 1f);
        b.leftMargin = dp(10);
        btns.addView(pz, a);
        btns.addView(st, b);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = dp(14);
        box.addView(btns, blp);

        // done
        List<Entry> done = recent(5);
        if (!done.isEmpty()) {
            box.addView(section("Done"));
            for (int i = done.size() - 1; i >= 0; i--) {
                Entry e = done.get(i);
                box.addView(item(e.ok ? "✓" : "✗", e.title, e.ok ? OK : BAD, Color.rgb(190, 185, 205), false));
            }
        }
        // now
        if (!paused && !current.isEmpty()) {
            box.addView(section("Now"));
            box.addView(item("▶", current, ACCENT, Color.WHITE, true));
        }
        // up next
        List<String> next = upcoming();
        if (!held.isEmpty()) next.add(0, held);
        box.addView(section(paused ? "Up next (on hold)" : "Up next"));
        if (next.isEmpty()) {
            box.addView(item("…", paused ? "Nothing queued. New commands wait until you resume."
                    : "Waiting for the agent", MUTED, MUTED, false));
        } else {
            for (int i = 0; i < Math.min(5, next.size()); i++)
                box.addView(item(paused && i == 0 ? "❚❚" : "○", next.get(i), MUTED, Color.rgb(225, 222, 235), false));
            if (next.size() > 5) box.addView(item("", "+ " + (next.size() - 5) + " more", MUTED, MUTED, false));
        }
        if (paused) {
            TextView note = new TextView(svc);
            note.setText("The agent is told the phone is paused and waits. Nothing runs until you tap Resume.");
            note.setTextColor(MUTED);
            note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            note.setPadding(0, dp(10), 0, 0);
            box.addView(note);
        }
    }

    private TextView section(String t) {
        TextView v = text(t.toUpperCase(java.util.Locale.ROOT), 11, MUTED, true);
        v.setLetterSpacing(0.12f);
        v.setPadding(0, dp(14), 0, dp(4));
        return v;
    }

    private View item(String mark, String title, int markColor, int color, boolean highlight) {
        LinearLayout r = new LinearLayout(svc);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(highlight ? dp(10) : 0, dp(5), dp(10), dp(5));
        if (highlight) r.setBackground(round(CHIP, dp(10)));
        TextView m = text(mark, 13, markColor, true);
        m.setGravity(Gravity.CENTER);
        r.addView(m, new LinearLayout.LayoutParams(dp(22), -2));
        TextView t = text(title, 14, color, highlight);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
        tlp.leftMargin = dp(8);
        r.addView(t, tlp);
        return r;
    }

    private void ensureCard() {
        if (card != null) return;
        LinearLayout box = new LinearLayout(svc);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(14), dp(10), dp(10), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(230, 120, 20));
        bg.setCornerRadius(dp(14));
        box.setBackground(bg);
        box.setElevation(dp(6));

        LinearLayout texts = new LinearLayout(svc);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(svc);
        title.setText("Agent needs you · tap Done to stop the alert");
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        title.setAlpha(0.85f);
        cardText = new TextView(svc);
        cardText.setTextColor(Color.WHITE);
        cardText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        cardText.setMaxLines(5);
        cardText.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(title);
        texts.addView(cardText);
        box.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button done = new Button(svc);
        done.setText("Done");
        done.setTextColor(Color.rgb(230, 120, 20));
        done.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        GradientDrawable dbg = new GradientDrawable();
        dbg.setColor(Color.WHITE);
        dbg.setCornerRadius(dp(18));
        done.setBackground(dbg);
        done.setMinHeight(0);
        done.setMinimumHeight(0);
        done.setPadding(dp(16), dp(6), dp(16), dp(6));
        done.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { markAnswered(); }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        dlp.leftMargin = dp(10);
        box.addView(done, dlp);

        int margin = dp(10);
        cardLp = params(svc.realMetrics().widthPixels - 2 * margin);
        cardLp.gravity = Gravity.TOP | Gravity.START;
        cardLp.x = margin;
        cardLp.y = statusBarHeight() + dp(6);
        if (passThrough) cardLp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        try { wm().addView(box, cardLp); card = box; }
        catch (Exception e) { Log.add("Request card failed: " + e); }
    }

    /** "Let Claude control <app>?" with Allow and Not now, near the bottom (the ask card is at the top). */
    private void ensureAllowCard() {
        if (allowCard != null) return;
        LinearLayout box = new LinearLayout(svc);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(12), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG);
        bg.setStroke(dp(1.5f), ACCENT);
        bg.setCornerRadius(dp(16));
        box.setBackground(bg);
        box.setElevation(dp(6));

        TextView title = text("Phone Pilot · Permissions", 12, MUTED, false);
        allowText = text("", 16, Color.WHITE, true);
        allowText.setSingleLine(false);
        allowText.setMaxLines(2);
        TextView sub = text("The agent asked to use this app, which is off. Allow asks you to confirm with your fingerprint or screen lock. You can change it later in Phone Pilot > Permissions.",
                12, MUTED, false);
        sub.setSingleLine(false);
        sub.setMaxLines(3);
        box.addView(title);
        box.addView(allowText);
        box.addView(sub);

        LinearLayout row = new LinearLayout(svc);
        row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        TextView later = text("Not now", 14, Color.WHITE, true);
        later.setBackground(round(CHIP, dp(16)));
        later.setPadding(dp(16), dp(8), dp(16), dp(8));
        later.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { answerAllow(false); }
        });
        TextView allow = text("Allow", 14, Color.rgb(30, 20, 64), true);
        allow.setBackground(round(ACCENT, dp(16)));
        allow.setPadding(dp(20), dp(8), dp(20), dp(8));
        allow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { answerAllow(true); }
        });
        row.addView(later);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = dp(10);
        row.addView(allow, alp);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(10);
        box.addView(row, rlp);

        int margin = dp(10);
        allowLp = params(svc.realMetrics().widthPixels - 2 * margin);
        allowLp.gravity = Gravity.BOTTOM | Gravity.START;
        allowLp.x = margin;
        allowLp.y = dp(72);          // above the navigation bar
        if (passThrough) allowLp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        try { wm().addView(box, allowLp); allowCard = box; }
        catch (Exception e) { Log.add("Permissions card failed: " + e); }
    }

    private void removeView(View v) {
        if (v == null) return;
        try { wm().removeView(v); } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------------ notification, sound, vibration

    private void notifyUser(String message, String alert) {
        NotificationManager nm = (NotificationManager) svc.getSystemService(Context.NOTIFICATION_SERVICE);
        // alarm: the notification itself stays quiet, startAlarm() rings and vibrates.
        String channel = "none".equals(alert) ? "ask_silent" : "vibrate".equals(alert) ? "ask_vibrate"
                : "sound".equals(alert) ? "ask_sound" : "ask_alarm";
        ensureChannels(nm);
        boolean posted = false;
        if (nm.areNotificationsEnabled()) {
            try {
                PendingIntent doneIntent = PendingIntent.getBroadcast(svc, 1,
                        new Intent(doneAction).setPackage(svc.getPackageName()),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                Intent open = svc.getPackageManager().getLaunchIntentForPackage(svc.getPackageName());
                Notification.Builder b = new Notification.Builder(svc, channel)
                        .setSmallIcon(android.R.drawable.ic_dialog_alert)
                        .setContentTitle("Agent needs you")
                        // The question itself is shown only on the orange card on the screen, never in the notification:
                        // a notification can appear on the lock screen, in a smartwatch or in a notification log.
                        .setContentText("Open the phone to read the question.")
                        .setCategory(Notification.CATEGORY_REMINDER)
                        // Even this generic notice is redacted on the lock screen when the user's setting hides sensitive content.
                        .setVisibility(Notification.VISIBILITY_PRIVATE)
                        .setPublicVersion(new Notification.Builder(svc, channel)
                                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                                .setContentTitle("Phone Pilot needs you")
                                .setContentText("Unlock the phone to see the question.")
                                .build())
                        .setOnlyAlertOnce(false)
                        .setAutoCancel(false)
                        .setOngoing(true)
                        .addAction(new Notification.Action.Builder(null, "Done", doneIntent).build());
                if (open != null) b.setContentIntent(PendingIntent.getActivity(svc, 2, open, PendingIntent.FLAG_IMMUTABLE));
                nm.notify(NOTIFY_ID, b.build());
                posted = true;
            } catch (Exception e) {
                Log.add("Notification failed: " + e);
            }
        }
        if (!posted) {
            // No notification permission: ring and vibrate directly.
            if ("sound".equals(alert)) {
                try {
                    Ringtone r = RingtoneManager.getRingtone(svc, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
                    if (r != null) r.play();
                } catch (Exception ignored) { }
            }
            if ("sound".equals(alert) || "vibrate".equals(alert)) vibrate();
        }
    }

    // ------------------------------------------------------------------ alarm

    private Ringtone ringing;
    private int savedAlarmVolume = -1;

    private final Runnable alarmTimeout = new Runnable() {
        @Override public void run() { stopAlarm(); }
    };

    /** Loop the alarm tone on the alarm stream (rings on silent and vibrate) and vibrate, until Done. */
    @SuppressWarnings("deprecation")
    private synchronized void startAlarm(int seconds) {
        AudioManager am = (AudioManager) svc.getSystemService(Context.AUDIO_SERVICE);
        try {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
            int cur = am.getStreamVolume(AudioManager.STREAM_ALARM);
            int want = Math.round(max * 0.8f);
            if (cur < want) {
                am.setStreamVolume(AudioManager.STREAM_ALARM, want, 0);
                savedAlarmVolume = cur;
            }
        } catch (Exception e) {
            Log.add("Could not raise the alarm volume: " + e);
        }
        try {
            Uri uri = RingtoneManager.getActualDefaultRingtoneUri(svc, RingtoneManager.TYPE_ALARM);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            Ringtone r = RingtoneManager.getRingtone(svc, uri);
            if (r == null) r = RingtoneManager.getRingtone(svc, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE));
            if (r != null) {
                r.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                r.setLooping(true);
                r.play();
                ringing = r;
            }
        } catch (Exception e) {
            Log.add("Could not play the alarm: " + e);
        }
        try {
            Vibrator v = (Vibrator) svc.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.vibrate(VibrationEffect.createWaveform(new long[]{0, 600, 400, 600, 400, 1000, 800}, 0),
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
        } catch (Exception ignored) { }
        main.removeCallbacks(alarmTimeout);
        main.postDelayed(alarmTimeout, Math.max(3, Math.min(120, seconds)) * 1000L);
    }

    private synchronized void stopAlarm() {
        main.removeCallbacks(alarmTimeout);
        if (ringing != null) {
            try { ringing.stop(); } catch (Exception ignored) { }
            ringing = null;
        }
        try {
            Vibrator v = (Vibrator) svc.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.cancel();
        } catch (Exception ignored) { }
        if (savedAlarmVolume >= 0) {
            try {
                ((AudioManager) svc.getSystemService(Context.AUDIO_SERVICE))
                        .setStreamVolume(AudioManager.STREAM_ALARM, savedAlarmVolume, 0);
            } catch (Exception ignored) { }
            savedAlarmVolume = -1;
        }
    }

    @SuppressWarnings("deprecation")
    private void vibrate() {
        try {
            Vibrator v = (Vibrator) svc.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.vibrate(VibrationEffect.createWaveform(new long[]{0, 250, 150, 250, 150, 400}, -1));
        } catch (Exception ignored) { }
    }

    private void ensureChannels(NotificationManager nm) {
        if (nm.getNotificationChannel("ask_alarm") == null) {
            NotificationChannel alarm = new NotificationChannel("ask_alarm", "Agent needs you (alarm)", NotificationManager.IMPORTANCE_HIGH);
            alarm.setSound(null, null);          // Phone Pilot plays the alarm tone itself
            alarm.enableVibration(false);
            alarm.setBypassDnd(true);
            nm.createNotificationChannel(alarm);
        }
        if (nm.getNotificationChannel("ask_sound") != null) return;
        AudioAttributes aa = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        long[] pattern = {0, 250, 150, 250, 150, 400};

        NotificationChannel loud = new NotificationChannel("ask_sound", "Agent needs you (sound)", NotificationManager.IMPORTANCE_HIGH);
        loud.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), aa);
        loud.enableVibration(true);
        loud.setVibrationPattern(pattern);
        NotificationChannel vib = new NotificationChannel("ask_vibrate", "Agent needs you (vibrate)", NotificationManager.IMPORTANCE_HIGH);
        vib.setSound(null, null);
        vib.enableVibration(true);
        vib.setVibrationPattern(pattern);
        NotificationChannel quiet = new NotificationChannel("ask_silent", "Agent needs you (silent)", NotificationManager.IMPORTANCE_DEFAULT);
        quiet.setSound(null, null);
        quiet.enableVibration(false);
        nm.createNotificationChannel(loud);
        nm.createNotificationChannel(vib);
        nm.createNotificationChannel(quiet);
    }

    private void cancelNotification() {
        try {
            ((NotificationManager) svc.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(NOTIFY_ID);
        } catch (Exception ignored) { }
    }
}
