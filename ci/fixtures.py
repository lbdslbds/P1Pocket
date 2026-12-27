"""Small synthetic two-page documents. No network, user input or office dependencies."""
import struct
import zlib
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


def triangle_png():
    """Small lossless document fixture drawn on a 600 x 180 source canvas."""
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    w, h = 600, 180
    rows = []
    for y in range(h):
        line = bytearray([255]) * w
        for x in range(80, 520):
            if ((84 <= x < 92 and 12 <= y < 165) or (158 <= y < 166 and 84 <= x < 514)
                    or (84 <= x <= 514 and abs(12 + (x-84)*.35 - y) < 4)
                    or (x in range(124, 130) and y >= 120 and y < 163)
                    or (x in range(88, 127) and y in range(119, 125))):
                line[x] = 0
        rows.append(b"\0" + bytes(line))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 0, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(b"".join(rows))) + chunk(b"IEND", b""))


def docx(path):
    ns = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    lines = ["课堂笔记", "1. 热敏纸打印", "2. 预览 &amp; 校对", "3. 核对纸张方向"] + [
        f"练习 {n + 1}" for n in range(50)]
    paragraphs = "".join(f"<w:p><w:r><w:t>{line}</w:t></w:r></w:p>" for line in lines)
    rich = """<w:p><w:r><w:rPr><w:b/></w:rPr><w:t>勾股定理</w:t></w:r></w:p>
    <w:p><w:r><w:drawing><wp:inline><wp:extent cx="3600000" cy="1080000"/>
    <wp:docPr id="1" name="Triangle"/><a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
    <pic:pic><pic:nvPicPr><pic:cNvPr id="1" name="Triangle"/><pic:cNvPicPr/></pic:nvPicPr>
    <pic:blipFill><a:blip r:embed="rImg"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>
    <pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="3600000" cy="1080000"/></a:xfrm>
    <a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic>
    </wp:inline></w:drawing></w:r></w:p>
    <w:p><m:oMath><m:r><m:t>c=</m:t></m:r><m:rad><m:radPr><m:degHide m:val="1"/></m:radPr><m:deg/><m:e>
    <m:sSup><m:e><m:r><m:t>a</m:t></m:r></m:e><m:sup><m:r><m:t>2</m:t></m:r></m:sup></m:sSup>
    <m:r><m:t>+</m:t></m:r>
    <m:sSup><m:e><m:r><m:t>b</m:t></m:r></m:e><m:sup><m:r><m:t>2</m:t></m:r></m:sup></m:sSup>
    </m:e></m:rad></m:oMath></w:p>
    <w:tbl><w:tblGrid><w:gridCol w="1200"/><w:gridCol w="1200"/><w:gridCol w="1800"/></w:tblGrid>
    <w:tr><w:trPr><w:tblHeader/></w:trPr>
    <w:tc><w:tcPr><w:gridSpan w:val="2"/></w:tcPr><w:p><w:r><w:t>直角边</w:t></w:r></w:p></w:tc>
    <w:tc><w:p><w:r><w:t>斜边</w:t></w:r></w:p></w:tc></w:tr>
    <w:tr><w:tc><w:p><w:r><w:t>3</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>4</w:t></w:r></w:p></w:tc>
    <w:tc><w:p><w:r><w:t>5</w:t></w:r></w:p></w:tc></w:tr></w:tbl>
    <w:p><m:oMath><m:r><m:t>A=</m:t></m:r><m:f><m:num><m:r><m:t>ab</m:t></m:r></m:num>
    <m:den><m:r><m:t>2</m:t></m:r></m:den></m:f></m:oMath></w:p>"""
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("[Content_Types].xml",
                   '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
                   '<Default Extension="png" ContentType="image/png"/>'
                   '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
                   '<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-'
                   'officedocument.wordprocessingml.document.main+xml"/></Types>')
        z.writestr("_rels/.rels", '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
                   '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
                   'relationships/officeDocument" Target="word/document.xml"/></Relationships>')
        z.writestr("word/media/triangle.png", triangle_png())
        z.writestr("word/document.xml", f"""<w:document xmlns:w="{ns}"
            xmlns:m="http://schemas.openxmlformats.org/officeDocument/2006/math"
            xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
            xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
            xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
            xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
            <w:body>{rich}{paragraphs}</w:body></w:document>""")
        z.writestr("word/_rels/document.xml.rels",
                   '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
                   '<Relationship Id="rImg" Type="http://schemas.openxmlformats.org/officeDocument/2006/'
                   'relationships/image" Target="media/triangle.png"/></Relationships>')


def doc(path):
    # CFB sector 0 = directory, 1 = FAT, 2..9 = WordDocument, 10..17 = 1Table, 18..25 = Data.
    buf = bytearray(27 * 512)
    buf[:8] = bytes.fromhex("D0CF11E0A1B11AE1")
    struct.pack_into("<5H", buf, 24, 62, 3, 0xfffe, 9, 6)
    struct.pack_into("<8i", buf, 44, 1, 0, 0, 4096, -2, 0, -2, 0)
    struct.pack_into("<109i", buf, 76, 1, *([-1] * 108))
    fat = [-2, -3, *range(3, 10), -2, *range(11, 18), -2, *range(19, 26), -2]
    struct.pack_into("<128i", buf, 1024, *fat, *([-1] * (128-len(fat))))
    for i, (name, first) in enumerate([("Root Entry", -2), ("WordDocument", 2), ("1Table", 10), ("Data", 18)]):
        pos = 512 + 128 * i
        raw = name.encode("utf-16le")
        buf[pos:pos+len(raw)] = raw
        struct.pack_into("<HBBiii", buf, pos+64, len(raw)+2, 5 if not i else 2,
                         1, 2 if i == 1 else 3 if i == 2 else -1, -1, 1 if not i else -1)
        struct.pack_into("<iQ", buf, pos+116, first, 4096 if i else 0)
    text = ("Word 97\r\x01\r中文文档试印\r直角边\x07斜边\x07\x073, 4\x075\x07\x07"
            "A=\x13 EQ \\F(ab,2)\x14field\x15\r纸喵 P1\r")
    w = 3 * 512
    struct.pack_into("<HH", buf, w, 0xa5ec, 0xc1)
    struct.pack_into("<H", buf, w+10, 0x1200)
    struct.pack_into("<i", buf, w+76, len(text))
    struct.pack_into("<ii", buf, w+418, 0, 21)
    buf[w+1024:w+1024+len(text)*2] = text.encode("utf-16le")
    struct.pack_into("<BiiiHiH", buf, 11*512, 2, 16, 0, len(text), 0, 1024, 0)
    # A CHPX run for the inline PNG, associated by its file position.
    pic = 1024 + text.index("\x01")*2
    struct.pack_into("<ii", buf, w+250, 64, 12)
    struct.pack_into("<iii", buf, 11*512+64, pic, pic+2, 6)
    chpx = w + 6*512
    struct.pack_into("<iiB", buf, chpx, pic, pic+2, 240)
    struct.pack_into("<BHi", buf, chpx+480, 6, 0x6a03, 0)
    buf[chpx+511] = 1
    png = triangle_png()
    data = 19*512
    assert len(png) + 93 < 4096
    struct.pack_into("<iHH", buf, data, 93+len(png), 68, 100)
    struct.pack_into("<HHI", buf, data+68, 0x6e00, 0xf01e, 17+len(png))
    buf[data+92] = 255
    buf[data+93:data+93+len(png)] = png
    path.write_bytes(buf)


def documents(folder):
    for create in (pdf, docx, doc):
        path = Path(folder) / ("P1." + create.__name__)
        create(path)
        yield path
