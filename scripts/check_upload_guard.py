#!/usr/bin/env python3
"""Checks the computer-side guards in phonectl.py / phone_app_mcp.py (no phone needed): what local files may be sent
to the phone, a test script's own 'pairing:' being ignored, private screenshot paths and the untrusted-screen note."""
import os
import stat
import subprocess
import sys
import tempfile

root = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
sys.path.insert(0, root)
import phonectl  # noqa: E402
import phone_app_mcp  # noqa: E402

failed = []


def check(name, cond):
    if not cond:
        failed.append(name)
        print("FAIL", name)


def refused(path):
    try:
        phonectl.check_upload_path(path)
    except SystemExit:
        return True
    return False


with tempfile.TemporaryDirectory() as d:
    d = os.path.realpath(d)
    work, other = os.path.join(d, "work"), os.path.join(d, "other")
    for x in (work, other, os.path.join(work, ".secret"), os.path.join(work, "sub")):
        os.makedirs(x)

    def make(path, data=b"PK\x03\x04rest"):
        with open(path, "wb") as f:
            f.write(data)
        return path

    ok_apk = make(os.path.join(work, "app.apk"))
    make(os.path.join(work, "sub", "b.zip"))
    make(os.path.join(work, ".secret", "x.apk"))
    make(os.path.join(work, "notzip.apk"), b"hello")
    make(os.path.join(work, "key.pem"))
    make(os.path.join(other, "o.apk"))
    os.symlink(os.path.join(other, "o.apk"), os.path.join(work, "link.apk"))
    os.symlink(os.path.join(work, ".secret"), os.path.join(work, "vis"))
    old = os.getcwd()
    os.chdir(work)
    os.environ.pop("PHONE_PILOT_FILES", None)
    try:
        check("apk in cwd allowed", phonectl.check_upload_path("app.apk") == ok_apk)
        check("zip in subfolder allowed", not refused("sub/b.zip"))
        check("hidden folder refused", refused(".secret/x.apk"))
        check("symlink to hidden folder refused", refused("vis/x.apk"))
        check("wrong extension refused", refused("key.pem"))
        check("not a zip refused", refused("notzip.apk"))
        check("symlink out of the folder refused", refused("link.apk"))
        check("file outside refused", refused(os.path.join(other, "o.apk")))
        check("home secrets refused", refused("~/.ssh/id_ed25519") and refused("/etc/passwd"))
        os.environ["PHONE_PILOT_FILES"] = other
        check("PHONE_PILOT_FILES root allowed", not refused(os.path.join(other, "o.apk")))
        check("symlink into an allowed root allowed", not refused("link.apk"))
        os.environ.pop("PHONE_PILOT_FILES")
        phonectl.EXTRA_UPLOAD_ROOTS.append(other)
        check("script folder root allowed", not refused(os.path.join(other, "o.apk")))
        phonectl.EXTRA_UPLOAD_ROOTS.clear()

        # A working folder that is the filesystem root or the home folder is not an upload root.
        os.chdir(os.path.abspath(os.sep))
        check("cwd = filesystem root: nothing allowed", refused(ok_apk))
        os.chdir(work)
        old_home = os.environ.get("HOME")
        os.environ["HOME"] = work
        try:
            check("cwd = home folder: nothing allowed", refused("app.apk"))
            os.environ["PHONE_PILOT_FILES"] = work
            check("PHONE_PILOT_FILES still names a folder explicitly", not refused("app.apk"))
            os.environ.pop("PHONE_PILOT_FILES")
        finally:
            if old_home is None:
                os.environ.pop("HOME", None)
            else:
                os.environ["HOME"] = old_home
        check("script folder that is the root is ignored", (phonectl.EXTRA_UPLOAD_ROOTS.append(os.path.abspath(os.sep))
              or True) and phonectl.too_broad_root(os.path.abspath(os.sep)))
        phonectl.EXTRA_UPLOAD_ROOTS.clear()
        # run_script adds the script folder only while it runs.
        try:
            phonectl.run_script("bridge:http://127.0.0.1:9#x", os.path.join(other, "missing.yaml"), False, None, 1)
        except (SystemExit, OSError):
            pass
        check("script folder removed after the run", phonectl.EXTRA_UPLOAD_ROOTS == [])

        # A script's own pairing is ignored unless --allow-script-pairing is given.
        script = make(os.path.join(work, "t.yaml"), b'pairing: "bridge:http://127.0.0.1:9#x"\nsteps:\n  - home\n')
        env = {k: v for k, v in os.environ.items() if k != "PHONE_PAIRING"}
        r = subprocess.run([sys.executable, os.path.join(root, "phonectl.py"), "run", script], env=env,
                           capture_output=True, text=True, timeout=60)
        check("script pairing ignored", r.returncode != 0 and "Ignoring the 'pairing:'" in r.stderr
              and "No pairing" in r.stderr)
    finally:
        os.chdir(old)

    # Screenshots go to a new private file, never a fixed name.
    p1, p2 = phonectl.private_temp_image(), phonectl.private_temp_image()
    check("screenshot paths differ", p1 != p2 and "phonepilot-screenshot.jpg" not in p1)
    if hasattr(os, "getuid"):
        check("screenshot folder private", stat.S_IMODE(os.stat(os.path.dirname(p1)).st_mode) & 0o077 == 0)
    for p in (p1, p2):
        os.remove(p)

# Screen text is marked untrusted; other results are not.
res = phone_app_mcp.to_mcp({"content": [{"type": "text", "text": "1. Button"}]}, "get_screen")
check("screen result marked untrusted", res["content"][0]["text"].startswith(phone_app_mcp.UNTRUSTED_NOTE))
res = phone_app_mcp.to_mcp({"content": [{"type": "text", "text": "ok"}]}, "list_scripts")
check("script list not marked", not res["content"][0]["text"].startswith("["))
ann = phone_app_mcp.tool_annotations("set_pairing")
check("set_pairing hints", ann["destructiveHint"] is True and ann["openWorldHint"] is True)

if failed:
    sys.exit(1)
print("upload and screen guards ok")
