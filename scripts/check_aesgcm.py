"""Checks phonectl's built-in AES-256-GCM against the cryptography package (both directions).

Run: python3 scripts/check_aesgcm.py  (needs `pip install cryptography`; the plugin itself does not)."""
import os
import secrets
import sys
import time

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import phonectl  # noqa: E402
from cryptography.hazmat.primitives.ciphers.aead import AESGCM  # noqa: E402

# NIST GCM test vector (AES-256, test case 16)
k = bytes.fromhex("feffe9928665731c6d6a8f9467308308feffe9928665731c6d6a8f9467308308")
iv = bytes.fromhex("cafebabefacedbaddecaf888")
pt = bytes.fromhex("d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a72"
                   "1c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b39")
aad = bytes.fromhex("feedfacedeadbeeffeedfacedeadbeefabaddad2")
want = ("522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa8cb08e48590dbb3da7b08b10"
        "56828838c5f61e6393ba7a0abcc9f662" + "76fc6ece0f4e1768cddf8853bb2d551b")
assert phonectl._PyAESGCM(k).encrypt(iv, pt, aad).hex() == want, "NIST vector failed"

for n in [0, 1, 15, 16, 17, 100, 4095, 70001]:
    key, nonce, msg = secrets.token_bytes(32), secrets.token_bytes(12), secrets.token_bytes(n)
    py, ref = phonectl._PyAESGCM(key), AESGCM(key)
    ct = py.encrypt(nonce, msg, None)
    assert ct == ref.encrypt(nonce, msg, None), n
    assert py.decrypt(nonce, ct, None) == msg, n
    bad = bytearray(ct); bad[-1] ^= 1
    try:
        py.decrypt(nonce, bytes(bad), None)
        raise AssertionError("tampered message accepted")
    except ValueError:
        pass

# Relay envelope v2: direction and room are bound in as associated data. Fixed vector (the phone's
# RelayClient.java builds the same aad string and uses Cipher.updateAAD; verified with a Java harness).
rk = bytes(range(32))
rn = bytes(range(12))
aad_cmd = phonectl.relay_aad(rk, "cmd")
assert aad_cmd == b"phonepilot-relay-v2|cmd|" + phonectl.topic_id(rk).encode()
msg = b'{"id":"abc","t":1700000000,"name":"get_screen","input":{}}'
ct = AESGCM(rk).encrypt(rn, msg, aad_cmd)
assert phonectl._PyAESGCM(rk).encrypt(rn, msg, aad_cmd) == ct, "AAD encrypt differs"
assert phonectl._PyAESGCM(rk).decrypt(rn, ct, aad_cmd) == msg
for wrong in (phonectl.relay_aad(rk, "res"), None, phonectl.relay_aad(bytes(32), "cmd")):
    try:
        phonectl._PyAESGCM(rk).decrypt(rn, ct, wrong)
        raise AssertionError("message accepted with the wrong associated data")
    except ValueError:
        pass
    try:
        AESGCM(rk).decrypt(rn, ct, wrong)
        raise AssertionError("cryptography accepted the wrong associated data")
    except Exception as e:  # noqa: BLE001
        assert not isinstance(e, AssertionError), e
print("relay v2 vector:", (rn + ct).hex())

# Answers must be bound to the "res" direction, carry the command's id and not look like a command.
import json  # noqa: E402
cmd_blob = phonectl.encrypt(rk, json.dumps({"id": "abc", "name": "x", "input": {}}).encode(), aad_cmd)
ans = {"id": "abc", "is_error": False, "content": []}
good = phonectl.encrypt(rk, json.dumps(ans).encode(), phonectl.relay_aad(rk, "res"))
assert phonectl._open_answer(rk, good, "abc")["id"] == "abc"
for name, blob, exc in [("reflected command", cmd_blob, ValueError),
                        ("wrong id", good, ValueError),
                        ("old format answer", phonectl.encrypt(rk, json.dumps(ans).encode()), SystemExit),
                        ("answer with name/input", phonectl.encrypt(rk, json.dumps({**ans, "name": "x"}).encode(),
                                                                    phonectl.relay_aad(rk, "res")), ValueError)]:
    try:
        phonectl._open_answer(rk, blob, "zzz" if name == "wrong id" else "abc")
        raise AssertionError(name + " accepted")
    except exc:
        pass

key = secrets.token_bytes(32)
big = secrets.token_bytes(400_000)  # about a full-screen screenshot
t = time.time()
phonectl._PyAESGCM(key).decrypt(b"\0" * 12, AESGCM(key).encrypt(b"\0" * 12, big, None), None)
print(f"Built-in AES-256-GCM matches cryptography. 400 KB decrypt: {time.time() - t:.2f}s")
