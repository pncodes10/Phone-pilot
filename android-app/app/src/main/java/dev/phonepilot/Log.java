package dev.phonepilot;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** In-memory activity log shown in the app (last 400 lines). */
public final class Log {
    public interface Listener { void onLog(); }

    private static final List<String> lines = new ArrayList<>();
    private static Listener listener;
    private static final SimpleDateFormat fmt = new SimpleDateFormat("HH:mm:ss", Locale.US);

    /** Mirror to logcat only in a debuggable build: logcat can be read over adb and by other tools. */
    private static volatile boolean debuggable;

    private Log() { }

    /** Call once from an app component's start-up (MainActivity, PilotService). */
    public static void init(android.content.Context c) {
        try {
            debuggable = (c.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        } catch (Exception e) {
            debuggable = false;
        }
    }

    /** A log-safe summary of a tool call's input: the key names only, never the values (typed text, URLs, codes). */
    public static String keys(org.json.JSONObject in) {
        if (in == null || in.length() == 0) return "";
        StringBuilder sb = new StringBuilder("(");
        java.util.Iterator<String> it = in.keys();
        while (it.hasNext()) {
            if (sb.length() > 1) sb.append(", ");
            sb.append(it.next());
        }
        return sb.append(')').toString();
    }

    public static synchronized void add(String msg) {
        lines.add(fmt.format(new Date()) + "  " + msg);
        while (lines.size() > 400) lines.remove(0);
        if (debuggable) android.util.Log.i("PhonePilot", msg);
        if (listener != null) listener.onLog();
    }

    public static synchronized String text() {
        StringBuilder sb = new StringBuilder();
        for (String l : lines) sb.append(l).append('\n');
        return sb.toString();
    }

    public static synchronized void setListener(Listener l) { listener = l; }

    public static synchronized void clear() { lines.clear(); if (listener != null) listener.onLog(); }
}
