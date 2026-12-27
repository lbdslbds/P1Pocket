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
    time.sleep(1)
    (OUT / f"{name}.png").write_bytes(subprocess.check_output(["adb", "exec-out", "screencap", "-p"]))
    shell("uiautomator", "dump", "/sdcard/p1.xml")
    xml = shell("cat", "/sdcard/p1.xml")
    (OUT / f"{name}.xml").write_text(xml)
    return ET.fromstring(xml)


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


assert shell("getprop", "ro.build.version.sdk").strip() == "36"
print(shell("am", "start", "-W", "-n", f"{PKG}/.MainActivity"))
time.sleep(3)
start = snapshot("home")
assert find(start, "打印").get("enabled") == "false"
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
print("Android 16 release smoke test passed")
