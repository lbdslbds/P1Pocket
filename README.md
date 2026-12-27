# 纸喵 · P1Pocket

[![Android 16 APK](https://github.com/lbdslbds/P1Pocket/actions/workflows/android.yml/badge.svg)](https://github.com/lbdslbds/P1Pocket/actions/workflows/android.yml)

一款只面向 **Android 16 及以上（API 36+）** 的喵喵机 Paperang P1 蓝牙打印应用。非官方项目，实际出纸效果待 P1 实机验证。

**[下载 1.1.0 RC1 试印版 APK](https://github.com/lbdslbds/P1Pocket/releases/download/v1.1.0-rc.1/P1Pocket.apk)** · [版本说明与校验文件](https://github.com/lbdslbds/P1Pocket/releases/tag/v1.1.0-rc.1) · [排版与字体指南](docs/typesetting.md)

<p align="center">
  <img src="docs/home.png" alt="纸喵文字编辑首页" width="30%" />
  <img src="docs/sample.png" alt="中文清单及黑白打印预览" width="30%" />
  <img src="docs/dark.png" alt="深色模式下的照片和线稿处理" width="30%" />
</p>

| 文字 | 图片 | 连接 |
| --- | --- | --- |
| 纯文本、Markdown、LaTeX 数学公式、系统或本地字体、三档字号、左中右对齐 | 系统选图、照片抖动、线稿黑白、深浅调节 | 经典蓝牙 SPP、低功耗蓝牙 BLE、发送进度与取消 |

## 快速使用

1. 点击上方链接获取 `P1Pocket.apk`。也可以在 [GitHub Actions](https://github.com/lbdslbds/P1Pocket/actions/workflows/android.yml) 登录后选择成功的主分支构建，下载 `P1Pocket-Android16` 并解压。
2. 打开 P1 并装好热敏纸。先断开同一台打印机上的其他应用。点右上角「选择打印机」，允许「附近的设备」权限。
3. 选择低功耗蓝牙设备，或先在手机的蓝牙设置中配对 P1，再回到应用选择经典蓝牙。设备列表里会显示地址末两组。
4. 选择纯文本、Markdown、LaTeX 或图片。输入内容、打开文件或从其他应用分享。首次试印建议用「插入示例」。
5. 检查黑白预览并点「打印」。传输期间可取消，已收到的数据仍可能出纸。发送完成不代表打印机已完成走纸。

找不到设备、打印中断或空白出纸时，请参阅[试印和排障说明](docs/printing.md)。

## 把笔记和公式印到纸上

- **Markdown** 支持标题、强调、清单、引用、代码、表格和混排公式。行内用 `$a^2+b^2=c^2$`，独立一行用 `$$c=\sqrt{a^2+b^2}$$`。
- **LaTeX** 直接输入 `x=\frac{-b\pm\sqrt{b^2-4ac}}{2a}`。支持分式、上下标、矩阵、求和、积分等常用数学语法。完整 TeX 文档、宏包及自定义宏不支持。
- **字体** 点「黑体 ▾」切换五种系统样式，或选择手机上的 TTF / OTF。字体文件不复制到应用目录。
- **导入** 点「打开」读取 UTF-8 编码的 TXT、MD 或 TEX 文件。另见[示例及限制](docs/typesetting.md)。

## 试印版体积与内存

[1.1.0 RC1 的 GitHub Actions 构建](https://github.com/lbdslbds/P1Pocket/actions/runs/52081676055)生成了 **165,597 字节（161.7 KiB）** 的签名 APK。下表记录 Android 16 x86_64 模拟器上的一次 `adb shell dumpsys meminfo` 进程 PSS 采样，包含按比例分摊的共享内存。

| 场景 | 进程 PSS |
| --- | ---: |
| 打开空白首页 | 23.3 MiB |
| 预览中文清单 | 26.4 MiB |
| 预览 Markdown 笔记中的行内和独立公式 | 27.2 MiB |
| 预览 LaTeX 求根公式 | 27.4 MiB |
| 打开中文 Markdown 笔记并加载本地 TTF | 34.7 MiB |
| 分享并预览 1080 × 2340 的 PNG | 31.5 MiB |

APK 大小是下载体积。安装后的存储、峰值内存和真机打印时的内存仍会因设备及内容而异。仓库中的截图仅用于说明，未打包到 APK。

## 开发

使用 JDK 17、Android SDK 36 和仓库中的 Gradle Wrapper。运行 `./gradlew testReleaseUnitTest assembleRelease lintRelease`。Windows 使用 `gradlew.bat`。正式 APK 由 GitHub Actions 签名。

- Java 17 与系统控件。Markdown 由 [commonmark-java](https://github.com/commonmark/commonmark-java) 解析（[BSD 许可](app/src/main/assets/commonmark-license.txt)）。公式和纸面排版使用原生画布，启用 R8 和资源压缩。
- Android 16 的 [BluetoothSocketSettings](https://developer.android.com/reference/android/bluetooth/BluetoothSocketSettings.Builder) 和 `createUsingSocketSettings` 用于经典蓝牙。分组控件使用 [setSupplementalDescription](https://developer.android.com/about/versions/16/features#supplemental-descriptions) 添加无障碍说明。
- 系统照片与文件选择器、边到边界面、深色模式。没有联网、定位或整库读取权限。只记住上次选择的打印机，不建立打印历史。
- 384 点宽，每行 48 字节，最多 4096 行。只用两行误差缓存做照片抖动。文字按 64 行分段绘制。单份打印位图最多 192 KiB，不含解码、预览和系统内存。

## 构建和签名

推送主分支代码或手动运行工作流时，GitHub Actions 会执行单元测试、Lint、R8 压缩和 APK 签名，并在 Android 16 模拟器上安装测试。纯文档推送不触发构建。提交合并请求时仅运行编译和静态、单元检查，不使用签名凭据。

| Actions 产物 | 内容 |
| --- | --- |
| `P1Pocket-Android16` | 可安装的 APK、SHA-256、签名校验结果和权限清单 |
| `reports` | 单元测试、Lint 报告 |
| `android-16-check` | 模拟器日志、界面截图和内存采样 |

主仓库只接受以下证书的签名。下载后可用 Android SDK 的 `apksigner verify --print-certs P1Pocket.apk` 核对证书 SHA-256。

```text
26a7e70347c30e3f5cac2a39862b416ee457ff429b7eee8092b7f033d49117aa
```

派生仓库如需持续覆盖安装，可将自己的 PKCS#12 文件的 Base64 和密码分别放到 Actions Secrets 的 `P1POCKET_P12` 和 `P1POCKET_PASSWORD`。未配置时，派生仓库的每次构建会生成临时签名，不能覆盖上一次安装。

## 参考

设备参数见 [P1 产品页](https://www.paperang.cn/en/pc/product/P1)。通信格式参考 [miaomiaoji-tool](https://github.com/ihciah/miaomiaoji-tool)、[P1 Android 示例](https://github.com/project-dev/paperangsample) 与 [paperang-cli](https://github.com/wyrtensi/paperang-cli)。本项目以 Java 独立实现协议，不依赖上述项目。
