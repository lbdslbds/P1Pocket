"""Guard the compilation target and the test suite when Android task names change."""
from pathlib import Path
import struct
import subprocess
from xml.etree import ElementTree
from zipfile import ZipFile

build = Path("app/build")
classes = [p for p in (build / "intermediates/javac").rglob("MainActivity.class")
           if "release" in p.parts]
if len(classes) != 1:
    raise SystemExit(f"Expected one release MainActivity.class, found {classes}")
magic, minor, major = struct.unpack(">IHH", classes[0].read_bytes()[:8])
if (magic, minor, major) != (0xCAFEBABE, 0, 71):
    raise SystemExit(f"Expected non-preview Java 27 class files, got {major}.{minor}")

suites = [ElementTree.parse(p).getroot()
          for p in (build / "test-results").rglob("TEST-*.xml")]
passed = sum(int(e.get("tests")) - int(e.get("skipped", 0)) for e in suites)
if not passed or any(int(e.get(attr, 0)) for e in suites for attr in ("errors", "failures")):
    raise SystemExit("Unit tests failed or no tests ran")

apk = build / "outputs/apk/release/app-release-unsigned.apk"
with ZipFile(apk) as archive:
    if any(name.endswith(".kotlin_builtins") for name in archive.namelist()):
        raise SystemExit("Unexpected Kotlin standard library resources in the Java-only APK")
    dex = sum(i.file_size for i in archive.infolist() if i.filename.endswith(".dex"))
    if not dex:
        raise SystemExit("No DEX code found in release APK")

javac = subprocess.check_output(["javac", "-version"], text=True).strip()
report = f"{javac}\nRelease class version {major}.{minor}\nUnit tests passed {passed}\nDEX bytes {dex}\n"
print(report, end="")
(build / "reports/toolchain.txt").write_text(report, encoding="utf-8")
