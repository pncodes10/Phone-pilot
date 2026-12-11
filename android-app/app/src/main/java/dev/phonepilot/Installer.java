package dev.phonepilot;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * install_apk: installs an APK that is downloaded from a URL or was uploaded over the Wi-Fi bridge
 * (POST /upload). A .zip is opened and the APK inside it is installed; split APKs (base.apk plus
 * split_*.apk, e.g. from an .apks bundle) go in together. The install runs in the background so a
 * slow download never trips the tunnel's time limit: the tool waits up to `wait` seconds and then
 * says how far it got; install_apk check=true asks again.
 *
 * Android asks "Do you want to install this app?" for every install it can't do silently; with
 * confirm=true (default) Phone Pilot taps Install/Update in that system dialog itself. Updates of
 * apps Phone Pilot installed earlier go through without the dialog on Android 12+.
 *
 * Safety rules: only https links; an optional sha256 must match; Install is tapped by Phone Pilot only for an app that
 * is already installed (an update, which Android only allows with the same signing key) or whose package name the
 * caller declared (package=) and that matches the archive; anything else is left for the person to tap. Stop, Pause,
 * Forget and turning Installing apps off cancel a running install (cancel()).
 */
final class Installer {

    static final long MAX_BYTES = 500L * 1024 * 1024;
    private static final String ACTION = "dev.phonepilot.INSTALL_STATUS";
    /** Signature-level permission (AndroidManifest.xml): broadcasts that need it can only come from this app. */
    static final String INTERNAL_PERMISSION = "dev.phonepilot.permission.INTERNAL";
    private static final String[] CONFIRM = {"install", "update", "reinstall"};

    private final PilotService svc;
    private volatile Job job;

    Installer(PilotService svc) { this.svc = svc; }

    /** One install, run on its own thread. */
    static final class Job {
        final long started = SystemClock.uptimeMillis();
        volatile String stage = "Starting";
        volatile String result;          // final message, set once
        volatile boolean error;
        volatile int status = Integer.MIN_VALUE;  // PackageInstaller status from the system
        volatile String statusMsg;
        volatile boolean pendingUser;    // the system asked for the confirm dialog
        volatile String pkg = "";
        volatile boolean cancelled;      // Stop, Pause, Forget, installing turned off, or an untrusted system prompt
        volatile String cancelWhy = "";
        volatile int sessionId = -1;
        volatile BroadcastReceiver receiver;
        volatile String note = "";       // appended to the final result (e.g. that the person tapped Install)
        volatile boolean personTaps;     // a new app whose package wasn't declared: only the person may tap Install
        volatile boolean committed;      // the session was handed to Android (cancelling may then be too late)
        synchronized void finish(boolean err, String msg) {
            if (result != null) return;
            error = err;
            result = msg;
            notifyAll();
        }
        synchronized void waitDone(long ms) {
            long end = SystemClock.uptimeMillis() + ms;
            while (result == null) {
                long left = end - SystemClock.uptimeMillis();
                if (left <= 0) return;
                try { wait(left); } catch (InterruptedException e) { return; }
            }
        }
        long secs() { return (SystemClock.uptimeMillis() - started) / 1000; }
    }

    static File dir(Context c) {
        File d = new File(c.getCacheDir(), "install");
        if (!d.isDirectory()) d.mkdirs();
        return d;
    }

    /** Where POST /upload puts a file; also removes uploads older than a day. */
    static File newUpload(Context c, String name) {
        File d = dir(c);
        File[] old = d.listFiles();
        if (old != null) for (File f : old)
            if (f.getName().startsWith("up-") && System.currentTimeMillis() - f.lastModified() > 86_400_000L) f.delete();
        String base = name == null ? "" : name.replaceAll(".*[/\\\\]", "").replaceAll("[^A-Za-z0-9._-]", "_");
        if (base.isEmpty() || base.startsWith(".")) base = "file.apk";
        if (base.length() > 80) base = base.substring(base.length() - 80);
        return new File(d, "up-" + System.currentTimeMillis() + "-" + base);
    }

    // ------------------------------------------------------------------ tool entry

    /** True while an install_apk job of ours is running (it may then be the one using the system installer). */
    boolean running() {
        Job j = job;
        return j != null && j.result == null && !j.cancelled;
    }

    /**
     * Package name of the app the running install is waiting for the person to approve (new, and not declared with
     * package=), or null. While it is set, the agent may not act in the package installer (Perms).
     */
    String awaitingPerson() {
        Job j = job;
        return j != null && j.result == null && !j.cancelled && j.personTaps ? j.pkg : null;
    }

    /** Ends the install that is running, if any: it abandons the session and deletes its files. Never blocks. */
    void cancel(String why) {
        Job j = job;
        if (j == null || j.result != null || j.cancelled) return;
        j.cancelWhy = why;
        j.cancelled = true;
        Log.add("install_apk: cancelled (" + why + ")");
    }

    static String randomSuffix() {
        byte[] b = new byte[8];
        new SecureRandom().nextBytes(b);
        return RelayClient.hex(b);
    }

    /** Registers a receiver for this app's own broadcasts only: not exported, and the sender must hold our signature permission. */
    static void registerInternal(Context c, BroadcastReceiver r, IntentFilter f) {
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(r, f, INTERNAL_PERMISSION, null, Context.RECEIVER_NOT_EXPORTED);
        else c.registerReceiver(r, f, INTERNAL_PERMISSION, null);
    }

    /**
     * Is this the intent Android's own package installer sent for a session (STATUS_PENDING_USER_ACTION)? It must
     * lead into a system app that is the package installer (or handles installing an APK), never another app.
     */
    static boolean trustedInstallerIntent(Context c, Intent confirm) {
        try {
            PackageManager pm = c.getPackageManager();
            String pkg = confirm.getComponent() != null ? confirm.getComponent().getPackageName() : null;
            if (pkg == null) {
                ResolveInfo ri = pm.resolveActivity(confirm, 0);
                if (ri == null || ri.activityInfo == null) return false;
                pkg = ri.activityInfo.packageName;
            }
            if ((pm.getApplicationInfo(pkg, 0).flags & ApplicationInfo.FLAG_SYSTEM) == 0) return false;
            if (pkg.endsWith(".packageinstaller")) return true;
            Intent probe = new Intent(Intent.ACTION_INSTALL_PACKAGE)
                    .setDataAndType(Uri.parse("content://x/a.apk"), "application/vnd.android.package-archive");
            for (ResolveInfo r : pm.queryIntentActivities(probe, 0))
                if (r.activityInfo != null && pkg.equals(r.activityInfo.packageName)) return true;
        } catch (Exception ignored) { }
        return false;
    }

    /** Returns {isError, text}. */
    synchronized String[] run(String url, String file, String pick, boolean confirm, double waitSecs, boolean check,
                              String sha256, String declaredPkg) {
        Job j = job;
        if (check || (url.isEmpty() && file.isEmpty())) {
            if (j == null) return fail("No install has been started. Pass url (a link to an .apk or .zip) or file "
                    + "(a name from POST /upload).");
            j.waitDone((long) (waitSecs * 1000));
            return report(j);
        }
        if (j != null && j.result == null)
            return fail("An install is already running (" + j.stage + ", " + j.secs() + " s). Call install_apk check=true.");
        if (!svc.getPackageManager().canRequestPackageInstalls()) {
            try {
                Intent s = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + svc.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                svc.startActivity(s);
            } catch (Exception ignored) { }
            return fail("Phone Pilot isn't allowed to install apps yet. The settings page is open on the phone: ask "
                    + "the user (ask_user) to turn on \"Allow from this source\" for Phone Pilot, then try again.");
        }
        File src = null;
        if (!file.isEmpty()) {
            if (file.contains("/") || file.contains("\\") || file.startsWith(".")) return fail("Bad file name " + file + ".");
            src = new File(dir(svc), file);
            if (!src.isFile()) return fail("No uploaded file called " + file + ". Upload it first (POST /upload).");
        } else if (url.regionMatches(true, 0, "http://", 0, 7)) {
            return fail("Plain http:// links are refused: anyone on the network could swap the file. Send the file through "
                    + "the Wi-Fi bridge (phonectl install FILE) or use an https:// link.");
        } else if (!url.regionMatches(true, 0, "https://", 0, 8)) {
            return fail("url must start with https://.");
        }
        if (!sha256.isEmpty() && !sha256.matches("[0-9a-fA-F]{64}")) return fail("sha256 must be 64 hex characters.");
        if (!declaredPkg.isEmpty() && !declaredPkg.matches("[A-Za-z0-9_.]{1,200}"))
            return fail("package must be an Android package name such as com.example.app.");
        final Job nj = new Job();
        job = nj;
        final File upload = src;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    work(nj, url, upload, pick, confirm, sha256.toLowerCase(Locale.US), declaredPkg);
                } catch (Throwable t) {
                    nj.finish(true, "Install failed: " + t);
                }
                Log.add("install_apk: " + nj.result);
            }
        }, "install-apk").start();
        nj.waitDone((long) (waitSecs * 1000));
        return report(nj);
    }

    private static String[] fail(String m) { return new String[]{"1", m}; }

    private static String[] report(Job j) {
        if (j.result != null) return new String[]{j.error ? "1" : "0", j.result};
        return new String[]{"0", "Still working after " + j.secs() + " s: " + j.stage
                + ". Call install_apk check=true wait=60 for the result."};
    }

    // ------------------------------------------------------------------ the install itself

    private void work(Job j, String url, File upload, String pick, boolean confirm, String sha256, String declaredPkg)
            throws Exception {
        File d = dir(svc);
        List<File> temp = new ArrayList<>();
        try {
            File src = upload;
            String srcName;
            if (src == null) {
                srcName = Uri.parse(url).getLastPathSegment();
                src = new File(d, "dl-" + System.currentTimeMillis());
                temp.add(src);
                String err = download(j, url, src);
                if (err != null) { j.finish(true, j.cancelled ? cancelText(j) : err); return; }
            } else {
                srcName = upload.getName().replaceFirst("^up-\\d+-", "");
            }
            if (srcName == null || srcName.isEmpty()) srcName = "the download";

            if (j.cancelled) { j.finish(true, cancelText(j)); return; }
            if (!sha256.isEmpty()) {
                j.stage = "Checking the file's SHA-256";
                String got = sha256Of(src);
                if (!got.equals(sha256)) {
                    j.finish(true, "The file's SHA-256 is " + got + ", not the expected " + sha256 + ". It was deleted and "
                            + "nothing was installed.");
                    if (upload != null) upload.delete();
                    return;
                }
            }

            j.stage = "Looking for the APK";
            List<File> apks = new ArrayList<>();
            String err = findApks(src, srcName, pick, d, apks, temp);
            if (err != null) { j.finish(true, err); return; }

            PackageManager pm = svc.getPackageManager();
            PackageInfo info = pm.getPackageArchiveInfo(apks.get(0).getPath(), 0);
            if (info == null) {
                for (File a : apks) {   // with splits, base.apk is the one that has the package details
                    info = pm.getPackageArchiveInfo(a.getPath(), 0);
                    if (info != null && a.getName().contains("base")) break;
                }
            }
            if (info == null) { j.finish(true, "The APK in " + srcName + " couldn't be read (corrupt or not an Android app)."); return; }
            j.pkg = info.packageName;
            String what = info.packageName + " " + (info.versionName == null ? "" : info.versionName)
                    + " (version code " + info.getLongVersionCode() + ")";
            String before = installedVersion(pm, info.packageName);
            if (!declaredPkg.isEmpty() && !declaredPkg.equals(info.packageName)) {
                j.finish(true, "The file is for " + info.packageName + ", not the declared package " + declaredPkg
                        + ". It was deleted and nothing was installed.");
                if (upload != null) upload.delete();
                return;
            }
            // Phone Pilot taps Install only for an update of an installed app (Android requires the same signing key) or
            // for the package the caller declared; any other new app is left for the person to approve.
            final boolean autoTap = confirm && (declaredPkg.equals(info.packageName) || before != null);
            j.personTaps = !(declaredPkg.equals(info.packageName) || before != null);
            if (confirm && !autoTap)
                j.note = " Phone Pilot did not tap Install itself: " + info.packageName + " is not installed yet and the "
                        + "request didn't declare package=" + info.packageName + ", so the person had to approve it.";
            if (j.cancelled) { j.finish(true, cancelText(j)); return; }

            j.stage = "Installing " + what;
            if (info.packageName.equals(svc.getPackageName())) PilotService.noteUpdate(svc);
            commit(j, apks, info.packageName);

            boolean self = info.packageName.equals(svc.getPackageName());
            if (self) j.finish(false, "Updating Phone Pilot itself to " + what + ". The bridge drops while the app "
                    + "restarts; check with get_screen in about 20 s. If the accessibility service is off afterwards, "
                    + "ask the user to turn it back on.");

            long t0 = SystemClock.uptimeMillis();
            long lastTap = 0;
            int taps = 0;
            boolean protect = false;
            while (j.status == Integer.MIN_VALUE && SystemClock.uptimeMillis() - t0 < 180_000) {
                if (stopIfCancelled(j)) return;
                PilotService.sleep(400);
                if (stopIfCancelled(j)) return;
                if (!j.pendingUser) continue;
                String fg = svc.activePackage();
                if (Perms.playStore(fg) || svc.playProtectShowing()) {   // Play Protect: the user decides
                    if (!protect) Log.add("install_apk: Play Protect is asking; leaving it to the user.");
                    protect = true;
                    j.stage = "Play Protect is showing a dialog on the phone (" + fg + "); ask the user to deal with it";
                    continue;
                }
                if (!confirm) {
                    j.stage = "Waiting for someone to tap Install on the phone (confirm=false)";
                    continue;
                }
                if (!autoTap) {
                    j.stage = "Waiting for the person to tap Install on the phone: " + info.packageName + " is a new app and "
                            + "wasn't declared with package=" + info.packageName + " (ask_user them)";
                    continue;
                }
                if (taps < 3 && SystemClock.uptimeMillis() - lastTap > 2500) {
                    AccessibilityNodeInfo b = confirmButton();
                    if (b != null) {
                        if (stopIfCancelled(j)) return;       // Stop / Pause / Forget / installing turned off just now
                        PilotService.Outcome o = svc.clickNode(b, "the install confirmation");
                        Log.add("install_apk: " + o.msg);
                        lastTap = SystemClock.uptimeMillis();
                        taps++;
                        j.stage = "Tapped Install, waiting for Android to finish";
                    } else {
                        j.stage = "Waiting for the install confirmation dialog";
                    }
                }
            }
            if (self) return;
            if (j.status == Integer.MIN_VALUE) {
                j.finish(true, "No answer from Android after 3 minutes (" + j.stage + "). Look at the screen.");
                return;
            }
            long secs = j.secs();
            if (j.status == PackageInstaller.STATUS_SUCCESS) {
                j.finish(false, (before == null ? "Installed " : "Updated " + before + " -> ") + what + " in " + secs
                        + " s. Open it with launch_app " + info.packageName + "." + j.note);
            } else {
                j.finish(true, "Install of " + what + " failed: " + explain(j.status, j.statusMsg) + j.note);
            }
        } finally {
            for (File f : temp) f.delete();
            // Keep a failed upload so a retry (e.g. with apk=) doesn't need it sent again.
            if (upload != null && (j.cancelled || (j.result != null && !j.error))) upload.delete();
            unregister(j);
        }
    }

    private static String cancelText(Job j) {
        if (!j.committed) return "Install cancelled: " + j.cancelWhy + " Nothing was installed.";
        String app = j.pkg == null || j.pkg.isEmpty() ? "the app" : j.pkg;
        return "Install cancelled: " + j.cancelWhy + " It had already been handed to Android, which may have finished it "
                + "anyway: check whether " + app + " is installed (list_apps) before assuming it isn't.";
    }

    /** If the install was cancelled (or Installing apps went off, or the user paused): abandon it, say so, return true. */
    private boolean stopIfCancelled(Job j) {
        if (!j.cancelled) {
            if (svc.panel.paused()) cancel("Paused from the status strip.");
            else if (!Perms.load(svc).install) cancel("Installing apps is off in Permissions.");
        }
        return j.cancelled && finishCancelled(j);
    }

    private boolean finishCancelled(Job j) {
        if (j.sessionId >= 0) {
            try { svc.getPackageManager().getPackageInstaller().abandonSession(j.sessionId); } catch (Exception ignored) { }
        }
        unregister(j);
        j.finish(true, cancelText(j));
        return true;
    }

    private void unregister(Job j) {
        BroadcastReceiver r = j.receiver;
        j.receiver = null;
        if (r != null) try { svc.unregisterReceiver(r); } catch (Exception ignored) { }
    }

    private static String sha256Of(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[65536];
        try (InputStream in = new FileInputStream(f)) {
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        return RelayClient.hex(md.digest());
    }

    private static String installedVersion(PackageManager pm, String pkg) {
        try {
            PackageInfo p = pm.getPackageInfo(pkg, 0);
            return (p.versionName == null ? "" : p.versionName + " ") + "(version code " + p.getLongVersionCode() + ")";
        } catch (Exception e) {
            return null;   // not installed (or not visible to Phone Pilot)
        }
    }

    /** Download url into dest (https only). Returns an error message, or null. */
    private static String download(Job j, String url, File dest) throws IOException {
        j.stage = "Downloading";
        HttpURLConnection c = null;
        try {
            URL u = new URL(url);
            for (int hop = 0; ; hop++) {   // follow redirects, including http <-> https
                c = (HttpURLConnection) u.openConnection();
                c.setConnectTimeout(20000);
                c.setReadTimeout(60000);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent", "PhonePilot");
                int code = c.getResponseCode();
                if (code >= 300 && code < 400 && c.getHeaderField("Location") != null && hop < 8) {
                    u = new URL(u, c.getHeaderField("Location"));
                    c.disconnect();
                    if (!"https".equalsIgnoreCase(u.getProtocol()))
                        return "The link redirects to a non-https address (" + u.getProtocol() + "://" + u.getHost()
                                + "), which is refused. Use the final https:// link, or send the file through the Wi-Fi bridge.";
                    continue;
                }
                if (code != 200) return "Download failed: the server answered HTTP " + code
                        + (code == 401 || code == 403 || code == 404 ? " (private link, sign-in needed, or wrong URL)" : "") + ".";
                break;
            }
            long total = c.getContentLengthLong();
            if (total > MAX_BYTES) return "The file is " + mb(total) + ", over the " + mb(MAX_BYTES) + " limit.";
            long got = 0;
            byte[] buf = new byte[65536];
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(dest)) {
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (j.cancelled) return "cancelled";
                    out.write(buf, 0, n);
                    got += n;
                    if (got > MAX_BYTES) return "The download passed the " + mb(MAX_BYTES) + " limit; stopped.";
                    j.stage = "Downloading: " + mb(got) + (total > 0 ? " of " + mb(total) : "");
                }
            }
            if (total > 0 && got < total) return "The download stopped early (" + mb(got) + " of " + mb(total) + ").";
            Log.add("install_apk: downloaded " + mb(got) + " from " + u.getHost());
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    static String mb(long b) {
        return String.format(Locale.US, "%.1f MB", b / 1048576.0);
    }

    /**
     * src is an APK, or a zip holding one (or base + split APKs). Fills apks; returns an error or null.
     */
    private static String findApks(File src, String srcName, String pick, File d, List<File> apks, List<File> temp)
            throws IOException {
        ZipFile z;
        try {
            z = new ZipFile(src);
        } catch (ZipException e) {
            return "No APK file found: " + srcName + " is neither an APK nor a zip file"
                    + (looksLikeHtml(src) ? " (it's a web page; the link may need a sign-in or point to a page, not the file)" : "") + ".";
        }
        try {
            if (z.getEntry("AndroidManifest.xml") != null) {   // it's an APK itself
                apks.add(src);
                return null;
            }
            List<ZipEntry> found = new ArrayList<>();
            List<String> names = new ArrayList<>();
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                if (e.isDirectory()) continue;
                names.add(n);
                String base = n.substring(n.lastIndexOf('/') + 1);
                if (n.startsWith("__MACOSX/") || base.startsWith("._")) continue;
                if (base.toLowerCase(Locale.US).endsWith(".apk")) found.add(e);
            }
            if (!pick.isEmpty()) {
                List<ZipEntry> f = new ArrayList<>();
                for (ZipEntry e : found) if (e.getName().toLowerCase(Locale.US).contains(pick.toLowerCase(Locale.US))) f.add(e);
                if (f.isEmpty() && !found.isEmpty())
                    return "No APK matching \"" + pick + "\" in " + srcName + ". APKs in it: " + list(found) + ".";
                found = f;
            }
            if (found.isEmpty()) {
                return "No APK file found in " + srcName + ". It holds " + names.size() + " file(s)"
                        + (names.isEmpty() ? "" : ": " + join(names, 15)) + ".";
            }
            if (found.size() > 1 && !areSplits(found)) {
                return "Found " + found.size() + " APKs in " + srcName + ": " + list(found)
                        + ". Pass apk=<part of the name> to pick one.";
            }
            for (ZipEntry e : found) {
                if (e.getSize() > MAX_BYTES) return e.getName() + " is over the " + mb(MAX_BYTES) + " limit.";
                File out = new File(d, "x-" + System.nanoTime() + ".apk");
                temp.add(out);
                try (InputStream in = z.getInputStream(e); OutputStream o = new FileOutputStream(out)) {
                    copy(in, o);
                }
                apks.add(out);
            }
            return null;
        } finally {
            z.close();
        }
    }

    /** base.apk plus split_*.apk (an app bundle's splits) install together. */
    private static boolean areSplits(List<ZipEntry> es) {
        boolean base = false;
        for (ZipEntry e : es) {
            String n = e.getName().substring(e.getName().lastIndexOf('/') + 1).toLowerCase(Locale.US);
            if (n.equals("base.apk") || n.startsWith("base-")) base = true;
            else if (!n.startsWith("split")) return false;
        }
        return base;
    }

    private static boolean looksLikeHtml(File f) {
        byte[] b = new byte[256];
        try (InputStream in = new FileInputStream(f)) {
            int n = in.read(b);
            String s = n > 0 ? new String(b, 0, n, "UTF-8").trim().toLowerCase(Locale.US) : "";
            return s.startsWith("<!doctype html") || s.startsWith("<html") || s.startsWith("<");
        } catch (IOException e) {
            return false;
        }
    }

    private static String list(List<ZipEntry> es) {
        List<String> n = new ArrayList<>();
        for (ZipEntry e : es) n.add(e.getName());
        return join(n, 15);
    }

    private static String join(List<String> s, int max) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.size() && i < max; i++) b.append(i == 0 ? "" : ", ").append(s.get(i));
        if (s.size() > max) b.append(", … ").append(s.size() - max).append(" more");
        return b.toString();
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }

    private void commit(final Job j, List<File> apks, String pkg) throws IOException {
        PackageInstaller pi = svc.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(pkg);
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        final int id = pi.createSession(p);
        j.sessionId = id;
        PackageInstaller.Session s = pi.openSession(id);
        try {
            int i = 0;
            for (File a : apks) {
                try (InputStream in = new FileInputStream(a); OutputStream out = s.openWrite("apk" + (i++) + ".apk", 0, a.length())) {
                    copy(in, out);
                    s.fsync(out);
                }
            }
            BroadcastReceiver r = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent in) {
                    if (in.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != id || j.cancelled) return;
                    int st = in.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                    if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                        Intent confirm = in.getParcelableExtra(Intent.EXTRA_INTENT);
                        if (confirm != null) {
                            if (!trustedInstallerIntent(svc, confirm)) {      // only ever open Android's own installer
                                Log.add("install_apk: refused to open " + confirm.getComponent() + " (not the system package installer).");
                                j.cancelWhy = "the system's install prompt did not lead to Android's package installer.";
                                j.cancelled = true;
                                return;
                            }
                            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            try { svc.startActivity(confirm); } catch (Exception e) { Log.add("install_apk: " + e); }
                        }
                        j.pendingUser = true;
                        return;
                    }
                    j.statusMsg = in.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                    j.status = st;
                    try { svc.unregisterReceiver(this); } catch (Exception ignored) { }
                }
            };
            String action = ACTION + "." + randomSuffix();         // not guessable by other apps
            j.receiver = r;
            registerInternal(svc, r, new IntentFilter(action));
            if (j.cancelled) { s.abandon(); unregister(j); return; }
            Intent cb = new Intent(action).setPackage(svc.getPackageName());
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pend = PendingIntent.getBroadcast(svc, id, cb, flags);
            j.committed = true;                    // from here a cancel may be too late (Android may finish it anyway)
            s.commit(pend.getIntentSender());
        } catch (IOException | RuntimeException e) {
            s.abandon();
            unregister(j);
            throw e;
        } finally {
            s.close();
        }
    }

    /** The Install / Update button of the system's confirmation dialog, if it is on screen. */
    private AccessibilityNodeInfo confirmButton() {
        for (String t : CONFIRM) {
            for (AccessibilityNodeInfo n : svc.findNodes(t, "", true)) if (installerNode(n) && n.isEnabled()) return n;
        }
        // Other languages: the dialog's positive button.
        for (AccessibilityNodeInfo n : svc.findNodes("", "android:id/button1", false)) if (installerNode(n) && n.isEnabled()) return n;
        return null;
    }

    private static boolean installerNode(AccessibilityNodeInfo n) {
        CharSequence p = n.getPackageName();
        return p != null && p.toString().contains("packageinstaller");
    }

    private static String explain(int status, String msg) {
        String m = msg == null || msg.isEmpty() ? "" : " [" + msg + "]";
        switch (status) {
            case PackageInstaller.STATUS_FAILURE_ABORTED:
                return "cancelled (Cancel was tapped or the dialog was closed)." + m;
            case PackageInstaller.STATUS_FAILURE_BLOCKED:
                return "blocked by Play Protect or a device policy." + m;
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
                return "it conflicts with the app already installed, usually because that one is signed with a "
                        + "different key or has a higher version code. The user must uninstall the old app first." + m;
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                return "not compatible with this phone (Android version or CPU type)." + m;
            case PackageInstaller.STATUS_FAILURE_INVALID:
                return "the APK is invalid (corrupt, unsigned, or a split APK without its base)." + m;
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                return "not enough storage on the phone." + m;
            default:
                return "Android reported status " + status + "." + m;
        }
    }
}
