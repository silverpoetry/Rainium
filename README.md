# Rainium

![Rainium Android Browser，暮雨](docs/assets/cover.png)

[English](README_EN.md) · [安装与校验](docs/installation.md) · [使用指南](docs/features.md) · [隐私说明](docs/privacy.md) · [参与开发](CONTRIBUTING.md)

[![CI](https://github.com/silverpoetry/Rainium/actions/workflows/ci.yml/badge.svg)](https://github.com/silverpoetry/Rainium/actions/workflows/ci.yml)
[![预览版](https://img.shields.io/github/v/release/silverpoetry/Rainium?include_prereleases&label=preview&color=176b85)](https://github.com/silverpoetry/Rainium/releases)
[![Android 10+](https://img.shields.io/badge/Android-10%2B-267561)](docs/installation.md)
[![许可](https://img.shields.io/badge/license-MITNC--1.0-335d84)](LICENSE)

Rainium 是一款为手机和平板设计的 Android 浏览器。它把 **Chromium 扩展、智能播放器和悬浮工具栏** 放在一起，保留国内浏览器常用的单手操作。首页只放时钟、搜索框和你添加的网站，默认没有资讯流。

<a id="download"></a>

**[下载最新版 · Android ARM64](https://github.com/silverpoetry/Rainium/releases/download/v0.1.0-preview.11/Rainium-v0.1.0-preview.11-arm64-v8a.apk)**　[发布说明与校验文件](https://github.com/silverpoetry/Rainium/releases/tag/v0.1.0-preview.11)　[更新日志](CHANGELOG.md)

## 在手机上

| 主页 | 网页菜单 | 无痕标签 |
| :---: | :---: | :---: |
| ![手机主页和悬浮搜索栏](docs/assets/phone-home.png) | ![网页上的快捷菜单](docs/assets/phone-menu.png) | ![深色雨纹的无痕主页](docs/assets/phone-private.png) |

- **单手浏览**　左右滑动悬浮地址栏切换标签。向下阅读时可以让工具栏收成网址，轻点展开。
- **常用操作放在手边**　打开菜单，点铅笔调整布局。书签、历史、下载、电脑版和本页视频都可以按使用习惯排列。
- **按网站选择**　在「网站设置」里管理权限。下载时可选择由 Rainium 或系统处理，在下载列表里打开已保存的文件。

## 在平板上

![平板横屏的暮雨主页和顶部地址栏](docs/assets/tablet-home.png)

宽屏下，标签页和地址栏可以移到顶部，常用操作分布在两侧。平板横屏、分屏小窗可以分别选择合适的工具栏布局。参见[手机与平板设置](docs/features.md#手机与平板)。

## 扩展与智能播放器

| 在网页上使用扩展 | 从网页进入播放器 |
| :---: | :---: |
| ![纸间阅读模式与排版选项](docs/assets/tablet-paper-large.png) | ![Rainium 播放器、时间轴与倍速控制](docs/assets/tablet-player.png) |

**[扩展](docs/features.md#使用扩展)**　在「设置 → 扩展管理」查看权限和网站范围。点「扩展开发工具」可加载已解压的 Manifest V3 扩展。也可以从 [Microsoft Edge 加载项](docs/features.md#从-microsoft-edge-加载项安装)的详情页添加扩展。随浏览器启用的[纸间](examples/paper)可以把网页正文或选中文字排成一页，打开文章后点「菜单 → 纸间」即可阅读。在「扩展管理 → 我的扩展」中，点扩展名称可设置允许访问的网站、开启用户脚本或撤销可选权限。无痕模式默认不运行扩展。可在扩展详情里单独允许，也可在「设置 → 隐私与数据 → 无痕模式」更改默认值。桌面扩展对移动设备、商店安装和特定 API 的要求不同，建议逐个验证。

**[智能播放器](docs/features.md#智能播放器)**　先在网页中播放视频，再点浮动工具条上的「播放器」。同页有多个视频时可从「本页视频」选择。支持倍速、滑动调节、画中画及适用场景下的后台播放。网站鉴权、受保护媒体和部分直播流可能仍需网页原生播放器。

普通主页的「暮雨」和无痕主页的「夜航」由同一套[矢量绘制代码](shell/src/main/java/silverpoetry/rainium/window/RainArtwork.kt)按窗口尺寸绘制。点主页上的铅笔 → 壁纸，可以分别预览和更换两种壁纸，也可以选用远山、跟随系统深色模式的纯色壁纸、必应壁纸或本机图片。要调整时钟字体和大小，直接点普通主页上的时钟。

手机竖屏和平板横屏均直接截自实体设备。截图保留应用的原始分辨率，普通页面从系统状态栏下沿开始，全屏播放器展示完整屏幕。主页的网站和图标仅为截图示例，安装后由你自行添加。文章和无声短片由本地演示站点提供，阅读页面由内置扩展「纸间」生成。

## 第一次安装

适用于 **Android 10 及以上、ARM64** 设备。预览版的 APK 已包含自编 Chromium，不需要另装内核。首次使用建议先试常访问的网站，确认扩展、视频和下载符合预期后再决定是否设为默认浏览器。

公开版使用独立包名 `silverpoetry.rainium.browser`，可与开发版并装。不同包之间不会自动共享历史、Cookie 或登录状态。请先阅读[安装及数据说明](docs/installation.md)。

## 源码与构建

Rainium 按版本一起发布界面、浏览器功能和内核改动。上游 Chromium 固定到具体提交，仓库保留接入代码、构建参数和校验步骤。Gradle 验证界面和功能模块，GN 编译并打包完整浏览器。

[构建指南](docs/build.md) · [内核与界面](docs/architecture.md) · [签名和发布](docs/release-signing.md) · [问题排查](docs/troubleshooting.md) · [安全策略](SECURITY.md)

## 许可与致谢

Rainium 自写代码与文档以 [MITNC-1.0 · No Claude](LICENSE) 公开源码。该许可有特定主体排除条款。使用、修改及再分发请查看许可全文。

感谢 Chromium、AndroidX、Kotlin、MIUIX、Media3 和其他上游项目。第三方代码和素材沿用各自许可，详见[第三方声明](THIRD_PARTY_NOTICES.md)。Rainium 为独立项目，与上述项目及搜索服务提供方无隶属关系。
