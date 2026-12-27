# 纸喵 · P1Pocket

[![Android 16 APK](https://github.com/lbdslbds/P1Pocket/actions/workflows/android.yml/badge.svg)](https://github.com/lbdslbds/P1Pocket/actions/workflows/android.yml)

一款只面向 **Android 16 及以上（API 36+）** 的喵喵机 Paperang P1 蓝牙打印应用。非官方项目，实际出纸效果待 P1 实机验证。

## 快速使用

1. 打开 [GitHub Actions](https://github.com/lbdslbds/P1Pocket/actions/workflows/android.yml)，选择成功的主分支构建，下载 `P1Pocket-Android16`，解压后安装 `P1Pocket.apk`。
2. 打开 P1 并装好热敏纸。先断开同一台打印机上的其他应用。点右上角「选择打印机」，仅在连接时授权「附近的设备」。
3. 选择低功耗蓝牙设备，或先在手机的蓝牙设置中配对 P1，再回到应用选择经典蓝牙。设备列表里会显示地址末两组。
4. 输入文字或选择图片。也可以从系统分享菜单发来单段文字或单张图片。首次试印建议用「插入示例」。
5. 检查黑白预览并点「打印」。传输期间可取消，已收到的数据仍可能出纸。发送完成不代表打印机已完成走纸。

## 开发

使用 JDK 17、Android SDK 36 和仓库中的 Gradle Wrapper。运行 `./gradlew testReleaseUnitTest assembleRelease lintRelease`。Windows 使用 `gradlew.bat`。正式 APK 由 GitHub Actions 签名。

- Java 17 与系统控件。生产代码无第三方库。启用 R8 和资源压缩。
- Android 16 的 `BluetoothSocketSettings` 和 `createUsingSocketSettings` 用于经典蓝牙。分组控件使用 `setSupplementalDescription` 添加无障碍说明。
- 系统照片选择器、边到边界面、深色模式。没有联网、定位或整库读取权限。只记住上次选择的打印机，不建立打印历史。
- 384 点宽，每行 48 字节，最多 4096 行。只用两行误差缓存做照片抖动。文字按 64 行分段绘制。单份打印位图最多 192 KiB，不含解码、预览和系统内存。

## 参考

设备参数见 [P1 产品页](https://www.paperang.cn/en/pc/product/P1)。通信格式参考 [miaomiaoji-tool](https://github.com/ihciah/miaomiaoji-tool) 与 [paperang-cli](https://github.com/wyrtensi/paperang-cli)。本项目以 Java 独立实现协议，不依赖上述项目。
