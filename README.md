# 纸喵 · P1Pocket

[![Android 16 APK](https://github.com/lbdslbds/P1Pocket/actions/workflows/android.yml/badge.svg)](https://github.com/lbdslbds/P1Pocket/actions/workflows/android.yml)

一款只面向 **Android 16 及以上（API 36+）** 的喵喵机 Paperang P1 蓝牙打印应用。非官方项目。已有用户反馈 1.1 版能在 P1 正常出纸，新版文档分段连续打印仍待在实体 P1 上验证。

**[下载 1.4.0 RC2 试印版 APK](https://github.com/lbdslbds/P1Pocket/releases/download/v1.4.0-rc.2/P1Pocket.apk)** · [版本说明与校验文件](https://github.com/lbdslbds/P1Pocket/releases/tag/v1.4.0-rc.2) · [排版与字体指南](docs/typesetting.md) · [文档打印](docs/documents.md)

<p align="center">
  <img src="docs/home.png" alt="纸喵文字编辑首页" width="30%" />
  <img src="docs/markdown.png" alt="自动识别 Markdown 和公式" width="30%" />
  <img src="docs/import-pdf.png" alt="双页 PDF 预览和选页" width="30%" />
</p>

| 文字 | 图片 | 文档 |
| --- | --- | --- |
| 自动识别 Markdown 和 LaTeX，支持原样打印、系统或本地字体 | 系统选图、照片抖动、线稿黑白、深浅调节 | PDF 自动裁边、放大、分段。Word 保留常见插图、表格和公式，按纸宽分页 |

界面跟随 Android 的壁纸配色和深色模式。打印和预览始终使用同一份黑白点阵。参见[浅色清单](docs/sample.png)与[深色图片页](docs/dark.png)。

## 快速使用

1. 点击上方链接获取 `P1Pocket.apk`。也可以在 [GitHub Actions](https://github.com/lbdslbds/P1Pocket/actions/workflows/android.yml) 登录后选择成功的主分支构建，下载 `P1Pocket-Android16` 并解压。
2. 打开 P1 并装好热敏纸。先断开同一台打印机上的其他应用。点右上角「选择打印机」，允许「附近的设备」权限。
3. 选择低功耗蓝牙设备，或先在手机的蓝牙设置中配对 P1，再回到应用选择经典蓝牙。设备列表里会显示地址末两组。
4. 选择文字、图片或文档。首次试印建议用「插入示例」。打开多页文档后，默认只打印当前页。PDF 放大后可勾选「只打印预览的这一段」先试印。
5. 检查黑白预览并点「打印」。首次发送时允许通知，就可以在通知栏查看进度或取消。关掉通知也能在应用内查看进度。
6. 进度为 100% 表示数据已发送，打印机可能还在走纸。取消后，设备已经收到的内容仍可能出纸。

找不到设备、打印中断或空白出纸时，请参阅[试印和排障说明](docs/printing.md)。

## 把笔记和公式印到纸上

「文字」页只有一个输入框。检测到排版标记或公式后，默认勾选「以 Markdown 格式打印」。取消勾选即可原样打印 `#`、`**`、`$` 和反斜杠等字符。

- **Markdown** 支持标题、强调、清单、引用、代码、表格和混排公式。行内用 `$a^2+b^2=c^2$`，独立一行用 `$$c=\sqrt{a^2+b^2}$$`。
- **LaTeX** 在同一输入框内直接输入 `x=\frac{-b\pm\sqrt{b^2-4ac}}{2a}`。支持分式、上下标、矩阵、求和、积分等常用数学语法。完整 TeX 文档、宏包及自定义宏不支持。
- **字体** 点「黑体 ▾」切换五种系统样式，或选择手机上的 TTF / OTF。字体文件不复制到应用目录。
- **导入** 点「打开」读取 UTF-8 编码的 TXT、MD 或 TEX 文件。另见[示例及限制](docs/typesetting.md)。

## 打印讲义和试卷

- **Word** 建议使用 DOCX。正文、嵌入图片、表格和原生公式会按热敏纸宽度重新排版。旧版 DOC 支持的对象较少。需要保留复杂版式时，请用 Word 导出 PDF。
- **PDF** 默认去除四周的空白。点「版面」可保留原边距或选择 2×、3× 放大。放大后横向分列，纵向可以自动分段或指定 2 段、3 段。支持单独补印某一段。
- 查看[图文步骤和试印样张](docs/documents.md)，了解如何拼接纸条和检查对象是否完整。

## 后台打印

开始发送后可以返回桌面或切换应用。蓝牙服务会继续发送当前任务，完成后自动退出。若手动停止应用，任务不会自动重发。详见[后台打印和取消](docs/printing.md)。

纸喵只把可见区域附近的点阵展开成预览图，每块最多 128 行。离开界面时释放预览缓存、Word 排版缓存和自选字体引用，保留当前页的紧凑点阵和选择状态。正在发送的多页任务仍可使用自己的文档数据。需要重新排版时，纸喵可能再次读取源文件。

## 试印版体积与内存

[1.4.0 RC2 的 GitHub Actions 构建](https://github.com/lbdslbds/P1Pocket/actions/runs/52109232150)生成了 **222,931 字节（217.7 KiB）** 的签名 APK。下表记录 Android 16 x86_64 模拟器上的一次 `adb shell dumpsys meminfo` 进程 PSS 采样，包含按比例分摊的共享内存。

| 场景 | 前台 PSS | 按 Home 后 5 秒的 PSS |
| --- | ---: | ---: |
| 打开空白首页 | 23.7 MiB | 23.1 MiB |
| 预览中文清单 | 26.0 MiB | — |
| 预览 Markdown 笔记中的行内和独立公式 | 29.4 MiB | — |
| 预览 LaTeX 求根公式 | 28.5 MiB | — |
| 打开中文 Markdown 笔记并加载本地 TTF | 32.7 MiB | 37.9 MiB |
| 分享并预览 1080 × 2340 的 PNG | 32.9 MiB | — |
| 预览双页 PDF 的第一页，自动裁边 | 40.4 MiB | — |
| 预览 PDF 放大 2×、纵向切为 2 段后的右上角 | 45.0 MiB | 43.4 MiB |
| 预览 DOCX 几何笔记，含插图、表格和两个公式 | 46.3 MiB | 44.6 MiB |
| 预览旧版 DOC 样张，含行内图片、简单表格和分式 | 45.6 MiB | — |

表中记录的是打开预览或切到桌面时的主进程内存。破折号表示未采集该项。测试时没有发起打印，数据不包括 PDF 隔离进程渲染时的临时开销。APK 大小是下载体积。安装后的存储、峰值内存和真机打印时的内存仍会因设备及内容而异。连续切换内容时，进程可能保留先前分配的内存。后台 PSS 也可能暂时高于前台。

查看[预览、后台发送和构建版本对比](docs/memory.md)，包括 Kotlin、Java 17、Java 27 和新版 Android 构建工具的测试。

## 开发

使用 JDK 27、Android SDK 平台 37.2、SDK Build Tools 37.0.0 和仓库中的 Gradle 9.9.4 Wrapper。Android Gradle 插件版本为 9.5.3。应用的最低和目标 API 均为 36。

运行 `./gradlew test assembleRelease lintRelease`。Windows 使用 `gradlew.bat`。正式 APK 由 GitHub Actions 签名。CI 使用命令行工具 24.0，通过稳定渠道安装 Platform-Tools 和模拟器。RC2 验证使用的版本分别为 37.0.3 与 37.3.10。

- Java 27 与系统控件。关闭内置 Kotlin 编译，保持纯 Java。Markdown 由 [commonmark-java](https://github.com/commonmark/commonmark-java) 解析（[BSD 许可](app/src/main/assets/commonmark-license.txt)）。公式和纸面排版使用原生画布，启用 R8 和资源压缩。
- Android 16 的 [BluetoothSocketSettings](https://developer.android.com/reference/android/bluetooth/BluetoothSocketSettings.Builder) 和 `createUsingSocketSettings` 用于经典蓝牙。分组控件使用 [setSupplementalDescription](https://developer.android.com/about/versions/16/features#supplemental-descriptions) 添加无障碍说明。
- 使用系统[动态色彩](https://developer.android.com/reference/android/R.color#system_primary_light)和深色模式。照片与文档通过系统选择器或分享读取，没有联网、定位或整库读取权限，不建立打印历史。
- 打印时运行 [connectedDevice 前台服务](https://developer.android.com/develop/background-work/services/fgs/service-types#connected-device)，使用 Android 16 的 [ProgressStyle](https://developer.android.com/reference/android/app/Notification.ProgressStyle) 和[实时更新通知](https://developer.android.com/develop/ui/views/notifications/live-update)。系统决定是否在状态栏额外显示实时百分比。
- PDF 在隔离进程中分段渲染。Word 只为当前预览或发送的页面解码图片，完成后释放。详见[文档说明](docs/documents.md)。
- 384 点宽，每行 48 字节，每段最多 4096 行。只用两行误差缓存做照片抖动。文字按 64 行、PDF 按 256 行分段绘制。单份打印位图最多 192 KiB，不含解码、预览和系统内存。每段内的完整打印数据包共用一个 1,546 字节的缓冲区，结尾不足 32 行时按实际长度单独分配。

## 构建和签名

推送主分支代码或手动运行工作流时，GitHub Actions 会执行单元测试、Lint、R8 压缩和 APK 签名，并检查 Java 27 类文件版本及意外引入的 Kotlin 标准库资源。工作流还会在 Android 16 模拟器上安装测试。签名 APK 验证文字、图片与文档流程。独立的调试测试逐点比对滚动预览、检查清空缓存，并使用模拟 P1 回执验证前台通知、取消以及退到后台后继续发送。纯文档推送不触发构建。提交合并请求时仅运行编译和静态、单元检查，不使用签名凭据。

| Actions 产物 | 内容 |
| --- | --- |
| `P1Pocket-Android16` | 可安装的 APK、SHA-256、签名校验结果和权限清单 |
| `reports` | 单元测试、Lint 报告和 `toolchain.txt` 构建记录 |
| `android-16-check` | 模拟器日志、界面截图和内存采样 |

主仓库只接受以下证书的签名。下载后可用 Android SDK 的 `apksigner verify --print-certs P1Pocket.apk` 核对证书 SHA-256。

```text
26a7e70347c30e3f5cac2a39862b416ee457ff429b7eee8092b7f033d49117aa
```

派生仓库如需持续覆盖安装，可将自己的 PKCS#12 文件的 Base64 和密码分别放到 Actions Secrets 的 `P1POCKET_P12` 和 `P1POCKET_PASSWORD`。未配置时，派生仓库的每次构建会生成临时签名，不能覆盖上一次安装。

## 参考

设备参数见 [P1 产品页](https://www.paperang.cn/en/pc/product/P1)。通信格式参考 [miaomiaoji-tool](https://github.com/ihciah/miaomiaoji-tool)、[P1 Android 示例](https://github.com/project-dev/paperangsample) 与 [paperang-cli](https://github.com/wyrtensi/paperang-cli)。本项目以 Java 独立实现协议，不依赖上述项目。
