# PDF 和 Word 打印

打开「文档」→「选择文档」，或从文件管理器选择「用纸喵打开」。也可以通过系统分享菜单发送单份文档。所有排版都在手机上完成，纸喵不会上传文件、保存文档副本或执行宏。

**想先试印一小段？** 下载 [PDF 双页样张](examples/segments.pdf) 或 [Word 几何笔记](examples/geometry.docx)。PDF 适合保留原版式，Word 适合让正文和公式在窄纸上更容易阅读。

## PDF 裁边、放大和分段

<p align="center">
  <img src="import-pdf.png" alt="自动裁边后的 PDF 预览" width="30%" />
  <img src="pdf-enlarge.png" alt="PDF 版面中选择 2 倍放大和纵向 2 段" width="30%" />
  <img src="pdf-single.png" alt="单独补印本页第 2 段" width="30%" />
</p>

1. 打开 PDF，点文件名下方的「版面」。默认按每页内容自动裁剪四周空白，并留出少量余量。扫描件边缘有阴影、浅色笔迹或需要原页边距时，可以关闭「自动裁剪空白边距」。
2. 选择放大倍数。**适宽**把整页宽度放进一张纸条，**2×** 或 **3×** 分别把内容横向分为两列或三列。打印的内容也随之放大。
3. 纵向选择「自动」「2 段」或「3 段」，点「应用」。长页会按每段最多 4096 点继续细分。文字、线条建议用「清晰文字」，带照片的页面可以用「图文混合」。
4. 用「上一段」「下一段」查看行列位置。**只想印其中一块时，勾选「只打印预览的这一段」**。不勾选时，默认打印当前页的所有非空白段。打印前会再次确认多段或多页任务。

例如，在样张中选择「2×」和纵向「2 段」，每页得到四段，按下表的编号顺序出纸。相邻段的接缝处保留 12 个打印点的重叠，拼接时可按文字、线条对齐。空白段会跳过。分段按位置切分，可能切到字或表格，建议先看接缝两侧的预览。

| 位置 | 左列 | 右列 |
| --- | --- | --- |
| 上半页 | 第 1 段 | 第 2 段 |
| 下半页 | 第 3 段 | 第 4 段 |

## Word 图文和公式

<p align="center">
  <img src="import-docx.png" alt="Word 文档信息和嵌入图" width="30%" />
  <img src="word-rich.png" alt="Word 原生公式与合并表头" width="30%" />
  <img src="import-doc.png" alt="旧版 DOC 文件的预览" width="30%" />
</p>

纸喵按 384 点纸宽重新排版，Word 的原页码和纸喵的页码可能不同。切换「小」「标准」「大」后会重新分页并回到第一页。文件名下方会显示识别到的图片、表格和公式数量。请滚动预览，检查内容是否完整。

| 对象 | DOCX | 旧版 DOC（Word 97–2003） |
| --- | --- | --- |
| 图片 | 读取正文和表格中的内嵌图片，按比例缩放并转换为黑白网点。建议使用 PNG 或 JPEG | 支持部分能定位到原文位置的行内 PNG、JPEG |
| 表格 | 保留常规行列、表头和横向合并单元格，重新绘制黑白边框，按原列宽比例和可用纸宽调整，单元格自动折行 | 支持简单的单层表格，按等宽分列 |
| 公式 | 直接读取 Word 原生公式，包括常见的分式、根式、上下标、求和、积分和矩阵 | 支持部分 EQ 域中的分式与根式 |

遇到「部分对象已简化或未显示」或图片占位框时，先核对预览。外链图、矢量图、浮动排版、嵌套或纵向合并的表格、部分公式和旧版嵌入对象可能被简化或省略。原字体、页眉页脚和精确分页不会还原。要保留这些细节，可以在 Word 中导出 PDF，再用「版面」放大打印。

## 多页打印和补印

- 点「上一页」「下一页」检查内容，或点中间的页码直接跳转。
- 勾选「打印全部页面」会取消单段选择。确认后从第一页开始，包含各页的所有非空白段。长文档请先检查纸卷余量。
- 发送时可以在应用内或通知中取消。百分比反映数据发送进度，已送入机器的部分仍可能出纸。中断后可以回到相应页或段补印。详见[连接和排障](printing.md)。

## 本地处理和资源限制

- **PDF** 使用 Android [PdfRenderer.Page](https://developer.android.com/reference/android/graphics/pdf/PdfRenderer.Page) 在隔离进程中处理。先以 128 行为一块查找空白边距，再按最多 384 × 256 点分块绘制所选段。每次传回一个黑白点阵及页段信息，每段点阵最多 192 KiB。超长页最多分为 64 行、3 列。请使用未加密、可随机读取的本地 PDF。
- **DOCX** 流式读取 [WordprocessingML](https://learn.microsoft.com/en-us/office/open-xml/word/structure-of-a-wordprocessingml-document) 和 [Office Math](https://learn.microsoft.com/en-us/dotnet/api/documentformat.openxml.math.officemath?view=openxml-3.0.1)。只对当前页所需的图片[采样解码](https://developer.android.com/reference/android/graphics/BitmapFactory.Options#inSampleSize)，页面转成点阵后释放图片。正文 XML 最多读取 4 MiB，图片关系表 1 MiB，单张图片最多读取 12 MiB，每次扫描最多 2048 个条目和 48 MiB 解压数据。不会把这些条目解压到手机存储。
- **DOC** 限 6 MiB。按 [MS-CFB](https://learn.microsoft.com/en-us/openspecs/windows_protocols/ms-cfb/05060311-bfce-4b12-874d-71fd4ce63aea) 和 [MS-DOC](https://learn.microsoft.com/en-us/openspecs/office_file_formats/ms-doc/01d5d8c4-cf9c-4ef9-80fd-439e763cfe01) 读取正文、[图片](https://learn.microsoft.com/en-us/openspecs/office_file_formats/ms-doc/dedb7505-8cc4-4053-aa2d-431b18d4bd97)和[表格](https://learn.microsoft.com/en-us/openspecs/office_file_formats/ms-doc/5b45f0e7-7760-4fdb-af88-0146de2feb4c)。部分旧编码、加密文件和改名为 DOC 的网页、RTF 文件请先转换。
- 两种 Word 格式的正文均限制为 65,536 个 UTF-16 代码单元，表格最多 12 列。遇到超限提示，请拆分文档或另存为 PDF。
