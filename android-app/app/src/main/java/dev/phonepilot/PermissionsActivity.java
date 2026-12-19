package dev.phonepilot;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Phone Pilot > Permissions: Apps, Actions, Installing apps, Allowed websites, and what is always blocked.
 * Edits are a draft; Save lists the changes, and Confirm asks for the fingerprint, face or screen lock
 * (BiometricPrompt, BIOMETRIC_STRONG | DEVICE_CREDENTIAL). Settings are saved only when that succeeds.
 * Opened with EXTRA_ALLOW (the "Let Claude control ...?" card's Allow) it turns that app on in the draft and asks
 * to confirm at once. Claude can never read or act on this screen (Perms: Phone Pilot itself is never enabled), and
 * every command is refused while a change is being confirmed (Perms.setConfirming). The window is FLAG_SECURE.
 */
public class PermissionsActivity extends Activity {

    static final String EXTRA_ALLOW = "allow";

    private static final int BG = Color.rgb(13, 11, 22), SURFACE = Color.rgb(23, 20, 40),
            BORDER = Color.rgb(42, 37, 66), TEXT = Color.rgb(236, 233, 245), MUTED = Color.rgb(139, 134, 163),
            ACCENT = Color.rgb(167, 139, 250), ON_ACCENT = Color.rgb(30, 20, 64), FIELD = Color.rgb(15, 13, 27),
            WARN = Color.rgb(251, 191, 36);

    private Perms.Settings saved, draft;
    private final List<AppRow> all = new ArrayList<>(), shown = new ArrayList<>();
    private BaseAdapter adapter;
    private EditText search;
    private TextView appsCount, saveBtn;
    private LinearLayout siteList;
    private final List<Switch> actionSwitches = new ArrayList<>();
    private Switch installSwitch, sysUiSwitch, homeSwitch;
    private String pendingAllow;            // from the Allow card: confirm as soon as the app list is loaded
    private boolean authenticating;

    private static final class AppRow {
        final String pkg, label;
        Drawable icon;
        AppRow(String pkg, String label) { this.pkg = pkg; this.label = label; }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Not in screenshots or the recents thumbnail; Claude can't read this screen anyway (Perms).
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        saved = Perms.load(this);
        draft = saved.copy();
        pendingAllow = getIntent().getStringExtra(EXTRA_ALLOW);
        build();
        loadApps();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        String p = i.getStringExtra(EXTRA_ALLOW);
        if (p != null) { pendingAllow = p; if (!all.isEmpty()) allowFromCard(); }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Perms.setConfirming(false);
    }

    // ------------------------------------------------------------------ layout

    private void build() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(BG);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), dp(10), dp(18), dp(6));
        TextView back = text("‹", 30, TEXT, false);
        back.setPadding(dp(10), 0, dp(14), dp(4));
        back.setContentDescription("Back");
        back.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { onBackPressed(); } });
        header.addView(back);
        header.addView(text("Permissions", 24, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        outer.addView(header);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(4), dp(18), dp(24));
        note(root, "What the agent may do on this phone through Phone Pilot. Changes are saved only after you confirm "
                + "with your fingerprint, face or screen lock.");

        // ---- 1. Apps
        section(root, "Apps");
        note(root, "Every app is off until you turn it on. The agent can only read and act in apps that are on. "
                + "Phone Pilot itself and Android's Settings can never be controlled, so they are not listed.");
        appsCount = text("", 13, ACCENT, true);
        appsCount.setPadding(0, dp(8), 0, 0);
        root.addView(appsCount);
        search = field(root, "", "Search apps");
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(Editable e) { filter(); }
        });
        adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) { return appRow(i, v); }
        };
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setDivider(new ColorDrawable(BORDER));
        list.setDividerHeight(1);
        list.setNestedScrollingEnabled(true);
        list.setBackground(round(FIELD, dp(12)));
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int i, long id) {
                AppRow a = shown.get(i);
                if (!draft.apps.remove(a.pkg)) draft.apps.add(a.pkg);
                changed();
            }
        });
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, (int) (getResources().getDisplayMetrics().heightPixels * 0.5));
        ll.topMargin = dp(10);
        root.addView(list, ll);

        // ---- 2. Actions
        section(root, "Actions");
        note(root, "What the agent may do in the apps that are on. All are on until you turn one off.");
        for (final String[] a : Perms.ACTIONS) {
            final Switch sw = switchRow(root, a[1], a[2]);
            sw.setChecked(!draft.actionsOff.contains(a[0]));
            sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(android.widget.CompoundButton c, boolean on) {
                    if (on) draft.actionsOff.remove(a[0]); else draft.actionsOff.add(a[0]);
                    changed();
                }
            });
            actionSwitches.add(sw);
        }

        // ---- 3. Installing apps
        section(root, "Installing apps");
        installSwitch = switchRow(root, "Let the agent install apps",
                "install_apk, and Android's install and permission dialogs. Off: both are blocked.");
        installSwitch.setChecked(draft.install);
        installSwitch.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton c, boolean on) { draft.install = on; changed(); }
        });

        // ---- Notifications and quick settings (system interface)
        section(root, "Notifications and quick settings");
        sysUiSwitch = switchRow(root, "Notifications and quick settings",
                "Lets the agent open the notification shade and read notifications (including one-time codes), use "
                + "quick-settings tiles such as Wi-Fi, Bluetooth, mobile data and airplane mode (turning on airplane mode "
                + "cuts the agent off), and the lock screen and power menu. Leave off unless you are testing notifications.");
        sysUiSwitch.setChecked(draft.systemUi);
        sysUiSwitch.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton c, boolean on) { draft.systemUi = on; changed(); }
        });

        // ---- Home screen
        section(root, "Home screen");
        homeSwitch = switchRow(root, "Home screen: let the agent rearrange icons",
                "Lets the agent drag, swipe and scroll on the phone's home screen, for example to move icons. Taps and "
                + "long presses on the home screen stay blocked, and drops near the top of the screen are refused. "
                + "Rearranging changes your real layout: use a test phone or a spare page. Off: the home screen can only "
                + "be read.");
        homeSwitch.setChecked(draft.home);
        homeSwitch.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton c, boolean on) { draft.home = on; changed(); }
        });

        // ---- 4. Allowed websites
        section(root, "Allowed websites");
        note(root, "The agent may only open these. None until you add one. A domain (example.com) also covers its "
                + "subdomains; a link (https://example.com/app/) covers the pages under it. Checked when the agent opens a "
                + "link, and in browsers from the address bar. Not checked: web pages inside other apps (they count as "
                + "that app), and a page a link or redirect leads to, until the agent's next command.");
        siteList = new LinearLayout(this);
        siteList.setOrientation(LinearLayout.VERTICAL);
        root.addView(siteList, margins(-1, 6));
        LinearLayout addRow = new LinearLayout(this);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText site = new EditText(this);
        styleField(site, "example.com or https://example.com/app/");
        site.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addRow.addView(site, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView add = pill("Add", new Runnable() { @Override public void run() {
            String s = Perms.normalizeSite(site.getText().toString());
            if (s == null) { toast("Enter a domain like example.com, or a link like https://example.com/app/"); return; }
            draft.sites.add(s);
            site.setText("");
            changed();
        } });
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, -2);
        al.leftMargin = dp(10);
        addRow.addView(add, al);
        root.addView(addRow, margins(-1, 10));

        // ---- 5. Always blocked (built in; matches what the code does)
        section(root, "Always blocked");
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(10), dp(16), dp(14));
        GradientDrawable cb = round(SURFACE, dp(16));
        cb.setStroke(1, BORDER);
        card.setBackground(cb);
        String[] rules = {
                "Phone Pilot never types into password or PIN fields, whoever asks.",
                "Password fields are never read out: screen reads show •••• and get_text refuses them.",
                "The agent can't read or control Phone Pilot's own screens, including this one.",
                "The agent can't open, read or control Android's Settings (including app info and accessibility settings).",
                "The agent can never uninstall apps: uninstall confirmations and Uninstall buttons are refused.",
                "These settings change only here, after your fingerprint, face or screen lock. No command can change them.",
                "Nothing is read or done while you are confirming a change here.",
                "When an app is installed, Play Protect warnings are always left to you.",
                "Closing popups automatically never taps buttons that allow, pay, install, delete, send, accept or sign in.",
                "The agent can only connect while you have turned on relay mode or the bridge here; Stop on the status strip ends it.",
        };
        for (String r : rules) {
            TextView t = text("•  " + r, 13, TEXT, false);
            t.setSingleLine(false);
            t.setPadding(0, dp(5), 0, dp(5));
            card.addView(t);
        }
        root.addView(card, margins(-1, 8));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(root);
        outer.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        // ---- Save bar
        LinearLayout bar = new LinearLayout(this);
        bar.setPadding(dp(18), dp(10), dp(18), dp(14));
        bar.setBackgroundColor(SURFACE);
        saveBtn = text("Save", 16, ON_ACCENT, true);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setPadding(dp(12), dp(13), dp(12), dp(13));
        saveBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { askSave(); } });
        bar.addView(saveBtn, new LinearLayout.LayoutParams(-1, -2));
        outer.addView(bar);

        setContentView(outer);
        changed();
    }

    private View appRow(int i, View v) {
        if (v == null) {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(10), dp(8), dp(8), dp(8));
            r.addView(new ImageView(this), new LinearLayout.LayoutParams(dp(36), dp(36)));
            LinearLayout t = new LinearLayout(this);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setPadding(dp(12), 0, dp(8), 0);
            t.addView(text("", 15, TEXT, false));
            t.addView(text("", 11, MUTED, false));
            r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            Switch sw = new Switch(this);
            sw.setClickable(false);
            sw.setFocusable(false);
            r.addView(sw);
            v = r;
        }
        AppRow a = shown.get(i);
        LinearLayout r = (LinearLayout) v;
        if (a.icon == null) {
            try { a.icon = getPackageManager().getApplicationIcon(a.pkg); }
            catch (Exception e) { a.icon = new ColorDrawable(Color.TRANSPARENT); }
        }
        ((ImageView) r.getChildAt(0)).setImageDrawable(a.icon);
        LinearLayout t = (LinearLayout) r.getChildAt(1);
        ((TextView) t.getChildAt(0)).setText(a.label);
        ((TextView) t.getChildAt(1)).setText(a.pkg);
        boolean on = draft.apps.contains(a.pkg);
        ((Switch) r.getChildAt(2)).setChecked(on);
        r.setContentDescription(a.label + (on ? ", on" : ", off"));
        return v;
    }

    private void loadApps() {
        new Thread(new Runnable() { @Override public void run() {
            PackageManager pm = getPackageManager();
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            final List<AppRow> rows = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;    // Phone Pilot itself: never
                if (Perms.settingsApp(PermissionsActivity.this, pkg)) continue;  // Settings: always blocked
                CharSequence l = ri.activityInfo.applicationInfo.loadLabel(pm);
                rows.add(new AppRow(pkg, l == null ? pkg : l.toString()));
            }
            Collections.sort(rows, new Comparator<AppRow>() {
                @Override public int compare(AppRow a, AppRow b) { return a.label.compareToIgnoreCase(b.label); }
            });
            runOnUiThread(new Runnable() { @Override public void run() {
                if (isFinishing()) return;
                all.clear();
                all.addAll(rows);
                filter();
                if (pendingAllow != null) allowFromCard();
            } });
        } }, "permissions-apps").start();
    }

    private void filter() {
        String f = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (AppRow a : all)
            if (f.isEmpty() || a.label.toLowerCase(Locale.ROOT).contains(f) || a.pkg.toLowerCase(Locale.ROOT).contains(f)) shown.add(a);
        adapter.notifyDataSetChanged();
    }

    /** Refresh what depends on the draft: the app count, the website list and the Save button. */
    private void changed() {
        appsCount.setText(draft.apps.isEmpty() ? "No app is on" : draft.apps.size() + (draft.apps.size() == 1 ? " app on" : " apps on"));
        if (adapter != null) adapter.notifyDataSetChanged();
        siteList.removeAllViews();
        if (draft.sites.isEmpty()) {
            TextView none = text("No websites: the agent can't open any.", 13, MUTED, false);
            none.setPadding(0, dp(4), 0, dp(4));
            siteList.addView(none);
        }
        for (final String s : draft.sites) {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, dp(6), 0, dp(6));
            TextView t = text(s, 14, TEXT, false);
            t.setTypeface(Typeface.MONOSPACE);
            r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView rm = text("Remove", 13, ACCENT, true);
            rm.setPadding(dp(10), dp(6), 0, dp(6));
            rm.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { draft.sites.remove(s); changed(); }
            });
            r.addView(rm);
            siteList.addView(r);
        }
        boolean dirty = !draft.same(saved);
        saveBtn.setText(dirty ? "Save" : "No changes");
        saveBtn.setBackground(round(dirty ? ACCENT : BORDER, dp(14)));
        saveBtn.setTextColor(dirty ? ON_ACCENT : MUTED);
    }

    // ------------------------------------------------------------------ saving

    /** The Allow card: turn the app on in the draft and ask to confirm straight away. */
    private void allowFromCard() {
        String p = pendingAllow;
        pendingAllow = null;
        if (p == null || p.equals(getPackageName()) || Perms.playStore(p)) return;
        draft.apps.add(p);
        changed();
        askSave();
    }

    /** What changes, one line per kind, in plain words. */
    private List<String> changes() {
        List<String> out = new ArrayList<>();
        Set<String> on = new TreeSet<>(draft.apps), off = new TreeSet<>(saved.apps);
        on.removeAll(saved.apps);
        off.removeAll(draft.apps);
        if (!on.isEmpty()) out.add("Turn on: " + labels(on));
        if (!off.isEmpty()) out.add("Turn off: " + labels(off));
        List<String> aOn = new ArrayList<>(), aOff = new ArrayList<>();
        for (String[] a : Perms.ACTIONS) {
            boolean was = !saved.actionsOff.contains(a[0]), now = !draft.actionsOff.contains(a[0]);
            if (was && !now) aOff.add(a[1]);
            if (!was && now) aOn.add(a[1]);
        }
        if (!aOn.isEmpty()) out.add("Turn on: " + TextUtils.join(", ", aOn));
        if (!aOff.isEmpty()) out.add("Turn off: " + TextUtils.join(", ", aOff));
        if (draft.install != saved.install) out.add("Installing apps: " + (draft.install ? "on" : "off"));
        if (draft.systemUi != saved.systemUi) out.add("Notifications and quick settings: " + (draft.systemUi ? "on" : "off"));
        if (draft.home != saved.home) out.add("Home screen: let the agent rearrange icons: " + (draft.home ? "on" : "off"));
        for (String s : draft.sites) if (!saved.sites.contains(s)) out.add("Allow website: " + s);
        for (String s : saved.sites) if (!draft.sites.contains(s)) out.add("Remove website: " + s);
        return out;
    }

    private String labels(Set<String> pkgs) {
        List<String> l = new ArrayList<>();
        for (String p : pkgs) l.add(Perms.AllowedLabel.plain(this, p));
        Collections.sort(l, String.CASE_INSENSITIVE_ORDER);
        return TextUtils.join(", ", l);
    }

    private void askSave() {
        if (authenticating) return;
        List<String> c = changes();
        if (c.isEmpty()) { toast("Nothing to save."); return; }
        Perms.setConfirming(true);       // no command reads or acts until this is over
        new AlertDialog.Builder(this)
                .setTitle("Save these changes?")
                .setMessage(TextUtils.join("\n", c) + "\n\nYou'll confirm with your fingerprint, face or screen lock.")
                .setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { Perms.setConfirming(false); }
                })
                .setPositiveButton("Confirm", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { authenticate(); }
                })
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    @Override public void onCancel(DialogInterface d) { Perms.setConfirming(false); }
                })
                .show();
    }

    private void authenticate() {
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        int auth = BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
        BiometricManager bm = (BiometricManager) getSystemService(BIOMETRIC_SERVICE);
        if (km == null || !km.isDeviceSecure() || bm == null || bm.canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS) {
            Perms.setConfirming(false);
            new AlertDialog.Builder(this)
                    .setTitle("A screen lock is needed")
                    .setMessage("Phone Pilot's permissions can only be changed after you confirm with your fingerprint, "
                            + "face, PIN, pattern or password. Set up a screen lock in Android's settings, then try again. "
                            + "Nothing was saved.")
                    .setNegativeButton("Close", null)
                    .setPositiveButton("Open settings", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            try { startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)); } catch (Exception ignored) { }
                        }
                    })
                    .show();
            return;
        }
        authenticating = true;
        BiometricPrompt p = new BiometricPrompt.Builder(this)
                .setTitle("Confirm Phone Pilot permissions")
                .setSubtitle("Changes what the agent may do on this phone")
                .setAllowedAuthenticators(auth)
                .build();
        p.authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                authenticating = false;
                Perms.save(PermissionsActivity.this, draft);
                saved = draft.copy();
                Perms.setConfirming(false);
                changed();
                toast("Saved.");
            }

            @Override public void onAuthenticationError(int code, CharSequence msg) {
                authenticating = false;
                Perms.setConfirming(false);
                toast("Not saved: " + msg);
            }
        });
    }

    @Override
    public void onBackPressed() {
        if (draft.same(saved)) { super.onBackPressed(); return; }
        new AlertDialog.Builder(this)
                .setTitle("Discard your changes?")
                .setMessage("They haven't been saved:\n" + TextUtils.join("\n", changes()))
                .setNegativeButton("Keep editing", null)
                .setPositiveButton("Discard", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { finish(); }
                })
                .show();
    }

    // ------------------------------------------------------------------ widgets (same look as MainActivity)

    private void section(LinearLayout box, String title) {
        TextView t = text(title.toUpperCase(Locale.ROOT), 12, MUTED, true);
        t.setLetterSpacing(0.15f);
        box.addView(t, margins(-1, 24));
    }

    private void note(LinearLayout box, String s) {
        TextView n = text(s, 12, MUTED, false);
        n.setSingleLine(false);
        n.setLineSpacing(0, 1.15f);
        n.setPadding(0, dp(6), 0, 0);
        box.addView(n);
    }

    private Switch switchRow(LinearLayout box, String title, String sub) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(10), 0, dp(10));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(text(title, 15, TEXT, false));
        TextView s = text(sub, 11, MUTED, false);
        s.setSingleLine(false);
        t.addView(s);
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        final Switch sw = new Switch(this);
        r.addView(sw);
        r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { sw.toggle(); } });
        box.addView(r);
        View line = new View(this);
        line.setBackgroundColor(BORDER);
        box.addView(line, new LinearLayout.LayoutParams(-1, 1));
        return sw;
    }

    private EditText field(LinearLayout box, String value, String hint) {
        EditText e = new EditText(this);
        e.setText(value);
        styleField(e, hint);
        box.addView(e, margins(-1, 10));
        return e;
    }

    private void styleField(EditText e, String hint) {
        e.setHint(hint);
        e.setHintTextColor(Color.rgb(90, 85, 115));
        e.setTextColor(TEXT);
        e.setTextSize(15);
        e.setSingleLine(true);
        GradientDrawable bg = round(FIELD, dp(12));
        bg.setStroke(1, BORDER);
        e.setBackground(bg);
        e.setPadding(dp(12), dp(11), dp(12), dp(11));
    }

    private TextView pill(String t, final Runnable r) {
        TextView b = text(t, 14, ON_ACCENT, true);
        b.setBackground(round(ACCENT, dp(12)));
        b.setPadding(dp(16), dp(9), dp(16), dp(9));
        b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { r.run(); } });
        return b;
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

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }
}
