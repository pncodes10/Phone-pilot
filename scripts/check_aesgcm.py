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

key = secrets.token_bytes(32)
big = secrets.token_bytes(400_000)  # about a full-screen screenshot
t = time.time()
phonectl._PyAESGCM(key).decrypt(b"\0" * 12, AESGCM(key).encrypt(b"\0" * 12, big, None), None)
print(f"Built-in AES-256-GCM matches cryptography. 400 KB decrypt: {time.time() - t:.2f}s")
