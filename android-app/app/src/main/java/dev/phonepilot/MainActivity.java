package dev.phonepilot;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Home screen (Aurora design): a status card, one tile per way Claude can connect (tap to turn on or
 * off, ⓘ for its settings), the pairing code or bridge address with Copy, and the latest actions.
 * Everything technical lives in bottom sheets.
 */
public class MainActivity extends Activity {

    // Aurora palette
    private static final int BG = Color.rgb(13, 11, 22), SURFACE = Color.rgb(23, 20, 40),
            BORDER = Color.rgb(42, 37, 66), TEXT = Color.rgb(236, 233, 245), MUTED = Color.rgb(139, 134, 163),
            ACCENT = Color.rgb(167, 139, 250), ACCENT_BG = Color.rgb(31, 20, 64), ON_ACCENT = Color.rgb(30, 20, 64),
            FIELD = Color.rgb(15, 13, 27), WARN = Color.rgb(251, 191, 36), RED = Color.rgb(200, 44, 60);
    private static final int[] AURORA = {Color.rgb(67, 56, 202), Color.rgb(124, 58, 237), Color.rgb(192, 38, 211)};

    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;

    private TextView heroStatus, heroTitle, heroSub, heroAction, codeLabel, codeValue, bridgeValue, allowedValue;
    private View heroDot, bridgeCard;
    private LinearLayout updateCard;
    private TextView updateTitle, updateSub, updatePill;
    private Tile relayTile, bridgeTile, agentTile;
    private LinearLayout feed;
    private Dialog openSheet;
    private String lastReport = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("pilot", MODE_PRIVATE);
        if (!prefs.contains("token")) prefs.edit().putString("token", newToken()).apply();
        if (!prefs.contains("pairing")) prefs.edit().putString("pairing", RelayClient.newPairingCode()).apply();
        // Android 13+: needed for the "Claude needs you" notification (ring and vibrate).
        if (android.os.Build.VERSION.SDK_INT >= 33 && !notificationsAllowed())
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);

        Window w = getWindow();
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(14), dp(18), dp(24));

        // ---- header
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Phone Pilot", 26, TEXT, true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView info = infoIcon(26);
        info.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { aboutSheet(); }
        });
        header.addView(info, new LinearLayout.LayoutParams(dp(26), dp(26)));
        root.addView(header);

        // ---- update card (only when a newer release is downloading or ready)
        updateCard = card();
        LinearLayout ut = new LinearLayout(this);
        ut.setOrientation(LinearLayout.VERTICAL);
        updateTitle = text("", 15, TEXT, true);
        updateSub = text("", 12, MUTED, false);
        updateSub.setSingleLine(false);
        updateSub.setMaxLines(3);
        ut.addView(updateTitle);
        ut.addView(updateSub);
        updateCard.addView(ut, new LinearLayout.LayoutParams(0, -2, 1f));
        updatePill = pill("Install", new Runnable() { @Override public void run() {
            Updater.install(MainActivity.this);
            refresh();
        } });
        LinearLayout.LayoutParams upl = new LinearLayout.LayoutParams(-2, -2);
        upl.leftMargin = dp(10);
        updateCard.addView(updatePill, upl);
        updateCard.setVisibility(View.GONE);
        root.addView(updateCard, margins(-1, 14));

        // ---- hero status card
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(20), dp(18), dp(20), dp(20));
        GradientDrawable hg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, AURORA);
        hg.setCornerRadius(dp(24));
        hero.setBackground(hg);
        hero.setElevation(dp(6));
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        heroDot = new View(this);
        statusRow.addView(heroDot, new LinearLayout.LayoutParams(dp(10), dp(10)));
        heroStatus = text("", 13, Color.WHITE, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, -2);
        slp.leftMargin = dp(8);
        statusRow.addView(heroStatus, slp);
        hero.addView(statusRow);
        heroTitle = text("", 22, Color.WHITE, true);
        heroTitle.setPadding(0, dp(10), 0, dp(4));
        hero.addView(heroTitle);
        heroSub = text("", 13, Color.WHITE, false);
        heroSub.setAlpha(0.85f);
        heroSub.setSingleLine(false);
        heroSub.setMaxLines(2);
        hero.addView(heroSub);
        heroAction = text("", 13, Color.WHITE, true);
        heroAction.setBackground(round(Color.argb(60, 255, 255, 255), dp(12)));
        heroAction.setPadding(dp(14), dp(7), dp(14), dp(7));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-2, -2);
        alp.topMargin = dp(12);
        hero.addView(heroAction, alp);
        heroAction.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { heroTapped(); }
        });
        root.addView(hero, margins(-1, 18));

        // ---- tiles
        LinearLayout tiles = new LinearLayout(this);
        relayTile = new Tile("💬", "Claude app");
        bridgeTile = new Tile("💻", "Computer");
        agentTile = new Tile("🔑", "API key");
        relayTile.onToggle(new Runnable() { @Override public void run() { toggleRelay(); } });
        relayTile.onInfo(new Runnable() { @Override public void run() { relaySheet(); } });
        bridgeTile.onToggle(new Runnable() { @Override public void run() { toggleBridge(); } });
        bridgeTile.onInfo(new Runnable() { @Override public void run() { bridgeSheet(); } });
        agentTile.onToggle(new Runnable() { @Override public void run() {
            PilotService s = PilotService.get();
            if (s != null && s.agent.isRunning()) { s.agent.stop(); refresh(); } else agentSheet();
        } });
        agentTile.onInfo(new Runnable() { @Override public void run() { agentSheet(); } });
        Tile[] all = {relayTile, bridgeTile, agentTile};
        for (int i = 0; i < all.length; i++) {
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) tl.leftMargin = dp(10);
            tiles.addView(all[i].root, tl);
        }
        root.addView(tiles, margins(-1, 16));

        // ---- pairing code
        LinearLayout codeCard = card();
        LinearLayout codeTexts = new LinearLayout(this);
        codeTexts.setOrientation(LinearLayout.VERTICAL);
        codeLabel = text("PAIRING CODE", 11, MUTED, false);
        codeLabel.setLetterSpacing(0.08f);
        codeValue = text("", 17, TEXT, false);
        codeValue.setTypeface(Typeface.MONOSPACE);
        codeValue.setLetterSpacing(0.08f);
        codeTexts.addView(codeLabel);
        codeTexts.addView(codeValue);
        codeCard.addView(codeTexts, new LinearLayout.LayoutParams(0, -2, 1f));
        codeCard.addView(pill("Copy", new Runnable() { @Override public void run() {
            copy("Phone Pilot pairing", pairingText());
            toast("Copied. Paste it into your Claude chat.");
        } }));
        TextView sharePill = pill("Share", new Runnable() { @Override public void run() { sharePairing(); } });
        LinearLayout.LayoutParams spl = new LinearLayout.LayoutParams(-2, -2);
        spl.leftMargin = dp(8);
        codeCard.addView(sharePill, spl);
        root.addView(codeCard, margins(-1, 14));

        // ---- bridge address (only while the bridge is on)
        LinearLayout bc = card();
        LinearLayout bt = new LinearLayout(this);
        bt.setOrientation(LinearLayout.VERTICAL);
        TextView bl = text("COMPUTER ADDRESS", 11, MUTED, false);
        bl.setLetterSpacing(0.08f);
        bridgeValue = text("", 15, TEXT, false);
        bridgeValue.setTypeface(Typeface.MONOSPACE);
        bt.addView(bl);
        bt.addView(bridgeValue);
        bc.addView(bt, new LinearLayout.LayoutParams(0, -2, 1f));
        bc.addView(pill("Copy", new Runnable() { @Override public void run() {
            copy("Phone Pilot bridge", bridgeText());
            toast("Copied PHONE_URL and PHONE_TOKEN.");
        } }));
        bridgeCard = bc;
        root.addView(bc, margins(-1, 10));

        // ---- allowed apps (every app starts blocked; only this screen and the Allow card change it)
        LinearLayout ac = card();
        LinearLayout at = new LinearLayout(this);
        at.setOrientation(LinearLayout.VERTICAL);
        TextView al = text("ALLOWED APPS", 11, MUTED, false);
        al.setLetterSpacing(0.08f);
        allowedValue = text("", 15, TEXT, false);
        at.addView(al);
        at.addView(allowedValue);
        ac.addView(at, new LinearLayout.LayoutParams(0, -2, 1f));
        ac.addView(pill("Choose", new Runnable() { @Override public void run() { allowedSheet(); } }));
        ac.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { allowedSheet(); }
        });
        ac.setContentDescription("Allowed apps");
        root.addView(ac, margins(-1, 10));

        // ---- activity
        LinearLayout actHead = new LinearLayout(this);
        actHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView ah = text("ACTIVITY", 12, MUTED, true);
        ah.setLetterSpacing(0.15f);
        actHead.addView(ah, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView seeAll = text("Full log ›", 13, ACCENT, false);
        seeAll.setPadding(dp(8), dp(6), 0, dp(6));
        seeAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { logSheet(); }
        });
        actHead.addView(seeAll);
        root.addView(actHead, margins(-1, 22));
        feed = new LinearLayout(this);
        feed.setOrientation(LinearLayout.VERTICAL);
        root.addView(feed);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        sv.addView(root);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Log.setListener(new Log.Listener() {
            @Override public void onLog() { main.post(new Runnable() { @Override public void run() { refresh(); } }); }
        });
        main.post(ticker);
        if (prefs.getBoolean("autoUpdate", true)) Updater.check(this, false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        Log.setListener(null);
        main.removeCallbacks(ticker);
    }

    /** Keeps "12 s ago" and the current action fresh while the screen is open. */
    private final Runnable ticker = new Runnable() {
        @Override public void run() { refresh(); main.postDelayed(this, 1000); }
    };

    // ------------------------------------------------------------------ state → views

    private void refreshUpdate() {
        String st = Updater.state;
        boolean show = st.equals("downloading") || st.equals("ready") || st.equals("installing");
        updateCard.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        String v = Updater.latest;
        if (st.equals("downloading")) {
            updateTitle.setText("Downloading Phone Pilot " + v);
            updateSub.setText(Updater.detail);
        } else if (st.equals("installing")) {
            updateTitle.setText("Installing Phone Pilot " + v);
            updateSub.setText(Updater.detail.isEmpty() ? "Phone Pilot closes for a moment and comes back updated."
                    : Updater.detail);
        } else {
            updateTitle.setText("Update to " + v + " ready");
            String d = Updater.detail;
            updateSub.setText(d.startsWith("Phone Pilot ") || d.isEmpty()
                    ? "Phone Pilot closes for a moment while it updates; your settings stay." : d);
        }
        updatePill.setVisibility(st.equals("ready") ? View.VISIBLE : View.GONE);
    }

    private void refresh() {
        refreshUpdate();
        PilotService s = PilotService.get();
        boolean relay = s != null && s.relay.isRunning();
        boolean bridge = s != null && s.remote.isRunning();
        boolean agent = s != null && s.agent.isRunning();
        boolean paused = s != null && s.panel.paused();
        String current = s == null ? "" : s.panel.current();
        List<StatusPanel.Entry> recent = s == null ? Collections.<StatusPanel.Entry>emptyList() : s.panel.recent(5);

        String status, title, sub, action = "";
        int dot;
        if (s == null) {
            dot = WARN; status = "Setup needed";
            title = "Turn on Phone Pilot";
            sub = "Allow it in Accessibility settings so Claude can see and tap the screen.";
            action = "Open settings";
        } else if (paused) {
            dot = WARN; status = "Paused from the status strip";
            title = "Paused";
            sub = "Claude's commands wait until you resume.";
            action = "▶  Resume";
        } else if (agent) {
            dot = Color.WHITE; status = "Running a task with your API key";
            title = current.isEmpty() ? "Thinking…" : current;
            sub = prefs.getString("task", "");
            action = "■  Stop";
        } else if (relay || bridge) {
            dot = Color.WHITE;
            status = "Live · " + (relay && bridge ? "Claude app and computer" : relay ? "Claude app" : "computer") + " link on";
            if (!current.isEmpty()) {
                title = "Working";
                sub = "▶ " + current;
            } else {
                title = "Ready for commands";
                sub = recent.isEmpty() ? "Waiting for Claude's first command."
                        : "Last: " + recent.get(0).title + " · " + ago(recent.get(0).at);
            }
        } else {
            dot = Color.argb(150, 255, 255, 255); status = "Off";
            title = "Not connected";
            sub = "Turn on a way for Claude to connect below. Tap ⓘ on a tile for its settings.";
        }
        heroDot.setBackground(round(dot, dp(5)));
        heroStatus.setText(status);
        heroTitle.setText(title);
        heroSub.setText(sub);
        heroSub.setVisibility(sub.isEmpty() ? View.GONE : View.VISIBLE);
        heroAction.setText(action);
        heroAction.setVisibility(action.isEmpty() ? View.GONE : View.VISIBLE);

        relayTile.set(relay);
        bridgeTile.set(bridge);
        agentTile.set(agent);

        codeValue.setText(shortCode());
        bridgeCard.setVisibility(bridge ? View.VISIBLE : View.GONE);
        String allowed = AllowedApps.summary(this);
        allowedValue.setText(allowed.startsWith("none") ? "Allowed apps: " + allowed : allowed);
        if (bridge) bridgeValue.setText(bridgeUrl());

        feed.removeAllViews();
        if (recent.isEmpty()) {
            TextView none = text("Nothing yet. What Claude does on this phone shows up here.", 13, MUTED, false);
            none.setSingleLine(false);
            none.setPadding(0, dp(8), 0, 0);
            feed.addView(none);
        }
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.getDefault());
        for (StatusPanel.Entry e : recent) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(9), 0, dp(9));
            row.addView(text(hm.format(new Date(e.at)), 13, MUTED, false), new LinearLayout.LayoutParams(dp(50), -2));
            TextView t = text(e.title, 14, e.ok ? TEXT : Color.rgb(252, 129, 129), false);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            if (!e.ok) row.addView(text("failed", 12, Color.rgb(252, 129, 129), false));
            feed.addView(row);
            View line = new View(this);
            line.setBackgroundColor(Color.rgb(30, 27, 48));
            feed.addView(line, new LinearLayout.LayoutParams(-1, 1));
        }
    }

    private void heroTapped() {
        PilotService s = PilotService.get();
        if (s == null) { openAccessibility(); return; }
        if (s.panel.paused()) { s.panel.setPaused(false); refresh(); return; }
        if (s.agent.isRunning()) { s.agent.stop(); refresh(); }
    }

    private static String ago(long at) {
        long s = Math.max(0, (System.currentTimeMillis() - at) / 1000);
        if (s < 60) return s + " s ago";
        if (s < 3600) return (s / 60) + " min ago";
        return (s / 3600) + " h ago";
    }

    // ------------------------------------------------------------------ sheets

    private void relaySheet() {
        final PilotService s = PilotService.get();
        final boolean on = s != null && s.relay.isRunning();
        LinearLayout box = sheet("💬  Claude app",
                "Claude in the Claude app sends commands through the Phone Pilot relay. Everything is encrypted "
                + "with the pairing code, so nobody else can read or send them. No account or API key needed.");
        final EditText server = field(box, "Relay server", prefs.getString("relayServer", RelayClient.DEFAULT_SERVER),
                "Leave as it is, or your own relay (relay-worker/ in the project)",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final EditText token = field(box, "Access token (only for an ntfy server)", prefs.getString("relayToken", ""),
                "Leave empty for the Phone Pilot relay",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final Runnable keep = new Runnable() { @Override public void run() {
            prefs.edit().putString("relayServer", server.getText().toString().trim())
                    .putString("relayToken", token.getText().toString().trim()).apply();
        } };
        LinearLayout row = new LinearLayout(this);
        row.addView(button("Copy pairing code", false, new Runnable() { @Override public void run() {
            keep.run();
            copy("Phone Pilot pairing", pairingText());
            toast("Copied. Paste it into your Claude chat.");
        } }), new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.leftMargin = dp(10);
        row.addView(button("New code", false, new Runnable() { @Override public void run() {
            PilotService sv = PilotService.get();
            if (sv != null) sv.relay.stop();
            prefs.edit().putString("pairing", RelayClient.newPairingCode()).apply();
            toast("New pairing code. The old one no longer works.");
            dismissSheet();
            refresh();
        } }), nl);
        box.addView(row, margins(-1, 16));
        note(box, "A new code disconnects any chat using the old one.");
        box.addView(button(on ? "Stop relay mode" : "Start relay mode", true, new Runnable() { @Override public void run() {
            keep.run();
            dismissSheet();
            toggleRelay();
        } }), margins(-1, 16));
        showSheet(box, keep);
    }

    private void bridgeSheet() {
        PilotService s = PilotService.get();
        boolean on = s != null && s.remote.isRunning();
        LinearLayout box = sheet("💻  Computer",
                "Starts a small server on this phone so phonectl.py or phone_app_mcp.py on a computer can "
                + "drive it, on the same Wi-Fi or through a tunnel. Only turn it on while you use it.");
        if (on) {
            TextView v = text(bridgeText(), 13, TEXT, false);
            v.setSingleLine(false);
            v.setTypeface(Typeface.MONOSPACE);
            v.setTextIsSelectable(true);
            v.setBackground(round(FIELD, dp(12)));
            v.setPadding(dp(12), dp(10), dp(12), dp(10));
            box.addView(v, margins(-1, 14));
            box.addView(button("Copy address and token", false, new Runnable() { @Override public void run() {
                copy("Phone Pilot bridge", bridgeText());
                toast("Copied PHONE_URL and PHONE_TOKEN.");
            } }), margins(-1, 10));
        }
        box.addView(button(on ? "Stop the bridge" : "Start the bridge", true, new Runnable() { @Override public void run() {
            dismissSheet();
            toggleBridge();
        } }), margins(-1, 16));
        showSheet(box, null);
    }

    private void agentSheet() {
        final PilotService s = PilotService.get();
        final boolean running = s != null && s.agent.isRunning();
        LinearLayout box = sheet("🔑  API key",
                "Claude runs a task right here on the phone, using your own Anthropic API key "
                + "(console.anthropic.com).");
        final EditText key = field(box, "Anthropic API key", prefs.getString("apiKey", ""), "sk-ant-…",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText task = field(box, "Task", prefs.getString("task",
                "Open the Settings app, find the Display settings and tell me whether dark theme is on."),
                "What should Claude do?", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        task.setSingleLine(false);
        task.setMinLines(3);
        LinearLayout row = new LinearLayout(this);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        final EditText model = field(left, "Model", prefs.getString("model", AgentRunner.DEFAULT_MODEL), "", InputType.TYPE_CLASS_TEXT);
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        final EditText steps = field(right, "Max steps", prefs.getString("maxSteps", "40"), "40", InputType.TYPE_CLASS_NUMBER);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 2f));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -2, 1f);
        rl.leftMargin = dp(10);
        row.addView(right, rl);
        box.addView(row);
        final Runnable keep = new Runnable() { @Override public void run() {
            prefs.edit().putString("apiKey", key.getText().toString().trim())
                    .putString("task", task.getText().toString())
                    .putString("model", model.getText().toString().trim())
                    .putString("maxSteps", steps.getText().toString().trim()).apply();
        } };
        if (!lastReport.isEmpty()) {
            TextView r = text("Last result: " + lastReport, 13, MUTED, false);
            r.setSingleLine(false);
            r.setTextIsSelectable(true);
            box.addView(r, margins(-1, 12));
        }
        box.addView(button(running ? "Stop the task" : "Run", true, new Runnable() { @Override public void run() {
            keep.run();
            dismissSheet();
            toggleRun();
        } }), margins(-1, 16));
        showSheet(box, keep);
    }

    private void aboutSheet() {
        PilotService s = PilotService.get();
        String version = "";
        try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        LinearLayout box = sheet("Phone Pilot " + version,
                "Lets Claude see and control this phone. Turn on a tile to choose how Claude connects; "
                + "tap ⓘ on a tile for its settings. While Claude works, the strip at the top shows what it "
                + "is doing: tap it for the last steps, what's next, Pause and Stop.");
        statusRow(box, "Accessibility", s != null ? "On ✓" : "Off", s != null, s != null ? null : new Runnable() {
            @Override public void run() { openAccessibility(); }
        });
        boolean notif = notificationsAllowed();
        statusRow(box, "Notifications (for \"Claude needs you\")", notif ? "Allowed ✓" : "Off", notif, notif ? null : new Runnable() {
            @Override public void run() {
                startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            }
        });
        String us = Updater.state;
        String uv = us.equals("current") ? "Up to date" : us.equals("checking") ? "Checking…"
                : us.equals("downloading") ? "Downloading " + Updater.latest : us.equals("ready") ? Updater.latest + " ready"
                : us.equals("installing") ? "Installing…" : us.equals("error") ? "Couldn't check" : "Not checked yet";
        statusRow(box, "Updates (from GitHub releases)", uv, !us.equals("error"), null);
        if (us.equals("error")) note(box, Updater.detail);
        final boolean auto = prefs.getBoolean("autoUpdate", true);
        statusRow(box, "Check for updates when the app opens", auto ? "On" : "Off", auto, "Turn " + (auto ? "off" : "on"),
                new Runnable() { @Override public void run() {
                    prefs.edit().putBoolean("autoUpdate", !auto).apply();
                    dismissSheet();
                    aboutSheet();
                } });
        box.addView(button("Check for updates now", false, new Runnable() { @Override public void run() {
            Updater.check(MainActivity.this, true);
            toast("Checking GitHub for a newer Phone Pilot…");
            dismissSheet();
        } }), margins(-1, 14));
        box.addView(button("Full activity log", false, new Runnable() { @Override public void run() {
            dismissSheet();
            logSheet();
        } }), margins(-1, 10));
        box.addView(button("Done", true, new Runnable() { @Override public void run() { dismissSheet(); } }), margins(-1, 10));
        showSheet(box, null);
    }

    /** One launchable app in the Allowed apps picker. */
    private static final class AppRow {
        final String pkg, label;
        android.graphics.drawable.Drawable icon;
        AppRow(String pkg, String label) { this.pkg = pkg; this.label = label; }
    }

    /**
     * Allowed apps picker: every launchable app with its icon and a checkbox, sorted by name, with a search
     * box. Every app starts blocked; each tick is saved at once. Only this screen (and the Allow card)
     * changes the list: no tool can.
     */
    private void allowedSheet() {
        LinearLayout box = sheet("Allowed apps",
                "Every app starts blocked. Switch on the apps Claude may read and control through Phone Pilot; "
                + "everything else is refused. Phone Pilot itself, the home screen (reading only), install and "
                + "permission dialogs always work.");
        final java.util.Set<String> chosen = AllowedApps.get(this);
        final TextView count = text("", 13, ACCENT, true);
        count.setPadding(0, dp(10), 0, 0);
        box.addView(count);
        final Runnable showCount = new Runnable() { @Override public void run() {
            count.setText(chosen.isEmpty() ? "No app allowed yet" : chosen.size() + (chosen.size() == 1 ? " app allowed" : " apps allowed"));
        } };
        showCount.run();
        final EditText search = field(box, "Search", "", "App name or package", InputType.TYPE_CLASS_TEXT);

        final List<AppRow> all = new java.util.ArrayList<>();
        final List<AppRow> shown = new java.util.ArrayList<>();
        final android.widget.BaseAdapter adapter = new android.widget.BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) {
                if (v == null) {
                    LinearLayout r = new LinearLayout(MainActivity.this);
                    r.setGravity(Gravity.CENTER_VERTICAL);
                    r.setPadding(dp(8), dp(8), dp(4), dp(8));
                    android.widget.ImageView icon = new android.widget.ImageView(MainActivity.this);
                    r.addView(icon, new LinearLayout.LayoutParams(dp(36), dp(36)));
                    LinearLayout t = new LinearLayout(MainActivity.this);
                    t.setOrientation(LinearLayout.VERTICAL);
                    t.setPadding(dp(12), 0, dp(8), 0);
                    t.addView(text("", 15, TEXT, false));
                    t.addView(text("", 11, MUTED, false));
                    r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
                    android.widget.CheckBox cb = new android.widget.CheckBox(MainActivity.this);
                    cb.setClickable(false);
                    cb.setFocusable(false);
                    r.addView(cb);
                    v = r;
                }
                AppRow a = shown.get(i);
                LinearLayout r = (LinearLayout) v;
                if (a.icon == null) {
                    try { a.icon = getPackageManager().getApplicationIcon(a.pkg); }
                    catch (Exception e) { a.icon = new ColorDrawable(Color.TRANSPARENT); }
                }
                ((android.widget.ImageView) r.getChildAt(0)).setImageDrawable(a.icon);
                LinearLayout t = (LinearLayout) r.getChildAt(1);
                ((TextView) t.getChildAt(0)).setText(a.label);
                ((TextView) t.getChildAt(1)).setText(a.pkg);
                android.widget.CheckBox cb = (android.widget.CheckBox) r.getChildAt(2);
                cb.setChecked(chosen.contains(a.pkg));
                r.setContentDescription(a.label + (chosen.contains(a.pkg) ? ", allowed" : ", blocked"));
                return v;
            }
        };
        final Runnable filter = new Runnable() { @Override public void run() {
            String f = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            shown.clear();
            for (AppRow a : all)
                if (f.isEmpty() || a.label.toLowerCase(Locale.ROOT).contains(f) || a.pkg.toLowerCase(Locale.ROOT).contains(f)) shown.add(a);
            adapter.notifyDataSetChanged();
        } };
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) { filter.run(); }
        });

        final android.widget.ListView list = new android.widget.ListView(this);
        list.setAdapter(adapter);
        list.setDivider(new ColorDrawable(BORDER));
        list.setDividerHeight(1);
        list.setNestedScrollingEnabled(true);
        list.setBackground(round(FIELD, dp(12)));
        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override public void onItemClick(android.widget.AdapterView<?> p, View v, int i, long id) {
                AppRow a = shown.get(i);
                if (!chosen.remove(a.pkg)) chosen.add(a.pkg);
                AllowedApps.set(MainActivity.this, chosen);
                showCount.run();
                adapter.notifyDataSetChanged();
                refresh();
            }
        });
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, (int) (getResources().getDisplayMetrics().heightPixels * 0.5));
        ll.topMargin = dp(12);
        box.addView(list, ll);
        box.addView(button("Done", true, new Runnable() { @Override public void run() { dismissSheet(); } }), margins(-1, 14));
        showSheet(box, null);

        // Labels load off the main thread (a few hundred apps can take a moment).
        new Thread(new Runnable() { @Override public void run() {
            PackageManager pm = getPackageManager();
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            final List<AppRow> rows = new java.util.ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
                CharSequence l = ri.activityInfo.applicationInfo.loadLabel(pm);
                rows.add(new AppRow(pkg, l == null ? pkg : l.toString()));
            }
            Collections.sort(rows, new java.util.Comparator<AppRow>() {
                @Override public int compare(AppRow a, AppRow b) { return a.label.compareToIgnoreCase(b.label); }
            });
            main.post(new Runnable() { @Override public void run() {
                all.clear();
                all.addAll(rows);
                filter.run();
            } });
        } }, "allowed-apps").start();
    }

    private void logSheet() {
        LinearLayout box = sheet("Activity log", "Everything Phone Pilot did, newest at the bottom.");
        ScrollView sv = new ScrollView(this);
        final TextView log = text(Log.text().isEmpty() ? "(empty)" : Log.text(), 11, TEXT, false);
        log.setSingleLine(false);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextIsSelectable(true);
        sv.addView(log);
        sv.setBackground(round(FIELD, dp(12)));
        sv.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, (int) (getResources().getDisplayMetrics().heightPixels * 0.5));
        lp.topMargin = dp(12);
        box.addView(sv, lp);
        sv.post(new Runnable() { @Override public void run() { ((ScrollView) log.getParent()).fullScroll(View.FOCUS_DOWN); } });
        LinearLayout row = new LinearLayout(this);
        row.addView(button("Copy", false, new Runnable() { @Override public void run() {
            copy("Phone Pilot log", Log.text());
            toast("Log copied.");
        } }), new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1f);
        cl.leftMargin = dp(10);
        row.addView(button("Clear", false, new Runnable() { @Override public void run() {
            Log.clear();
            PilotService sv2 = PilotService.get();
            if (sv2 != null) sv2.panel.clearRecent();
            dismissSheet();
            refresh();
        } }), cl);
        box.addView(row, margins(-1, 12));
        showSheet(box, null);
    }

    private void resultSheet(String result) {
        LinearLayout box = sheet("Task finished", "");
        TextView r = text(result, 15, TEXT, false);
        r.setSingleLine(false);
        r.setTextIsSelectable(true);
        box.addView(r, margins(-1, 8));
        box.addView(button("Done", true, new Runnable() { @Override public void run() { dismissSheet(); } }), margins(-1, 18));
        showSheet(box, null);
    }

    /** A bottom sheet's content box with a grab handle, title and description. */
    private LinearLayout sheet(String title, String desc) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(12), dp(22), dp(24));
        View grab = new View(this);
        grab.setBackground(round(Color.rgb(58, 52, 86), dp(2)));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(dp(40), dp(4));
        gl.gravity = Gravity.CENTER_HORIZONTAL;
        gl.bottomMargin = dp(16);
        box.addView(grab, gl);
        box.addView(text(title, 19, TEXT, true));
        if (!desc.isEmpty()) {
            TextView d = text(desc, 13, MUTED, false);
            d.setSingleLine(false);
            d.setLineSpacing(0, 1.15f);
            d.setPadding(0, dp(6), 0, dp(4));
            box.addView(d);
        }
        return box;
    }

    private void showSheet(LinearLayout box, final Runnable onClose) {
        dismissSheet();
        ScrollView sv = new ScrollView(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SURFACE);
        bg.setCornerRadii(new float[]{dp(26), dp(26), dp(26), dp(26), 0, 0, 0, 0});
        sv.setBackground(bg);
        sv.addView(box);
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(sv);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setDimAmount(0.6f);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override public void onDismiss(android.content.DialogInterface di) {
                if (onClose != null) onClose.run();
                if (openSheet == d) openSheet = null;
                refresh();
            }
        });
        openSheet = d;
        d.show();
    }

    private void dismissSheet() {
        if (openSheet != null) { Dialog d = openSheet; openSheet = null; d.dismiss(); }
    }

    private void statusRow(LinearLayout box, String label, String value, boolean ok, final Runnable fix) {
        statusRow(box, label, value, ok, "Turn on", fix);
    }

    private void statusRow(LinearLayout box, String label, String value, boolean ok, String fixLabel, final Runnable fix) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(12), 0, dp(12));
        TextView l = text(label, 14, Color.rgb(190, 185, 210), false);
        l.setSingleLine(false);
        r.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        if (fix == null) {
            r.addView(text(value, 14, ok ? Color.rgb(134, 239, 172) : WARN, false));
        } else {
            r.addView(pill(fixLabel, fix));
        }
        box.addView(r);
        View line = new View(this);
        line.setBackgroundColor(BORDER);
        box.addView(line, new LinearLayout.LayoutParams(-1, 1));
    }

    private void note(LinearLayout box, String t) {
        TextView n = text(t, 12, MUTED, false);
        n.setSingleLine(false);
        n.setPadding(0, dp(6), 0, 0);
        box.addView(n);
    }

    // ------------------------------------------------------------------ actions

    private String pairingText() {
        String sv = prefs.getString("relayServer", RelayClient.DEFAULT_SERVER).trim();
        String t = prefs.getString("relayToken", "").trim();
        if (RelayClient.isCf(sv)) return "phonepilot:" + (sv.startsWith("cf:") ? "" : "cf:") + sv.replaceAll("/+$", "")
                + "#" + prefs.getString("pairing", "");      // Cloudflare relay: no access token
        return "phonepilot:" + sv + (t.isEmpty() ? "" : "?auth=" + t) + "#" + prefs.getString("pairing", "");
    }

    /** The pairing code shortened for display, e.g. 3F9A·C21E…77B0. The Copy button copies all of it. */
    private String shortCode() {
        String c = prefs.getString("pairing", "").toUpperCase(Locale.ROOT);
        if (c.length() < 12) return c;
        return c.substring(0, 4) + "·" + c.substring(4, 8) + "…" + c.substring(c.length() - 4);
    }

    private String bridgeUrl() { return "http://" + ipAddress() + ":" + RemoteServer.PORT; }

    private String bridgeText() {
        return "PHONE_URL=" + bridgeUrl() + "\nPHONE_TOKEN=" + prefs.getString("token", "");
    }

    /**
     * Relay mode keeps a connection open while other apps are in front. With battery optimisation on, Android cuts it
     * ("Software caused connection abort"), so ask once to be left out of it. The system shows its own Allow / Deny dialog.
     */
    private void sharePairing() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, "Phone Pilot pairing code (relay mode is on):\n" + pairingText());
        startActivity(Intent.createChooser(send, "Send the pairing code to Claude"));
    }

    private void askBatteryExemption() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm.isIgnoringBatteryOptimizations(getPackageName())) return;
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            toast("Set Phone Pilot's Battery to Unrestricted in App info, so the relay keeps working in the background.");
        }
    }

    private void toggleRelay() {
        PilotService s = PilotService.get();
        if (s == null) { needService(); return; }
        if (s.relay.isRunning()) {
            s.relay.stop();
        } else {
            try {
                s.relay.start(prefs.getString("relayServer", RelayClient.DEFAULT_SERVER).trim(), prefs.getString("pairing", ""),
                        prefs.getString("relayToken", "").trim());
                toast("Relay on. Copy the pairing code into your Claude chat.");
            } catch (Exception e) { toast("Could not start: " + e.getMessage()); }
            askBatteryExemption();
        }
        refresh();
    }

    private void toggleRun() {
        PilotService s = PilotService.get();
        if (s == null) { needService(); return; }
        if (s.agent.isRunning()) { s.agent.stop(); refresh(); return; }
        String key = prefs.getString("apiKey", "").trim();
        if (key.isEmpty()) { toast("Enter your Anthropic API key."); agentSheet(); return; }
        String task = prefs.getString("task", "").trim();
        if (task.isEmpty()) { toast("Write a task first."); agentSheet(); return; }
        int steps;
        try { steps = Integer.parseInt(prefs.getString("maxSteps", "40").trim()); } catch (Exception e) { steps = 40; }
        lastReport = "";
        s.agent.start(key, prefs.getString("model", AgentRunner.DEFAULT_MODEL).trim(), task, steps,
                new AgentRunner.Listener() {
                    @Override public void onFinished(final String r) {
                        main.post(new Runnable() { @Override public void run() {
                            lastReport = r;
                            refresh();
                            if (!isFinishing()) resultSheet(r);
                        } });
                        // Bring the app back so the result is visible.
                        Intent back = new Intent(MainActivity.this, MainActivity.class);
                        back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                        PilotService svc = PilotService.get();
                        if (svc != null) svc.startActivity(back);
                    }
                });
        toast("Running. Switch to any app; the strip at the top shows progress.");
        refresh();
    }

    private void toggleBridge() {
        PilotService s = PilotService.get();
        if (s == null) { needService(); return; }
        if (s.remote.isRunning()) {
            s.remote.stop();
        } else {
            try { s.remote.start(prefs.getString("token", "")); }
            catch (Exception e) { toast("Could not start: " + e.getMessage()); }
        }
        refresh();
    }

    private void needService() {
        toast("Turn on Phone Pilot in Accessibility settings first.");
        openAccessibility();
    }

    private void openAccessibility() {
        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        Toast.makeText(this, "Installed apps → Phone Pilot → turn on", Toast.LENGTH_LONG).show();
    }

    private boolean notificationsAllowed() {
        if (android.os.Build.VERSION.SDK_INT < 33) return true;
        return checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED;
    }

    private void copy(String label, String value) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText(label, value));
    }

    // ------------------------------------------------------------------ view helpers

    /** A connection tile: icon, name, a switch, and an ⓘ for its settings. */
    private final class Tile {
        final FrameLayout root = new FrameLayout(MainActivity.this);
        final LinearLayout body = new LinearLayout(MainActivity.this);
        final FrameLayout track = new FrameLayout(MainActivity.this);
        final View knob = new View(MainActivity.this);
        final TextView info = infoIcon(18);

        Tile(String icon, String name) {
            body.setOrientation(LinearLayout.VERTICAL);
            body.setGravity(Gravity.CENTER_HORIZONTAL);
            body.setPadding(dp(8), dp(16), dp(8), dp(14));
            TextView ic = text(icon, 24, TEXT, false);
            ic.setGravity(Gravity.CENTER);
            body.addView(ic);
            TextView nm = text(name, 13, TEXT, false);
            nm.setGravity(Gravity.CENTER);
            nm.setPadding(0, dp(6), 0, dp(8));
            body.addView(nm);
            track.addView(knob, new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER_VERTICAL | Gravity.START));
            body.addView(track, new LinearLayout.LayoutParams(dp(36), dp(20)));
            root.addView(body, new FrameLayout.LayoutParams(-1, -2));
            FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.TOP | Gravity.END);
            info.setPadding(dp(6), dp(6), dp(6), dp(6));
            root.addView(info, il);
            set(false);
        }

        void onToggle(final Runnable r) {
            body.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.run(); } });
        }

        void onInfo(final Runnable r) {
            info.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.run(); } });
        }

        void set(boolean on) {
            GradientDrawable bg = round(on ? ACCENT_BG : SURFACE, dp(18));
            bg.setStroke(dp(on ? 2 : 1), on ? ACCENT : BORDER);
            root.setBackground(bg);
            track.setBackground(round(on ? ACCENT : Color.rgb(48, 43, 70), dp(10)));
            knob.setBackground(round(on ? ON_ACCENT : Color.rgb(125, 120, 150), dp(7)));
            FrameLayout.LayoutParams kl = (FrameLayout.LayoutParams) knob.getLayoutParams();
            kl.gravity = Gravity.CENTER_VERTICAL | (on ? Gravity.END : Gravity.START);
            kl.leftMargin = dp(3);
            kl.rightMargin = dp(3);
            knob.setLayoutParams(kl);
        }
    }

    /** An "i" in a circle. */
    private TextView infoIcon(int sizeDp) {
        TextView v = new TextView(this);
        v.setText("i");
        v.setGravity(Gravity.CENTER);
        v.setTextColor(MUTED);
        v.setTextSize(sizeDp * 0.45f);
        v.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC));
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setStroke(dp(1.5f), MUTED);
        v.setBackground(new android.graphics.drawable.InsetDrawable(g, 0));
        v.setContentDescription("Info");
        return v;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(16), dp(14), dp(14), dp(14));
        GradientDrawable bg = round(SURFACE, dp(18));
        bg.setStroke(1, BORDER);
        c.setBackground(bg);
        return c;
    }

    private TextView pill(String t, final Runnable r) {
        TextView b = text(t, 14, ON_ACCENT, true);
        b.setBackground(round(ACCENT, dp(12)));
        b.setPadding(dp(16), dp(9), dp(16), dp(9));
        b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.run(); } });
        return b;
    }

    private TextView button(String t, boolean primary, final Runnable r) {
        TextView b = text(t, 15, primary ? ON_ACCENT : TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(round(primary ? ACCENT : Color.rgb(42, 37, 66), dp(14)));
        b.setPadding(dp(12), dp(13), dp(12), dp(13));
        b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.run(); } });
        return b;
    }

    private EditText field(LinearLayout box, String label, String value, String hint, int inputType) {
        TextView l = text(label, 12, MUTED, false);
        l.setPadding(dp(2), dp(14), 0, dp(6));
        box.addView(l);
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setHintTextColor(Color.rgb(90, 85, 115));
        e.setTextColor(TEXT);
        e.setTextSize(15);
        e.setInputType(inputType);
        if ((inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0) e.setSingleLine(true);
        GradientDrawable bg = round(FIELD, dp(12));
        bg.setStroke(1, BORDER);
        e.setBackground(bg);
        e.setPadding(dp(12), dp(11), dp(12), dp(11));
        box.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    private TextView text(String t, float sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    private GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    private LinearLayout.LayoutParams margins(int width, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, -2);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private static String newToken() {
        byte[] b = new byte[18];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private static String ipAddress() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()
                            && (ni.getName().startsWith("wlan") || a.isSiteLocalAddress())) {
                        return a.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) { }
        return "<phone-ip>";
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }
}
