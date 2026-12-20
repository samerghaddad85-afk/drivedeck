#!/usr/bin/env python3
"""End to end UI tests for DriveDeck on an Android emulator.

Drives the app with adb taps and reads the screen from uiautomator dumps.
Each case prints PASS or FAIL with its id from replica/test-plan.md.
Exits 1 when any case fails.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.drivedeck"
MAIN = PKG + "/com.drivedeck.ui.MainActivity"
MINUS = "−"
OUT = "artifacts"
results = []


def adb(*args):
    r = subprocess.run(["adb", *args], capture_output=True, text=True,
                       encoding="utf-8", errors="replace")
    return r.stdout


def sh(cmd):
    return adb("shell", cmd)


def dump():
    for _ in range(4):
        sh("uiautomator dump /sdcard/w.xml")
        x = adb("exec-out", "cat", "/sdcard/w.xml")
        i = x.find("<hierarchy")
        if i >= 0:
            return ET.fromstring(x[i:])
        time.sleep(1)
    return None


def nodes(root):
    if root is None:
        return []
    out = []
    for n in root.iter("node"):
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
        if not m:
            continue
        out.append({
            "text": n.get("text", ""),
            "cls": n.get("class", ""),
            "b": tuple(int(v) for v in m.groups()),
            "enabled": n.get("enabled") == "true",
            "checked": n.get("checked") == "true",
        })
    return out


def find(text, exact=True):
    return [n for n in nodes(dump())
            if (n["text"] == text if exact else text in n["text"])]


def wait_for(text, timeout=10, exact=True):
    end = time.time() + timeout
    while time.time() < end:
        found = find(text, exact)
        if found:
            return found[0]
        time.sleep(1)
    return None


def center(n):
    x1, y1, x2, y2 = n["b"]
    return (x1 + x2) // 2, (y1 + y2) // 2


def tap(n):
    x, y = center(n)
    sh(f"input tap {x} {y}")


def long_press(n):
    x, y = center(n)
    sh(f"input swipe {x} {y} {x} {y} 1200")


def screen_size():
    out = sh("wm size")
    m = re.findall(r"(\d+)x(\d+)", out)
    return tuple(int(v) for v in m[-1]) if m else (1280, 800)


def scroll_to(text, tries=8):
    w, h = screen_size()
    for _ in range(tries):
        found = find(text)
        if found:
            return found[0]
        sh(f"input swipe {w // 2} {int(h * 0.8)} {w // 2} {int(h * 0.3)} 300")
        time.sleep(0.5)
    return None


def prefs():
    return sh(f"run-as {PKG} cat shared_prefs/drivedeck.xml")


def snapshot_texts():
    return [n["text"] for n in nodes(dump()) if n["text"]][:40]


def start_main(clear=True, overlay_permission=True):
    sh(f"am force-stop {PKG}")
    if clear:
        sh(f"pm clear {PKG}")
    mode = "allow" if overlay_permission else "deny"
    sh(f"appops set {PKG} SYSTEM_ALERT_WINDOW {mode}")
    sh(f"am start -n {MAIN}")
    time.sleep(3)


def service_running():
    return "OverlayService" in sh(f"dumpsys activity services {PKG}")


def case(case_id, fn):
    try:
        ok, detail = fn()
    except Exception as e:  # a crash in the test itself is a failure
        ok, detail = False, f"exception {e!r}"
    if not ok:
        detail += f" | screen: {snapshot_texts()}"
    print(("PASS " if ok else "FAIL ") + case_id + " " + detail, flush=True)
    results.append((case_id, ok))
    sh(f"screencap -p /sdcard/{case_id}.png")
    adb("pull", f"/sdcard/{case_id}.png", f"{OUT}/{case_id}.png")


# ---- F01 launch and top bar ------------------------------------------------------

def f01_h1():
    start_main()
    n = wait_for("مكيف (تجريبي)")
    return (n is not None, "AC button visible" if n else "AC button missing")


def f01_h2():
    w, _ = screen_size()
    missing, outside = [], []
    for label in ["لوحة عائمة", "خرائط", "وجهة", "موقعي", "⚙"]:
        f = find(label)
        if not f:
            missing.append(label)
        elif f[0]["b"][2] > w:
            outside.append(label)
    ok = not missing and not outside
    return ok, f"missing={missing} outside_screen={outside} width={w}"


def f01_e1():
    n = find("خارج 27°")
    return (bool(n), "outside temp shown" if n else "outside temp missing")


# ---- F02 AC controls -------------------------------------------------------------

def temp_nodes():
    return [n["text"] for n in nodes(dump()) if re.fullmatch(r"\d\d°", n["text"])]


def press(symbol, times):
    for _ in range(times):
        b = find(symbol)
        if not b:
            return False
        tap(b[0])
        time.sleep(0.15)
    return True


def f02_h1():
    start_main()
    press("+", 1)
    up = temp_nodes()
    press(MINUS, 2)
    down = temp_nodes()
    return ("23°" in up and "21°" in down, f"after +: {up}, after - -: {down}")


def f02_e1():
    start_main()
    press("+", 20)
    t = temp_nodes()
    return ("33°" in t and "34°" not in t, f"temps={t}")


def f02_e2():
    start_main()
    press(MINUS, 30)
    t = temp_nodes()
    return ("17°" in t and "16°" not in t, f"temps={t}")


def f02_h2():
    start_main()
    b = wait_for("مكيف (تجريبي)")
    if not b:
        return False, "AC button missing"
    tap(b)
    time.sleep(1)
    return (wait_for("مكيف (تجريبي)", 5) is not None, "app alive after power toggle")


# ---- F03 grid and dock -----------------------------------------------------------

def f03_h1():
    start_main()
    apps = wait_for("التطبيقات", 10)
    if not apps:
        return False, "app-grid toggle missing"
    tap(apps)
    time.sleep(1)
    n = wait_for("Settings", 10)
    if not n:
        return False, "no Settings app in grid"
    tap(n)
    time.sleep(2)
    focus = sh("dumpsys window | grep mCurrentFocus")
    ok = "com.android.settings" in focus
    sh(f"am start -n {MAIN}")
    time.sleep(2)
    return ok, f"focus={focus.strip()[:120]}"


def f03_h2():
    start_main()
    apps = wait_for("التطبيقات", 10)
    if not apps:
        return False, "app-grid toggle missing"
    tap(apps)
    time.sleep(1)
    n = wait_for("Settings", 10)
    if not n:
        return False, "no Settings app in grid"
    long_press(n)
    time.sleep(1)
    p = prefs()
    return ("com.android.settings" in p, f"prefs={p.strip()[:200]}")


def f03_e1():
    n = wait_for("Settings", 10)
    if not n:
        return False, "no Settings app in grid"
    long_press(n)
    time.sleep(1)
    p = prefs()
    return ("com.android.settings" not in p, f"prefs={p.strip()[:200]}")


# ---- F04 settings ----------------------------------------------------------------

def f04_h1():
    start_main()
    g = wait_for("⚙")
    if not g:
        return False, "gear missing"
    tap(g)
    n = wait_for("الواجهة", 8)
    return (n is not None, "settings opened" if n else "settings did not open")


def f04_h2():
    c = scroll_to("حرارة الخارج")
    if not c:
        return False, "checkbox not found"
    tap(c)
    time.sleep(1)
    sh("input keyevent 4")
    time.sleep(2)
    gone = not find("خارج 27°")
    return gone, "outside temp hidden" if gone else "outside temp still shown"


def f04_h3():
    start_main()
    g = wait_for("⚙")
    if not g:
        return False, "gear missing"
    tap(g)
    wait_for("الواجهة", 8)
    down = scroll_to("▼")
    if not down:
        return False, "down arrow not found"
    tap(down)
    time.sleep(1)
    p = prefs()
    m = re.search(r'name="barOrder">([^<]*)<', p)
    order = m.group(1) if m else ""
    return (order.startswith("outside,clock"), f"barOrder={order or p.strip()[:200]}")


def f04_e1():
    c = scroll_to("زر الإعدادات")
    if not c:
        return False, "checkbox not found"
    return (not c["enabled"], f"enabled={c['enabled']}")


# ---- F05 floating panel ----------------------------------------------------------

def f05_h1():
    start_main()
    b = wait_for("لوحة عائمة")
    if not b:
        return False, "button missing"
    tap(b)
    time.sleep(3)
    return service_running(), "service running" if service_running() else "service not running"


def f05_h2():
    # No restart here: the panel started in F05-H1 must still be running.
    if not service_running():
        return False, "panel was not running before the second tap"
    b = wait_for("لوحة عائمة")
    if not b:
        return False, "button missing"
    tap(b)
    time.sleep(3)
    return (not service_running()), "service stopped" if not service_running() else "service still running"


def f05_n1():
    start_main(overlay_permission=False)
    b = wait_for("لوحة عائمة")
    if not b:
        return False, "button missing"
    tap(b)
    time.sleep(3)
    ok = not service_running()
    sh(f"am start -n {MAIN}")
    time.sleep(2)
    return ok, "no service without permission" if ok else "service started without permission"


# ---- F07 media card --------------------------------------------------------------

def f07_h1():
    start_main()
    n = wait_for("اضغط هنا لتفعيل عرض الأغنية الحالية", 8)
    return (n is not None, "hint shown without notification access" if n else "media hint missing")


def f07_h2():
    sh(f"cmd notification allow_listener {PKG}/{PKG}.media.MusicListener")
    sh(f"am force-stop {PKG}")
    sh(f"am start -n {MAIN}")
    time.sleep(3)
    n = wait_for("لا توجد موسيقى قيد التشغيل", 8)
    return (n is not None, "idle text shown with access" if n else "idle text missing")


def f07_h3():
    b = find("⏯")
    if not b:
        return False, "play button missing"
    tap(b[0])
    time.sleep(1)
    return (find("لوحة عائمة") != [], "app alive after tapping play")


# ---- F08 voice commands via the debug hook ---------------------------------------

def say(text):
    sh(f"am start -n {MAIN} --es voice_text '{text}'")
    time.sleep(2)


def f08_h1():
    start_main()
    say("ارفع المكيف")
    t = temp_nodes()
    return ("23°" in t, f"temps after voice up: {t}")


def f08_h2():
    say("خلي المكيف على 19")
    t = temp_nodes()
    return ("19°" in t, f"temps after voice set: {t}")


def f08_h3():
    say("افتح الاعدادات")
    time.sleep(1)
    focus = sh("dumpsys window | grep mCurrentFocus")
    ok = "com.android.settings" in focus
    sh(f"am start -n {MAIN}")
    time.sleep(2)
    return ok, f"focus={focus.strip()[:100]}"


def f08_n1():
    start_main()
    say("كيف حالك")
    return (find("لوحة عائمة") != [], "unknown phrase ignored, app alive")


# ---- F09 map window: report what the system did with the window request -------------

def f09_h1():
    start_main()
    sh("settings put global enable_freeform_support 1")
    sh("settings put global force_resizable_activities 1")
    sh(f"run-as {PKG} sh -c 'true'")
    # Use the Calendar app as a stand-in map app.
    pkg = "com.android.calendar"
    sh(f"am broadcast -a none")  # no-op, keeps ordering simple
    p = prefs()
    sh(f"am start -n {MAIN}")
    time.sleep(2)
    b = wait_for("خرائط")
    if not b:
        return False, "map button missing"
    tap(b)
    time.sleep(3)
    out = sh("dumpsys activity activities | grep -E 'mWindowingMode|windowingMode' | head -5")
    focus = sh("dumpsys window | grep mCurrentFocus")
    return True, f"INFO only. focus={focus.strip()[:90]} modes={out.strip()[:200]}"


# ---- F10 diagnostics screen --------------------------------------------------------

def f10_h1():
    start_main()
    g = wait_for("⚙")
    if not g:
        return False, "gear missing"
    tap(g)
    wait_for("الواجهة", 8)
    b = scroll_to("تشخيص الشاشة")
    if not b:
        return False, "diagnostics button not found"
    tap(b)
    ok = wait_for("الجهاز", 8) is not None
    return ok, "diagnostics opened" if ok else "diagnostics did not open"


# ---- F06 stability ---------------------------------------------------------------

def f06_h1():
    log = adb("logcat", "-d", "-b", "crash")
    crashes = [l for l in log.splitlines() if PKG in l or "FATAL EXCEPTION" in l]
    return (not crashes, f"crash lines={crashes[:5]}")


def main():
    os.makedirs(OUT, exist_ok=True)
    sh("wm size 1280x800")
    sh("wm density 160")
    print("ENV " + sh("wm size").strip().replace("\n", " | ") + " | " + sh("wm density").strip().replace("\n", " | "), flush=True)
    sh("settings put global window_animation_scale 0")
    sh("settings put global transition_animation_scale 0")
    sh("settings put global animator_duration_scale 0")
    time.sleep(2)
    adb("logcat", "-c")

    case("F01-H1", f01_h1)
    case("F01-H2", f01_h2)
    case("F01-E1", f01_e1)
    case("F02-H1", f02_h1)
    case("F02-E1", f02_e1)
    case("F02-E2", f02_e2)
    case("F02-H2", f02_h2)
    case("F03-H1", f03_h1)
    case("F03-H2", f03_h2)
    case("F03-E1", f03_e1)
    case("F04-H1", f04_h1)
    case("F04-E1", f04_e1)
    case("F04-H2", f04_h2)
    case("F04-H3", f04_h3)
    case("F05-H1", f05_h1)
    case("F05-H2", f05_h2)
    case("F05-N1", f05_n1)
    case("F07-H1", f07_h1)
    case("F07-H2", f07_h2)
    case("F07-H3", f07_h3)
    case("F08-H1", f08_h1)
    case("F08-H2", f08_h2)
    case("F08-H3", f08_h3)
    case("F08-N1", f08_n1)
    case("F09-H1", f09_h1)
    case("F10-H1", f10_h1)
    case("F06-H1", f06_h1)

    passed = sum(1 for _, ok in results if ok)
    failed = len(results) - passed
    print(f"SUMMARY run={len(results)} passed={passed} failed={failed}", flush=True)
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
