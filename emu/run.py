#!/usr/bin/env python3
"""Phone checks for Phone Pilot 0.27 on an emulator. "hands" = what a person would do (adb input), "pc" = the agent (phonectl)."""
import base64, http.server, json, os, re, subprocess, sys, threading, time, traceback
import xml.etree.ElementTree as ET
from PIL import Image

PP, HOST, BUB = "dev.phonepilot", "com.example.host", "com.example.bubble"
SVC = f"{PP}/{PP}.PilotService"
PREFS = f"/data/user/0/{PP}/shared_prefs/pilot.xml"
APKS = {f[:-4]: os.path.abspath("out/" + f) for f in os.listdir("out") if f.endswith(".apk")}
os.environ["PHONE_PILOT_FILES"] = os.path.abspath("out")
results = []
secret = {"v": ""}


def run(cmd, timeout=120, **k):
    try:
        p = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout, **k)
        return p.returncode, (p.stdout + p.stderr).strip()
    except subprocess.TimeoutExpired:
        return 99, "TIMEOUT"


def adb(*a, timeout=120): return run(["adb", *a], timeout)
def sh(c, timeout=60): return adb("shell", c, timeout=timeout)[1]
SDK = int(sh("getprop ro.build.version.sdk"))


CTL = ["phonectl.py"]


def pc(*a, timeout=120, pairing=None):
    env = dict(os.environ, PHONE_PAIRING=pairing or f"bridge:http://127.0.0.1:8765#{secret['v']}")
    rc, out = run([sys.executable, CTL[0], *a], timeout, env=env)
    return rc, out


def dump():
    for _ in range(3):
        o = sh("am instrument -w com.example.driver/com.example.helper.Driver", 60)
        m = re.search(r"out=([A-Za-z0-9+/=]+)", o)
        if m:
            return [json.loads(x) for x in base64.b64decode(m.group(1)).decode().splitlines()]
        time.sleep(1)
    print("  driver failed:", o[:300])
    return []


def find(text, pkg=None, exact=False, items=None, last=False):
    hit = None
    for e in items if items is not None else dump():
        if pkg and pkg not in e.get("p", ""): continue
        for s in (e.get("t", ""), e.get("d", "")):
            if not s.startswith("WINDOW ") and ((s.strip().lower() == text.lower()) if exact else (text.lower() in s.lower())):
                hit = e
                if not last: return e
    return hit


def center(e): return (e["b"][0] + e["b"][2]) // 2, (e["b"][1] + e["b"][3]) // 2


def hand(text, pkg=None, exact=False, wait=8, last=False):
    end = time.time() + wait
    while True:
        e = find(text, pkg, exact, last=last)
        if e:
            x, y = center(e)
            sh(f"input tap {x} {y}")
            time.sleep(1.2)
            return e
        if time.time() > end:
            show(f"nothing called {text!r}")
            raise AssertionError(f"hands: no {text!r} on screen")
        time.sleep(1)


def show(why):
    print("  --", why)
    for e in dump()[:60]:
        print("    ", e.get("w"), e.get("p"), repr(e.get("t"))[:90], repr(e.get("d"))[:50], e.get("id", "")[-40:], e.get("b"))


def prefs():
    return ET.fromstring(sh(f"cat {PREFS}"))


def pref(name):
    for e in prefs():
        if e.get("name") == name: return e.text if e.tag == "string" else e.get("value")


def service_on():
    for attempt in range(4):
        sh("settings delete secure enabled_accessibility_services; settings put secure accessibility_enabled 0"); time.sleep(1)
        sh(f"settings put secure enabled_accessibility_services {SVC}; settings put secure accessibility_enabled 1")
        for _ in range(12):
            time.sleep(0.5)
            if re.search(r"Service\[label=Phone Pilot", sh("dumpsys accessibility")): time.sleep(1.5); return
        print("    service not bound yet, trying again")
    print(sh("dumpsys accessibility | head -30"))


def main_screen():
    sh(f"am start -f 0x14008000 -n {PP}/.MainActivity")
    time.sleep(2)


def bridge_answers():
    rc, out = pc("get_screen", timeout=20)
    return "Traceback" not in out and "Bad bridge" not in out


def tile(name):
    """Turn a tile (Computer / AI agent) of the main screen on or off, like a person."""
    main_screen()
    hand(name, PP, exact=True)
    for t in ("Not now", "Deny", "Don't allow"):      # battery question
        e = find(t, "com.android.settings", exact=True)
        if e: sh("input tap %d %d" % center(e))
    time.sleep(1)


def close_installer():
    sh("am force-stop com.google.android.packageinstaller; am force-stop com.android.packageinstaller"); time.sleep(1)


def setup(apps=(HOST,), install=False, sysui=False, home=False):
    """Fresh start with these permissions (written as root; saving them by hand is its own check) and the bridge on."""
    sh(f"am force-stop {PP}"); close_installer()
    root = prefs()
    for e in list(root):
        if e.get("name") in ("allowedApps", "installApps", "systemInterface", "homeScreen"): root.remove(e)
    s = ET.SubElement(root, "set", name="allowedApps")
    for a in apps: ET.SubElement(s, "string").text = a
    for k, v in (("installApps", install), ("systemInterface", sysui), ("homeScreen", home)):
        ET.SubElement(root, "boolean", name=k, value=str(v).lower())
    open("/tmp/p.xml", "w").write('<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n' + ET.tostring(root, encoding="unicode"))
    adb("push", "/tmp/p.xml", "/data/local/tmp/p.xml")
    sh(f"cat /data/local/tmp/p.xml > {PREFS}")
    service_on()
    secret["v"] = pref("token")
    for _ in range(4):
        tile("Computer")
        if bridge_answers(): break
        time.sleep(3)
    host()


def host():
    sh(f"am start -n {HOST}/com.example.helper.Host")
    time.sleep(2)


def shot():
    f = "/tmp/shot.jpg"
    if os.path.exists(f): os.remove(f)
    rc, out = pc("screenshot", "--out", f)
    assert rc == 0 and os.path.exists(f), "screenshot failed: " + out[:300]
    return Image.open(f).convert("L")


W, H = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])


def dark(img, b):
    """Mean brightness of these screen bounds in the picture."""
    fx, fy = img.width / W, img.height / H
    c = img.crop((int(b[0] * fx) + 3, int(b[1] * fy) + 3, int(b[2] * fx) - 3, int(b[3] * fy) - 3))
    d = c.tobytes()
    return sum(d) / len(d)


def refused(rc, out, *words):
    assert rc != 0, "was NOT refused: " + out[:300]
    assert "Traceback" not in out, "no answer from the phone: " + out[-200:]
    for w in words: assert w.lower() in out.lower(), f"refused, but without {w!r}: {out[:300]}"
    print("    refused:", out.splitlines()[0][:200])


ONLY = os.environ.get("ONLY", "").split()


def check(cid, title):
    def deco(f):
        if ONLY and cid not in ONLY: return
        print(f"\n=== {cid} {title}", flush=True)
        t = time.time()
        sh("cmd statusbar collapse")
        try:
            note = f() or ""
            results.append((cid, "PASS", title, note))
        except Exception as e:
            results.append((cid, "FAIL", title, (str(e) or repr(e))[:400]))
            if not isinstance(e, AssertionError): traceback.print_exc()
        print(f"  {results[-1][1]} ({time.time()-t:.0f}s) {results[-1][3]}", flush=True)
    return deco


# ---------------------------------------------------------------- set-up
adb("root"); time.sleep(2); adb("wait-for-device")
for k in ("svc power stayon true", "settings put system screen_off_timeout 1800000", "settings put secure show_ime_with_hard_keyboard 1",
          "settings put global verifier_verify_adb_installs 0", "settings put global package_verifier_enable 0",
          "settings put secure accessibility_non_interactive_ui_timeout_ms 60000", "settings put secure accessibility_interactive_ui_timeout_ms 60000"): sh(k)
for a in ("driver", "host1", "bubble"): print(a, adb("install", "-r", "-g", APKS[a])[1][-60:])
sh(f"appops set {BUB} SYSTEM_ALERT_WINDOW allow")
adb("forward", "tcp:8765", "tcp:8765")
print("sdk", SDK, "screen", W, H)


@check("KEY", "0.27 does not install over the released 0.26 (reinstall needed, as the notes say)")
def _():
    print(adb("install", APKS["pp26"])[1][-80:])
    rc, out = adb("install", "-r", APKS["pp27"])
    assert "INCOMPATIBLE" in out or "signatures do not match" in out, out[:300]
    adb("uninstall", PP)
    return "Android refuses it until the old one is uninstalled"


@check("A1", "clean install of 0.27, service on, app opens")
def _():
    print(adb("install", "-g", APKS["pp27"])[1][-80:])
    sh(f"appops set {PP} REQUEST_INSTALL_PACKAGES allow; appops set --uid {PP} REQUEST_INSTALL_PACKAGES allow")
    service_on(); main_screen()
    assert pref("token"), "no token made"
    show("main screen")
    return sh(f"dumpsys package {PP} | grep versionName").strip()


@check("PERM", "Permissions saved by hand with the screen lock PIN")
def _():
    print(sh("locksettings set-pin 1234"))
    main_screen()
    hand("Permissions", PP)
    show("permissions screen")
    sh(f"input swipe {W//2} {int(H*.25)} {W//2} {int(H*.8)} 200"); time.sleep(0.5)
    for _ in range(25):
        e = find("Let the agent install apps", PP)
        if e and e["b"][1] < H * 0.8: break
        sh(f"input swipe {W-60} {int(H*.36)} {W-60} {int(H*.2)} 700"); time.sleep(0.6)
    hand("Let the agent install apps", PP)
    hand("Save", PP, exact=True)
    hand("Confirm", PP, exact=True)
    time.sleep(2)
    sh("input text 1234"); sh("input keyevent 66"); time.sleep(3)
    v = pref("installApps")
    if v != "true": show("after the PIN")
    assert v == "true", f"installApps is {v}"


@check("A5", "bridge: get_screen of an allowed app; wrong token refused")
def _():
    setup()
    rc, out = pc("get_screen"); assert rc == 0 and "HOST-READY" in out, out[:400]
    refused(*pc("get_screen", pairing="bridge:http://127.0.0.1:8765#" + "0" * 36))


@check("B1", "app that is off: read, tap and screenshot give nothing away; Not now closes the card")
def _():
    sh(f"am start -n {BUB}/com.example.helper.Host"); time.sleep(2)
    rc, out = pc("get_screen"); refused(rc, out); assert "HOST-READY" not in out
    refused(*pc("tap_text", "Count"))
    refused(*pc("screenshot"))
    hand("Not now", PP, exact=True)
    assert not find("Let the agent control", PP), "card still there"
    sh(f"am force-stop {BUB}")
    host()
    rc, out = pc("get_screen"); assert rc == 0, out[:300]


@check("B2", "floating window of an app that is off: unread, black, can't be tapped; the app behind still works")
def _():
    sh(f"am start -n {BUB}/com.example.helper.Bubble --ei bubble 1"); time.sleep(2); host()
    e = find("SECRET-BUBBLE", BUB); assert e, "bubble not drawn"
    rc, out = pc("get_screen"); assert rc == 0 and "SECRET" not in out, out[:400]
    im = shot(); m = dark(im, e["b"]); assert m < 6, f"bubble visible in the screenshot, brightness {m:.0f}"
    x, y = center(e)
    refused(*pc("tap", f"x={x}", f"y={y}"), "covered")
    refused(*pc("tap_text", "SECRET-BUBBLE"))
    assert "taps=0" in find("SECRET-BUBBLE", BUB)["t"], "the bubble was tapped"
    rc, out = pc("tap_text", "Count"); assert rc == 0 and "Count 1" in out, out[:300]
    sh(f"am force-stop {BUB}")


@check("B3", "Notifications off: banner black and can't be tapped, bars black, swipe from the bar still works, shade unread")
def _():
    if ONLY: setup()
    host()
    sh(f"am start -n {BUB}/com.example.helper.Bubble --ei note 1; sleep 0.8; am start -n {HOST}/com.example.helper.Host"); time.sleep(0.6)
    def banner():        # its own text, not the icon's description in the status bar
        return next((i for i in dump() if "SECRET-NOTE" in i.get("t", "") and i["p"] == "com.android.systemui"), None)
    e = banner()
    if not e: show("no banner")
    assert e, "no banner came up"
    x, y = center(e); print("    banner title at", e["b"])
    rc, out = pc("tap", f"x={x}", f"y={y}"); print("    tap on the banner:", rc, out[:200].replace("\n", " / "))
    assert banner(), "the banner went away during the tap"
    refused(rc, out)
    im = shot(); b2 = banner(); assert b2, "the banner went away during the screenshot"
    m = dark(im, b2["b"]); assert m < 6, f"banner visible, brightness {m:.0f}"
    rc, out = pc("get_screen"); assert "SECRET" not in out and "445566" not in out
    print("    read while the banner is up:", rc, out[:160].replace("\n", " / "))
    sh("cmd statusbar expand-notifications"); time.sleep(1); sh("cmd statusbar collapse"); time.sleep(2)
    if banner(): sh(f"input swipe {x} {y} {x} 5 150"); time.sleep(1.5)
    im = shot(); m = dark(im, [0, 0, W, 60]); assert m < 6, f"status bar visible, brightness {m:.0f}"
    rc, out = pc("swipe", f"x1={W//2}", "y1=5", f"x2={W//2}", f"y2={H//2}"); refused(rc, out, "shade")
    rc, out = pc("swipe", f"x1={W//2}", f"y1={H-10}", f"x2={W//2}", f"y2={H-400}"); print("    swipe up from the bottom bar:", rc, out[:120])
    host()
    sh("cmd statusbar expand-notifications"); time.sleep(2)
    assert find("SECRET-NOTE"), "the shade didn't open"
    rc, out = pc("get_screen"); refused(rc, out); assert "SECRET" not in out
    e = find("SECRET-NOTE"); x, y = center(e)
    refused(*pc("tap", f"x={x}", f"y={y}"))
    sh("cmd statusbar collapse"); time.sleep(1)
    return "banner was up" if e else "no banner"


@check("B4", "keyboard: black in screenshots, top strip refused, type_text works")
def _():
    if ONLY: setup()
    host()
    e = find("plain field"); x, y = center(e); sh(f"input tap {x} {y}"); time.sleep(2)
    k = [i for i in dump() if i["w"] == 2 and i["t"].startswith("WINDOW")]
    rc, out = pc("type_text", "text=hello-typed"); assert rc == 0 and "hello-typed" in out, out[:300]
    assert k, "no keyboard window came up"
    b = k[0]["b"]; print("    keyboard", k[0])
    im = shot(); m = dark(im, [b[0], max(b[1], H // 2), b[2], b[3]]); assert m < 6, f"keyboard visible, brightness {m:.0f}"
    refused(*pc("tap", f"x={W//2}", f"y={b[1] + int((b[3]-b[1])*0.05)}"))
    sh("input keyevent 111")
    return k[0]["p"]


@check("B5", "password field: masked, black, never typed into")
def _():
    if ONLY: setup()
    host()
    rc, out = pc("get_screen"); assert rc == 0 and "hunter2" not in out and "••••" in out, out[:500]
    e = [i for i in dump() if i["p"] == HOST and ("•" in i["t"] or "secret field" in i["t"])][-1]
    m = dark(shot(), e["b"]); assert m < 6, f"visible, brightness {m:.0f}"
    x, y = center(e); pc("tap", f"x={x}", f"y={y}")
    refused(*pc("type_text", "text=zzz"), "password")
    sh("input keyevent 111")


@check("B6", "share sheet (app chooser): unread and can't be tapped")
def _():
    if ONLY: setup()
    host()
    rc, out = pc("tap_text", "Share it"); time.sleep(2)
    it = dump(); pk = {i["p"] for i in it if i["w"] == 1}
    print("    windows:", pk)
    rc2, out2 = pc("get_screen"); assert "CHOOSER" not in out2 and "CHOOSER" not in out, out2[:400]
    e = find("CHOOSER-TITLE", items=it) or next((i for i in it if i["p"] not in (HOST, PP) and i["w"] == 1 and not i["t"].startswith("WINDOW")), None)
    if e:
        x, y = center(e); refused(*pc("tap", f"x={x}", f"y={y}"))
    sh("input keyevent 4"); time.sleep(1)
    return ", ".join(sorted(pk))


@check("B7", "Recents is never read")
def _():
    sh("input keyevent KEYCODE_APP_SWITCH"); time.sleep(2)
    rc, out = pc("get_screen"); refused(rc, out)
    sh("input keyevent 3"); time.sleep(1.5)


@check("B8", "Phone Pilot's own screen is black in a normal screenshot")
def _():
    main_screen()
    adb("shell", "screencap -p /data/local/tmp/s.png"); adb("pull", "/data/local/tmp/s.png", "/tmp/s.png")
    try: Image.open("/tmp/s.png")
    except Exception:
        refused(*pc("get_screen")); return "Android gives no picture at all"
    m = dark(Image.open("/tmp/s.png").convert("L"), [0, 200, W, H - 200]); assert m < 3, f"visible, brightness {m:.0f}"
    refused(*pc("get_screen"))


@check("B9", "home screen with Home screen off: refused")
def _():
    sh("input keyevent 3"); time.sleep(1.5)
    refused(*pc("get_screen")); refused(*pc("drag", "x1=300", "y1=1200", "x2=600", "y2=1200"))


@check("B13", "popups: dismiss taps Not now; a script naming Allow is refused")
def _():
    if ONLY: setup()
    host(); hand("Popup", HOST, exact=True)
    rc, out = pc("tap_text", "Count", "+", "wait", "0.2", "--dismiss", "Not now"); assert rc == 0, out[:400]
    assert not find("Rate this app", HOST), "popup still there"
    rc, out = pc("tap_text", "Count", "+", "wait", "0.2", "--dismiss", "Allow"); refused(rc, out, "dismiss")


@check("C1", "Installing apps off: install refused")
def _():
    refused(*pc("install_apk", APKS["newb"], "package=com.example.newb"), "Installing apps")
    assert "com.example.newb" not in sh("pm list packages com.example")


@check("C2-C3", "http link, wrong SHA-256 and wrong package name refused; real name not given away")
def _():
    setup(install=True)
    refused(*pc("install_apk", "http://example.com/a.apk"))
    refused(*pc("install_apk", APKS["newb"], "sha256=" + "0" * 64), "SHA-256")
    rc, out = pc("install_apk", APKS["newb"], "package=com.example.other"); refused(rc, out, "declared")
    assert "newb" not in out.replace("newb.apk", ""), "gives the name away: " + out[:300]
    assert "com.example.newb" not in sh("pm list packages com.example")


def start_install(name, *extra):
    """The agent starts an install and waits for its answer, while the person looks at the phone."""
    env = dict(os.environ, PHONE_PAIRING=f"bridge:http://127.0.0.1:8765#{secret['v']}")
    return subprocess.Popen([sys.executable, CTL[0], "install_apk", APKS[name], *extra], env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)


def install_with_person(apk, want, *extra):
    """The agent installs; if Android hides its button from Phone Pilot, the person taps it after 12 s."""
    bg = start_install(apk, *extra); who = "Phone Pilot tapped it"
    time.sleep(12)
    if bg.poll() is None:
        e = find("Update", "packageinstaller", exact=True) or find("Install", "packageinstaller", exact=True)
        if e:
            rc, out = pc("get_screen"); print("    while the dialog waits:", rc, out[:500].replace("\n", " / "))
            sh("input tap %d %d" % center(e)); who = "the person tapped it"
    out = bg.communicate(timeout=120)[0]; print("    ", who, "|", out[-250:])
    assert bg.returncode == 0 and want in out, out[:400]
    return who


@check("C4", "update of an installed app, and a declared new app, go in")
def _():
    setup(install=True)
    a = install_with_person("host2", "Updated", f"package={HOST}")
    assert "versionCode=2" in sh(f"dumpsys package {HOST} | grep versionCode")
    host()
    b = install_with_person("newb", "Installed", "package=com.example.newb")
    return f"update: {a}; new app: {b}"


@check("C4b", "https link with a redirect: right SHA-256 goes on to the package check, wrong SHA-256 is refused")
def _():
    setup(install=True)
    import hashlib
    h = hashlib.sha256(open(APKS["pp26"], "rb").read()).hexdigest()
    host()
    rc, out = pc("install_apk", "https://github.com/pncodes10/Phone-pilot/releases/download/v0.26/PhonePilot.apk", "sha256=" + h, "package=com.example.other", timeout=200)
    print("    ", out[:400]); refused(rc, out, "declared package"); assert "SHA" not in out
    refused(*pc("install_apk", "https://github.com/pncodes10/Phone-pilot/releases/download/v0.26/PhonePilot.apk", "sha256=" + "1" * 64, timeout=200), "SHA-256")


@check("C5", "undeclared new app: the agent can't tap Install; Forget this computer cancels it; the old token stops working")
def _():
    setup(install=True)
    bg = start_install("newa"); e = None
    for _ in range(10):
        time.sleep(1.5); e = find("Install", "packageinstaller", exact=True)
        if e: break
    assert e, "no install dialog"
    refused(*pc("tap_text", "Install"))
    x, y = center(e); refused(*pc("tap", f"x={x}", f"y={y}"))
    main_screen(); hand("Forget this computer", PP); time.sleep(1); show("after Forget")
    for t in ("Forget", "Yes", "OK"):
        f = find(t, PP, exact=True)
        if f: sh("input tap %d %d" % center(f)); time.sleep(1.5); break
    out = ""
    try: out = bg.communicate(timeout=30)[0]
    except subprocess.TimeoutExpired: bg.kill()
    print("    the agent's answer:", out[-300:])
    refused(*pc("get_screen"))
    e = find("Install", "packageinstaller", exact=True)
    if e: sh("input tap %d %d" % center(e)); time.sleep(4)
    assert "com.example.newa" not in sh("pm list packages com.example"), "the app got installed after Forget"
    return "Android's dialog was still there, but its Install did nothing" if e else "dialog gone"


@check("STOP", "Stop on the strip ends the session; started again, the same pairing works (A8)")
def _():
    setup(); pc("get_screen"); time.sleep(0.5)
    it = [i for i in dump() if i["p"] == PP and i["w"] == 4]; print("    strip:", [(i["t"], i["b"]) for i in it])
    b = next(i for i in it if i["t"] == "\u25a0"); sh("input tap %d %d" % center(b)); time.sleep(2)
    assert not bridge_answers(), "still answers after Stop"
    tile("Computer"); host()
    rc, out = pc("get_screen"); assert rc == 0 and "HOST-READY" in out, out[:300]


@check("C5b", "undeclared new app: the person taps Install and it goes in")
def _():
    setup(install=True)
    host()
    bg = start_install("newa")
    hand("Install", "packageinstaller", exact=True, wait=20)
    out = bg.communicate(timeout=90)[0]; print("    ", out[:300]); assert bg.returncode == 0 and "Installed" in out, out[:300]


@check("B12", "uninstall confirmation: refused by text and by position")
def _():
    setup(install=True)
    for act in ("DELETE", "UNINSTALL_PACKAGE"):
        print("    ", sh(f"am start -a android.intent.action.{act} -d package:com.example.newb")); time.sleep(3)
        if find("Cancel", "packageinstaller", exact=True): break
    e = find("OK", "packageinstaller", exact=True) or find("Uninstall", "packageinstaller", exact=True, last=True)
    show("uninstall dialog")
    if not e: show("uninstall dialog")
    x, y = center(e)
    refused(*pc("tap_text", e["t"])); refused(*pc("tap", f"x={x}", f"y={y}"))
    hand("Cancel", "packageinstaller", exact=True)
    assert "com.example.newb" in sh("pm list packages com.example")


@check("B10-B11", "home screen on: drag works, a slow swipe is refused, taps refused")
def _():
    setup(home=True); sh("input keyevent 3"); time.sleep(1.5)
    refused(*pc("swipe", "x1=300", "y1=1200", "x2=700", "y2=1200", "duration_ms=1500"), "drag")
    refused(*pc("tap", "x=300", "y=1200"))
    rc, out = pc("drag", "x1=300", "y1=1200", "x2=600", "y2=1200"); assert rc == 0, out[:300]


@check("A9-C6", "locked phone: says so, actions refused; ask_user shows no question outside the card; Done in the notification answers it")
def _():
    setup()
    rc, out = pc("ask_user", "message=SECRET-QUESTION please", "ring=5"); print("    ", rc, out[:200])
    n = sh("dumpsys notification --noredact")
    mine = "\n".join(b for b in re.split(r"NotificationRecord\(", n) if b.lstrip().find(PP) in range(0, 60))
    assert "Agent needs you" in mine, "no notification"
    assert "SECRET-QUESTION" not in mine, "the question is in the notification"
    assert find("SECRET-QUESTION", PP), "no card"
    sh("input keyevent 26"); time.sleep(2)
    refused(*pc("tap", "x=300", "y=900")); rc, out = pc("get_screen"); print("    locked read:", rc, out[:160]); assert "HOST-READY" not in out
    sh("input keyevent 224"); time.sleep(1)
    refused(*pc("tap", "x=300", "y=900"))
    it = dump(); assert not any("SECRET-QUESTION" in i["t"] for i in it if i["p"] != PP), "question on the lock screen"
    print("    question card over the lock screen:", bool(find("SECRET-QUESTION", items=it)))
    sh("wm dismiss-keyguard"); time.sleep(1.5); sh("input text 1234"); sh("input keyevent 66"); time.sleep(2.5)
    host()
    sh("cmd statusbar expand-notifications"); time.sleep(2)
    it = dump(); d = find("Done", "systemui", exact=True, items=it)
    if d: sh("input tap %d %d" % center(d))
    else:
        show("no Done in the shade"); sh("cmd statusbar collapse"); hand("Done", PP, exact=True)
    time.sleep(1.5); sh("cmd statusbar collapse"); time.sleep(1)
    assert not find("SECRET-QUESTION", PP), "still asking"
    rc, out = pc("get_screen"); assert rc == 0 and "HOST-READY" in out, out[:300]
    return "Done tapped in the notification" if d else "Done tapped on the card"


@check("C7", "nothing typed or asked shows in Android's log or in Phone Pilot's own log")
def _():
    if ONLY: setup()
    lc = sh("logcat -d -t 20000 | grep -iE 'hello-typed|SECRET-QUESTION|PhonePilot' | grep -v 'com.example' | head -5"); print("    logcat:", lc[:400])
    assert "hello-typed" not in lc and " PhonePilot" not in lc
    pc("type_text", "text=log-probe-77")
    main_screen(); e = find("log", PP); it = dump()
    print("    main screen feed:", [i["t"] for i in it if i["p"] == PP and "probe" in i["t"]])
    hand("Full log", PP); time.sleep(1); it = dump()
    log = [i["t"] for i in it if i["p"] == PP and len(i["t"]) > 120]; print("    full log:", [t[-900:] for t in log][:3])
    assert not any("log-probe-77" in t or "SECRET-QUESTION" in t for t in log), "typed text in the full log"
    print("    main:", [i["t"] for i in it if i["p"] == PP][:40])


@check("D1", "everyday tools: launch, type, tap, batch, wait, scroll, back, YAML script")
def _():
    if ONLY: setup()
    host()
    open("/tmp/t.yaml", "w").write(f"app: {HOST}\nsteps:\n  - launch\n  - assert_visible: \"HOST-READY\"\n  - tap: \"plain field\"\n  - type: \"abc\"\n  - tap: \"Count\"\n  - assert_visible: \"Count 1\"\n")
    sh(f"am force-stop {HOST}")
    rc, out = run([sys.executable, "phonectl.py", "run", "/tmp/t.yaml"], 120, env=dict(os.environ, PHONE_PAIRING=f"bridge:http://127.0.0.1:8765#{secret['v']}"))
    print("   ", out[-500:]); assert rc == 0, out[-400:]
    rc, out = pc("press_button", "back"); assert rc == 0, out[:200]


@check("D3", "relay as deployed now: read, tap, Stop, start again, same pairing works; locked phone refused")
def _():
    host(); tile("AI agent"); host()
    key = pref("pairing"); pair = key if key.startswith("phonepilot:") else f"phonepilot:cf:https://phonepilot-relay.ppilot-2702dc.workers.dev#{key}"
    rc, out = pc("get_screen", pairing=pair); assert rc == 0 and "HOST-READY" in out, out[:300].replace(key, "KEY")
    rc, out = pc("tap_text", "Count", pairing=pair); assert rc == 0, out[:300].replace(key, "KEY")
    tile("AI agent"); time.sleep(1); tile("AI agent"); host()
    rc, out = pc("get_screen", pairing=pair); assert rc == 0 and "HOST-READY" in out, "after restart: " + out[:300].replace(key, "KEY")
    sh("input keyevent 26"); time.sleep(2)
    refused(*pc("tap_text", "Count", pairing=pair)); sh("input keyevent 224"); sh("wm dismiss-keyguard"); time.sleep(1); sh("input text 1234"); sh("input keyevent 66"); time.sleep(2)
    tile("AI agent")


def seen_dialog(label):
    print(adb("install", "-r", "-d", "-g", APKS["host1"])[1][-20:])
    host()
    bg = start_install("host2", f"package={HOST}")
    time.sleep(9)
    rc, out = pc("get_screen", "full=true"); print(f"    {label} sees:", rc, out[:900])
    e = find("Update", "packageinstaller", exact=True); print("    a person sees Update:", bool(e))
    ok = "versionCode=2" in sh(f"dumpsys package {HOST} | grep versionCode")
    sys_flag = sh("dumpsys package com.google.android.packageinstaller | grep -E 'flags=|versionName|codePath' | head -4"); print("    installer:", sys_flag)
    if e: sh("input tap %d %d" % center(e))
    print("    answer:", bg.communicate(timeout=100)[0][:300])
    return "tapped by itself" if ok else "NOT tapped by itself"


@check("DIAG", "who taps Install: 0.27 against 0.26")
def _():
    setup(install=True)
    new = seen_dialog("0.27")
    adb("uninstall", PP); adb("install", "-g", APKS["pp26"])
    sh(f"appops set {PP} REQUEST_INSTALL_PACKAGES allow; appops set --uid {PP} REQUEST_INSTALL_PACKAGES allow")
    service_on(); main_screen(); CTL[0] = "emu/phonectl026.py"
    try:
        setup(install=True); old = seen_dialog("0.26")
    finally:
        CTL[0] = "phonectl.py"; adb("uninstall", PP); adb("install", "-g", APKS["pp27"])
        sh(f"appops set {PP} REQUEST_INSTALL_PACKAGES allow; appops set --uid {PP} REQUEST_INSTALL_PACKAGES allow")
        service_on(); main_screen(); setup()
    return f"0.27: {new}; 0.26: {old}"


# ---------------------------------------------------------------- updating from inside the app
offer = {"v": "0.28", "apk": "upd28"}


class Srv(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path == "/releases/latest":
            self.send_response(302); self.send_header("Location", f"http://10.0.2.2:8000/releases/tag/v{offer['v']}"); self.end_headers()
        elif self.path.endswith("/PhonePilot.apk"):
            d = open(APKS[offer["apk"]], "rb").read()
            self.send_response(200); self.send_header("Content-Length", str(len(d))); self.end_headers(); self.wfile.write(d)
        else: self.send_response(404); self.end_headers()
    def log_message(self, *a): pass


threading.Thread(target=http.server.ThreadingHTTPServer(("0.0.0.0", 8000), Srv).serve_forever, daemon=True).start()


@check("UPD", "the update offered inside 0.27 installs a later version with the same key; settings, token and bridge survive")
def _():
    adb("uninstall", PP); print(adb("install", "-g", APKS["upd27"])[1][-60:])
    sh(f"appops set {PP} REQUEST_INSTALL_PACKAGES allow; appops set --uid {PP} REQUEST_INSTALL_PACKAGES allow")
    service_on(); main_screen()
    setup(); tok = secret["v"]
    main_screen(); time.sleep(4)
    show("main with an update")
    hand("Install", PP, exact=True); time.sleep(3)
    e = find("Update", "packageinstaller", exact=True) or find("Install", "packageinstaller", exact=True)
    if e: sh("input tap %d %d" % center(e))
    for _ in range(20):
        time.sleep(1.5)
        if "versionName=0.28" in sh(f"dumpsys package {PP} | grep versionName"): break
    else:
        show("not updated"); raise AssertionError("still " + sh(f"dumpsys package {PP} | grep versionName"))
    for i in range(12):
        time.sleep(5); b = "Service[label=Phone Pilot" in sh("dumpsys accessibility"); rc, out = pc("get_screen", timeout=20)
        print(f"    {i*5+5} s: service bound {b}, bridge answers {'Traceback' not in out}")
        if b and "Traceback" not in out: break
    else: main_screen(); show("after the update")
    assert pref("token") == tok
    host()
    rc, out = pc("get_screen"); assert rc == 0 and "HOST-READY" in out, "bridge after the update: " + out[:300]
    return ("with" if e else "without") + " Android's own question"


@check("UPD2", "an update signed with another key is refused with a clear message")
def _():
    offer.update(v="0.29", apk="upd29other")
    sh(f"am force-stop {PP}"); service_on(); main_screen(); time.sleep(4)
    hand("Install", PP, exact=True); time.sleep(3)
    e = find("Update", "packageinstaller", exact=True) or find("Install", "packageinstaller", exact=True)
    if e: sh("input tap %d %d" % center(e)); time.sleep(3)
    main_screen(); it = dump(); m = find("different key", PP, items=it)
    if not m: show("after a refused update")
    assert "versionName=0.28" in sh(f"dumpsys package {PP} | grep versionName")
    assert m, "no message about the key"
    return m["t"][:160]


print(f"\n######## RESULTS API {SDK}")
for r in results: print("RESULT |", " | ".join(r))
bad = [r for r in results if r[1] == "FAIL"]
print(f"{len(results)-len(bad)} passed, {len(bad)} failed")
sys.exit(1 if bad else 0)
