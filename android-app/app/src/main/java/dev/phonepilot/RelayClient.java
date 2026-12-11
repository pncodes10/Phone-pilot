package dev.phonepilot;

import android.util.Base64;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Relay mode: lets Claude (in the Claude app / claude.ai, no API key) control this phone.
 *
 * The phone and Claude never connect to each other directly. Both talk to a relay server
 * that speaks the ntfy protocol (https://ntfy.sh, free and account-less, or a self-hosted ntfy):
 *
 *   Claude ──PUT command──▶ relay topic "<id>-cmd" ──stream──▶ phone runs the tool
 *   Claude ◀──stream──────  relay topic "<id>-res" ◀──PUT result── phone
 *
 * Every message is encrypted and authenticated with AES-256-GCM using the pairing code, so
 * the relay only ever sees random bytes, and nobody without the code can send commands. The
 * direction (cmd/res) and room are bound in as associated data, and each command id runs once.
 */
public final class RelayClient {

    /** The shared Phone Pilot relay (relay-worker/): works for everyone with no account; each pairing code is its own encrypted room. */
    public static final String DEFAULT_SERVER = "https://phonepilot-relay.ppilot-2702dc.workers.dev";

    private final PilotService svc;
    private volatile boolean running;
    private volatile Thread thread;
    private volatile HttpURLConnection stream;
    private android.os.PowerManager.WakeLock cpu;

    private String server;
    private String token = ""; // optional ntfy access token (tk_...), so limits count per account, not per IP
    private byte[] key;
    private String cmdTopic, resTopic;
    /** True for the Cloudflare relay (relay-worker/): server is written "cf:https://NAME.workers.dev" or is a *.workers.dev address. */
    private boolean cf;
    private String cfId;
    private static final long MAX_MESSAGE = 8L * 1024 * 1024;    // largest relay message or attachment we read
    private static final int MAX_SEEN = 4096;     // above the 120 commands a minute the Cloudflare relay allows, for 10 min
    /** Ids of commands already run (id -> time first seen, ms): a repeated command is not run again. Kept across
     *  stop/start (Stop, the relay switch, a new code), so a command sent before Stop can't be replayed after it. */
    private final java.util.LinkedHashMap<String, Long> seen = new java.util.LinkedHashMap<>();

    RelayClient(PilotService svc) { this.svc = svc; }

    public boolean isRunning() { return running; }

    // ------------------------------------------------------------------ pairing code

    public static String newPairingCode() {
        byte[] k = new byte[32];
        new SecureRandom().nextBytes(k);
        return hex(k);
    }

    /** Topic id derived from the key, so knowing the topic does not reveal the key. */
    static String topicId(byte[] key) throws Exception {
        byte[] h = MessageDigest.getInstance("SHA-256").digest(concat("phonepilot-topic".getBytes(StandardCharsets.UTF_8), key));
        return "pp" + hex(h).substring(0, 30);
    }

    /** The Cloudflare relay: a server written "cf:https://..." or any *.workers.dev address. Anything else is an ntfy server. */
    static boolean isCf(String server) {
        String sv = server.trim();
        return sv.startsWith("cf:") || sv.replaceFirst("^https?://", "").replaceAll("[/:?#].*$", "").endsWith(".workers.dev");
    }

    // ------------------------------------------------------------------ lifecycle

    public synchronized void start(String serverUrl, String pairingCode) throws Exception {
        start(serverUrl, pairingCode, "");
    }

    public synchronized void start(String serverUrl, String pairingCode, String accessToken) throws Exception {
        if (running) return;
        String sv = serverUrl.trim();
        cf = isCf(sv);
        if (sv.startsWith("cf:")) sv = sv.substring(3);
        server = sv.replaceAll("/+$", "");
        token = accessToken == null ? "" : accessToken.trim();
        key = unhex(pairingCode.trim());
        if (key.length != 32) throw new IllegalArgumentException("pairing code must be 64 hex characters");
        String id = topicId(key);
        cmdTopic = id + "-cmd";
        resTopic = id + "-res";
        cfId = id;
        running = true;
        try {
            android.os.PowerManager pm = (android.os.PowerManager) svc.getSystemService(android.content.Context.POWER_SERVICE);
            cpu = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "phonepilot:relay");
            cpu.setReferenceCounted(false);
            cpu.acquire(4 * 60 * 60 * 1000L);       // released by stop(); at most 4 hours
            if (!pm.isIgnoringBatteryOptimizations(svc.getPackageName()))
                Log.add("Tip: battery optimisation is on for Phone Pilot; Android may cut the relay connection in the background. "
                        + "Allow it in the dialog, or set Battery to Unrestricted in App info.");
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) svc.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            if (cm.getRestrictBackgroundStatus() == android.net.ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED)
                Log.add("Tip: Data Saver is blocking Phone Pilot's background data. In App info > Mobile data, allow data while Data Saver is on.");
        } catch (Exception e) { Log.add("Could not keep the phone awake for the relay: " + e.getMessage()); }
        thread = new Thread(new Runnable() { @Override public void run() { if (cf) loopCf(); else loop(); } }, "relay");
        thread.start();
        Log.add("Relay mode on. Waiting for the agent's commands via " + server);
    }

    public synchronized void stop() {
        if (!running) return;
        running = false;
        try { if (cpu != null && cpu.isHeld()) cpu.release(); } catch (Exception ignored) { }
        HttpURLConnection c = stream;
        if (c != null) c.disconnect();
        Thread t = thread;
        if (t != null) t.interrupt();
        svc.hideOverlay();
        Log.add("Relay mode off.");
    }

    // ------------------------------------------------------------------ main loop

    private void loop() {
        // Only accept commands sent after we started listening (no replay of old ones).
        String since = String.valueOf(System.currentTimeMillis() / 1000);
        int backoff = 2000;
        while (running) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(server + "/" + cmdTopic + "/json?since=" + since).openConnection();
                c.setConnectTimeout(20000);
                c.setReadTimeout(120000); // ntfy sends a keepalive every ~45 s
                auth(c);
                stream = c;
                if (c.getResponseCode() != 200) throw new Exception("relay answered " + c.getResponseCode());
                backoff = 2000;
                BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                String line;
                while (running && (line = r.readLine()) != null) {
                    if (line.isEmpty()) continue;
                    JSONObject ev = new JSONObject(line);
                    if (!"message".equals(ev.optString("event"))) continue;
                    since = ev.getString("id");
                    handle(ev);
                }
                c.disconnect();
            } catch (Exception e) {
                if (!running) break;
                Log.add("Relay connection problem, retrying: " + e.getMessage());
                PilotService.sleep(backoff);
                backoff = Math.min(backoff * 2, 60000);
            }
        }
    }

    private void handle(JSONObject ev) {
        try {
            String answer = run(body(ev));
            if (answer != null) publish(resTopic, answer);
        } catch (Exception e) {
            Log.add("Relay reply failed: " + e.getMessage());
        }
    }

    /** Runs one encrypted command and returns the encrypted answer; null when the message is not for this phone or has expired. */
    private String run(String payload) {
        String reqId = "?";
        try {
            JSONObject cmd;
            try {
                cmd = new JSONObject(new String(decrypt(payload, aad("cmd")), StandardCharsets.UTF_8));
            } catch (Exception bad) {
                // An old phonectl / phone_app_mcp sends the format without direction binding. Never run it, but say why.
                try {
                    JSONObject old = new JSONObject(new String(decrypt(payload, null), StandardCharsets.UTF_8));
                    if (old.has("name") && old.has("id")) {
                        Log.add("Refused a command from an old phonectl / phone_app_mcp (update it).");
                        return legacyAnswer(old.optString("id", "?"), "This Phone Pilot needs a newer phonectl / phone_app_mcp "
                                + "(commands are now bound to their direction and replay-protected). Update the computer side "
                                + "(pip install -U phone-pilot-mcp, or the phone-pilot plugin) and try again. Nothing was done.");
                    }
                } catch (Exception ignored) { }
                Log.add("Ignored a relay message that wasn't encrypted with this pairing code.");
                return null;
            }
            if (!cmd.has("name") || cmd.has("content")) {          // not a command (e.g. a reflected answer)
                Log.add("Ignored a relay message that is not a command.");
                return null;
            }
            reqId = cmd.optString("id", "?");
            long sentAt = cmd.optLong("t", 0);
            long nowS = System.currentTimeMillis() / 1000;
            if (sentAt <= 0 || Math.abs(nowS - sentAt) > 300) {
                Log.add("Ignored an expired command.");
                return null;
            }
            if (reqId.length() > 64) { Log.add("Ignored a command with a bad id."); return null; }
            int fresh = firstSeen(reqId);
            if (fresh == 0) { Log.add("Ignored a repeated command."); return null; }      // no answer: the real one is still coming
            if (fresh < 0) return answer(reqId, null, "Too many commands in a short time; wait a few minutes.", true);
            String name = cmd.getString("name");
            JSONObject input = cmd.optJSONObject("input");
            if (input == null) input = new JSONObject();
            // Pairing codes expire after 24 h (Pairing): answer, with the old key, that it has, and run nothing.
            String current = svc.getSharedPreferences("pilot", android.content.Context.MODE_PRIVATE).getString("pairing", "");
            if (Pairing.relayExpired(svc) || !hex(key).equalsIgnoreCase(current)) {
                Log.add("Refused " + name + ": the pairing code has expired.");
                return answer(reqId, null, Pairing.expiredMessage(false), true);
            }
            if ("_tools".equals(name)) {   // tool definitions, for MCP servers using relay mode
                return answer(reqId, new DeviceTools.Result(DeviceTools.definitions().toString(), null, false), null, false);
            }
            if (svc.agent.isRunning()) {
                return answer(reqId, null, "The on-phone agent is running; stop it first.", true);
            }
            Log.add("Agent (relay): " + name + " " + Log.keys(input));
            svc.keepAwake();   // like the bridge: the screen must not time out and lock in the middle of a task
            DeviceTools.Result res = svc.tools.runUnlocked(name, input);      // same lock-screen rule as the bridge
            return answer(reqId, res, null, res.isError);
        } catch (Exception e) {
            try { return answer(reqId, null, "Phone error: " + e, true); } catch (Exception ignored) { return null; }
        }
    }

    /** 1 = first time this id is seen (now remembered), 0 = already seen, -1 = the memory is full. Kept 10 min:
     *  a command is accepted for 5 min either side of its timestamp, so it can still be replayed up to 10 min on. */
    private int firstSeen(String id) {
        long now = System.currentTimeMillis();
        synchronized (seen) {
            for (java.util.Iterator<Long> it = seen.values().iterator(); it.hasNext(); ) {
                if (now - it.next() > 600_000L) it.remove(); else break;
            }
            if (seen.containsKey(id)) return 0;
            if (seen.size() >= MAX_SEEN) return -1;
            seen.put(id, now);
            return 1;
        }
    }

    private String legacyAnswer(String reqId, String errText) throws Exception {
        JSONObject out = new JSONObject();
        out.put("id", reqId);
        out.put("is_error", true);
        out.put("content", new DeviceTools.Result(errText, null, true).toContent());
        return encrypt(out.toString().getBytes(StandardCharsets.UTF_8), null);
    }

    private String answer(String reqId, DeviceTools.Result res, String errText, boolean isError) throws Exception {
        JSONObject out = new JSONObject();
        out.put("id", reqId);
        out.put("is_error", isError);
        if (res != null) out.put("content", res.toContent());
        else out.put("content", new DeviceTools.Result(errText, null, true).toContent());
        return encrypt(out.toString().getBytes(StandardCharsets.UTF_8), aad("res"));
    }

    // ------------------------------------------------------------------ Cloudflare relay (long-poll)

    /**
     * Asks the Worker for the next command (it answers within about 20 s, 204 = nothing yet), runs it, and posts the
     * encrypted answer. Plain HTTPS requests only, so it survives Wi-Fi/mobile changes: a failed request is just retried.
     */
    private void loopCf() {
        int backoff = 2000;
        boolean wasDown = false;
        while (running) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(server + "/poll/" + cfId).openConnection();
                c.setConnectTimeout(20000);
                c.setReadTimeout(40000);
                c.setRequestProperty("User-Agent", "PhonePilot/0.26");
                stream = c;
                int code = c.getResponseCode();
                if (code == 204) { c.disconnect(); backoff = 2000; if (wasDown) { Log.add("Relay connected."); wasDown = false; } continue; }
                if (code == 429) {     // shared relay's per-phone limit: wait instead of hammering it
                    c.disconnect();
                    Log.add("Relay busy (too many requests this minute); waiting 30 s.");
                    PilotService.sleep(30000);
                    continue;
                }
                if (code != 200) { c.disconnect(); throw new Exception("relay answered " + code); }
                String text = readCapped(c.getInputStream());
                c.disconnect();
                backoff = 2000; wasDown = false;
                JSONObject m = new JSONObject(text);
                String answer = run(m.getString("p"));
                if (answer == null) continue;
                postReply(m.getInt("c"), answer);
            } catch (Exception e) {
                if (!running) break;
                String why = String.valueOf(e.getMessage());
                if (!wasDown) Log.add("Relay connection problem, retrying: " + why
                        + (why.contains("abort") || why.contains("reset") ? " (Android cut the connection: set Phone Pilot's Battery to Unrestricted"
                           + " and allow background data, or keep the phone unlocked)" : ""));
                wasDown = true;
                PilotService.sleep(backoff);
                backoff = Math.min(backoff * 2, 10000);
            }
        }
    }

    private void postReply(int c, String answer) throws Exception {
        byte[] data = new JSONObject().put("c", c).put("p", answer).toString().getBytes(StandardCharsets.UTF_8);
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(server + "/reply/" + cfId).openConnection();
                h.setRequestMethod("POST");
                h.setConnectTimeout(20000);
                h.setReadTimeout(60000);
                h.setDoOutput(true);
                h.setFixedLengthStreamingMode(data.length);
                h.setRequestProperty("Content-Type", "application/json");
                h.setRequestProperty("User-Agent", "PhonePilot/0.26");
                OutputStream os = h.getOutputStream();
                os.write(data);
                os.close();
                int code = h.getResponseCode();
                h.disconnect();
                if (code == 200) return;
                throw new Exception("relay reply failed: " + code);
            } catch (Exception e) {
                if (attempt == 2 || !running) throw e;
                PilotService.sleep(1000);
            }
        }
    }

    // ------------------------------------------------------------------ relay HTTP

    /** Message text, or the attachment's contents when the relay stored a long message as a file. */
    private String body(JSONObject ev) throws Exception {
        JSONObject att = ev.optJSONObject("attachment");
        if (att != null && att.has("url")) {
            URL u = new URL(att.getString("url"));
            URL base = new URL(server);
            boolean schemeOk = "https".equals(u.getProtocol()) || ("http".equals(u.getProtocol()) && "http".equals(base.getProtocol()));
            if (!schemeOk || !u.getHost().equalsIgnoreCase(base.getHost()))
                throw new Exception("attachment is not on the relay server; ignored");
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setInstanceFollowRedirects(false);          // a redirect could lead anywhere
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            if (c.getResponseCode() != 200) { c.disconnect(); throw new Exception("attachment answered " + c.getResponseCode()); }
            String s = readCapped(c.getInputStream());
            c.disconnect();
            return s.trim();
        }
        return ev.optString("message", "").trim();
    }

    /** Reads a response as UTF-8 text, giving up past 8 MB. */
    private static String readCapped(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            b.write(buf, 0, n);
            if (b.size() > MAX_MESSAGE) throw new Exception("relay message over 8 MB; ignored");
        }
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }

    private void publish(String topic, String text) throws Exception {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        HttpURLConnection c = (HttpURLConnection) new URL(server + "/" + topic).openConnection();
        c.setRequestMethod("PUT");
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(data.length);
        if (data.length > 3500) c.setRequestProperty("Filename", "msg.txt"); // big results travel as a file
        c.setRequestProperty("Cache", "yes");
        auth(c);
        OutputStream os = c.getOutputStream();
        os.write(data);
        os.close();
        int code = c.getResponseCode();
        c.disconnect();
        if (code != 200) throw new Exception("relay publish failed: " + code + (code == 429 ? " (relay message limit reached; add an access token)" : ""));
    }

    private void auth(HttpURLConnection c) {
        if (!token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token);
    }

    // ------------------------------------------------------------------ crypto

    /** AES-GCM associated data: direction ("cmd" computer to phone, "res" phone to computer) and room. */
    private byte[] aad(String direction) {
        return ("phonepilot-relay-v2|" + direction + "|" + cfId).getBytes(StandardCharsets.UTF_8);
    }

    private String encrypt(byte[] plain, byte[] aad) throws Exception {
        byte[] nonce = new byte[12];
        new SecureRandom().nextBytes(nonce);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        if (aad != null) c.updateAAD(aad);
        return Base64.encodeToString(concat(nonce, c.doFinal(plain)), Base64.NO_WRAP);
    }

    private byte[] decrypt(String b64, byte[] aad) throws Exception {
        byte[] all = Base64.decode(b64, Base64.NO_WRAP);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, all, 0, 12));
        if (aad != null) c.updateAAD(aad);
        return c.doFinal(all, 12, all.length - 12);
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] r = new byte[a.length + b.length];
        System.arraycopy(a, 0, r, 0, a.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    static byte[] unhex(String s) {
        if (s.length() % 2 != 0) return new byte[0];
        byte[] r = new byte[s.length() / 2];
        for (int i = 0; i < r.length; i++) r[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return r;
    }
}
