#!/usr/bin/env python3
"""Drive the debug app on an emulator and save screenshots.

Uses `uiautomator dump` to find nodes by visible text or content description,
so it does not depend on screen pixel positions.
"""
import os
import re
import subprocess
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


def debug(msg):
    line = f"{time.strftime('%H:%M:%S')} {msg}"
    print(line, flush=True)
    with open(os.path.join(OUT, "capture-debug.txt"), "a", encoding="utf-8") as f:
        f.write(line + "\n")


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
    if node is None:
        return None
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    if x2 <= x1 or y2 <= y1:
        return None
    return (x1 + x2) // 2, (y1 + y2) // 2


def find(root, needles):
    if root is None:
        return None
    for node in root.iter("node"):
        label = (node.attrib.get("text", "") + " " + node.attrib.get("content-desc", "")).lower()
        if any(n.lower() in label for n in needles) and bounds(node):
            return node
    return None


def find_class(root, suffix):
    if root is None:
        return None
    for node in root.iter("node"):
        if node.attrib.get("class", "").endswith(suffix) and bounds(node):
            return node
    return None


def foreground():
    p = sh(["adb", "shell", "dumpsys", "activity", "activities"], check=False)
    for line in (p.stdout or "").splitlines():
        if "mResumedActivity" in line or "ResumedActivity" in line:
            return line.strip()[:160]
    return "?"


def tap(x, y):
    sh(["adb", "shell", "input", "tap", str(x), str(y)])
    time.sleep(1.0)


def tap_node(node, wait=1.5):
    x, y = bounds(node)
    tap(x, y)
    time.sleep(wait)


def swipe_vertical():
    sh(["adb", "shell", "input", "swipe", "540", "1600", "540", "600", "300"])
    time.sleep(1.2)


def is_aod(root):
    if root is None:
        return False
    # The AOD screen exposes a Brightness control and a "song • artist" line.
    for node in root.iter("node"):
        label = (node.attrib.get("text", "") + " " + node.attrib.get("content-desc", "")).lower()
        if "brightness" in label:
            return True
    return False


def wait_for_aod(timeout=25):
    deadline = time.time() + timeout
    while time.time() < deadline:
        root = dump()
        if is_aod(root):
            return True
        time.sleep(2)
    return False


def fail(msg):
    debug("FAIL: " + msg)
    print("FAIL:", msg, flush=True)
    raise SystemExit(1)


def tap_text(needles, scrolls=0, wait=1.5):
    for attempt in range(scrolls + 1):
        root = dump()
        node = find(root, needles)
        if node is not None:
            tap_node(node, wait=wait)
            debug(f"tapped {needles} -> {foreground()}")
            return True
        if attempt < scrolls:
            swipe_vertical()
    debug(f"not found: {needles} (screen {foreground()})")
    return False


def hide_keyboard():
    sh(["adb", "shell", "input", "keyevent", "4"], check=False)
    time.sleep(0.8)


def type_into_edittext(text, clear=False):
    root = dump()
    node = find_class(root, "EditText")
    if node is None:
        debug(f"no EditText for {text!r} on {foreground()}")
        return False
    tap_node(node, wait=1.2)
    if clear:
        for _ in range(20):
            sh(["adb", "shell", "input", "keyevent", "67"], check=False)
    # adb input text uses %s for spaces.
    sh(["adb", "shell", "input", "text", text.replace(" ", "%s")], check=False)
    time.sleep(1.2)
    hide_keyboard()
    return True


def dismiss_dialogs():
    for label in ["Allow", "While using the app", "Only this time", "OK", "Not now", "Skip", "Continue", "Got it", "Wait"]:
        root = dump()
        node = find(root, [label])
        if node is not None:
            tap_node(node, wait=1.2)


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
        ls = subprocess.run(["adb", "shell", "ls", "-l", "/sdcard/shot.png"], capture_output=True, text=True)
        pull = subprocess.run(["adb", "pull", "/sdcard/shot.png", local], capture_output=True, text=True)
        debug(
            f"screencap {name} attempt={attempt} rc={p.returncode} "
            f"ls={ls.stdout.strip()!r} pull={pull.returncode} err={p.stderr[:120]!r}"
        )
        if valid_png(local):
            debug(f"saved {name} {os.path.getsize(local)}")
            return True
        time.sleep(2)
    debug(f"screencap FAILED for {name}")
    return False


def complete_onboarding():
    """Finish the welcome pages: name, skip sign-in, cover choice if shown."""
    for step in range(8):
        root = dump(f"ui-onboarding-{step}.xml")
        if root is None:
            time.sleep(2)
            continue
        if find(root, ["What should we call you"]):
            debug("onboarding: name page")
            if type_into_edittext("Tester"):
                root = dump()
                node = find(root, ["Next"])
                if node is not None:
                    tap_node(node, wait=2.0)
            time.sleep(2)
            continue
        if find(root, ["Skip sign in", "Sign in with Google", "Connect your YouTube account"]):
            debug("onboarding: connect page")
            if not tap_text(["Skip sign in"], scrolls=0, wait=2.0):
                break
            time.sleep(2)
            continue
        if find(root, ["Home", "Discover", "Radio", "Search"]) and not find(root, ["Next"]):
            debug("onboarding: done")
            return True
        if find(root, ["Next"]):
            debug("onboarding: next page")
            tap_text(["Next"], scrolls=0, wait=2.0)
            time.sleep(2)
            continue
        if find(root, ["Skip"]):
            debug("onboarding: skip")
            tap_text(["Skip"], scrolls=0, wait=2.0)
            time.sleep(2)
            continue
        # Cover page or unknown: tap the first clickable pill that is not back.
        debug(f"onboarding: unknown page on {foreground()}")
        for node in root.iter("node"):
            label = (node.attrib.get("text", "") + " " + node.attrib.get("content-desc", ""))
            if node.attrib.get("clickable") == "true" and label.strip() and "Back" not in label:
                debug(f"onboarding: tapping {label.strip()!r}")
                tap_node(node, wait=2.0)
                break
        else:
            break
        time.sleep(2)
    return False


def start_app():
    sh(["adb", "shell", "am", "start", "-n", "com.kisetsu.pro.dev/com.music.bitchord.MainActivity"], check=False)
    time.sleep(3.0)


waken()
dev = sh(["adb", "devices"], check=False)
debug(f"adb devices: {dev.stdout.strip()!r} {dev.stderr.strip()!r}")
wm = sh(["adb", "shell", "wm", "size"], check=False)
debug(f"wm size: {wm.stdout.strip()!r} {wm.stderr.strip()!r}")

# Give the app time to draw the first screen.
deadline = time.time() + 60
while time.time() < deadline:
    if find(dump(), ["Next", "Skip", "Home", "Search", "Library"]) is not None:
        break
    time.sleep(3)
dismiss_dialogs()
complete_onboarding()
dismiss_dialogs()
time.sleep(10)
shot("01-home.png")
dump("ui-home.xml")

# Settings sits in the account sheet, opened from the top bar avatar.
if tap_text(["Switch account", "Account"], scrolls=0):
    dump("ui-account-sheet.xml")
    if tap_text(["Settings"], scrolls=3):
        time.sleep(2)
        dump("ui-settings.xml")
        shot("02-settings.png")
        # Filter the settings search to reach rows faster than scrolling.
        if type_into_edittext("Borderless"):
            time.sleep(2)
            dump("ui-settings-borderless.xml")
            if tap_text(["Borderless video"], scrolls=3, wait=2.0):
                time.sleep(1.5)
                shot("03-borderless-toggled.png")
        # AOD settings section.
        if type_into_edittext("AOD", clear=True):
            time.sleep(2)
            dump("ui-settings-aod.xml")
            shot("aod-settings.png")
            swipe_vertical()
            time.sleep(1)
            shot("aod-styles.png")
        # Show the local music folder picker row too.
        if type_into_edittext("Local music folder", clear=True):
            time.sleep(2)
            dump("ui-settings-folder.xml")
            shot("04-settings-folder.png")
        back_ok = True
        hide_keyboard()
        sh(["adb", "shell", "input", "keyevent", "4"], check=False)
        time.sleep(1.5)
    else:
        sh(["adb", "shell", "input", "keyevent", "4"], check=False)
        time.sleep(1.0)

def capture_aod(filename, out_name, pause=False, extra_shot=None, exit=True, skips=0):
    """Open one local song, start it, then capture its AOD screen."""
    # Make sure we are not stuck on AOD from a previous capture.
    if is_aod(dump()):
        w, h = screen_size()
        tap(w - 120, h - 180)
        time.sleep(2)
        for _ in range(4):
            sh(["adb", "shell", "input", "keyevent", "4"], check=False)
            time.sleep(1)
    # Bring the app to the foreground.
    for _ in range(3):
        start_app()
        time.sleep(4)
        dismiss_dialogs()
        if find(dump(), ["Library", "Local Music"]) is not None:
            break
        sh(["adb", "shell", "input", "keyevent", "4"], check=False)
        time.sleep(1)
    dismiss_dialogs()
    # Navigate to Local Music.
    if not tap_text(["Library"], scrolls=0):
        # Try via Home first.
        tap_text(["Home"], scrolls=0)
        time.sleep(2)
        if not tap_text(["Library"], scrolls=0):
            fail("Library tab not found")
    dismiss_dialogs()
    time.sleep(2)
    if not tap_text(["Local Music"], scrolls=6):
        fail("Local Music not found")
    dismiss_dialogs()
    time.sleep(2)
    if not tap_text([filename], scrolls=8, wait=3.0):
        fail(f"local song not found: {filename}")
    dismiss_dialogs()
    time.sleep(1)
    # Scroll back up so the big Play button is visible again.
    for _ in range(4):
        sh(["adb", "shell", "input", "swipe", "540", "600", "540", "1600", "300"], check=False)
        time.sleep(1.2)
    # Start playback from the first track via the big Play button.
    if not tap_text(["Play"], scrolls=0, wait=2.0):
        # Try scrolling down a bit to find it.
        tap_text(["Play"], scrolls=4, wait=2.0)
    # Dismiss the Android immersive-mode "GOT IT" cling and any dialogs.
    dismiss_dialogs()
    # Let the 6s AOD timeout elapse without touching the screen.
    time.sleep(8)
    dump("ui-after-play.xml")
    # Wait for AOD to appear (debug timeout is 6s).
    if not wait_for_aod(40):
        # Fall back to the floating AOD button in the player.
        root = dump()
        node = find(root, ["Always on display"])
        if node is not None:
            tap_node(node, wait=2.0)
            time.sleep(2)
        if not wait_for_aod(40):
            fail(f"AOD did not appear for {filename}")
    # Close any brightness dialog that may be open.
    sh(["adb", "shell", "input", "keyevent", "4"], check=False)
    time.sleep(1)
    dismiss_dialogs()
    time.sleep(1)
    # Skip tracks if requested (queue is alphabetical: SoraLong, SoraNoLyrics, SoraTest).
    for _ in range(skips):
        sh(["adb", "shell", "input", "keyevent", "87"], check=False)
        time.sleep(12)
        if not wait_for_aod(20):
            debug(f"AOD not seen after skip for {out_name}; continuing")
        time.sleep(1)
    dump("ui-aod-playing.xml")
    if not shot(out_name):
        fail(f"screenshot failed for {out_name}")
    if not is_aod(dump()):
        fail(f"{out_name} was not captured on the AOD screen")
    # Optional second capture at a later timestamp.
    if extra_shot:
        time.sleep(5)
        if not is_aod(dump()):
            fail(f"AOD left screen before {extra_shot}")
        if not shot(extra_shot):
            fail(f"screenshot failed for {extra_shot}")
        if not is_aod(dump()):
            fail(f"{extra_shot} was not captured on the AOD screen")
    if pause:
        w, h = screen_size()
        # Tap the large play/pause button in AOD.
        tap(555, 1990)
        time.sleep(3)
        if not shot("aod-paused.png"):
            fail("screenshot failed for aod-paused.png")
        if not is_aod(dump()):
            fail("aod-paused.png was not captured on the AOD screen")
    if exit:
        # Exit AOD: try the on-screen close button, double-tap, then back keys.
        w, h = screen_size()
        tap(w - 120, h - 180)
        time.sleep(2)
        tap(w // 2, h // 2)
        time.sleep(0.3)
        tap(w // 2, h // 2)
        time.sleep(2)
        for _ in range(6):
            sh(["adb", "shell", "input", "keyevent", "4"], check=False)
            time.sleep(1)
        # Best effort; do not fail the run if AOD stays open.
        dump(f"ui-{out_name.replace('.png', '.xml')}")
    return True

# Local Music: play the bundled test songs and capture AOD states.
for _ in range(5):
    start_app()
    time.sleep(3)
    dismiss_dialogs()
    if find(dump(), ["Library", "Local Music"]) is not None:
        break
if tap_text(["Library"], scrolls=0):
    dismiss_dialogs()
    shot("05-library.png")
    dump("ui-library.xml")
    if tap_text(["Local Music"], scrolls=6):
        dismiss_dialogs()
        time.sleep(2)
        shot("06-local-music.png")
        dump("ui-local-music.xml")
        # playing: SoraTest (3 short lines -> big current + dim next).
        capture_aod("SoraTest", "aod-playing.png", extra_shot="aod-playing-2.png", exit=False, skips=0)
        # Paused shot: tap the AOD play/pause control.
        w, h = screen_size()
        dump("ui-aod-before-pause.xml")
        tap(555, 1990)
        time.sleep(3)
        if not shot("aod-paused.png"):
            fail("screenshot failed for aod-paused.png")
        if not is_aod(dump()):
            fail("aod-paused.png was not captured on the AOD screen")
        # Resume.
        tap(555, 1990)
        time.sleep(2)
        # nolyrics: SoraNoLyrics (title shown, no lyrics).
        capture_aod("SoraNoLyrics", "aod-nolyrics.png", exit=False, skips=0)
        # longline: SoraLong (long wrapped line).
        capture_aod("SoraLong", "aod-longline.png", exit=True, skips=0)
        # Exit AOD (best effort; do not fail the run if it stays open).
        w, h = screen_size()
        tap(w - 120, h - 180)
        time.sleep(2)
        tap(w // 2, h // 2)
        time.sleep(0.3)
        tap(w // 2, h // 2)
        time.sleep(2)
        for _ in range(6):
            sh(["adb", "shell", "input", "keyevent", "4"], check=False)
            time.sleep(1)
        # Continue even if AOD is still on screen.
        dump("ui-after-exit.xml")
    sh(["adb", "shell", "input", "keyevent", "4"], check=False)
    time.sleep(1.0)
    sh(["adb", "shell", "input", "keyevent", "4"], check=False)
    time.sleep(1.0)

# Search with music videos available.
start_app()
for _ in range(3):
    if find(dump(), ["Home", "Discover", "Radio", "Search"]) is not None:
        break
    sh(["adb", "shell", "input", "keyevent", "4"], check=False)
    time.sleep(1.0)
start_app()
dismiss_dialogs()
if tap_text(["Search"], scrolls=0):
    time.sleep(2)
    if type_into_edittext("keshi"):
        sh(["adb", "shell", "input", "keyevent", "66"], check=False)
        time.sleep(8)
        dismiss_dialogs()
        shot("10-search-all.png")
        dump("ui-search-all.xml")
        # Videos filter may sit off-screen to the right in the pill row.
        for attempt in range(4):
            root = dump()
            node = find(root, ["Videos"])
            if node is not None and bounds(node)[1] < 900:
                tap_node(node, wait=1.5)
                time.sleep(5)
                dismiss_dialogs()
                shot("11-search-videos.png")
                dump("ui-search-videos.xml")
                break
            anchor = find(root, ["Songs"]) or find(root, ["All"])
            b = bounds(anchor)
            y = b[1] if b else 330
            sh(["adb", "shell", "input", "swipe", "980", str(y), "120", str(y), "300"])
            time.sleep(1.5)

# Try to play the first video result so the video path is exercised.
debug("trying to play a video result")
time.sleep(2)
for attempt in range(3):
    root = dump(f"ui-video-tap-{attempt}.xml")
    target = None
    for node in (root.iter("node") if root is not None else []):
        b = bounds(node)
        if b and node.attrib.get("clickable") == "true" and b[1] > 420 and b[1] < 1500:
            target = node
            break
    if target is not None:
        tap_node(target, wait=3.0)
        time.sleep(12)
        dismiss_dialogs()
        shot("12-video-playback.png")
        dump("ui-video-playback.xml")
        shot("aod-player.png")
        dump("ui-aod-player.xml")
        break
    time.sleep(2)

# Build a contact sheet of all AOD screenshots when Pillow is available.
try:
    from PIL import Image
    import glob
    aod_files = sorted(glob.glob(os.path.join(OUT, "aod-*.png")))
    if aod_files:
        images = [Image.open(f).convert("RGB") for f in aod_files]
        width = sum(i.width for i in images)
        height = max(i.height for i in images)
        sheet = Image.new("RGB", (width, height), (0, 0, 0))
        x = 0
        for image in images:
            sheet.paste(image, (x, 0))
            x += image.width
        sheet.save(os.path.join(OUT, "aod-overview.png"))
        debug(f"wrote aod-overview.png {width}x{height}")
except Exception as e:
    debug(f"contact sheet skipped: {e}")

for name in sorted(os.listdir(OUT)):
    if name.endswith(".png"):
        print("result", name, os.path.getsize(os.path.join(OUT, name)), flush=True)
debug("done")
