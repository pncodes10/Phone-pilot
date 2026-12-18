package dev.phonepilot;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Updates Phone Pilot itself from the project's GitHub releases. When the app is opened it asks GitHub which
 * release is the latest (at most every 15 minutes), downloads a newer PhonePilot.apk in the background, and the
 * home screen offers "Install". Installing replaces the app: Android closes it for a moment and keeps its
 * settings and the accessibility service. After Phone Pilot has installed itself once, Android 12+ lets later
 * updates through without its own confirmation dialog.
 */
final class Updater {

    static final String REPO = "https://github.com/pncodes10/Phone-pilot";
    private static final String ACTION = "dev.phonepilot.SELF_UPDATE_STATUS";
    private static final long MIN_GAP_MS = 15 * 60 * 1000;

    // What the home screen shows. state: idle, checking, current, downloading, ready, installing, error
    static volatile String state = "idle";
    static volatile String latest = "";
    static volatile String detail = "";
    static volatile long checkedAt;
    private static volatile File apk;

    private Updater() { }

    static String installed(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception e) { return "0"; }
    }

    /** Ask GitHub for the newest release and download it if it's newer. force: ignore the 15-minute gap. */
    static void check(Context ctx, boolean force) {
        final Context c = ctx.getApplicationContext();
        String s = state;
        if (s.equals("checking") || s.equals("downloading") || s.equals("installing")) return;
        if (s.equals("ready") && !force) return;
        long now = System.currentTimeMillis();
        if (!force && now - checkedAt < MIN_GAP_MS) return;
        checkedAt = now;
        state = "checking";
        detail = "";
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String v = latestVersion();
                    latest = v;
                    String mine = installed(c);
                    if (compare(v, mine) <= 0) {
                        state = "current";
                        detail = "Up to date (" + mine + ").";
                        return;
                    }
                    File dir = new File(c.getFilesDir(), "updates");
                    if (!dir.isDirectory()) dir.mkdirs();
                    File f = new File(dir, "PhonePilot-" + v + ".apk");
                    if (!(f.isFile() && matches(c, f, v))) {
                        state = "downloading";
                        download(String.format("%s/releases/download/v%s/PhonePilot.apk", REPO, v), f);
                        if (!matches(c, f, v)) {
                            f.delete();
                            throw new Exception("the downloaded file isn't Phone Pilot " + v);
                        }
                        Log.add("Downloaded Phone Pilot " + v + " (" + Installer.mb(f.length()) + "). Tap Install on the home screen.");
                    }
                    File[] old = dir.listFiles();
                    for (int i = 0; old != null && i < old.length; i++) if (!old[i].equals(f)) old[i].delete();
                    apk = f;
                    state = "ready";
                    detail = "Phone Pilot " + v + " is downloaded.";
                } catch (Exception e) {
                    state = "error";
                    detail = "Couldn't check for updates: " + e.getMessage();
                }
            }
        }, "self-update").start();
    }

    /** The newest release's version, from the redirect of /releases/latest to /releases/tag/vX.Y. */
    private static String latestVersion() throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(REPO + "/releases/latest").openConnection();
        h.setInstanceFollowRedirects(false);
        h.setConnectTimeout(15000);
        h.setReadTimeout(15000);
        h.setRequestProperty("User-Agent", "PhonePilot");
        try {
            int code = h.getResponseCode();
            String loc = h.getHeaderField("Location");
            if (code < 300 || code >= 400 || loc == null) throw new Exception("GitHub answered " + code);
            int i = loc.lastIndexOf("/tag/");
            if (i < 0) throw new Exception("no release found");
            String tag = Uri.decode(loc.substring(i + 5));
            return tag.startsWith("v") ? tag.substring(1) : tag;
        } finally {
            h.disconnect();
        }
    }

    private static void download(String url, File dest) throws Exception {
        URL u = new URL(url);
        HttpURLConnection c = null;
        for (int hop = 0; ; hop++) {
            c = (HttpURLConnection) u.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestProperty("User-Agent", "PhonePilot");
            int code = c.getResponseCode();
            if (code >= 300 && code < 400 && c.getHeaderField("Location") != null && hop < 8) {
                u = new URL(u, c.getHeaderField("Location"));
                c.disconnect();
                continue;
            }
            if (code != 200) { c.disconnect(); throw new Exception("download answered HTTP " + code); }
            break;
        }
        long total = c.getContentLengthLong();
        File tmp = new File(dest.getPath() + ".part");
        long got = 0;
        byte[] buf = new byte[65536];
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                got += n;
                detail = "Downloading " + Installer.mb(got) + (total > 0 ? " of " + Installer.mb(total) : "");
            }
        } finally {
            c.disconnect();
        }
        if (total > 0 && got < total) { tmp.delete(); throw new Exception("the download stopped early"); }
        if (!tmp.renameTo(dest)) throw new Exception("can't save the download");
    }

    /** The file is a Phone Pilot APK of that version (Android checks the signature when installing). */
    private static boolean matches(Context c, File f, String version) {
        PackageInfo pi = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
        return pi != null && c.getPackageName().equals(pi.packageName) && version.equals(pi.versionName);
    }

    /** Compare dotted versions numerically: 0.14 > 0.9. */
    static int compare(String a, String b) {
        String[] x = a.split("[^0-9]+"), y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            long p = i < x.length && !x[i].isEmpty() ? Long.parseLong(x[i]) : 0;
            long q = i < y.length && !y[i].isEmpty() ? Long.parseLong(y[i]) : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }

    /** Install the downloaded update. Phone Pilot closes while Android replaces it. */
    static void install(final Activity a) {
        final File f = apk;
        if (f == null || !f.isFile() || !state.equals("ready")) return;
        PackageManager pm = a.getPackageManager();
        if (!pm.canRequestPackageInstalls()) {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
            detail = "Turn on \"Allow from this source\" for Phone Pilot, come back and tap Install again.";
            return;
        }
        final Context c = a.getApplicationContext();
        state = "installing";
        detail = "Installing " + latest + "…";
        Log.add("Installing Phone Pilot " + latest + ".");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    commit(c, f);
                } catch (Exception e) {
                    state = "ready";
                    detail = "Install failed: " + e.getMessage();
                }
            }
        }, "self-install").start();
    }

    private static void commit(final Context c, File f) throws Exception {
        PilotService.noteUpdate(c);
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        final int id = pi.createSession(p);
        PackageInstaller.Session s = pi.openSession(id);
        try {
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("PhonePilot.apk", 0, f.length())) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            BroadcastReceiver r = new BroadcastReceiver() {
                @Override public void onReceive(Context ctx, Intent in) {
                    if (in.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != id) return;
                    int st = in.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                    if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                        Intent confirm = in.getParcelableExtra(Intent.EXTRA_INTENT);
                        if (confirm != null) {
                            if (!Installer.trustedInstallerIntent(ctx, confirm)) {     // only ever open Android's own installer
                                try { ctx.unregisterReceiver(this); } catch (Exception ignored) { }
                                try { ctx.getPackageManager().getPackageInstaller().abandonSession(id); } catch (Exception ignored) { }
                                state = "ready";
                                detail = "Update stopped: Android's install prompt was not the system package installer.";
                                Log.add(detail);
                                return;
                            }
                            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            try { ctx.startActivity(confirm); } catch (Exception ignored) { }
                        }
                        detail = "Tap Update in Android's dialog.";
                        return;
                    }
                    try { ctx.unregisterReceiver(this); } catch (Exception ignored) { }
                    if (st != PackageInstaller.STATUS_SUCCESS) {
                        state = "ready";
                        String m = in.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                        detail = st == PackageInstaller.STATUS_FAILURE_ABORTED ? "Update cancelled. Tap Install to try again."
                                : st == PackageInstaller.STATUS_FAILURE_CONFLICT || st == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE
                                ? "This update is signed with a different key than the installed app: uninstall Phone Pilot, "
                                  + "then install it from the releases page."
                                : "Update failed" + (m == null ? "." : ": " + m);
                        Log.add(detail);
                    }
                }
            };
            String action = ACTION + "." + Installer.randomSuffix();       // not guessable by other apps
            Installer.registerInternal(c, r, new IntentFilter(action));
            Intent cb = new Intent(action).setPackage(c.getPackageName());
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(c, id, cb, flags).getIntentSender());
        } catch (Exception e) {
            s.abandon();
            throw e;
        } finally {
            s.close();
        }
    }
}
