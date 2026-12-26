#!/usr/bin/env python3
"""Drive the debug app on an emulator and save screenshots.

Uses `uiautomator dump` to find nodes by visible text or content description,
so it does not depend on screen pixel positions.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

OUT = "screens"
os.makedirs(OUT, exist_ok=True)


def sh(args, check=True):
    p = subprocess.run(args, capture_output=True, text=True)
    if check and p.returncode != 0:
        print("command failed:", args, p.stderr.strip(), flush=True)
    return p


def waken():
    for args in [
        ["adb", "shell", "svc", "power", "stayon", "true"],
        ["adb", "shell", "settings", "put", "system", "screen_off_timeout", "2147483647"],
        ["adb", "shell", "input", "keyevent", "224"],
        ["adb", "shell", "wm", "dismiss-keyguard"],
    ]:
        sh(args, check=False)


def screen_size():
    p = sh(["adb", "shell", "wm", "size"], check=False)
    m = re.search(r"(\d+)x(\d+)", p.stdout or "")
    if m:
        return int(m.group(1)), int(m.group(2))
    return 1080, 2400


def dump(save_as=None):
    for attempt in range(3):
        sh(["adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml"], check=False)
        data = sh(["adb", "shell", "cat", "/sdcard/ui.xml"], check=False).stdout
        if data.strip().startswith("<?xml"):
            if save_as:
                with open(os.path.join(OUT, save_as), "w", encoding="utf-8") as f:
                    f.write(data)
            try:
                return ET.fromstring(data)
            except ET.ParseError:
                pass
        time.sleep(1)
    return None


def bounds(node):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    return (x1 + x2) // 2, (y1 + y2) // 2


def find(root, needles):
    if root is None:
        return None
    for node in root.iter("node"):
        label = (node.attrib.get("text", "") + " " + node.attrib.get("content-desc", "")).lower()
        if any(n.lower() in label for n in needles) and bounds(node):
            return node
    return None


def tap_text(needles, scrolls=6, exact=False):
    for attempt in range(scrolls + 1):
        root = dump()
        node = find(root, needles)
        if node:
            if exact:
                label = (node.attrib.get("text", "") + " " + node.attrib.get("content-desc", "")).lower().strip()
                if not any(label == n.lower() for n in needles):
                    node = None
            if node:
                x, y = bounds(node)
                sh(["adb", "shell", "input", "tap", str(x), str(y)])
                time.sleep(2.5)
                return True
        sh(["adb", "shell", "input", "swipe", "540", "1600", "540", "600", "300"])
        time.sleep(1.5)
    print("not found:", needles, flush=True)
    return False


def tap(x, y):
    sh(["adb", "shell", "input", "tap", str(x), str(y)])
    time.sleep(1.0)


def debug(msg):
    line = f"{time.strftime('%H:%M:%S')} {msg}"
    print(line, flush=True)
    with open(os.path.join(OUT, "capture-debug.txt"), "a", encoding="utf-8") as f:
        f.write(line + "\n")


def valid_png(path):
    try:
        if os.path.getsize(path) < 1000:
            return False
        with open(path, "rb") as f:
            return f.read(8) == b"\x89PNG\r\n\x1a\n"
    except OSError:
        return False


def shot(name):
    """Capture the screen, retrying until a real PNG comes back."""
    local = os.path.join(OUT, name)
    for attempt in range(3):
        if os.path.exists(local):
            os.remove(local)
        sh(["adb", "shell", "rm", "-f", "/sdcard/shot.png"], check=False)
        p = subprocess.run(
            ["adb", "shell", "screencap", "-p", "/sdcard/shot.png"], capture_output=True
        )
        debug(f"screencap shell attempt={attempt} rc={p.returncode} out={p.stdout[:200]!r} err={p.stderr[:200]!r}")
        ls = subprocess.run(["adb", "shell", "ls", "-l", "/sdcard/shot.png"], capture_output=True, text=True)
        debug(f"screencap ls rc={ls.returncode} out={ls.stdout.strip()!r} err={ls.stderr.strip()!r}")
        pull = subprocess.run(["adb", "pull", "/sdcard/shot.png", local], capture_output=True, text=True)
        debug(f"screencap pull rc={pull.returncode} out={pull.stdout.strip()!r} err={pull.stderr.strip()!r}")
        if valid_png(local):
            debug(f"saved {name} {os.path.getsize(local)}")
            return True
        # Fallback: binary stdout capture.
        p = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True)
        debug(f"screencap exec-out rc={p.returncode} len={len(p.stdout)} err={p.stderr[:200]!r}")
        if p.stdout[:8] == b"\x89PNG\r\n\x1a\n" and len(p.stdout) > 1000:
            with open(local, "wb") as f:
                f.write(p.stdout)
            debug(f"saved {name} {len(p.stdout)} via exec-out")
            return True
        time.sleep(2)
    debug(f"screencap FAILED for {name}")
    return False


def dismiss_dialogs():
    for label in ["Allow", "While using the app", "Only this time", "OK", "Not now", "Skip", "Continue", "Got it"]:
        root = dump()
        node = find(root, [label])
        if node:
            x, y = bounds(node)
            sh(["adb", "shell", "input", "tap", str(x), str(y)])
            time.sleep(1.5)


def wait_for_text(needles, timeout=60):
    deadline = time.time() + timeout
    while time.time() < deadline:
        dismiss_dialogs()
        if find(dump(), needles):
            return True
        time.sleep(3)
    return False


def back(times=1):
    for _ in range(times):
        sh(["adb", "shell", "input", "keyevent", "4"], check=False)
        time.sleep(1.0)


waken()
# The app was started by the workflow; give it time to draw the first screen.
dev = sh(["adb", "devices"], check=False)
debug(f"adb devices: {dev.stdout.strip()!r} {dev.stderr.strip()!r}")
wm = sh(["adb", "shell", "wm", "size"], check=False)
debug(f"wm size: {wm.stdout.strip()!r} {wm.stderr.strip()!r}")
ready = wait_for_text(["Search", "Home", "Settings"], timeout=90)
debug(f"app ready: {ready}")
dismiss_dialogs()
dump("ui-initial.xml")
shot("01-home.png")

# Settings, then turn on Borderless video so the fade can be seen.
if tap_text(["Settings"]):
    dismiss_dialogs()
    shot("02-settings.png")
    dump("ui-settings.xml")
    if tap_text(["Borderless video"], scrolls=14):
        time.sleep(1.5)
        shot("03-borderless-toggled.png")
    back(3)
    dismiss_dialogs()

# Local Music: play the test video pushed by the workflow, if it was indexed.
if tap_text(["Library"]):
    dismiss_dialogs()
    shot("04-library.png")
    dump("ui-library.xml")
    if tap_text(["Local Music", "On This Device"], scrolls=6):
        dismiss_dialogs()
        time.sleep(2)
        shot("05-local-music.png")
        dump("ui-local-music.xml")
        if tap_text(["SoraTest"], scrolls=8):
            dismiss_dialogs()
            shot("06-local-video-tapped.png")
            dump("ui-after-video-tap.xml")
            # A mini player tap opens the full player if the row did not.
            if not find(dump(), ["SoraTest"]):
                pass
            tap_text(["SoraTest"], scrolls=2)
            time.sleep(8)
            dismiss_dialogs()
            shot("07-video-player.png")
            dump("ui-video-player.xml")
            w, h = screen_size()
            # Tap the picture to switch the borderless fade on, if it is not on.
            tap(w // 2, int(h * 0.28))
            time.sleep(5)
            shot("08-video-borderless.png")
            dump("ui-video-borderless.xml")
        back(2)

# Search with music videos available.
back(2)
dismiss_dialogs()
if tap_text(["Search"], scrolls=2):
    dismiss_dialogs()
    sh(["adb", "shell", "input", "text", "keshi"], check=False)
    sh(["adb", "shell", "input", "keyevent", "66"], check=False)
    time.sleep(5)
    dismiss_dialogs()
    shot("09-search-all.png")
    dump("ui-search-all.xml")
    if tap_text(["Videos"], scrolls=1):
        time.sleep(4)
        dismiss_dialogs()
        shot("10-search-videos.png")
        dump("ui-search-videos.xml")

for name in os.listdir(OUT):
    if name.endswith(".png"):
        print("result", name, os.path.getsize(os.path.join(OUT, name)), flush=True)
print("done", flush=True)
