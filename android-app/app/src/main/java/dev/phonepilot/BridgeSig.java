package dev.phonepilot;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Request signing for the Wi-Fi bridge (the token itself is never sent). Mirrored by phonectl.py
 * (bridge_key, bridge_request_sig, bridge_response_sig); scripts/check_bridge_sig.py keeps them equal.
 *
 *   key  = HMAC-SHA256(token, "phonepilot-bridge-v1")
 *   sig  = hex HMAC-SHA256(key, METHOD \n PATH?QUERY \n TIME \n NONCE \n BODY_SHA256_HEX)
 *   resp = hex HMAC-SHA256(key, "resp" \n NONCE \n STATUS \n SHA256_HEX(response body))
 */
final class BridgeSig {
    private BridgeSig() { }

    static byte[] hmac(byte[] key, String data) {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(key, "HmacSHA256"));
            return m.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] key(String token) {
        return hmac(token.getBytes(StandardCharsets.UTF_8), "phonepilot-bridge-v1");
    }

    static String hex(byte[] b) {
        char[] d = "0123456789abcdef".toCharArray();
        char[] o = new char[b.length * 2];
        for (int i = 0; i < b.length; i++) { o[2 * i] = d[(b[i] >> 4) & 15]; o[2 * i + 1] = d[b[i] & 15]; }
        return new String(o);
    }

    static String sha256Hex(byte[] body, int len) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(body, 0, len);
            return hex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String requestSig(byte[] key, String method, String path, String time, String nonce, String bodySha) {
        return hex(hmac(key, method + "\n" + path + "\n" + time + "\n" + nonce + "\n" + bodySha));
    }

    static String responseSig(byte[] key, String nonce, int status, String bodySha) {
        return hex(hmac(key, "resp\n" + nonce + "\n" + status + "\n" + bodySha));
    }

    /** Constant-time compare of two ASCII strings. */
    static boolean equal(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    /** Loopback, 10/8, 172.16/12, 192.168/16, 100.64/10 (CGNAT), 169.254/16, fe80::/10 and fc00::/7. */
    static boolean allowedPeer(java.net.InetAddress a) {
        if (a == null) return false;
        byte[] b = a.getAddress();
        if (b.length == 16) {                                  // ::ffff:a.b.c.d is really IPv4
            boolean mapped = true;
            for (int i = 0; i < 10; i++) if (b[i] != 0) mapped = false;
            if (mapped && (b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff) {
                b = new byte[] { b[12], b[13], b[14], b[15] };
            }
        }
        if (b.length == 4) {
            int o0 = b[0] & 0xff, o1 = b[1] & 0xff;
            return o0 == 127 || o0 == 10 || (o0 == 172 && o1 >= 16 && o1 <= 31) || (o0 == 192 && o1 == 168)
                    || (o0 == 100 && o1 >= 64 && o1 <= 127) || (o0 == 169 && o1 == 254);
        }
        if (b.length == 16) {
            int o0 = b[0] & 0xff, o1 = b[1] & 0xff;
            boolean loopback = true;
            for (int i = 0; i < 15; i++) if (b[i] != 0) loopback = false;
            if (loopback && b[15] == 1) return true;           // ::1
            return (o0 & 0xfe) == 0xfc || (o0 == 0xfe && (o1 & 0xc0) == 0x80);
        }
        return false;
    }
}
