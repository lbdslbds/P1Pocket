"""Small synthetic two-page documents. No network, user input or office dependencies."""
import struct
import zipfile
from pathlib import Path


def pdf(path):
    entries = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Count 2 /Kids [4 0 R 6 0 R] >>",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>",
    ]
    for i, label in enumerate(("Print checklist", "Paper and ink")):
        content = (f"BT /F 26 Tf 22 380 Td ({label}) Tj ET\n"
                   "0 0 0 RG 2 w 22 360 m 362 360 l S\n"
                   "BT /F 16 Tf 22 310 Td (Paperang P1) Tj ET\n"
                   "30 130 90 90 re S 140 130 90 90 re S\n"
                   f"BT /F 18 Tf 24 48 Td (Page {i + 1} / 2) Tj ET\n").encode()
        entries.append(("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 384 440] "
                        "/Resources << /Font << /F 3 0 R >> >> "
                        f"/Contents {5 + i*2} 0 R >>").encode())
        entries.append(f"<< /Length {len(content)} >>\nstream\n".encode() + content + b"endstream")
    data = bytearray(b"%PDF-1.4\n")
    offsets = []
    for i, entry in enumerate(entries):
        offsets.append(len(data))
        data.extend(f"{i+1} 0 obj\n".encode() + entry + b"\nendobj\n")
    start = len(data)
    data.extend(b"xref\n0 8\n0000000000 65535 f \n")
    for offset in offsets:
        data.extend(f"{offset:010d} 00000 n \n".encode())
    data.extend(f"trailer\n<< /Root 1 0 R /Size 8 >>\nstartxref\n{start}\n%%EOF\n".encode())
    path.write_bytes(data)


def docx(path):
    ns = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    lines = ["课堂笔记", "1. 热敏纸打印", "2. 预览 &amp; 校对", "3. 核对纸张方向"] + [
        f"练习 {n + 1}" for n in range(50)]
    paragraphs = "".join(f"<w:p><w:r><w:t>{line}</w:t></w:r></w:p>" for line in lines)
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("[Content_Types].xml",
                   '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
                   '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
                   '<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-'
                   'officedocument.wordprocessingml.document.main+xml"/></Types>')
        z.writestr("_rels/.rels", '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
                   '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
                   'relationships/officeDocument" Target="word/document.xml"/></Relationships>')
        z.writestr("word/document.xml", f'<w:document xmlns:w="{ns}"><w:body>{paragraphs}</w:body></w:document>')


def doc(path):
    # CFB sector 0 = directory, 1 = FAT, 2..9 = WordDocument, 10..17 = 1Table.
    buf = bytearray(19 * 512)
    buf[:8] = bytes.fromhex("D0CF11E0A1B11AE1")
    struct.pack_into("<5H", buf, 24, 62, 3, 0xfffe, 9, 6)
    struct.pack_into("<8i", buf, 44, 1, 0, 0, 4096, -2, 0, -2, 0)
    struct.pack_into("<109i", buf, 76, 1, *([-1] * 108))
    fat = [-2, -3, *range(3, 10), -2, *range(11, 18), -2]
    struct.pack_into("<128i", buf, 1024, *fat, *([-1] * (128-len(fat))))
    for i, (name, first) in enumerate([("Root Entry", -2), ("WordDocument", 2), ("1Table", 10)]):
        pos = 512 + 128 * i
        raw = name.encode("utf-16le")
        buf[pos:pos+len(raw)] = raw
        struct.pack_into("<HBBiii", buf, pos+64, len(raw)+2, 5 if not i else 2,
                         1, 2 if i == 1 else -1, -1, 1 if not i else -1)
        struct.pack_into("<iQ", buf, pos+116, first, 4096 if i else 0)
    text = "Word 97\r中文文档试印\r纸喵 P1\r"
    w = 3 * 512
    struct.pack_into("<HH", buf, w, 0xa5ec, 0xc1)
    struct.pack_into("<H", buf, w+10, 0x1200)
    struct.pack_into("<i", buf, w+76, len(text))
    struct.pack_into("<ii", buf, w+418, 0, 21)
    buf[w+1024:w+1024+len(text)*2] = text.encode("utf-16le")
    struct.pack_into("<BiiiHiH", buf, 11*512, 2, 16, 0, len(text), 0, 1024, 0)
    path.write_bytes(buf)


def documents(folder):
    for create in (pdf, docx, doc):
        path = Path(folder) / ("P1." + create.__name__)
        create(path)
        yield path
