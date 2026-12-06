package dev.phonepilot;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Saved scripts: named lists of steps kept in the app's files (files/scripts/NAME.json), so an agent
 * can save a flow once ("open the app, go to Settings, open Dark mode") and later run it by name.
 *
 *   {"name","description","app","dismiss":[...],"keep_going":bool,"steps":[{"name","input"}...],
 *    "vars":["title",...],"saved_at":ms,"last_run":{"at","ok","ms","note"}}
 *
 * String values in step inputs may hold ${var}; run_script fills them from its vars.
 */
final class Scripts {

    static final int MAX = 200;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,59}");
    private static final Pattern VAR = Pattern.compile("\\$\\{([A-Za-z0-9_]+)\\}");

    private final Context ctx;
    private File dir;

    /**
     * Created while PilotService is being constructed, before Android attaches its context, so the
     * files folder must only be looked up later (getFilesDir() here would crash the whole app).
     */
    Scripts(Context c) { ctx = c; }

    private synchronized File dir() {
        if (dir == null) dir = new File(ctx.getFilesDir(), "scripts");
        return dir;
    }

    static String checkName(String name) {
        String n = name == null ? "" : name.trim();
        if (!NAME.matcher(n).matches())
            throw new IllegalArgumentException("Script names use letters, digits, - _ and . (up to 60), e.g. open-settings.");
        return n;
    }

    private File file(String name) { return new File(dir(), checkName(name) + ".json"); }

    synchronized boolean exists(String name) { return file(name).isFile(); }

    synchronized JSONObject load(String name) throws IOException, JSONException {
        File f = file(name);
        if (!f.isFile()) return null;
        byte[] b = new byte[(int) f.length()];
        FileInputStream in = new FileInputStream(f);
        try {
            int off = 0;
            while (off < b.length) {
                int r = in.read(b, off, b.length - off);
                if (r < 0) break;
                off += r;
            }
        } finally {
            in.close();
        }
        return new JSONObject(new String(b, StandardCharsets.UTF_8));
    }

    synchronized void save(JSONObject s) throws IOException, JSONException {
        File dir = dir();
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Can't create " + dir);
        File f = file(s.getString("name"));
        if (!f.isFile() && names().size() >= MAX)
            throw new IOException("There are already " + MAX + " saved scripts; delete some first.");
        File tmp = new File(dir(), f.getName() + ".tmp");
        FileOutputStream out = new FileOutputStream(tmp);
        try {
            out.write(s.toString(1).getBytes(StandardCharsets.UTF_8));
        } finally {
            out.close();
        }
        if (!tmp.renameTo(f)) throw new IOException("Can't write " + f);
    }

    synchronized boolean delete(String name) { return file(name).delete(); }

    synchronized List<String> names() {
        List<String> out = new ArrayList<>();
        String[] all = dir().list();
        if (all == null) return out;
        Arrays.sort(all, String.CASE_INSENSITIVE_ORDER);
        for (String f : all) if (f.endsWith(".json")) out.add(f.substring(0, f.length() - 5));
        return out;
    }

    /** The ${var} names used anywhere in the steps. */
    static List<String> varsIn(JSONArray steps) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = VAR.matcher(steps.toString());
        while (m.find()) out.add(m.group(1));
        return new ArrayList<>(out);
    }

    /** A copy of o with ${var} in every string value replaced; unknown names go into missing. */
    static Object fill(Object o, JSONObject vars, Set<String> missing) throws JSONException {
        if (o instanceof String) {
            Matcher m = VAR.matcher((String) o);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                String k = m.group(1);
                String v;
                if (vars != null && vars.has(k)) v = vars.get(k).toString();
                else { missing.add(k); v = m.group(0); }
                m.appendReplacement(sb, Matcher.quoteReplacement(v));
            }
            m.appendTail(sb);
            return sb.toString();
        }
        if (o instanceof JSONObject) {
            JSONObject src = (JSONObject) o, out = new JSONObject();
            JSONArray keys = src.names();
            for (int i = 0; keys != null && i < keys.length(); i++) {
                String k = keys.getString(i);
                out.put(k, fill(src.get(k), vars, missing));
            }
            return out;
        }
        if (o instanceof JSONArray) {
            JSONArray src = (JSONArray) o, out = new JSONArray();
            for (int i = 0; i < src.length(); i++) out.put(fill(src.get(i), vars, missing));
            return out;
        }
        return o;
    }
}
