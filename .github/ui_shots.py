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


def dump():
    for _ in range(3):
        sh(["adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml"])
        data = sh(["adb", "shell", "cat", "/sdcard/ui.xml"], check=False).stdout
        if data.strip().startswith("<?xml"):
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


def tap_text(needles, scrolls=6):
    for attempt in range(scrolls + 1):
        root = dump()
        node = find(root, needles)
        if node:
            x, y = bounds(node)
            sh(["adb", "shell", "input", "tap", str(x), str(y)])
            time.sleep(2.5)
            return True
        sh(["adb", "shell", "input", "swipe", "540", "1600", "540", "600", "300"])
        time.sleep(1.5)
    print("not found:", needles, flush=True)
    return False


def shot(name):
    p = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True)
    with open(os.path.join(OUT, name), "wb") as f:
        f.write(p.stdout)
    print("saved", name, len(p.stdout), flush=True)


def dismiss_dialogs():
    for label in ["Allow", "While using the app", "OK", "Not now", "Skip", "Continue", "Got it"]:
        root = dump()
        node = find(root, [label])
        if node:
            x, y = bounds(node)
            sh(["adb", "shell", "input", "tap", str(x), str(y)])
            time.sleep(1.5)


dismiss_dialogs()
shot("01-home.png")

tap_text(["Settings"])
dismiss_dialogs()
shot("02-settings.png")

for name, needles in [
    ("03-customize-home.png", ["Customize Home"]),
]:
    if tap_text(needles):
        shot(name)
        sh(["adb", "shell", "input", "keyevent", "4"])
        time.sleep(1.5)

for name, needles in [
    ("04-music-recognition.png", ["Music recognition"]),
    ("05-catch-up-hub.png", ["Catch Up Hub"]),
    ("06-party-mode.png", ["Party Mode"]),
    ("07-playlist-doctor.png", ["Playlist Doctor"]),
    ("08-offline-packs.png", ["Smart Offline Packs"]),
    ("09-connect-pc.png", ["Connect to PC"]),
]:
    if tap_text(needles, scrolls=10):
        shot(name)
        sh(["adb", "shell", "input", "keyevent", "4"])
        time.sleep(1.5)

# Search page for the AI music filter and results layout.
if tap_text(["Spatial audio mode"], scrolls=10):
    shot("10-spatial-audio-mode.png")
    sh(["adb", "shell", "input", "keyevent", "4"])
    time.sleep(1.5)

# Search with music videos available.
for back in range(4):
    sh(["adb", "shell", "input", "keyevent", "4"], check=False)
    time.sleep(0.8)
dismiss_dialogs()
if tap_text(["Search"], scrolls=2):
    dismiss_dialogs()
    sh(["adb", "shell", "input", "text", "keshi"], check=False)
    sh(["adb", "shell", "input", "keyevent", "66"], check=False)
    time.sleep(4)
    dismiss_dialogs()
    shot("11-search-all.png")
    if tap_text(["Videos"], scrolls=1):
        time.sleep(3)
        shot("12-search-videos.png")

root = dump()
if root is not None:
    with open(os.path.join(OUT, "settings-ui.xml"), "w") as f:
        f.write(ET.tostring(root, encoding="unicode"))
print("done", flush=True)
