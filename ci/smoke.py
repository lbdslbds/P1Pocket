"""Interact with the installed release through the system accessibility tree."""
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PKG = "io.github.lbdslbds.p1pocket"
OUT = Path("check")


def shell(*args):
    return subprocess.check_output(["adb", "shell", *args], text=True, timeout=35)


def snapshot(name):
    for attempt in range(4):
        time.sleep(1)
        remote = f"/sdcard/p1-{name}-{attempt}.xml"
        shell("uiautomator", "dump", remote)
        xml = shell("cat", remote)
        tree = ET.fromstring(xml)
        # First boot can put an OS launcher dialog on top of our activity.
        # Never dismiss an error attributed to the app being tested.
        title = tree.find(".//node[@resource-id='android:id/alertTitle']")
        if (title is None or title.get("package") != "android"
                or title.get("text") not in ("Pixel Launcher isn't responding", "System UI isn't responding")):
            break
        print("Waiting for emulator component:", title.get("text"))
        tap(tree, "Wait")
        time.sleep(3)
    (OUT / f"{name}.xml").write_text(xml)
    (OUT / f"{name}.png").write_bytes(subprocess.check_output(
        ["adb", "exec-out", "screencap", "-p"], timeout=20))
    return tree


def find(tree, label):
    for node in tree.iter("node"):
        if label in (node.get("content-desc"), node.get("text")):
            return node
    raise AssertionError(f"UI missing {label}")


def tap(tree, label):
    node = find(tree, label)
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    shell("input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))


def memory(name):
    report = shell("dumpsys", "meminfo", PKG)
    (OUT / f"memory-{name}.txt").write_text(report)
    assert "TOTAL PSS:" in report


def share_screenshot():
    # Exercise a real MediaStore content URI with a one-shot read grant.
    # Only use the screenshot of the clean emulator produced by this job.
    remote = "/sdcard/Pictures/P1Pocket.png"
    subprocess.run(["adb", "push", str(OUT / "home.png"), remote], check=True, timeout=20)
    shell("am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
          "-d", "file://" + remote)
    collection = "content://media/external/images/media"
    for _ in range(15):
        rows = shell("content", "query", "--uri", collection, "--projection", "_id:_display_name")
        match = re.search(r"_id=(\d+), _display_name=P1Pocket\.png", rows)
        if match:
            uri = collection + "/" + match[1]
            break
        time.sleep(1)
    else:
        raise AssertionError("Screenshot missing from MediaStore")
    print(shell("am", "start", "-W", "-n", f"{PKG}/.MainActivity",
                "-a", "android.intent.action.SEND", "-d", uri, "-t", "image/png",
                "--grant-read-uri-permission", "--eu", "android.intent.extra.STREAM", uri))


assert shell("getprop", "ro.build.version.sdk").strip() == "36"
print(shell("am", "start", "-W", "-n", f"{PKG}/.MainActivity"))
time.sleep(3)
start = snapshot("home")
assert find(start, "打印").get("enabled") == "false"
for control in ["插入示例", "居中", "选择打印机", "文字", "打印"]:
    bounds = find(start, control).get("bounds")
    _, top, _, bottom = map(int, re.findall(r"\d+", bounds))
    assert bottom - top >= 126, f"Touch target below 48 dp: {control}"
memory("idle")
tap(start, "插入示例")
sample = snapshot("sample")
assert find(sample, "打印").get("enabled") == "true"
memory("text")
tap(sample, "居中")
center = snapshot("center")
assert find(center, "居中").get("selected") == "true"
tap(center, "图片")
photo = snapshot("photo")
assert find(photo, "打印").get("enabled") == "false"
find(photo, "选择图片")
shell("cmd", "uimode", "night", "yes")
dark = snapshot("dark")
tap(dark, "文字")
restored = snapshot("restored")
assert find(restored, "打印").get("enabled") == "true"
shell("cmd", "uimode", "night", "no")
time.sleep(2)
share_screenshot()
image = snapshot("shared")
assert find(image, "打印").get("enabled") == "true"
find(image, "更换图片")
assert any("384 × 832" in n.get("text", "") for n in image.iter("node"))
memory("image")
tap(image, "线稿黑白")
line = snapshot("line")
assert find(line, "线稿黑白").get("selected") == "true"
assert find(line, "打印").get("enabled") == "true"
print("Android 16 release smoke test passed")
