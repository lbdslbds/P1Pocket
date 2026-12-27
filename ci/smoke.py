"""Interact with the installed release through the system accessibility tree."""
from pathlib import Path
import re
import shlex
from fixtures import documents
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
        remote = f"/data/local/tmp/p1-{name}-{attempt}.xml"
        try:
            shell("uiautomator", "dump", remote)
            xml = shell("cat", remote)
            tree = ET.fromstring(xml)
        except (subprocess.CalledProcessError, ET.ParseError):
            if attempt == 3:
                raise
            time.sleep(1.5)
            continue
        # First boot can put an OS launcher dialog on top of our activity.
        # Never dismiss an error attributed to the app being tested.
        title = tree.find(".//node[@resource-id='android:id/alertTitle']")
        if (title is None or title.get("package") != "android"
                or title.get("text") not in ("Pixel Launcher isn't responding", "System UI isn't responding",
                                             "Process system isn't responding")):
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


def background(name):
    pid = shell("pidof", PKG).strip()
    shell("input", "keyevent", "KEYCODE_HOME")
    time.sleep(5)
    status = shell("dumpsys", "activity", "activities")
    active = [s for s in status.splitlines() if "ResumedActivity" in s or "mFocusedApp=" in s]
    assert active and all(PKG not in s for s in active), active
    assert "isForeground=true" not in shell("dumpsys", "activity", "services", PKG)
    report = shell("dumpsys", "meminfo", "--local", pid)
    assert "TOTAL PSS:" in report and PKG in report
    (OUT / f"memory-background-{name}.txt").write_text(report)
    shell("am", "start", "-W", "--activity-single-top", "--activity-reorder-to-front",
          "-n", f"{PKG}/.MainActivity")
    return snapshot("resumed-" + name)


def share_text(mime, value):
    print(shell("am", "start", "-S", "-W", "-n", f"{PKG}/.MainActivity",
                "-a", "android.intent.action.SEND", "-t", mime,
                "--es", "android.intent.extra.TEXT", shlex.quote(value)))


def prepare_downloads():
    # Use a font that is already on this emulator. No font is shipped or uploaded.
    fonts = shell("ls", "/system/fonts").splitlines()
    font = next(f for f in ("NotoSerif-Bold.ttf", "DroidSansMono.ttf",
                            "Roboto-Regular.ttf", "RobotoStatic-Regular.ttf") if f in fonts)
    print("Testing local font picker with", font)
    shell("cp", f"/system/fonts/{font}", "/sdcard/Download/P1.ttf")
    for example, ext in [("notes.md", "md"), ("quadratic.tex", "tex")]:
        subprocess.run(["adb", "push", "docs/examples/" + example, "/sdcard/Download/P1." + ext],
                       check=True, timeout=15)
    for ext in ("md", "tex", "ttf"):
        shell("am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
              "-d", "file:///sdcard/Download/P1." + ext)


def pick_download(ext):
    # The system may open a chooser first, then Recents or the last visited folder.
    filename = "P1." + ext
    for step in range(6):
        tree = snapshot(f"picker-{ext}-{step}")
        labels = {n.get(key) for n in tree.iter("node") for key in ("text", "content-desc")}
        if filename in labels:
            tap(tree, filename)
            return snapshot("import-" + ext)
        if any("documentsui" in n.get("package", "") for n in tree.iter("node")):
            for label in ("Downloads", "Download", "Show roots", "Show navigation drawer",
                          "Open navigation drawer", "Show navigation menu"):
                if label in labels:
                    tap(tree, label)
                    break
        elif "Files" in labels:
            tap(tree, "Files")
        elif "更换文档" in labels and ext in ("docx", "doc") and step < 2:
            tap(tree, "更换文档")
    raise AssertionError(f"Unable to select {filename} from the system file picker")


def open_example(tree, ext):
    tap(tree, "打开")
    tap(snapshot("replace-" + ext), "选择文件")
    opened = pick_download(ext)
    assert find(opened, "打印").get("enabled") == "true"
    return opened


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
style = "以 Markdown 格式打印"
assert find(start, "打印").get("enabled") == "false"
assert not any(n.get("text") in (style, "纯文本", "LaTeX", "Markdown") for n in start.iter("node"))
for control in ["插入示例", "居中", "选择打印机", "文字", "打印"]:
    bounds = find(start, control).get("bounds")
    _, top, _, bottom = map(int, re.findall(r"\d+", bounds))
    assert bottom - top >= 126, f"Touch target below 48 dp: {control}"
memory("idle")
start = background("idle")
tap(start, "插入示例")
sample = snapshot("sample")
assert find(sample, "打印").get("enabled") == "true"
assert not any(n.get("text") == style for n in sample.iter("node"))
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

share_text("text/plain", "# Formula\n**Triangle** &amp; area\n$a^2+b^2=c^2$\n\n$$A=\\frac{ab}{2}$$")
md = snapshot("markdown")
assert find(md, style).get("checked") == "true"
tap(md, style)
raw_md = snapshot("markdown-literal")
assert find(raw_md, style).get("checked") == "false"
assert find(raw_md, "打印").get("enabled") == "true"
assert any("# Formula" in n.get("text", "") for n in raw_md.iter("node"))
tap(raw_md, style)
md = snapshot("markdown-restored")
assert find(md, style).get("checked") == "true"
assert find(md, "打印").get("enabled") == "true"
memory("markdown")
tap(md, "打印字体，黑体")
fonts = snapshot("font-list")
tap(fonts, "等宽    纸喵 Aa 123")
mono = snapshot("monospace")
find(mono, "打印字体，等宽")
assert find(mono, "打印").get("enabled") == "true"

share_text("text/plain", r"x=\frac{-b\pm\sqrt{b^2-4ac}}{2a}")
tex = snapshot("latex")
assert find(tex, style).get("checked") == "true"
assert find(tex, "打印").get("enabled") == "true"
memory("latex")
tap(tex, style)
plain = snapshot("literal")
assert find(plain, style).get("checked") == "false"
assert find(plain, "打印").get("enabled") == "true"
assert find(tex, style).get("checked") != find(plain, style).get("checked")
share_text("text/x-tex", r"\frac{1}")
bad = snapshot("invalid")
assert find(bad, "打印").get("enabled") == "false"
assert any("公式第" in n.get("text", "") for n in bad.iter("node"))

prepare_downloads()
note = open_example(bad, "md")
assert find(note, style).get("checked") == "true"
assert any("数学笔记" in n.get("text", "") for n in note.iter("node"))
tap(note, "打印字体，黑体")
tap(snapshot("choose-local-font"), "选择本地字体（TTF / OTF）")
custom = pick_download("ttf")
find(custom, "打印字体，自选")
assert find(custom, "打印").get("enabled") == "true"
memory("custom")
custom = background("font")
find(custom, "打印字体，自选")
equation = open_example(custom, "tex")
assert find(equation, style).get("checked") == "true"
find(equation, "打印字体，自选")
for example in documents(OUT):
    remote = "/sdcard/Download/" + example.name
    subprocess.run(["adb", "push", str(example), remote], check=True, timeout=15)
    shell("am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file://" + remote)
tap(equation, "文档")
docs = snapshot("documents")
tap(docs, "选择文档")
pdf = pick_download("pdf")
assert find(pdf, "打印第 1 页").get("enabled") == "true"
find(pdf, "第 1 / 2 页")
assert not any("384 × 440" in n.get("text", "") for n in pdf.iter("node"))
memory("pdf")
tap(pdf, "下一页")
second = snapshot("pdf2")
assert find(second, "打印第 2 页").get("enabled") == "true"
tap(second, "打印全部页面")
all_pages = snapshot("pdf-all")
tap(all_pages, "打印全部 2 页")
confirm = snapshot("confirm-all")
find(confirm, "全部打印")
tap(confirm, "取消")
# Wait for input focus to return to the underlying window after dismissal.
dismissed = snapshot("after-confirm")
assert find(dismissed, "打印全部页面").get("checked") == "true"
tap(dismissed, "PDF 版面设置")
options = snapshot("pdf-options")
crop = "自动裁剪空白边距"
assert find(options, crop).get("checked") == "true"
tap(options, crop)
tap(options, "应用")
original = snapshot("pdf-original")
assert any("384 × 440" in n.get("text", "") for n in original.iter("node"))
tap(original, "PDF 版面设置")
options = snapshot("pdf-options-uncropped")
assert find(options, crop).get("checked") == "false"
tap(options, crop)
tap(options, "2×")
tap(options, "2 段")
chosen = snapshot("pdf-enlarge")
tap(chosen, "应用")
enlarged = snapshot("pdf-segments")
find(enlarged, "打印本页 4 段")
assert find(enlarged, "打印全部页面").get("checked") == "false"
tap(enlarged, "下一段")
piece = snapshot("pdf-part2")
tap(piece, "只打印预览的这一段")
single = snapshot("pdf-single")
assert find(single, "打印第 2 段").get("enabled") == "true"
memory("zoom")
single = background("zoom")
assert find(single, "打印第 2 段").get("enabled") == "true"
assert find(single, "只打印预览的这一段").get("checked") == "true"
tap(single, "更换文档")
word = pick_download("docx")
assert find(word, "打印第 1 页").get("enabled") == "true"
assert any("图片 1 · 表格 1 · 公式 2" in n.get("text", "") for n in word.iter("node"))
assert not any("部分对象" in n.get("text", "") for n in word.iter("node"))
memory("docx")
word = background("docx")
assert find(word, "打印第 1 页").get("enabled") == "true"
shell("input", "swipe", "542", "1880", "542", "600", "650")
snapshot("word-rich")
shell("input", "swipe", "542", "530", "542", "1870", "470")
word = snapshot("word-return")
tap(word, "下一页")
second = snapshot("word2")
assert find(second, "打印第 2 页").get("enabled") == "true"
tap(second, "更换文档")
legacy = pick_download("doc")
assert find(legacy, "打印").get("enabled") == "true"
assert any("图片 1 · 表格 1 · 公式 1" in n.get("text", "") for n in legacy.iter("node"))
assert not any("部分对象" in n.get("text", "") for n in legacy.iter("node"))
# The source is a wide PNG. Its actual dimensions should avoid a large blank border.
assert any(re.search(r"384 × 4\d\d 点", n.get("text", "")) for n in legacy.iter("node"))
memory("doc")
tap(legacy, "文字")
assert find(snapshot("text-after-doc"), style).get("checked") == "true"
print("Android 16 release smoke test passed")
