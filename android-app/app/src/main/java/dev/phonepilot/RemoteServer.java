package dev.phonepilot;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Wi-Fi bridge: a tiny HTTP server on the phone so Claude on your computer (Claude Code or
 * Claude Desktop, through phone_app_mcp.py) can use the same phone tools without USB/ADB.
 *
 *   GET  /tools                      -> {"tools": [...]}   tool definitions
 *   POST /call  {"name","input"}     -> {"content": [...], "is_error": bool}
 *   POST /upload?name=app.zip <raw bytes> -> {"file": "...", "bytes": n}   for install_apk file=...
 *
 * The token is never sent. Every request carries X-PP-Time, X-PP-Nonce, X-PP-Body-SHA256 and
 * X-PP-Sig, an HMAC over method, path, time, nonce and body hash (see BridgeSig); the phone checks
 * the signature, the clock window, that the nonce is new, and the body hash once it has read the
 * body. Responses carry X-PP-Resp-Sig so the computer can tell they came from this phone.
 * Only private, loopback and link-local addresses may connect.
 */
public final class RemoteServer {

    public static final int PORT = 8765;
    private static final long WINDOW_S = 120;           // allowed clock difference
    private static final int MAX_NONCES = 4096;
    private static final int MAX_HEADERS = 64;
    private static final int MAX_HEADER_BYTES = 32 * 1024;
    private static final long HEAD_DEADLINE_MS = 10_000;     // accept to the end of the headers, before authentication
    private static final long BODY_DEADLINE_MS = 60_000;     // a non-upload body, once the signature checked out
    private static final int MAX_PER_PEER = 8;               // unauthenticated connections from one address
    private static final long UPLOAD_DEADLINE_MS = 15 * 60_000;
    private static final int READ_TIMEOUT_MS = 30_000;

    private final PilotService svc;
    private volatile ServerSocket server;
    private volatile String token;
    private volatile byte[] key;
    private final ExecutorService pool = new ThreadPoolExecutor(16, 16, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<Runnable>(16), new ThreadPoolExecutor.AbortPolicy());
    private final Map<String, Long> nonces = new LinkedHashMap<>();       // nonce -> time first seen (ms)
    private final Map<String, Integer> perPeer = new HashMap<>();         // address -> open connections
    private final Set<String> refused = new HashSet<>();                  // addresses already logged
    private long lastRefusedLog;

    RemoteServer(PilotService svc) { this.svc = svc; }

    public boolean isRunning() { return server != null; }

    public synchronized void start(String token) throws IOException {
        if (server != null) return;
        this.token = token;
        this.key = BridgeSig.key(token);
        // The nonce memory is kept across stop/start (Stop, the bridge switch, a new token): clearing it would let a
        // request captured just before a restart with the same token be replayed within the clock window.
        final ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress(PORT));
        server = ss;
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                while (!ss.isClosed() && server == ss) {
                    try {
                        final Socket s = ss.accept();
                        if (!BridgeSig.allowedPeer(s.getInetAddress())) {
                            noteRefused(s.getInetAddress());
                            closeQuietly(s);
                            continue;
                        }
                        final String peer = s.getInetAddress().getHostAddress();
                        if (!enter(peer)) { closeQuietly(s); continue; }      // one address can't hold every slot
                        final long accepted = System.currentTimeMillis();
                        try {
                            pool.execute(new Runnable() {
                                @Override public void run() {
                                    handle(s, accepted, peer);
                                }
                            });
                        } catch (RejectedExecutionException busy) {
                            leave(peer);
                            closeQuietly(s);
                        }
                    } catch (IOException e) {
                        if (ss.isClosed() || server != ss) break;
                        try { Thread.sleep(200); } catch (InterruptedException ie) { break; }   // e.g. out of file handles
                    } catch (RuntimeException e) {
                        try { Thread.sleep(200); } catch (InterruptedException ie) { break; }
                    }
                }
            }
        }, "wifi-bridge");
        t.start();
        Log.add("Wi-Fi bridge listening on port " + PORT);
    }

    public synchronized void stop() {
        ServerSocket ss = server;
        server = null;
        if (ss != null) {
            try { ss.close(); } catch (IOException ignored) { }
            Log.add("Wi-Fi bridge stopped.");
        }
    }

    // --- who may connect ------------------------------------------------------------------------

    private void noteRefused(java.net.InetAddress a) {
        String who = a == null ? "?" : a.getHostAddress();
        long now = System.currentTimeMillis();
        synchronized (refused) {
            if (refused.size() > 64) refused.clear();
            if (now - lastRefusedLog < 5000 || !refused.add(who)) return;   // once per address, and not in a burst
            lastRefusedLog = now;
        }
        Log.add("Wi-Fi bridge: refused a connection from outside the local network (" + who + ").");
    }

    /** Counts an open connection from this address; false (refuse it at once) when it already has MAX_PER_PEER. */
    private boolean enter(String peer) {
        synchronized (perPeer) {
            Integer n = perPeer.get(peer);
            if (n != null && n >= MAX_PER_PEER) return false;
            perPeer.put(peer, n == null ? 1 : n + 1);
            return true;
        }
    }

    private void leave(String peer) {
        synchronized (perPeer) {
            Integer n = perPeer.get(peer);
            if (n == null || n <= 1) perPeer.remove(peer); else perPeer.put(peer, n - 1);
        }
    }

    private static void closeQuietly(Socket s) {
        try { s.close(); } catch (IOException ignored) { }
    }

    // --- one request ----------------------------------------------------------------------------

    /** Reads from the socket but gives up when the overall deadline passes (slow-drip senders). */
    private static final class DeadlineInput extends InputStream {
        private final Socket s;
        private final InputStream in;
        private volatile long deadline;
        DeadlineInput(Socket s, long ms) throws IOException {
            this.s = s;
            this.in = s.getInputStream();
            setDeadlineIn(ms);
        }
        void setDeadlineIn(long ms) { deadline = System.currentTimeMillis() + ms; }
        private void arm() throws IOException {
            long left = deadline - System.currentTimeMillis();
            if (left <= 0) throw new IOException("request took too long");
            s.setSoTimeout((int) Math.min(READ_TIMEOUT_MS, left));
        }
        @Override public int read() throws IOException { arm(); return in.read(); }
        @Override public int read(byte[] b, int off, int len) throws IOException { arm(); return in.read(b, off, len); }
    }

    private void handle(Socket s, long accepted, String peer) {
        boolean counted = true;         // still counted against the per-peer cap (unauthenticated)
        byte[] k = key;
        String nonce = null;
        boolean authed = false;
        try {
            DeadlineInput raw = new DeadlineInput(s, Math.max(1, accepted + HEAD_DEADLINE_MS - System.currentTimeMillis()));
            InputStream in = new BufferedInputStream(raw);
            int[] budget = { MAX_HEADER_BYTES };
            String requestLine = readLine(in, budget);
            if (requestLine == null) return;
            Map<String, String> headers = new HashMap<>();
            String line;
            int count = 0;
            while ((line = readLine(in, budget)) != null && !line.isEmpty()) {
                if (++count > MAX_HEADERS) throw new IOException("too many headers");
                int c = line.indexOf(':');
                if (c > 0) headers.put(line.substring(0, c).trim().toLowerCase(Locale.US), line.substring(c + 1).trim());
            }
            String[] parts = requestLine.split(" ");
            String method = parts.length > 0 ? parts[0] : "";
            String path = parts.length > 1 ? parts[1] : "/";
            long len = 0;
            try { len = Long.parseLong(headers.containsKey("content-length") ? headers.get("content-length") : "0"); }
            catch (NumberFormatException ignored) { }

            String sig = headers.get("x-pp-sig");
            if (sig == null) {
                respond(s, 401, "{\"error\":\"this Phone Pilot uses signed requests and no longer accepts the token in a "
                        + "header: update phone_app_mcp.py / phonectl.py (or the phone-pilot plugin) on the computer\"}", null, null);
                return;
            }
            String time = headers.get("x-pp-time"), n = headers.get("x-pp-nonce"), bodySha = headers.get("x-pp-body-sha256");
            if (k == null || time == null || n == null || bodySha == null || !n.matches("[0-9a-f]{32,128}")
                    || !bodySha.matches("[0-9a-f]{64}")) {
                respond(s, 401, "{\"error\":\"missing or malformed X-PP-* headers\"}", null, null);
                return;
            }
            if (!BridgeSig.equal(sig, BridgeSig.requestSig(k, method, path, time, n, bodySha))) {
                respond(s, 401, "{\"error\":\"bad signature: the token is wrong or was replaced (ask the user to tap "
                        + "Copy under Computer address in Phone Pilot for the new one)\"}", null, null);
                return;
            }
            long t;
            try { t = Long.parseLong(time); } catch (NumberFormatException e) { t = 0; }
            if (Math.abs(System.currentTimeMillis() / 1000 - t) > WINDOW_S) {
                respond(s, 401, "{\"error\":\"the computer's clock and the phone's clock differ by more than "
                        + WINDOW_S + " seconds; fix the time on one of them\"}", null, null);
                return;
            }
            if (!rememberNonce(n)) {
                respond(s, 401, "{\"error\":\"request repeated or too many requests\"}", null, null);
                return;
            }
            nonce = n;
            authed = true;
            leave(peer);                  // the cap is for unauthenticated connections: a signed caller's parallel calls queue freely
            counted = false;
            raw.setDeadlineIn(BODY_DEADLINE_MS);      // the longer deadlines apply only after the signature checks
            if (Pairing.tokenExpired(svc)) {      // 24 h after it was made (Pairing): no command runs
                respond(s, 401, new JSONObject().put("error", Pairing.expiredMessage(true)).toString(), k, nonce);
                return;
            }

            if ("POST".equals(method) && path.startsWith("/upload")) {
                raw.setDeadlineIn(UPLOAD_DEADLINE_MS);
                upload(s, in, path, len, bodySha, k, nonce);
                return;
            }
            if (len < 0 || len > 1_000_000) { respond(s, 413, "{\"error\":\"too large\"}", k, nonce); return; }
            byte[] body = new byte[(int) len];
            int off = 0;
            while (off < len) {
                int r = in.read(body, off, (int) len - off);
                if (r < 0) break;
                off += r;
            }
            if (!BridgeSig.equal(bodySha, BridgeSig.sha256Hex(body, off))) {
                respond(s, 401, "{\"error\":\"body does not match its signed hash\"}", k, nonce);
                return;
            }
            if ("GET".equals(method) && path.startsWith("/tools")) {
                respond(s, 200, new JSONObject().put("tools", DeviceTools.definitions()).toString(), k, nonce);
            } else if ("POST".equals(method) && path.startsWith("/call")) {
                JSONObject req = new JSONObject(new String(body, 0, off, StandardCharsets.UTF_8));
                String name = req.getString("name");
                JSONObject input = req.optJSONObject("input");
                if (input == null) input = new JSONObject();
                if (svc.agent.isRunning()) {
                    respond(s, 409, "{\"error\":\"the on-phone agent is running; stop it first\"}", k, nonce);
                    return;
                }
                Log.add("Remote: " + name + " " + Log.keys(input));
                svc.keepAwake();
                DeviceTools.Result r = svc.tools.runUnlocked(name, input);
                JSONObject out = new JSONObject();
                out.put("content", r.toContent());
                out.put("is_error", r.isError);
                respond(s, 200, out.toString(), k, nonce);
            } else if ("GET".equals(method) && path.startsWith("/health")) {
                respond(s, 200, "{\"ok\":true}", k, nonce);
            } else {
                respond(s, 404, "{\"error\":\"not found\"}", k, nonce);
            }
        } catch (Exception e) {
            if (authed) {                          // before that, say nothing to an unauthenticated peer
                try { respond(s, 500, new JSONObject().put("error", e.toString()).toString(), k, nonce); }
                catch (Exception ignored) { }
            }
        } finally {
            if (counted) leave(peer);
            try { s.close(); } catch (IOException ignored) { }
        }
    }


    /** A nonce is good once: remembered for twice the clock window; refuses when the cache is full. */
    private boolean rememberNonce(String n) {
        long now = System.currentTimeMillis();
        synchronized (nonces) {
            for (Iterator<Long> it = nonces.values().iterator(); it.hasNext(); ) {
                if (now - it.next() > 2 * WINDOW_S * 1000) it.remove(); else break;   // oldest first
            }
            if (nonces.containsKey(n) || nonces.size() >= MAX_NONCES) return false;
            nonces.put(n, now);
            return true;
        }
    }

    /** Save the raw request body (an .apk or .zip) for install_apk file=NAME. */
    private void upload(Socket s, InputStream in, String path, long len, String signedSha, byte[] k, String nonce)
            throws Exception {
        if (len <= 0) { respond(s, 411, "{\"error\":\"send the file as the body, with Content-Length\"}", k, nonce); return; }
        if (len > Installer.MAX_BYTES) { respond(s, 413, "{\"error\":\"file over " + Installer.mb(Installer.MAX_BYTES) + "\"}", k, nonce); return; }
        String name = "";
        int q = path.indexOf("name=");
        if (q >= 0) {
            name = path.substring(q + 5);
            int amp = name.indexOf('&');
            if (amp >= 0) name = name.substring(0, amp);
            name = java.net.URLDecoder.decode(name, "UTF-8");
        }
        java.io.File f = Installer.newUpload(svc, name);
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        long got = 0;
        byte[] buf = new byte[65536];
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
            while (got < len) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, len - got));
                if (n < 0) break;
                out.write(buf, 0, n);
                md.update(buf, 0, n);
                got += n;
            }
        } catch (IOException e) {
            f.delete();
            throw e;
        }
        if (got < len) {
            f.delete();
            respond(s, 400, "{\"error\":\"upload cut off after " + got + " of " + len + " bytes\"}", k, nonce);
            return;
        }
        if (!BridgeSig.equal(signedSha, BridgeSig.hex(md.digest()))) {
            f.delete();
            respond(s, 401, "{\"error\":\"the file does not match its signed hash; it was not kept\"}", k, nonce);
            return;
        }
        Log.add("Remote: uploaded " + f.getName() + " (" + Installer.mb(got) + ")");
        respond(s, 200, new JSONObject().put("file", f.getName()).put("bytes", got).toString(), k, nonce);
    }

    /** One header line; throws when a line or the headers together are too long. */
    private static String readLine(InputStream in, int[] budget) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (--budget[0] < 0 || b.size() > 8192) throw new IOException("headers too large");
            if (c == '\n') break;
            if (c != '\r') b.write(c);
        }
        if (c == -1 && b.size() == 0) return null;
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }

    /** Signed with the request's nonce when the request was authenticated (k and nonce non-null). */
    private static void respond(Socket s, int code, String json, byte[] k, String nonce) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + code + " " + (code == 200 ? "OK" : "Error") + "\r\n"
                + "Content-Type: application/json\r\nContent-Length: " + body.length + "\r\n";
        if (k != null && nonce != null) {
            head += "X-PP-Resp-Sig: " + BridgeSig.responseSig(k, nonce, code, BridgeSig.sha256Hex(body, body.length)) + "\r\n";
        }
        head += "Connection: close\r\n\r\n";
        OutputStream out = s.getOutputStream();
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(body);
        out.flush();
    }
}
