# 纸喵 1.4 的内存和构建对比

切到桌面后，正在发送的打印任务会继续。任务结束、失败或取消时，纸喵关闭蓝牙连接并退出前台服务。已停止的应用进程不会自动补印。见[试印和排障](printing.md)。

## 1.4.0 RC2 的变化

RC2 改用 JDK 27、Gradle 9.9.4、Android Gradle 插件 9.5.3、Android 编译平台 37.2 和 SDK Build Tools 37.0.0。源码和字节码目标都设为 Java 27。GitHub Actions 检查发布构建的类文件版本为 71.0，确保未启用预览语法。应用仍使用 Android 16 的 API 36 作为最低和目标版本。这样能采用较新的编译平台，同时维持原有的系统兼容行为。

### 哪些 Java 27 优化适用于纸喵

- 64 位 HotSpot 默认启用紧凑对象头，将对象头从 12 字节缩至 8 字节。G1 也成为各类环境下的默认垃圾收集器。构建机的 Java 27 启动参数显示这两项均开启。[Oracle 的 Java 27 发布说明](https://blogs.oracle.com/java/the-arrival-of-java-27)
- 手机执行的是 DEX，内存由 Android 运行时 ART 管理。上述 HotSpot 设置不会随 APK 安装到手机。延迟常量和结构化并发仍在预览阶段，向量 API 仍在孵化阶段，本版没有引入这些 API。[Android 运行时说明](https://developer.android.com/guide/platform#art) · [Java 27 功能状态](https://blogs.oracle.com/java/the-arrival-of-java-27)

### 减少打印期间的临时分配

每段纸条按 32 行发送一包。旧版每次都分配新数组，RC2 等蓝牙写入函数返回后再复用同一个数组。末尾不足 32 行时按实际长度单独分配，避免把上一包的尾部发给打印机。经典蓝牙和低功耗蓝牙的写入步骤、分包次序和走纸命令保持不变。

以 4096 行为例，128 个完整数据包现在只需分配 1 个长度为 1546 字节的数组。仅计算这些数组的字节容量，共少分配 196,342 字节，约 191.7 KiB。这是累计分配量的差值，不能直接从进程峰值或后台 PSS 中扣除。此优化适用于 Android，与 HotSpot 的优化相互独立。

[RC2 构建和验证](https://github.com/lbdslbds/P1Pocket/actions/runs/52109232150)通过了 35 项单元测试。测试覆盖 1 到 4096 行范围内的多种长度，检查数据包数组复用、长度、顺序、内容、校验值和取消行为。模拟器另行验证了前后台切换、通知进度和任务结束。

### 两个签名试印版

| Android 16 模拟器 | RC1 | RC2 |
| --- | ---: | ---: |
| 签名 APK 下载体积 | 221.8 KiB | 217.7 KiB |
| 空白首页按 Home 后 5 秒 | 22.9 MiB | 23.1 MiB |
| 自选字体按 Home 后 5 秒 | 43.1 MiB | 37.9 MiB |
| 放大 PDF 按 Home 后 5 秒 | 47.4 MiB | 43.4 MiB |
| DOCX 按 Home 后 5 秒 | 48.3 MiB | 44.6 MiB |

两列来自不同的 GitHub Actions 模拟器。每个场景都在未打印时采样一次，不能用来推算升级工具或复用数据包节省的内存。下文的配对实验使用 RC1 阶段的代码，用于区分语言和工具版本的影响。

## 界面隐藏后释放什么

- 用 1 位点阵保留当前打印内容。384 点宽、4096 行的上限对应 192 KiB。只展开屏幕能看到的部分，每块最多 128 行，单块占 48 KiB，另有一块可复用的工作缓冲区。
- 在主界面的 `onStop()` 里取消待处理的预览，清空预览分块，释放界面持有的 Word 排版和自选字体引用。切回应用时按需读取源文件。正在打印的任务保留自己的文档引用，切换应用不会取消这个任务。
- 同一进程运行前台服务时，系统可能不会发出界面隐藏和后台内存回调。纸喵在界面停止时主动清理，空闲预览线程 2 秒后可退出。[Android 内存管理建议](https://developer.android.com/topic/performance/memory/manage-app-memory)

## RC1 阶段的 Kotlin 和 Java 对比

[三轮长预览测试](https://github.com/lbdslbds/P1Pocket/actions/runs/52103114120)在同一台 Android 16 x86_64 模拟器轮换三个版本的顺序。每次冷启动后输入相同的 72 行文字（384 × 3618 点），滚动一次，再按 Home 键。下表是三轮主进程 PSS 中位数，单位为 MiB。

| 版本 | 预览可见 | 后台 5 秒 | 后台 12 秒 | 后台 12 秒的三轮范围 |
| --- | ---: | ---: | ---: | ---: |
| 1.3.0 RC1 签名版 | 45.5 | 35.9 | 35.9 | 25.5–37.0 |
| 分块预览和缓存管理改用 Kotlin | 41.8 | 32.9 | 33.0 | 25.6–34.5 |
| 同样的优化用 Java 实现 | 39.1 | 31.4 | 31.3 | 27.8–33.7 |

两份候选版均启用 R8，使用相同的模拟传输和临时签名。只有 `ReceiptView`、`PreviewBands`、`PreviewTasks` 和 `WordPages` 改用过 Kotlin 2.3.21。按 Kotlin、Java 的顺序，两份测试 APK 分别为 225,256 和 210,284 字节，相差 14.6 KiB。它们和正式签名的安装包用途不同。

Java 方案的后台 12 秒中位数比旧版低约 13%，但各轮范围重叠，第一轮旧版占用更低。Java 方案的预览分块与工作缓冲在界面停止前占 288–384 KiB，清理后预览缓存持有的像素数据为 0 字节。系统和渲染线程仍可能保留内存。这个结果支持保留预览优化，无法证明 Java 语言本身更省内存。

## 后台发送

[后台发送实验](https://github.com/lbdslbds/P1Pocket/actions/runs/52101876067)在模拟器上使用应用的排版、打印协议和前台服务，用模拟 P1 应答替代实际蓝牙连接。点击打印后切到桌面，按 Home 后第 3 秒开始，每隔 4 秒记录一次。下表只统计界面在后台且前台服务仍在运行的样本，单位为 MiB。每种任务各发送一次。

| 内容 | 每版采样点 | Kotlin 范围 | Java 范围 |
| --- | ---: | ---: | ---: |
| 文字，1618 行点阵 | 4 | 30.4–30.5 | 30.3–30.4 |
| DOCX，2 页 | 7 | 33.6–36.3 | 33.9–36.4 |
| PDF，8 段 | 7 | 35.8–36.4 | 36.6–37.1 |

两版的三个任务均收到成功回执，完成后前台服务退出。Kotlin 在这次文档发送中稍低，长预览和包体积没有优势，因此纸喵保留了 Java 实现。该轮另有 83 行预览超过长度上限，工作流整体未通过。上面的长预览表采用后来通过的 72 行测试。

## Java 17 与 Java 27

用[同一份应用源码](https://github.com/lbdslbds/P1Pocket/commit/cad1d51ccecaff7af2ac15fb6f677fb96bd7814c)和 Android SDK 36 比较了 Temurin 17.0.21.1 与 27.0.1.1。Java 27 是测试时最新的 Java SE 版本，Java 25 是最新的长期支持版。[Oracle 版本信息](https://www.oracle.com/java/technologies/downloads/)

- [RC1 工具兼容性测试](https://github.com/lbdslbds/P1Pocket/actions/runs/52104833582)中，直接用 JDK 27 运行 Gradle 8.13 在创建测试任务时失败。保留 JDK 17 运行 Gradle 和生成 Android 系统模块，只替换 `javac` 为 27，34 项测试通过，DEX 从 187,808 减到 187,800 字节。Gradle 从 9.8.0 开始支持用 JDK 27 运行构建。[Gradle 兼容性表](https://docs.gradle.org/current/userguide/compatibility.html)
- 在 Gradle 9.8.0 和 Android Gradle 插件 9.5.0 上，默认启用的 Kotlin 任务不接受 JVM 27。模块没有 Kotlin 源文件，所以在[纯 Java 对比](https://github.com/lbdslbds/P1Pocket/actions/runs/52105286802)中使用 `enableKotlin = false`。三种配置都通过了 34 项单元测试。[Android 构建插件说明](https://developer.android.com/build/migrate-to-built-in-kotlin)
- 测试只改变编译器或语言目标，无需改写应用源码。APK 里的 Java 代码会转为 Android 设备执行的 DEX，升级构建 JDK 不会改变手机的运行时。[Android 编译流程](https://developer.android.com/tools/d8)

下面是纯 Java 构建使用同一临时签名的结果。每个版本按轮换顺序测试三次，仍用 72 行预览。内存列是主进程 PSS 中位数。

| JDK | Java 源码和目标 | 类文件主版本 | APK 字节 | DEX 字节 | 预览可见 | 后台 12 秒 |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| 17 | 17 | 61 | 216,016 | 182,792 | 40.5 MiB | 32.8 MiB |
| 27 | 17 | 61 | 216,004 | 182,780 | 42.6 MiB | 33.2 MiB |
| 27 | 27 | 71 | 216,020 | 182,796 | 43.2 MiB | 33.0 MiB |

先前保留默认 Kotlin 配置时，两个 Java 17 目标的后台中位数分别为 32.3 和 29.9 MiB。关闭 Kotlin 后方向发生变化。Java 27 目标比同组 Java 17 目标只多 4 字节，三轮后台用量均高于 Java 17，看不出稳定的节省。

在[最新构建工具上的复测](https://github.com/lbdslbds/P1Pocket/actions/runs/52106013694)中，Gradle 9.9.4 和 Android Gradle 插件 9.5.3 分别生成 215,218 字节的 Java 17 包、215,222 字节的 Java 27 包。两版都通过 34 项测试。四轮长预览中，Java 17 和 27 的前台中位数分别为 48.70、47.40 MiB，按 Home 后 12 秒分别为 31.69、31.85 MiB。两轮空白待机分别为 26.73、26.84 MiB。综合这两套工具下的结果，升级 Java 版本对手机内存没有稳定收益。

## RC1 阶段只升级构建工具的测试

固定 JDK 17、Java 17、Android SDK 36 和[应用提交](https://github.com/lbdslbds/P1Pocket/commit/297ed41913761635832f9a182c21622fcb505b07)。对照组使用 Gradle 8.13 与 Android Gradle 插件 8.13.2，新版组使用 2026 年 12 月 27 日的稳定版 [Gradle 9.9.4](https://gradle.org/releases/) 与 [Android Gradle 插件 9.5.3](https://developer.android.com/build/releases/agp-9-5-0-release-notes)。新版组关闭了自动 Kotlin 编译。各组均启用 R8 和资源压缩。

[预览、文字和 Word 的对照测试](https://github.com/lbdslbds/P1Pocket/actions/runs/52105448268)中，预览组测试 APK 从 221,032 减至 215,218 字节，DEX 从 187,808 减至 182,792 字节。PDF 组从 Maven 下载依赖时被限流，在[单独的测试](https://github.com/lbdslbds/P1Pocket/actions/runs/52106013694)中补测。

各场景在各自的模拟器内交替测试新旧版本。待机行取按 Home 后第 12 秒的中位数。发送行先计算每次任务在后台发送期间的中位数，再计算这些任务的中位数。下表单位为 MiB。

| 场景 | 每版次数 | 原工具 | 最新工具 | 最新工具占用较低的次数 |
| --- | ---: | ---: | ---: | ---: |
| 空白首页待机 | 2 | 29.72 | 29.89 | 0 |
| 长预览待机 | 4 | 32.12 | 35.48 | 1 |
| 文字发送 | 4 | 33.00 | 32.21 | 3 |
| DOCX 发送 | 3 | 34.98 | 35.02 | 0 |
| PDF 分段发送 | 3 | 37.02 | 36.62 | 2 |

这 16 轮配对中，新版工具的后台 PSS 有 6 轮更低。文字与 PDF 发送时的中位数略低，空白待机、长预览切到后台和 Word 发送没有下降。不同进程冷启动、第一次加载字体和系统回收时机都会引入波动，不能把小差异视为确定的优化。新版工具能缩小测试 APK，尚未显示出稳定的后台内存优势。RC1 采用 Java 17、Gradle 8.13 和 Android Gradle 插件 8.13.2。

两套工具使用相同的模拟 P1 应答，各完成 4 次文字、3 次双页 Word 和 3 次八段 PDF 发送，共 20 次，完成后均退出前台服务。文字和 PDF 各有一次准备界面时的自动化重试，重试发生在开始发送前。这里只统计成功进入场景的完整任务。

## 如何解读数据

[原始采样 CSV](memory-samples.csv) 按 Actions 运行编号、场景、版本、轮次和采样点记录主进程 PSS，单位为 KiB。签名版连续操作测试使用 `dumpsys meminfo` 记录前台数据。其余测试优先使用 `adb shell dumpsys meminfo --local <pid>`，避免主动触发应用侧回收。主进程 PSS 包含按比例分摊的共享内存，不包含 PDF 隔离进程的临时开销。不同任务运行在不同模拟器上，只应比较同一组的对照值。观测点不能代表峰值或真机内存上限。

签名 APK 另做了连续操作测试。空白首页和已经打开多个文件的进程占用会不同，切换界面后系统也可能延迟归还内存。具体读数见[签名版内存表](../README.md#试印版体积与内存)。模拟回执验证了发送流程，蓝牙连接和实际走纸仍需实体 P1 确认。
