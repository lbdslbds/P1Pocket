# PDF 和 Word 打印

点「文档」→「选择文档」，或从文件管理器选择「用纸喵打开」。也可以通过系统分享菜单发送单份文档。

<p align="center">
  <img src="import-pdf.png" alt="按原版面显示的双页 PDF" width="30%" />
  <img src="import-docx.png" alt="中文 Word 笔记按纸宽分页" width="30%" />
  <img src="import-doc.png" alt="Word 97–2003 文档正文" width="30%" />
</p>

## 如何选页

1. 用「上一页」「下一页」检查每一页。点中间的页码可以直接跳转。
2. 默认只打印当前页。先试一页，确认字号和黑白效果。调整 Word 字号后会重新分页并返回第一页。
3. 要连续打印时，勾选「打印全部页面」并确认总页数。纸喵从第一页开始，自动跳过空白页。请确认剩余纸量，尤其是长文档。
4. 发送时可以在应用内或通知中取消。已送入机器的部分仍可能出纸。如果任务中断，请检查已经打印的内容，再选需要的页单独补印。

## 选择文件格式

| 文件 | 纸上效果 | 建议 |
| --- | --- | --- |
| PDF | 整页保留版式和图片，等比缩放到 384 点宽，过长时会按高度缩小 | 文本和表格用「清晰文字」，照片用「图文混合」。A4 小字可能太小，建议先裁去页边或用窄纸版式导出。 |
| DOCX | 提取正文段落和表格里的文字，依纸宽和字号重新分页 | 适合笔记、清单和文章。原字体、插图、公式对象、页眉页脚及复杂表格版式不保留。 |
| DOC | 支持常见 Word 97–2003 二进制文件的正文 | 旧版、加密、伪装为 DOC 的网页和 RTF 等文件请先转成 DOCX 或 PDF。 |

文档排版在手机本地完成。文件选择器若提供的是无法随机读取的云端数据流，请先保存到本地再打开。应用不会上传或保存文档副本，不执行宏。

## 大小与格式边界

- PDF 使用 Android 的 [PdfRenderer](https://developer.android.com/reference/android/graphics/pdf/PdfRenderer)，在独立隔离进程中分段渲染当前页。仅向主进程返回页数和黑白点阵。不处理加密 PDF。
- Word 正文上限为 65,536 个 UTF-16 代码单元。DOCX 流式读取 [WordprocessingML](https://learn.microsoft.com/en-us/office/open-xml/word/structure-of-a-wordprocessingml-document)，主文档 XML 最多 4 MiB，主文档之前的解压数据最多 24 MiB。
- DOC 文件上限为 6 MiB。按 [MS-CFB 容器](https://learn.microsoft.com/en-us/openspecs/windows_protocols/ms-cfb/05060311-bfce-4b12-874d-71fd4ce63aea) 和 [MS-DOC 正文检索规则](https://learn.microsoft.com/en-us/openspecs/office_file_formats/ms-doc/01d5d8c4-cf9c-4ef9-80fd-439e763cfe01)读取常见 Unicode 和西欧单字节正文。部分旧编码或特殊字段可能需要另存为 PDF。
