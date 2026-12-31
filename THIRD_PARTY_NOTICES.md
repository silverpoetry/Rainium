# 第三方组件与来源

Rainium 原创部分使用 [MITNC-1.0](LICENSE)。本项目的许可不改变第三方代码、工具、资源或商标的适用条款。MITNC 文本使用 [the-shop/mitnc 的 1.0 固定版本](https://github.com/the-shop/mitnc/blob/8dea197056e82416279401cd7223d6ff8ad0f198/versions/MITNC-1.0/LICENSE)，版权行按项目填写。

## 浏览器引擎

- [Chromium 源码](https://chromium.googlesource.com/chromium/src/+/320e043c27115e490236803d38a3bac84239eff5/)及其衍生片段保留 [Chromium Authors 的许可](LICENSES/Chromium.txt)。接入脚本中来自上游的上下文、窗口接入及接口声明遵循上游条款。
- Chromium 的独立依赖沿用各自声明，应用内「设置 → 开源许可 → Chromium」可查看该构建生成的完整页面。生成与核对见 [verify_notices.py](tools/chromium_source/verify_notices.py)。
- 原生构建启用了 `proprietary_codecs` 和 `ffmpeg_branding="Chrome"`。这是媒体构建配置。再分发者需自行核实适用的编解码器、专利和分发条件。
- 引擎所用工具链与部分依赖由上游提供预构建文件。原生库来源核查工具见 [native_inventory.py](tools/chromium_lab/native_inventory.py)。

## Android 界面、媒体与工具

- 扫一扫使用 [ZXing Core 3.5.3](https://github.com/zxing/zxing/tree/zxing-3.5.3/core)，遵循 Apache-2.0 许可。版本、依赖摘要及许可随应用提供。

- 液态玻璃导航与折射效果改编自 [Miuix 官方示例 2a19fa6d32c4](https://github.com/compose-miuix-ui/miuix/tree/2a19fa6d32c4fba58cf79a1e839beaa1ee7911a2/example/shared/src/commonMain/kotlin/component)，Copyright 2026, compose-miuix-ui contributors。示例源自 [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)。两者均采用 [Apache-2.0](https://github.com/compose-miuix-ui/miuix/blob/2a19fa6d32c4fba58cf79a1e839beaa1ee7911a2/LICENSE)。保留原始声明，在 Rainium 中接入浏览器工具栏、搜索、列表与标签切换。
- [AndroidX / Compose](https://android.googlesource.com/platform/frameworks/support/)、[Media3](https://github.com/androidx/media)、[Kotlin](https://github.com/JetBrains/kotlin)、[MIUIX](https://github.com/miuix-kotlin-multiplatform/miuix)、[MaterialKolor](https://github.com/jordond/MaterialKolor) 等组件的版本和声明见[依赖目录](gradle/libs.versions.toml)及[附加组件清单](tools/chromium_source/notices.py)。
- 构建会核对界面追加的依赖文件摘要，从实际构件提取声明。相同文本合并展示，保留来源。对应正文随 APK 提供，在「设置 → 开源许可」中查看。
- [Gradle Wrapper](https://github.com/gradle/gradle) 随仓库提供，沿用上游 Apache-2.0 许可。版本及下载摘要见 [gradle-wrapper.properties](gradle/wrapper/gradle-wrapper.properties)。

## 纸间

- [Readability.js](examples/paper/readability.js) 原样来自 [Mozilla Readability 0.6.0](https://www.npmjs.com/package/@mozilla/readability/v/0.6.0)。Copyright (c) 2010 Arc90 Inc，保留上游 [Apache-2.0 许可与声明](examples/paper/readability_license.txt)。
- 该文件的 SHA-256 为 `34dcab3d0832d0019f02990eed6b6124e029e8c32b9f0c6f2550544ff8dff174`。包内的正文识别和排版脚本离线运行。

## 图形与品牌

搜索提供商标识仅用于识别服务，出处见[素材清单](feature/search/ASSETS.md)。Rainium 的[图标](design/brand/rainium.svg)、示例网页和演示插图用于本项目展示。各第三方名称及商标归相应权利人所有。
