"""
phonectl.py - send one command to a phone running Phone Pilot, or run a test script on it.

This is how an AI agent (e.g. in a chat with a code sandbox) controls the phone without an
API key: it runs this script once per action.

    python phonectl.py PAIRING get_screen
    python phonectl.py PAIRING tap_id 5
    python phonectl.py PAIRING wait_for text="Saved" timeout=5
    python phonectl.py PAIRING type_text '{"text": "Box A", "id": 3}'
    python phonectl.py PAIRING screenshot --out shot.jpg
    python phonectl.py PAIRING install_apk app/build/app-debug.apk package=com.example.app   # or a .zip, or an https:// link
    python phonectl.py run test.yaml            # replay a test script, no AI agent needed

PAIRING is the text the app shows, e.g. "phonepilot:https://ntfy.sh#3fa9..." or
"bridge:https://ADDRESS#TOKEN" or, for the Cloudflare relay (relay-worker/), "phonepilot:cf:https://NAME.workers.dev#HEXKEY". You can also put it in the PHONE_PAIRING environment variable and
pass "-" or leave it out.

Arguments are JSON, or key=value pairs (values are read as JSON when they parse, else as text).
A bare value goes to the tool's main parameter: tap_id 5, launch_app Settings, scroll down.

Test scripts (YAML):

    app: com.example.storageplanner
    steps:
      - launch
      - tap: "Add item"
      - type: "Box A"
      - tap: "Save"
      - assert_visible: "Box A"

Each step prints PASS or FAIL with its time; a failing step saves a screenshot and the screen
text next to the script. See README.md for every step type.

Needs: Python 3.9+ and nothing else. `cryptography` (faster) and PyYAML are used if installed.
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import hmac
import json
import os
import secrets
import sys
import re
import time
import urllib.error
import urllib.parse
import urllib.request

try:  # used when installed (faster); otherwise the built-in version below does the same job
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
except ImportError:
    AESGCM = None


# --- AES-256-GCM in plain Python, so relay mode needs nothing installed -------------------------
# Same algorithm and format as the phone (javax.crypto "AES/GCM/NoPadding", 12-byte nonce,
# 16-byte tag). Checked against the cryptography package in scripts/check_aesgcm.py.

def _aes_tables():
    sbox = [0] * 256
    p = q = 1
    while True:  # standard S-box construction
        p = p ^ ((p << 1) & 0xFF) ^ (0x1B if p & 0x80 else 0)
        q ^= q << 1
        q ^= q << 2
        q ^= q << 4
        q &= 0xFF
        if q & 0x80:
            q ^= 0x09
        x = q ^ ((q << 1) | (q >> 7)) ^ ((q << 2) | (q >> 6)) ^ ((q << 3) | (q >> 5)) ^ ((q << 4) | (q >> 4))
        sbox[p] = (x ^ 0x63) & 0xFF
        if p == 1:
            break
    sbox[0] = 0x63
    te = [[0] * 256 for _ in range(4)]
    for i, s in enumerate(sbox):
        s2 = ((s << 1) ^ (0x1B if s & 0x80 else 0)) & 0xFF
        w = (s2 << 24) | (s << 16) | (s << 8) | (s2 ^ s)
        for k in range(4):
            te[k][i] = w
            w = ((w >> 8) | (w << 24)) & 0xFFFFFFFF
    return sbox, te


_SBOX, _TE = None, None


class _PyAESGCM:
    def __init__(self, key: bytes):
        global _SBOX, _TE
        if _SBOX is None:
            _SBOX, _TE = _aes_tables()
        if len(key) != 32:
            raise ValueError("AES-256 key must be 32 bytes")
        sb = _SBOX
        w = [int.from_bytes(key[i:i + 4], "big") for i in range(0, 32, 4)]
        rcon = 1
        for i in range(8, 60):
            t = w[i - 1]
            if i % 8 == 0:
                t = ((t << 8) | (t >> 24)) & 0xFFFFFFFF
                t = (sb[t >> 24] << 24) | (sb[(t >> 16) & 255] << 16) | (sb[(t >> 8) & 255] << 8) | sb[t & 255]
                t ^= rcon << 24
                rcon = ((rcon << 1) ^ (0x1B if rcon & 0x80 else 0)) & 0xFF
            elif i % 8 == 4:
                t = (sb[t >> 24] << 24) | (sb[(t >> 16) & 255] << 16) | (sb[(t >> 8) & 255] << 8) | sb[t & 255]
            w.append(w[i - 8] ^ t)
        self._rk = w
        h = int.from_bytes(self._block(bytes(16)), "big")
        # GHASH: multiplying by H is linear, so precompute H * (each byte value at each position).
        v, bits, r = h, [], 0xE1 << 120
        for _ in range(128):
            bits.append(v)
            v = (v >> 1) ^ r if v & 1 else v >> 1
        self._mt = []
        for j in range(16):
            t = [0] * 256
            for b in range(1, 256):
                low = b & -b
                t[b] = t[b ^ low] ^ bits[8 * j + 7 - (low.bit_length() - 1)]
            self._mt.append(t)

    def _block(self, blk: bytes) -> bytes:
        rk, (t0, t1, t2, t3), sb = self._rk, _TE, _SBOX
        s0 = int.from_bytes(blk[0:4], "big") ^ rk[0]
        s1 = int.from_bytes(blk[4:8], "big") ^ rk[1]
        s2 = int.from_bytes(blk[8:12], "big") ^ rk[2]
        s3 = int.from_bytes(blk[12:16], "big") ^ rk[3]
        for r in range(4, 56, 4):
            s0, s1, s2, s3 = (
                t0[s0 >> 24] ^ t1[(s1 >> 16) & 255] ^ t2[(s2 >> 8) & 255] ^ t3[s3 & 255] ^ rk[r],
                t0[s1 >> 24] ^ t1[(s2 >> 16) & 255] ^ t2[(s3 >> 8) & 255] ^ t3[s0 & 255] ^ rk[r + 1],
                t0[s2 >> 24] ^ t1[(s3 >> 16) & 255] ^ t2[(s0 >> 8) & 255] ^ t3[s1 & 255] ^ rk[r + 2],
                t0[s3 >> 24] ^ t1[(s0 >> 16) & 255] ^ t2[(s1 >> 8) & 255] ^ t3[s2 & 255] ^ rk[r + 3])
        out = bytearray(16)
        for i, (a, b, c, d) in enumerate(((s0, s1, s2, s3), (s1, s2, s3, s0), (s2, s3, s0, s1), (s3, s0, s1, s2))):
            out[4 * i:4 * i + 4] = (((sb[a >> 24] << 24) | (sb[(b >> 16) & 255] << 16) |
                                     (sb[(c >> 8) & 255] << 8) | sb[d & 255]) ^ rk[56 + i]).to_bytes(4, "big")
        return bytes(out)

    def _ghash(self, aad: bytes, ct: bytes) -> int:
        mt, y = self._mt, 0
        for data in (aad, ct):
            for i in range(0, len(data), 16):
                x = y ^ int.from_bytes(data[i:i + 16].ljust(16, b"\0"), "big")
                y = 0
                for j in range(16):
                    y ^= mt[j][(x >> (120 - 8 * j)) & 255]
        x = y ^ ((len(aad) * 8) << 64 | len(ct) * 8)
        y = 0
        for j in range(16):
            y ^= mt[j][(x >> (120 - 8 * j)) & 255]
        return y

    def _ctr(self, nonce: bytes, data: bytes) -> bytes:
        n = len(data)
        if not n:
            return b""
        stream = b"".join(self._block(nonce + (c + 2).to_bytes(4, "big")) for c in range((n + 15) // 16))[:n]
        return (int.from_bytes(data, "big") ^ int.from_bytes(stream, "big")).to_bytes(n, "big")

    def _tag(self, nonce: bytes, aad: bytes, ct: bytes) -> bytes:
        s = int.from_bytes(self._block(nonce + b"\0\0\0\1"), "big") ^ self._ghash(aad, ct)
        return s.to_bytes(16, "big")

    def encrypt(self, nonce: bytes, data: bytes, aad) -> bytes:
        if len(nonce) != 12:
            raise ValueError("nonce must be 12 bytes")
        ct = self._ctr(nonce, data)
        return ct + self._tag(nonce, aad or b"", ct)

    def decrypt(self, nonce: bytes, data: bytes, aad) -> bytes:
        if len(nonce) != 12 or len(data) < 16:
            raise ValueError("Message could not be decrypted (wrong pairing code?)")
        ct, tag = data[:-16], data[-16:]
        if not hmac.compare_digest(self._tag(nonce, aad or b"", ct), tag):
            raise ValueError("Message could not be decrypted (wrong pairing code?)")
        return self._ctr(nonce, ct)


_ciphers: dict = {}


def parse_pairing(text: str) -> tuple[str, bytes, str]:
    """Returns (server, key, access_token). Format: phonepilot:SERVER[?auth=TOKEN]#HEXKEY"""
    text = text.strip()
    if text.startswith("phonepilot:"):
        text = text[len("phonepilot:"):]
    server, _, code = text.rpartition("#")
    token = ""
    if "?auth=" in server:
        server, _, token = server.partition("?auth=")
    key = bytes.fromhex(code)
    if len(key) != 32 or not server.startswith("http"):
        raise SystemExit("Bad pairing code. Copy it again from the Phone Pilot app.")
    return server.rstrip("/"), key, token.strip()


def topic_id(key: bytes) -> str:
    return "pp" + hashlib.sha256(b"phonepilot-topic" + key).hexdigest()[:30]


def _aes(key: bytes):
    if AESGCM is not None:
        return AESGCM(key)
    c = _ciphers.get(key)
    if c is None:
        c = _ciphers[key] = _PyAESGCM(key)
    return c


def relay_aad(key: bytes, direction: str) -> bytes:
    """Bound into every relay message (AES-GCM associated data): which way it goes and which room it is for, so a
    command can't be passed off as an answer (or the reverse) and a message can't move to another room.
    direction is "cmd" (computer to phone) or "res" (phone to computer)."""
    return f"phonepilot-relay-v2|{direction}|{topic_id(key)}".encode()


def encrypt(key: bytes, data: bytes, aad: bytes | None = None) -> str:
    nonce = secrets.token_bytes(12)
    return base64.b64encode(nonce + _aes(key).encrypt(nonce, data, aad)).decode()


def decrypt(key: bytes, b64: str, aad: bytes | None = None) -> bytes:
    raw = base64.b64decode(b64)
    return _aes(key).decrypt(raw[:12], raw[12:], aad)


def _command(key: bytes, req_id: str, name: str, args: dict) -> str:
    return encrypt(key, json.dumps({"id": req_id, "t": int(time.time()), "name": name, "input": args}).encode(),
                   relay_aad(key, "cmd"))


def _open_answer(key: bytes, blob: str, req_id: str) -> dict:
    """Decrypts a relay answer and checks it is the phone's answer to this command. Raises ValueError when the
    blob isn't a valid v2 answer (wrong key, wrong direction, tampered); SystemExit when it is an old-format
    answer from a Phone Pilot app that needs updating."""
    try:
        res = json.loads(decrypt(key, blob, relay_aad(key, "res")))
    except Exception:  # noqa: BLE001
        try:
            old = json.loads(decrypt(key, blob))
        except Exception:  # noqa: BLE001
            raise ValueError("not decryptable") from None
        if isinstance(old, dict) and old.get("id") == req_id:
            raise SystemExit("The phone answered in the old relay format: update the Phone Pilot app on the phone "
                             "(Check for updates in the app), then try again. " + REINSTALL_HINT + " The answer was not used.")
        raise ValueError("old-format message for another command")
    if not isinstance(res, dict) or "name" in res or "input" in res:
        raise ValueError("not an answer")      # a command reflected back, or junk
    if res.get("id") != req_id:
        raise ValueError("answer to a different command")
    return res


MAX_ATTACHMENT = 8 * 1024 * 1024


class _SameHostRedirect(urllib.request.HTTPRedirectHandler):
    def __init__(self, allowed):
        self.allowed = allowed

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        if not self.allowed(newurl):
            raise urllib.error.URLError(f"refused a redirect to {urllib.parse.urlsplit(newurl).hostname}")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def _fetch_attachment(url: str, server: str, timeout: float) -> bytes:
    """An ntfy attachment, fetched only from the configured ntfy server's own host (https, or http when that
    server is itself http), without following redirects elsewhere, and at most 8 MB."""
    srv = urllib.parse.urlsplit(server)

    def allowed(u: str) -> bool:
        p = urllib.parse.urlsplit(u)
        return ((p.scheme == "https" or (p.scheme == "http" and srv.scheme == "http"))
                and (p.hostname or "").lower() == (srv.hostname or "").lower() != "")

    if not allowed(url):
        raise ValueError("attachment is not on the relay server")
    with urllib.request.build_opener(_SameHostRedirect(allowed)).open(url, timeout=timeout) as r:
        data = r.read(MAX_ATTACHMENT + 1)
    if len(data) > MAX_ATTACHMENT:
        raise ValueError("attachment too large")
    return data


_opener = urllib.request.build_opener()
_direct = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def _opener_for(url: str):
    """A phone on the local network (192.168.x.x, 10.x, localhost, *.local) is reached directly, never
    through an HTTP proxy; tunnels and relays use the environment's proxy settings."""
    import ipaddress
    host = (urllib.parse.urlsplit(url).hostname or "").lower()
    if host == "localhost" or host.endswith(".local"):
        return _direct
    try:
        ip = ipaddress.ip_address(host)
        return _direct if (ip.is_private or ip.is_loopback or ip.is_link_local) else _opener
    except ValueError:
        return _opener


def call(pairing: str, name: str, args: dict, timeout: float = 90) -> dict:
    server, key, token = parse_pairing(pairing)
    auth = {"Authorization": f"Bearer {token}"} if token else {}
    tid = topic_id(key)
    req_id = secrets.token_hex(6)
    since = int(time.time()) - 2
    body = _command(key, req_id, name, args)
    data = body.encode()
    headers = {"Cache": "yes", **auth}
    if len(data) > 3500:
        headers["Filename"] = "msg.txt"
    _opener.open(urllib.request.Request(f"{server}/{tid}-cmd", data=data, method="PUT", headers=headers), timeout=30).read()

    deadline = time.time() + timeout
    url = f"{server}/{tid}-res/json?since={since}"
    while time.time() < deadline:
        try:
            with _opener.open(urllib.request.Request(url, headers=auth), timeout=min(60, max(5, deadline - time.time()))) as r:
                for line in r:
                    line = line.strip()
                    if not line:
                        continue
                    ev = json.loads(line)
                    if ev.get("event") != "message":
                        continue
                    payload = ev.get("message", "")
                    try:
                        if ev.get("attachment", {}).get("url"):
                            payload = _fetch_attachment(ev["attachment"]["url"], server, 60).decode()
                        return _open_answer(key, payload.strip(), req_id)
                    except (ValueError, OSError):
                        pass    # not an answer to this command (or not from this phone): skip it
                    url = f"{server}/{tid}-res/json?since={ev['id']}"
                    if time.time() > deadline:
                        break
        except (TimeoutError, OSError):
            continue
    raise SystemExit(f"No answer from the phone within {timeout:.0f}s. Is relay mode on and the phone online? "
                     f"An expired or replaced pairing code is another possible cause, and so is a Phone Pilot app "
                     f"older than this phonectl (it can't read the new message format: update the app; {REINSTALL_HINT}). {EXPIRED_HINT}")


def call_cf(pairing: str, name: str, args: dict, timeout: float = 90) -> dict:
    """Cloudflare relay mode (relay-worker/): one POST that the Worker holds open until the phone has answered.
    pairing = "phonepilot:cf:https://NAME.workers.dev#HEXKEY"; the Worker only ever sees encrypted text."""
    server, key, _ = parse_pairing(pairing.strip().replace("phonepilot:cf:", "phonepilot:", 1))
    req_id = secrets.token_hex(6)
    body = _command(key, req_id, name, args)
    req = urllib.request.Request(f"{server}/ctl/{topic_id(key)}?wait={int(timeout)}", data=body.encode(), method="POST",
                                 headers={"Content-Type": "text/plain", "User-Agent": "phonectl/1"})
    try:
        with _opener.open(req, timeout=timeout + 15) as r:
            blob = r.read().decode().strip()
    except urllib.error.HTTPError as e:
        msg = e.read().decode(errors="replace")[:200]
        hint = {503: " (In Phone Pilot: is relay mode on, and is the phone online and unlocked? An expired or replaced "
                     "pairing code is another possible cause: " + EXPIRED_HINT + ")",
                504: " (The phone didn't answer in time. An expired or replaced pairing code is one possible cause, "
                     "and so is a Phone Pilot app older than this phonectl (update the app; " + REINSTALL_HINT + "): " + EXPIRED_HINT + ")",
                429: " (Too many commands in the last minute; wait about 30 s.)",
                403: " (Blocked before reaching the relay: check that this environment allows the relay's address.)"}.get(e.code, "")
        raise SystemExit(f"Relay answered {e.code}: {msg}{hint}")
    except urllib.error.URLError as e:
        raise SystemExit(f"Could not reach the relay at {server}: {e.reason}. If this is a cloud agent session (e.g. Claude Code on the web), add the "
                         f"relay's address ({urllib.parse.urlparse(server).hostname}) to the environment's allowed domains.")
    try:
        return _open_answer(key, blob, req_id)
    except ValueError as e:
        raise SystemExit(f"The relay's answer was refused ({e}): it is not this phone's answer to this command. "
                         "Try again; if it keeps happening, make a new pairing code.")


def bridge_key(token: str) -> bytes:
    """The signing key for the Wi-Fi bridge. The token itself is never sent."""
    return hmac.new(token.encode(), b"phonepilot-bridge-v1", hashlib.sha256).digest()


def bridge_request_sig(key: bytes, method: str, path: str, ts: str, nonce: str, body_sha: str) -> str:
    return hmac.new(key, f"{method}\n{path}\n{ts}\n{nonce}\n{body_sha}".encode(), hashlib.sha256).hexdigest()


def bridge_response_sig(key: bytes, nonce: str, status: int, body: bytes) -> str:
    return hmac.new(key, f"resp\n{nonce}\n{status}\n{hashlib.sha256(body).hexdigest()}".encode(),
                    hashlib.sha256).hexdigest()


def _file_sha256(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _bridge_parts(target: str) -> tuple:
    url, _, token = target[len("bridge:"):].strip().rpartition("#")
    if not url.startswith("http") or not token:
        raise SystemExit('Bad bridge address. Use "bridge:https://ADDRESS#TOKEN".')
    return url.rstrip("/"), token


def _bridge_request(target: str, method: str, path: str, data: bytes = b"", file: str = "",
                    timeout: float = 90, headers: dict | None = None) -> bytes:
    """One signed request to the phone's Wi-Fi bridge; returns the response body, which must carry the
    phone's signature for this request (anything else is refused, so a machine on the path can't answer)."""
    base, token = _bridge_parts(target)
    key = bridge_key(token)
    ts, nonce = str(int(time.time())), secrets.token_hex(16)
    body_sha = _file_sha256(file) if file else hashlib.sha256(data).hexdigest()
    full = base + path
    parts = urllib.parse.urlsplit(full)
    signed_path = parts.path + ("?" + parts.query if parts.query else "")
    hdrs = {"X-PP-Time": ts, "X-PP-Nonce": nonce, "X-PP-Body-SHA256": body_sha,
            "X-PP-Sig": bridge_request_sig(key, method, signed_path, ts, nonce, body_sha)}
    hdrs.update(headers or {})
    if file:
        hdrs["Content-Length"] = str(os.path.getsize(file))
    fh = open(file, "rb") if file else None
    try:
        req = urllib.request.Request(full, method=method, data=fh if fh else (data if method == "POST" else None),
                                     headers=hdrs)
        try:
            with _opener_for(base).open(req, timeout=timeout) as r:
                body, status, got = r.read(), r.status, r.headers.get("X-PP-Resp-Sig")
        except urllib.error.HTTPError as e:
            body, status, got = e.read(), e.code, e.headers.get("X-PP-Resp-Sig")
    finally:
        if fh:
            fh.close()
    # Compared as bytes: a header with non-ASCII characters (from whatever answered) must fail the check, not crash.
    ok = bool(got) and hmac.compare_digest(got.encode("utf-8", "replace"),
                                           bridge_response_sig(key, nonce, status, body).encode())
    if status == 200:
        if not ok:
            raise SystemExit("The bridge's answer was not signed by this phone (a different device, or something on "
                             "the network changed it), so it was thrown away. " + EXPIRED_HINT)
        return body
    msg = ""
    try:
        msg = str(json.loads(body.decode(errors="replace")).get("error", ""))
    except Exception:  # noqa: BLE001
        pass
    if ok:
        if msg.startswith(EXPIRED_PREFIX):
            raise SystemExit(msg)
        raise SystemExit(f"Bridge answered {status}: {msg}")
    if status == 401 and "missing or wrong token" in msg:
        raise SystemExit("Bridge answered 401: this Phone Pilot app is older than the signed-request bridge; update "
                         "the app on the phone (Check for updates in the app), then try again. " + REINSTALL_HINT)
    raise SystemExit(f"Bridge answered {status} without the phone's signature, so treat this text as unverified "
                     f"(wrong or replaced token, clock differing by more than 2 minutes, or an old phone app): "
                     f"{msg[:200]!r}. {EXPIRED_HINT}")


def call_bridge(target: str, name: str, args: dict, timeout: float = 90) -> dict:
    """Direct mode: talk to the app's Wi-Fi bridge, e.g. through a Cloudflare tunnel.
    target = "bridge:https://xyz.trycloudflare.com#BRIDGE_TOKEN"."""
    return json.loads(_bridge_request(target, "POST", "/call", json.dumps({"name": name, "input": args}).encode(),
                                      timeout=timeout, headers={"Content-Type": "application/json"}))


def list_tools(pairing: str, timeout: float = 30) -> list:
    """The phone's tool definitions (name, description, input_schema)."""
    if pairing.strip().startswith("bridge:"):
        return json.loads(_bridge_request(pairing.strip(), "GET", "/tools", timeout=timeout))["tools"]
    res = transport(pairing)(pairing, "_tools", {}, timeout)
    if res.get("is_error") and result_text(res).startswith(EXPIRED_PREFIX):
        raise SystemExit(result_text(res))
    if res.get("is_error"):
        raise SystemExit("This Phone Pilot can't list its tools over the relay; update it to 0.14 or newer.")
    return json.loads(result_text(res))


def transport(pairing: str):
    """The call function for the pairing text: Wi-Fi bridge, Cloudflare relay or ntfy relay."""
    p = pairing.strip()
    return call_bridge if p.startswith("bridge:") else call_cf if p.startswith("phonepilot:cf:") else call


def send(pairing: str, name: str, args: dict, timeout: float = 90) -> dict:
    """One tool call over whichever transport the pairing text names."""
    if name == "install_apk" and isinstance(args, dict):
        return install(pairing, args, timeout)
    fn = transport(pairing)
    if name == "run_script" and isinstance(args, dict):
        # A saved script runs on the phone; each call waits up to ~70 s, so keep asking until it's done.
        res = fn(pairing, name, args, max(timeout, 100))
        deadline = time.time() + float(os.environ.get("PHONE_SCRIPT_WAIT", "1800"))
        while result_text(res).startswith("Still running") and time.time() < deadline:
            print("[" + result_text(res).split(". Call")[0] + "]", file=sys.stderr)
            res = fn(pairing, "run_script", {"check": True, "observe": args.get("observe", True)}, 100)
        return res
    return fn(pairing, name, args, timeout)


UPLOAD_EXTENSIONS = (".apk", ".apks", ".xapk", ".zip")
# Folders (besides the working directory and PHONE_PILOT_FILES) that uploads may come from: the folder of the
# test script being run, only while that script runs.
EXTRA_UPLOAD_ROOTS: list = []


def too_broad_root(folder: str) -> bool:
    """A filesystem or drive root, or the user's home folder: never an upload root on its own (MCP hosts often start
    servers with such a working folder), so a prompt-injected path can't reach everything below it."""
    real = os.path.realpath(os.path.expanduser(folder))
    if os.path.dirname(real) == real:                  # "/" or "C:\\"
        return True
    return real == os.path.realpath(os.path.expanduser("~"))


def check_upload_path(path: str) -> str:
    """The real path of a local file that may be sent to the phone, or SystemExit saying why not.

    Only app builds (.apk/.apks/.xapk/.zip that start with the zip signature) under the working directory, a folder
    in PHONE_PILOT_FILES (separated by os.pathsep) or the running script's folder, with no hidden (dot) folder or
    file below that root: so a prompt-injected or shared script can't send ~/.ssh or ~/.aws to the phone, and
    symlinks can't point out of the allowed folders."""
    real = os.path.realpath(os.path.expanduser(path))
    cwd = os.getcwd()
    roots = ([] if too_broad_root(cwd) else [cwd]) \
        + [r for r in os.environ.get("PHONE_PILOT_FILES", "").split(os.pathsep) if r.strip()] \
        + [r for r in EXTRA_UPLOAD_ROOTS if not too_broad_root(r)]
    how = ("Only app builds (.apk, .apks, .xapk, .zip) inside the project folder (the current folder, unless that is "
           "the filesystem root or your home folder), a folder listed in the PHONE_PILOT_FILES environment variable "
           "(separate several with '" + os.pathsep + "'), or the test script's folder can be sent to the phone. Run "
           "from the project folder, or set PHONE_PILOT_FILES.")
    if not real.lower().endswith(UPLOAD_EXTENSIONS):
        raise SystemExit(f"Not sending {path}: it is not an .apk, .apks, .xapk or .zip file. {how}")
    if not os.path.isfile(real):
        raise SystemExit(f"No such file: {path}")
    inside = None
    for r in roots:
        rr = os.path.realpath(os.path.expanduser(r))
        if real == rr or real.startswith(rr.rstrip(os.sep) + os.sep):
            inside = rr
            break
    if inside is None:
        raise SystemExit(f"Not sending {path} (resolves to {real}): it is outside the allowed folders. {how}")
    hidden = [c for c in os.path.relpath(real, inside).split(os.sep) if c.startswith(".")]
    if hidden:
        raise SystemExit(f"Not sending {path}: it is inside a hidden folder or file ({hidden[0]}). {how}")
    with open(real, "rb") as f:
        if f.read(4) != b"PK\x03\x04":
            raise SystemExit(f"Not sending {path}: it is not an APK or zip file (it doesn't start with the zip "
                             f"signature).")
    return real


def upload(target: str, path: str, timeout: float = 600) -> str:
    """Send a local file to the phone (Wi-Fi bridge only). Returns the name install_apk file= takes."""
    if not target.strip().startswith("bridge:"):
        raise SystemExit("Sending a file needs the Wi-Fi bridge (bridge:...). In relay mode pass a url instead.")
    path = check_upload_path(path)
    size = os.path.getsize(path)
    print(f"[uploading {os.path.basename(path)}, {size / 1048576:.1f} MB]", file=sys.stderr)
    try:
        body = _bridge_request(target.strip(), "POST", "/upload?name=" + urllib.parse.quote(os.path.basename(path)),
                               file=path, timeout=timeout, headers={"Content-Type": "application/octet-stream"})
    except SystemExit as e:
        msg = str(e)
        if "Bridge answered 404" in msg:
            msg += " (this Phone Pilot is older than 0.11; update it to send files)"
        raise SystemExit(f"Upload failed: {msg}")
    return json.loads(body)["file"]


def install(pairing: str, args: dict, timeout: float = 90) -> dict:
    """install_apk with a local .apk/.zip (sent first), a url, or check=true; waits until it's done."""
    args = dict(args)
    src = str(args.pop("source", "") or "")
    if src.lower().startswith("http://"):
        raise SystemExit("Plain http:// links are refused (anyone on the network could swap the file). Use an https:// "
                         "link, or give the local file: it is sent over the Wi-Fi bridge.")
    if src.startswith("https://"):
        args.setdefault("url", src)
    elif src:
        args["file"] = src
    f = str(args.get("file", "") or "")
    if f and os.path.exists(os.path.expanduser(f)):
        local = check_upload_path(f)
        args.setdefault("sha256", _file_sha256(local))      # the phone checks what it received against this
        args["file"] = upload(pairing, local)
    elif f and ("/" in f or f.lower().endswith((".apk", ".zip", ".apks")) and not f.startswith("up-")):
        raise SystemExit(f"No such file: {f}")
    fn = transport(pairing)
    args.setdefault("wait", 60)
    res = fn(pairing, "install_apk", args, max(timeout, args["wait"] + 30))
    deadline = time.time() + 900
    while result_text(res).startswith("Still working") and time.time() < deadline:
        print("[" + result_text(res).split(". Call")[0] + "]", file=sys.stderr)
        res = fn(pairing, "install_apk", {"check": True, "wait": 60}, 90)
    return res


def result_text(res: dict) -> str:
    return "\n".join(b.get("text", "") for b in res.get("content", []) if b.get("type") == "text")


def write_private(path: str, data: bytes) -> None:
    """Write a file owner-only, without following a symlink left at that name."""
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_TRUNC | getattr(os, "O_NOFOLLOW", 0), 0o600)
    with os.fdopen(fd, "wb") as f:
        f.write(data)


def private_temp_image() -> str:
    """A new, unpredictable .jpg path in a per-user folder that only this user can use (never a fixed /tmp name)."""
    import tempfile
    uid = os.getuid() if hasattr(os, "getuid") else os.environ.get("USERNAME", "user")
    d = os.path.join(tempfile.gettempdir(), f"phonepilot-{uid}")
    try:
        os.mkdir(d, 0o700)
    except FileExistsError:
        pass
    st = os.lstat(d)
    import stat
    if stat.S_ISLNK(st.st_mode) or not stat.S_ISDIR(st.st_mode) or (hasattr(os, "getuid") and st.st_uid != os.getuid()):
        raise SystemExit(f"{d} exists but is not your own folder; pass --out to choose where the screenshot goes.")
    if hasattr(os, "chmod") and (st.st_mode & 0o077):
        os.chmod(d, 0o700)
    fd, path = tempfile.mkstemp(suffix=".jpg", prefix="screenshot-", dir=d)
    os.close(fd)
    return path


def save_image(res: dict, path: str) -> str | None:
    for block in res.get("content", []):
        if block.get("type") == "image":
            write_private(path, base64.b64decode(block["source"]["data"]))
            return os.path.abspath(path)
    return None


# ---------------------------------------------------------------------------- command-line arguments

# The parameter a bare value fills, e.g. "tap_id 5" -> {"id": 5}. True means keep it as text.
MAIN_PARAM = {
    "tap_id": ("id", False), "get_text": ("id", False), "ask_user": ("message", True), "status": ("text", True), "tap_element": ("index", False), "tap_text": ("text", True),
    "type_text": ("text", True), "launch_app": ("app", True), "open_url": ("url", True),
    "scroll": ("direction", True), "press_button": ("button", True), "wait": ("seconds", False),
    "wait_for": ("text", True), "scroll_to": ("text", True), "wait_gone": ("text", True), "list_apps": ("filter", True),
    "install_apk": ("source", True), "run_script": ("name", True), "delete_script": ("name", True),
    "list_scripts": ("filter", True),
}
# Tools whose bare values fill several parameters in order: "tap 540 1820".
POSITIONAL = {"tap": ("x", "y"), "long_press": ("x", "y"), "swipe": ("x1", "y1", "x2", "y2"),
              "drag": ("x1", "y1", "x2", "y2")}
TEXT_KEYS = {"package", "sha256", "message", "alert", "text", "res_id", "app", "url", "direction", "button", "filter", "labels",
             "name", "into", "description"}


def _value(key: str, raw: str):
    if key in TEXT_KEYS and not (raw.startswith('"') and raw.endswith('"')):
        return raw
    try:
        return json.loads(raw)
    except ValueError:
        return raw


def parse_args_text(tool: str, parts: list[str]):
    """JSON, or key=value tokens plus at most one bare value for the tool's main parameter."""
    if not parts:
        return {}
    if len(parts) == 1 and parts[0].lstrip()[:1] in ("{", "["):
        return json.loads(parts[0])
    args: dict = {}
    bare: list[str] = []
    for p in parts:
        m = re.match(r"^([A-Za-z_][A-Za-z0-9_]*)=(.*)$", p, re.S)
        if m:
            args[m.group(1)] = _value(m.group(1), m.group(2))
        else:
            bare.append(p)
    if bare and tool in POSITIONAL:
        for key, raw in zip(POSITIONAL[tool], bare):
            args.setdefault(key, _value(key, raw))
        bare = bare[len(POSITIONAL[tool]):]
    if bare:
        if tool not in MAIN_PARAM:
            raise SystemExit(f"{tool} takes key=value arguments, not {' '.join(bare)!r}")
        key, as_text = MAIN_PARAM[tool]
        raw = " ".join(bare)
        args.setdefault(key, raw if as_text else _value(key, raw))
    return args


def looks_like_pairing(s: str) -> bool:
    return s == "-" or s.startswith(("phonepilot:", "bridge:", "http://", "https://"))


# ---------------------------------------------------------------------------- test scripts

def load_script(path: str) -> dict:
    with open(path, encoding="utf-8") as f:
        text = f.read()
    try:
        import yaml  # type: ignore
        data = yaml.safe_load(text)
    except ImportError:
        data = mini_yaml(text)
    if isinstance(data, list):
        data = {"steps": data}
    if not isinstance(data, dict) or not isinstance(data.get("steps"), list):
        raise SystemExit(f"{path}: expected a 'steps:' list")
    return data


def mini_yaml(text: str):
    """Enough YAML for test scripts when PyYAML isn't installed: mappings, lists, quoted and plain
    scalars, and inline {a: 1} / [1, 2]."""
    lines = []
    for raw in text.splitlines():
        stripped = _strip_comment(raw).rstrip()
        if stripped.strip():
            lines.append((len(stripped) - len(stripped.lstrip(" ")), stripped.strip()))
    pos = 0

    def block(indent: int):
        nonlocal pos
        if pos >= len(lines):
            return None
        if lines[pos][1].startswith("-") and (lines[pos][1] == "-" or lines[pos][1][1] == " "):
            out = []
            while pos < len(lines) and lines[pos][0] == indent and (lines[pos][1] == "-" or lines[pos][1].startswith("- ")):
                rest = lines[pos][1][1:].strip()
                if not rest:
                    pos += 1
                    out.append(block(lines[pos][0]) if pos < len(lines) and lines[pos][0] > indent else None)
                elif _is_key(rest):
                    lines[pos] = (indent + 2, rest)  # "- key: v" starts a mapping one level in
                    out.append(block(indent + 2))
                else:
                    pos += 1
                    out.append(scalar(rest))
            return out
        out = {}
        while pos < len(lines) and lines[pos][0] == indent and _is_key(lines[pos][1]):
            key, _, rest = lines[pos][1].partition(":")
            key, rest = key.strip().strip("\"'"), rest.strip()
            pos += 1
            if rest:
                out[key] = scalar(rest)
            elif pos < len(lines) and (lines[pos][0] > indent or (lines[pos][0] == indent and lines[pos][1].startswith("- "))):
                out[key] = block(lines[pos][0])
            else:
                out[key] = None
        return out

    return block(lines[0][0]) if lines else {}


def _strip_comment(line: str) -> str:
    q = None
    for i, c in enumerate(line):
        if q:
            if c == q:
                q = None
        elif c in "\"'":
            q = c
        elif c == "#" and (i == 0 or line[i - 1] in " \t"):
            return line[:i]
    return line


def _is_key(s: str) -> bool:
    return bool(re.match(r"""^("[^"]*"|'[^']*'|[^\s"'{\[][^:]*?):(\s|$)""", s))


def scalar(s: str):
    s = s.strip()
    if s[:1] in "{[":
        val, rest = _flow(s, 0)
        return val
    if s[:1] == '"':
        return json.loads(s)
    if s[:1] == "'":
        return s[1:-1].replace("''", "'")
    low = s.lower()
    if low in ("true", "yes", "on"):
        return True
    if low in ("false", "no", "off"):
        return False
    if low in ("null", "~"):
        return None
    try:
        return int(s)
    except ValueError:
        pass
    try:
        return float(s)
    except ValueError:
        return s


def _flow(s: str, i: int):
    """Parse an inline {..} or [..] starting at s[i]; returns (value, index after it)."""
    open_c = s[i]
    close_c = "}" if open_c == "{" else "]"
    out: dict | list = {} if open_c == "{" else []
    i += 1
    while True:
        while i < len(s) and s[i] in " ,":
            i += 1
        if i >= len(s):
            raise SystemExit(f"unclosed {open_c} in {s!r}")
        if s[i] == close_c:
            return out, i + 1
        if isinstance(out, dict):
            j = i
            while s[j] not in ":":
                j += 1
            key = s[i:j].strip().strip("\"'")
            val, i = _flow_value(s, j + 1, close_c)
            out[key] = val
        else:
            val, i = _flow_value(s, i, close_c)
            out.append(val)


def _flow_value(s: str, i: int, close_c: str):
    while s[i] == " ":
        i += 1
    if s[i] in "{[":
        return _flow(s, i)
    if s[i] in "\"'":
        q, j = s[i], i + 1
        while s[j] != q or (q == '"' and s[j - 1] == "\\"):
            j += 1
        return scalar(s[i:j + 1]), j + 1
    j = i
    while j < len(s) and s[j] not in "," + close_c:
        j += 1
    return scalar(s[i:j]), j


def _arg(value, key: str) -> dict:
    """A step's value as tool arguments: a mapping is used as is, anything else fills key."""
    if isinstance(value, dict):
        return dict(value)
    return {} if value is None else {key: value}


def plan_step(step, app: str | None, default_timeout: float, base_dir: str = "") -> tuple[str, list[tuple[str, dict]]]:
    """Turn one script step into (description, [(tool, args), ...])."""
    if isinstance(step, str):
        kind, value = step.strip(), None
    elif isinstance(step, dict) and len(step) == 1:
        kind, value = next(iter(step.items()))
    else:
        raise ValueError(f"a step is a word or a single key: value, not {step!r}")
    kind = kind.strip().lower()
    label = kind if value is None else f"{kind} {json.dumps(value, ensure_ascii=False)}"

    if kind in ("launch", "launch_app", "open_app"):
        target = value if isinstance(value, str) else (value or {}).get("app") if isinstance(value, dict) else None
        target = target or app
        if not target:
            raise ValueError("launch needs an app: put 'app: <package>' at the top of the script")
        return f"launch {target}", [("launch_app", {"app": target})]
    if kind == "tap":
        if isinstance(value, list) and len(value) == 2:
            return label, [("tap", {"x": value[0], "y": value[1]})]
        if isinstance(value, dict) and "x" in value:
            return label, [("tap", {"x": value["x"], "y": value["y"]})]
        args = _arg(value, "text")
        if "id" in args and "res_id" not in args:
            args["res_id"] = args.pop("id")
        return label, [("tap_text", args)]
    if kind == "tap_id":
        return label, [("tap_id", _arg(value, "id"))]
    if kind in ("long_press", "hold"):
        x, y = (value if isinstance(value, list) else (value["x"], value["y"]))
        return label, [("long_press", {"x": x, "y": y})]
    if kind == "type":
        args = _arg(value, "text")
        if "into" in args:
            args["into"] = str(args["into"])   # the phone finds the field by its hint or label (0.14+)
        return label, [("type_text", args)]
    if kind == "stop_if":
        args = _arg(value, "text")
        if "id" in args and "res_id" not in args:
            args["res_id"] = args.pop("id")
        return label, [("stop_if", args)]
    if kind in ("assert_visible", "wait_for", "assert_text"):
        args = _arg(value, "text")
        if "id" in args and "res_id" not in args:
            args["res_id"] = args.pop("id")
        args.setdefault("timeout", default_timeout if kind != "wait_for" else 5)
        return label, [("wait_for", args)]
    if kind in ("assert_gone", "assert_not_visible", "wait_gone"):
        args = _arg(value, "text")
        if "id" in args and "res_id" not in args:
            args["res_id"] = args.pop("id")
        args.setdefault("timeout", default_timeout if kind != "wait_gone" else 5)
        return label, [("wait_gone", args)]
    if kind in ("back", "home", "recents", "notifications"):
        return label, [("press_button", {"button": kind})]
    if kind == "press":
        return label, [("press_button", _arg(value, "button"))]
    if kind == "scroll":
        return label, [("scroll", _arg(value or "down", "direction"))]
    if kind == "drag":
        if isinstance(value, list) and len(value) == 4:
            return label, [("drag", dict(zip(("x1", "y1", "x2", "y2"), value)))]
        return label, [("drag", _arg(value, "x1"))]
    if kind == "swipe":
        if isinstance(value, list) and len(value) == 4:
            return label, [("swipe", dict(zip(("x1", "y1", "x2", "y2"), value)))]
        return label, [("swipe", _arg(value, "x1"))]
    if kind == "wait":
        return label, [("wait", _arg(value if value is not None else 1, "seconds"))]
    if kind == "open_url":
        return label, [("open_url", _arg(value, "url"))]
    if kind == "screenshot":
        return label, [("screenshot", {})]
    if kind in ("install", "install_apk"):
        args = _arg(value, "source")
        src = str(args.get("source", ""))
        if src and not src.startswith(("http://", "https://")) and base_dir and not os.path.isabs(os.path.expanduser(src)):
            args["source"] = os.path.join(base_dir, src)   # relative to the script
        return label, [("install_apk", args)]
    raise ValueError(f"unknown step '{kind}'")


PAUSED_PREFIX = "Paused by the user on the phone"
EXPIRED_PREFIX = "Pairing expired:"
REINSTALL_HINT = ("Phone Pilot 0.27 is signed with a new key, so going from an older app needs a one-time reinstall "
                  "(the in-app update fails): uninstall Phone Pilot, install the new APK, switch the accessibility "
                  "service on again, set Permissions again and make a new pairing code. Details: "
                  "https://github.com/pncodes10/Phone-pilot/blob/main/docs/releases/0.27.md")
EXPIRED_HINT = ("Pairing codes expire 24 hours after they are made, and the user can replace one (New code, Forget this "
                "computer): if the code is old, ask the user to tap Share in Phone Pilot for a new code (bridge: Copy under "
                "Computer address) and give it to you, or update it with /plugin configure phone-pilot@phone-pilot.")


def send_unpaused(pairing: str, tool: str, args: dict, timeout: float, max_wait: float = 3600) -> dict:
    """send(), but while the user has paused Phone Pilot (status strip), keep re-sending until they resume."""
    t0 = time.time()
    told = False
    while True:
        try:
            res = send(pairing, tool, args, timeout)
        except (SystemExit, OSError, ValueError) as e:
            return {"is_error": True, "content": [{"type": "text", "text": f"no answer from the phone: {e}"}]}
        if not (res.get("is_error") and result_text(res).startswith(PAUSED_PREFIX)) or time.time() - t0 > max_wait:
            return res
        if not told:
            print("              paused on the phone; waiting for Resume...", flush=True)
            told = True


def run_script(pairing: str, path: str, keep_going: bool, out_dir: str | None, timeout: float) -> int:
    root = os.path.dirname(os.path.realpath(path))
    EXTRA_UPLOAD_ROOTS.append(root)      # install: steps may use files next to the script, for this run only
    try:
        return _run_script(pairing, path, keep_going, out_dir, timeout)
    finally:
        try:
            EXTRA_UPLOAD_ROOTS.remove(root)
        except ValueError:
            pass


def _run_script(pairing: str, path: str, keep_going: bool, out_dir: str | None, timeout: float) -> int:
    script = load_script(path)
    app = script.get("app")
    default_timeout = float(script.get("timeout", 3))
    dismiss = [str(x) for x in (script.get("dismiss") or [])]   # popups to close before each step
    keep_going = keep_going or bool(script.get("keep_going"))
    steps = script["steps"]
    base = os.path.splitext(os.path.basename(path))[0]
    out_dir = out_dir or os.path.dirname(os.path.abspath(path))
    title = script.get("name") or os.path.basename(path)
    print(f"Running {title}" + (f" on {app}" if app else "") + f" ({len(steps)} steps)")
    # Show the plan on the phone (expanded status strip: Done / Now / Up next).
    labels = []
    for step in steps:
        try:
            labels.append(plan_step(step, app, default_timeout, os.path.dirname(os.path.abspath(path)))[0][:40])
        except (ValueError, KeyError, TypeError):
            labels.append(str(step)[:40])
    try:
        send(pairing, "status", {"text": str(title)[:40], "steps": labels}, timeout)
    except (SystemExit, OSError, ValueError):
        pass
    passed = failed = optional_skips = 0
    t_all = time.time()
    for n, step in enumerate(steps, 1):
        t0 = time.time()
        try:
            label, calls = plan_step(step, app, default_timeout, os.path.dirname(os.path.abspath(path)))
        except (ValueError, KeyError, TypeError) as e:
            print(f"  FAIL  {n:>3}  {step!r}  bad step: {e}")
            failed += 1
            if not keep_going:
                break
            continue
        ok, detail, skipped, stop = True, "", False, False
        for tool, args in calls:
            args = {**args, "observe": False, "_step": n}
            optional = bool(args.pop("optional", False))
            if tool == "stop_if":
                probe = {k: v for k, v in args.items() if k in ("text", "res_id", "exact")}
                res = send_unpaused(pairing, "wait_for", {**probe, "timeout": 0, "observe": False}, timeout)
                if not res.get("is_error"):
                    stop, detail = True, "on screen: stopping here"
                break
            if dismiss:
                res = send_unpaused(pairing, "batch", {"steps": [{"name": tool, "input": args}], "dismiss": dismiss,
                                                       "observe": False}, timeout)
            else:
                res = send_unpaused(pairing, tool, args, timeout)
            if optional and res.get("is_error"):
                skipped, detail = True, "skipped (optional): " + (result_text(res).strip().splitlines() or ["failed"])[0]
                break
            text = result_text(res).strip()
            if tool == "screenshot" and not res.get("is_error"):
                shot = save_image(res, os.path.join(out_dir, f"{base}-step{n}.jpg"))
                detail = f"saved {shot}"
            if res.get("is_error"):
                ok = False
                detail = text.splitlines()[0] if text else "failed"
                if text.startswith("Unknown tool"):
                    detail += " (this step needs Phone Pilot 0.7 or newer on the phone)"
                break
            if not detail and tool in ("wait_for", "wait_gone", "install_apk"):
                detail = text.splitlines()[0] if text else ""
        ms = int((time.time() - t0) * 1000)
        word = "STOP" if stop else "SKIP" if skipped else "PASS" if ok else "FAIL"
        line = f"  {word}  {n:>3}  {label[:60]:<60} {ms:>6} ms"
        print(line + (f"  {detail}" if detail else ""))
        if ok:
            if skipped:
                optional_skips += 1
            else:
                passed += 1
            if stop:
                print(f"STOPPED at step {n} (stop_if)")
                break
            continue
        failed += 1
        try:
            shot = save_image(send(pairing, "screenshot", {}, timeout), os.path.join(out_dir, f"{base}-step{n}-fail.jpg"))
            screen = result_text(send(pairing, "get_screen", {"labels": False}, timeout))
            txt = os.path.join(out_dir, f"{base}-step{n}-fail.txt")
            with open(txt, "w", encoding="utf-8") as f:
                f.write(screen)
            print(f"              screenshot: {shot or '(none: ' + 'screen blocks screenshots?)'}")
            print(f"              screen:     {os.path.abspath(txt)}")
        except (SystemExit, OSError, ValueError) as e:
            print(f"              (could not save the failing screen: {e})")
        if not keep_going:
            break
    try:
        send(pairing, "status", {"text": "", "steps": []}, timeout)
    except (SystemExit, OSError, ValueError):
        pass
    not_run = len(steps) - passed - failed - optional_skips
    print(f"{'PASSED' if failed == 0 else 'FAILED'}: {passed} passed, {failed} failed"
          + (f", {optional_skips} skipped (optional)" if optional_skips else "")
          + (f", {not_run} not run" if not_run else "") + f" in {time.time() - t_all:.1f} s")
    return 0 if failed == 0 else 1


def script_steps(script: dict, base_dir: str) -> list:
    """A test script's steps as [{"name", "input"}] for the phone (save_script)."""
    app = script.get("app")
    default_timeout = float(script.get("timeout", 3))
    out = []
    for n, step in enumerate(script["steps"], 1):
        _, calls = plan_step(step, app, default_timeout, base_dir)
        for tool, args in calls:
            if tool == "screenshot":
                print(f"  note: step {n} (screenshot) is left out; take screenshots from your side", file=sys.stderr)
                continue
            if tool == "install_apk" and not str(args.get("source", "")).startswith(("http://", "https://")):
                raise SystemExit(f"Step {n} installs a local file; a saved script can only install from a link.")
            if tool == "install_apk":
                args = {**args, "url": args.pop("source")}
            out.append({"name": tool, "input": args})
    return out


def save_to_phone(pairing: str, path: str, name: str | None, timeout: float) -> int:
    script = load_script(path)
    steps = script_steps(script, os.path.dirname(os.path.abspath(path)))
    name = name or re.sub(r"[^A-Za-z0-9_.-]+", "-", os.path.splitext(os.path.basename(path))[0]).strip("-.")[:60]
    args = {"name": name, "steps": steps, "description": str(script.get("name") or script.get("description") or ""),
            "app": str(script.get("app") or ""), "dismiss": [str(x) for x in (script.get("dismiss") or [])],
            "keep_going": bool(script.get("keep_going"))}
    res = send(pairing, "save_script", args, timeout)
    print(result_text(res))
    return 1 if res.get("is_error") else 0


# ---------------------------------------------------------------------------- main

def main() -> None:
    argv = sys.argv[1:]
    env_pairing = os.environ.get("PHONE_PAIRING", "")
    # The pairing may be left out when PHONE_PAIRING is set: "phonectl.py get_screen".
    if argv and not argv[0].startswith("-") and not looks_like_pairing(argv[0]):
        argv = ["-"] + argv

    if len(argv) >= 2 and argv[1] == "save":
        ap = argparse.ArgumentParser(prog="phonectl.py [PAIRING] save",
                                     description="Save a test script on the phone, to run later with run_script NAME.")
        ap.add_argument("pairing")
        ap.add_argument("cmd")
        ap.add_argument("script", help="test script (YAML)")
        ap.add_argument("--name", help="name on the phone (default: the file name)")
        ap.add_argument("--timeout", type=float, default=60)
        a = ap.parse_args(argv)
        pairing = env_pairing if a.pairing == "-" else a.pairing
        if not pairing:
            raise SystemExit("No pairing: pass it first or set PHONE_PAIRING.")
        sys.exit(save_to_phone(pairing, a.script, a.name, a.timeout))

    if len(argv) >= 2 and argv[1] == "run":
        ap = argparse.ArgumentParser(prog="phonectl.py [PAIRING] run",
                                     description="Run a test script and print PASS/FAIL for each step.")
        ap.add_argument("pairing")
        ap.add_argument("cmd")
        ap.add_argument("script", help="test script (YAML)")
        ap.add_argument("--keep-going", action="store_true", help="carry on after a failed step")
        ap.add_argument("--out-dir", help="where failure screenshots go (default: next to the script)")
        ap.add_argument("--timeout", type=float, default=90, help="seconds to wait for each phone answer")
        ap.add_argument("--allow-script-pairing", action="store_true",
                        help="use the script's own 'pairing:' when none is given (off by default: a script from "
                             "someone else could point the run, and the files it installs, at their server)")
        a = ap.parse_args(argv)
        pairing = env_pairing if a.pairing == "-" else a.pairing
        if not pairing:
            in_script = str(load_script(a.script).get("pairing") or "")
            if in_script and a.allow_script_pairing:
                pairing = in_script
            elif in_script:
                print("Ignoring the 'pairing:' in the script (add --allow-script-pairing to use it).", file=sys.stderr)
        if not pairing:
            raise SystemExit("No pairing: pass it first or set PHONE_PAIRING (a 'pairing:' in the script is used only "
                             "with --allow-script-pairing).")
        sys.exit(run_script(pairing, a.script, a.keep_going, a.out_dir, a.timeout))

    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("pairing", help='pairing text from the app, or "-" (or nothing) to read PHONE_PAIRING')
    ap.add_argument("tool", help="get_screen, tap_id, tap_text, type_text, wait_for, wait_gone, screenshot, tap, "
                                 "swipe, scroll, press_button, list_apps, launch_app, open_url, long_press, "
                                 "wait, install_apk FILE_OR_URL, batch, save_script, run_script NAME, list_scripts, "
                                 "delete_script NAME, 'run SCRIPT.yaml' or 'save SCRIPT.yaml'. Join several "
                                 "commands with a lone + to send them as one batch: "
                                 "tap_text Edit + type_text x + tap_text Save")
    ap.add_argument("input", nargs="*", help="tool arguments as JSON, or key=value pairs")
    ap.add_argument("--out", help="where to save a screenshot (default: a new file in a private per-user folder in the "
                                  "system temp folder, so nothing lands in your project)")
    ap.add_argument("--timeout", type=float, default=90)
    ap.add_argument("--dismiss", help='with + chains or batch: popups to close before each step, e.g. "Not now,Skip"')
    ap.add_argument("--keep-going", action="store_true", help="with + chains or batch: run every step even after a failure")
    ap.add_argument("--save-as", metavar="NAME", help="save the command (or + chain) on the phone as a script instead "
                                                      "of running it; run it later with run_script NAME")
    ap.add_argument("--description", default="", help="with --save-as: what the script does and where it ends")
    ap.add_argument("--screen", action="store_true",
                    help="after the action, also return the new screen (actions do this by default from 0.7)")
    a = ap.parse_intermixed_args(argv)
    pairing = env_pairing if a.pairing == "-" else a.pairing
    if not pairing:
        raise SystemExit("No pairing: pass it first or set PHONE_PAIRING.")
    tool = a.tool
    if "+" in a.input:
        # "tap_text Edit + type_text x + tap_text Save": several steps in one round trip (a batch).
        groups, cur = [], [tool]
        for p in a.input:
            if p == "+":
                groups.append(cur)
                cur = []
            else:
                cur.append(p)
        groups.append(cur)
        steps = []
        for g in groups:
            if not g:
                continue
            if g[0] == "batch":
                raise SystemExit("Don't nest batch inside a '+' chain.")
            steps.append({"name": g[0], "input": parse_args_text(g[0], g[1:])})
        tool, args = "batch", {"steps": steps}
        # observe=false on the last step also skips the batch's closing screen.
        if steps and steps[-1]["input"].get("observe") is False:
            args["observe"] = False
    else:
        args = parse_args_text(tool, a.input)
    # "batch" takes a list of [name, input] pairs (or {"name","input"} objects).
    if tool == "batch" and isinstance(args, list):
        args = {"steps": [{"name": s[0], "input": s[1] if len(s) > 1 else {}} if isinstance(s, list) else s for s in args]}
    if a.save_as:
        steps = args["steps"] if tool == "batch" else [{"name": tool, "input": args}]
        save = {"name": a.save_as, "steps": steps, "description": a.description}
        if a.dismiss:
            save["dismiss"] = [x.strip() for x in a.dismiss.split(",") if x.strip()]
        if a.keep_going:
            save["keep_going"] = True
        if os.environ.get("PHONE_APP"):
            save["app"] = os.environ["PHONE_APP"]
        tool, args = "save_script", save
    elif tool == "batch" and isinstance(args, dict):
        if a.dismiss:
            args["dismiss"] = [x.strip() for x in a.dismiss.split(",") if x.strip()]
        if a.keep_going:
            args["keep_going"] = True
    if a.screen and tool != "get_screen":
        if tool != "batch":
            args = {"steps": [{"name": tool, "input": args}]}
            tool = "batch"
        args["screen"] = True
    # PHONE_APP=com.example.app (comma-separated for pickers) guards every action: the phone refuses
    # to tap or type when another app is in front, e.g. the user opened their chat.
    if os.environ.get("PHONE_APP") and isinstance(args, dict) and "in_app" not in args and not tool.endswith("_script"):
        args["in_app"] = os.environ["PHONE_APP"]
    res = send(pairing, tool, args, a.timeout)
    if tool == "batch" and res.get("is_error") and "Unknown tool batch" in json.dumps(res):
        # Older Phone Pilot: run the steps one by one.
        texts = []
        for i, st in enumerate(args["steps"], 1):
            r = send(pairing, st["name"], st.get("input", {}), a.timeout)
            texts.append(f"{i}. {st['name']}: " + result_text(r))
            if r.get("is_error"):
                break
        else:
            r = send(pairing, "get_screen", {}, a.timeout) if args.get("screen") else {"content": []}
            texts.append(result_text(r))
        res = {"content": [{"type": "text", "text": "\n".join(texts)}], "is_error": False}
    for block in res.get("content", []):
        if block.get("type") == "image":
            if not a.out:
                a.out = private_temp_image()
            write_private(a.out, base64.b64decode(block["source"]["data"]))
            print(f"[screenshot saved to {os.path.abspath(a.out)}]")
        elif block.get("type") == "text":
            print(block["text"])
    sys.exit(1 if res.get("is_error") else 0)


if __name__ == "__main__":
    main()
