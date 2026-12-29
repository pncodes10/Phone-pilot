package dev.phonepilot;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.SecureRandom;

/**
 * Pairing codes: the relay key ("pairing", 64 hex characters, which also gives the relay topic) and the Wi-Fi bridge
 * token ("token"). Both are made on the phone with SecureRandom, kept in the app's private SharedPreferences and handed
 * to Claude only when the user taps Copy or Share.
 *
 * Each expires 24 hours after it was made ("pairingAt", "tokenAt"). Codes from before this existed count as made when
 * the updated app first ran. After expiry the phone runs no command for that code: the relay answers every command,
 * encrypted with the old key, with EXPIRED; the bridge answers 401 with it. Copy and Share make a new code when the
 * current one has expired. "Forget this computer" replaces both at once (new key and topic, new token) and stops any
 * run; nothing else is needed, since it only removes access.
 */
final class Pairing {
    private Pairing() { }

    static final long LIFETIME_MS = 24L * 60 * 60 * 1000;
    static final String EXPIRED_PREFIX = "Pairing expired: ";

    static String expiredMessage(boolean bridge) {
        return EXPIRED_PREFIX + "this Phone Pilot " + (bridge ? "bridge token" : "pairing code") + " is more than 24 hours "
                + "old (or the user replaced it), so the phone no longer runs its commands. Nothing was done. Tell the "
                + "user the code expired and ask them to tap " + (bridge ? "Copy under Computer address" : "Share")
                + " in Phone Pilot for a new code and give it to you, or to update it with /plugin configure "
                + "phone-pilot@phone-pilot. Don't guess or reuse an old code.";
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("pilot", Context.MODE_PRIVATE); }

    /** Makes missing codes; a code without a creation time (from before expiry existed) counts as made now. */
    static synchronized void ensure(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        SharedPreferences.Editor e = p.edit();
        if (!p.contains("pairing")) e.putString("pairing", RelayClient.newPairingCode()).putLong("pairingAt", now);
        else if (!p.contains("pairingAt")) e.putLong("pairingAt", now);
        if (!p.contains("token")) e.putString("token", newToken()).putLong("tokenAt", now);
        else if (!p.contains("tokenAt")) e.putLong("tokenAt", now);
        e.apply();
    }

    static long relayLeftMs(Context c) {
        return prefs(c).getLong("pairingAt", System.currentTimeMillis()) + LIFETIME_MS - System.currentTimeMillis();
    }

    static long tokenLeftMs(Context c) {
        return prefs(c).getLong("tokenAt", System.currentTimeMillis()) + LIFETIME_MS - System.currentTimeMillis();
    }

    static boolean relayExpired(Context c) { return relayLeftMs(c) <= 0; }

    static boolean tokenExpired(Context c) { return tokenLeftMs(c) <= 0; }

    /** "Code expires in 5 h", "... in 40 min", or that it has expired. */
    static String expiresText(long leftMs, String what) {
        if (leftMs <= 0) return what + " expired: tap Share for a new one";
        long min = (leftMs + 59_999) / 60_000;
        return what + " expires in " + (min >= 120 ? (min / 60) + " h" : min >= 60 ? "1 h " + (min - 60) + " min" : min + " min");
    }

    /** A new relay key (new topic). Relay mode, if on, switches to it at once, so the old code gets no answer. */
    static synchronized void newRelayCode(Context c) {
        SharedPreferences p = prefs(c);
        p.edit().putString("pairing", RelayClient.newPairingCode()).putLong("pairingAt", System.currentTimeMillis()).apply();
        PilotService s = PilotService.get();
        if (s != null && s.relay.isRunning()) {
            s.relay.stop();
            try {
                s.relay.start(p.getString("relayServer", RelayClient.DEFAULT_SERVER).trim(), p.getString("pairing", ""),
                        p.getString("relayToken", "").trim());
            } catch (Exception e) { Log.add("Could not restart relay mode with the new code: " + e.getMessage()); }
        }
        Log.add("New pairing code made; the old one no longer works.");
    }

    /** A new bridge token. The bridge, if on, switches to it at once. */
    static synchronized void newBridgeToken(Context c) {
        SharedPreferences p = prefs(c);
        p.edit().putString("token", newToken()).putLong("tokenAt", System.currentTimeMillis()).apply();
        PilotService s = PilotService.get();
        if (s != null && s.remote.isRunning()) {
            s.remote.stop();
            try { s.remote.start(p.getString("token", "")); }
            catch (Exception e) { Log.add("Could not restart the bridge with the new token: " + e.getMessage()); }
        }
        Log.add("New bridge token made; the old one no longer works.");
    }

    /** Copy / Share of the pairing code: a new one first when it has expired. True when it was replaced. */
    static boolean renewRelayIfExpired(Context c) {
        if (!relayExpired(c)) return false;
        newRelayCode(c);
        return true;
    }

    static boolean renewTokenIfExpired(Context c) {
        if (!tokenExpired(c)) return false;
        newBridgeToken(c);
        return true;
    }

    /** "Forget this computer": new key and topic, new bridge token, and any run stops. No biometric: it only removes access. */
    static void forget(Context c) {
        newRelayCode(c);
        newBridgeToken(c);
        PilotService s = PilotService.get();
        if (s != null) {
            s.tools.cancelScript();
            s.installer.cancel("Forget this computer was tapped.");
            s.panel.setPaused(false);
            s.panel.setTask("");
            s.panel.setPlan(new java.util.ArrayList<String>());
            s.panel.clearAsk();
        }
        Log.add("Forgot this computer: the old pairing code and bridge token no longer work.");
    }

    static String newToken() {
        byte[] b = new byte[18];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
