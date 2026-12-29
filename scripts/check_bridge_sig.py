#!/usr/bin/env python3
"""Checks the Wi-Fi bridge's request/response signing in phonectl.py against fixed test vectors.

The vectors were computed from the string formats BridgeSig.java uses (see
android-app/.../BridgeSig.java); if either side changes its format this fails. Also checks that the
Java source still contains the same format strings, and runs an end-to-end signed request against a
tiny stand-in server that verifies like the phone does (bad signature, replay, wrong body, unsigned
reply are all refused).
"""
import hashlib
import hmac
import http.server
import json
import os
import shutil
import subprocess
import sys
import tempfile
import threading

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
import phonectl  # noqa: E402

TOKEN = "0123456789abcdef"
NONCE = "00112233445566778899aabbccddeeff"
BODY = b'{"name":"get_screen","input":{}}'
BODY_SHA = hashlib.sha256(BODY).hexdigest()

# Expected values (independent of phonectl: built here from the documented formulas).
KEY = hmac.new(TOKEN.encode(), b"phonepilot-bridge-v1", hashlib.sha256).digest()
EXPECT_REQ = hmac.new(KEY, f"POST\n/call\n1700000000\n{NONCE}\n{BODY_SHA}".encode(), hashlib.sha256).hexdigest()
EXPECT_RESP = hmac.new(KEY, f"resp\n{NONCE}\n200\n{hashlib.sha256(b'{}').hexdigest()}".encode(),
                       hashlib.sha256).hexdigest()
# Hardcoded copies, so an accidental change to the formulas above is caught too.
KEY_HEX = "feccb780451e0ae7158697c225fda642699198b2f16c2ac84bd249fe33e55ab1"
REQ_SIG = "c174a0150cb9cbc2e4c6d7c65e5108d62e24ae5c9028e8b1b4f38696376bde9d"
RESP_SIG = "17832833764b984fb0f8679e37c776057068c278ae8e0976740d078e05414bd9"

failed = []


def check(name, cond):
    if not cond:
        failed.append(name)
        print("FAIL", name)


check("key", phonectl.bridge_key(TOKEN) == KEY and KEY.hex() == KEY_HEX)
check("request sig", phonectl.bridge_request_sig(KEY, "POST", "/call", "1700000000", NONCE, BODY_SHA) == EXPECT_REQ == REQ_SIG)
check("response sig", phonectl.bridge_response_sig(KEY, NONCE, 200, b"{}") == EXPECT_RESP == RESP_SIG)

# The Java side must use the same formats.
java = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "android-app", "app", "src", "main",
                         "java", "dev", "phonepilot", "BridgeSig.java"), encoding="utf-8").read()
check("java key label", '"phonepilot-bridge-v1"' in java)
check("java request format", 'method + "\\n" + path + "\\n" + time + "\\n" + nonce + "\\n" + bodySha' in java)
check("java response format", '"resp\\n" + nonce + "\\n" + status + "\\n" + bodySha' in java)

# With a JDK available, run the real BridgeSig.java on the same inputs (it has no Android dependencies).
if shutil.which("javac") and shutil.which("java"):
    HARNESS = (
        "package dev.phonepilot;\nimport java.nio.charset.StandardCharsets;\n"
        "public class Harness { public static void main(String[] a) throws Exception {\n"
        "  byte[] k = BridgeSig.key(a[0]);\n"
        "  byte[] body = a[2].getBytes(StandardCharsets.UTF_8);\n"
        "  System.out.println(BridgeSig.hex(k));\n"
        "  System.out.println(BridgeSig.requestSig(k, \"POST\", \"/call\", \"1700000000\", a[1],\n"
        "      BridgeSig.sha256Hex(body, body.length)));\n"
        "  byte[] e = \"{}\".getBytes(StandardCharsets.UTF_8);\n"
        "  System.out.println(BridgeSig.responseSig(k, a[1], 200, BridgeSig.sha256Hex(e, e.length)));\n"
        "}}\n")
    with tempfile.TemporaryDirectory() as d:
        os.makedirs(os.path.join(d, "dev", "phonepilot"))
        HJ = os.path.join(d, "dev", "phonepilot", "Harness.java")
        with open(HJ, "w") as f:
            f.write(HARNESS)
        src = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "android-app", "app", "src", "main",
                           "java", "dev", "phonepilot", "BridgeSig.java")
        c = subprocess.run(["javac", "-d", d, src, HJ], capture_output=True, text=True)
        check("java compiles", c.returncode == 0 or print(c.stderr))
        if c.returncode == 0:
            r = subprocess.run(["java", "-cp", d, "dev.phonepilot.Harness", TOKEN, NONCE, BODY.decode()], capture_output=True, text=True)
            check("java matches python", r.stdout.split() == [KEY_HEX, REQ_SIG, RESP_SIG])
else:
    print("(no JDK: skipped running BridgeSig.java)")


class Phone(http.server.BaseHTTPRequestHandler):
    """Verifies requests the way RemoteServer does, replies signed (or not, when mode says so)."""
    seen = set()
    mode = "good"

    def log_message(self, *a):
        pass

    def _serve(self):
        n = int(self.headers.get("Content-Length") or 0)
        body = self.rfile.read(n)
        h = self.headers
        want = phonectl.bridge_request_sig(KEY, self.command, self.path, h.get("X-PP-Time"), h.get("X-PP-Nonce"),
                                           h.get("X-PP-Body-SHA256"))
        nonce = h.get("X-PP-Nonce")
        ok = (hmac.compare_digest(want, h.get("X-PP-Sig") or "") and nonce not in Phone.seen
              and h.get("X-PP-Body-SHA256") == hashlib.sha256(body).hexdigest() and "Authorization" not in h)
        Phone.seen.add(nonce)
        out = json.dumps({"ok": True, "echo": len(body)} if ok else {"error": "bad signature"}).encode()
        code = 200 if ok else 401
        self.send_response(code)
        self.send_header("Content-Length", str(len(out)))
        if Phone.mode == "good" and ok:
            self.send_header("X-PP-Resp-Sig", phonectl.bridge_response_sig(KEY, nonce, code, out))
        elif Phone.mode == "tampered":
            self.send_header("X-PP-Resp-Sig", phonectl.bridge_response_sig(KEY, nonce, code, out + b" "))
        self.end_headers()
        self.wfile.write(out)

    do_GET = do_POST = _serve


srv = http.server.HTTPServer(("127.0.0.1", 0), Phone)
threading.Thread(target=srv.serve_forever, daemon=True).start()
target = f"bridge:http://127.0.0.1:{srv.server_port}#{TOKEN}"

check("signed POST accepted", json.loads(phonectl._bridge_request(target, "POST", "/call", BODY))["echo"] == len(BODY))
check("signed GET with query accepted", b"ok" in phonectl._bridge_request(target, "GET", "/tools?x=1%202"))
tmp = os.path.join(os.path.dirname(os.path.abspath(__file__)), "_bridge_sig_upload.tmp")
try:
    with open(tmp, "wb") as f:
        f.write(os.urandom(300000))
    check("signed file upload accepted", json.loads(phonectl._bridge_request(target, "POST", "/upload?name=a", file=tmp))["echo"] == 300000)
finally:
    os.path.exists(tmp) and os.remove(tmp)


def refused(t, *a, **k):
    try:
        phonectl._bridge_request(t, *a, **k)
    except SystemExit:
        return True
    return False


check("wrong token refused", refused(f"bridge:http://127.0.0.1:{srv.server_port}#wrongtoken", "GET", "/tools"))
Phone.mode = "none"
check("unsigned answer refused", refused(target, "GET", "/tools"))
Phone.mode = "tampered"
check("tampered answer refused", refused(target, "GET", "/tools"))
srv.shutdown()

if failed:
    sys.exit(1)
print("bridge signing ok")
