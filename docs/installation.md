# 安装 Rainium

[返回首页](../README.md) · [使用指南](features.md) · [常见问题](troubleshooting.md)

适用于 **Android 10（API 29）及以上的 ARM64** 手机和平板。下载一个 APK 即可使用内置 Chromium。仅支持 32 位应用的设备、x86 模拟器暂时无法安装。

## 安装和更新

1. 通过[首页下载入口](https://github.com/silverpoetry/Rainium#download)获取当前安装包。要安装指定版本，可以打开 [GitHub Releases](https://github.com/silverpoetry/Rainium/releases)。从预览版升级到 1.0.0 时，使用原签名的正式包覆盖安装即可。
2. 应用内可在「设置 → 检查更新 → 立即检查」查找新版本。发布页上带版本标签的 APK 是该版的首发包。如果同页还提供 `Rainium-current-arm64-v8a.apk`，它包含该版后续的小修。验证来源时，同时下载同名的 `.sha256` 文件，按[签名指南](release-signing.md)核对文件与签名。
3. 在设备上打开 APK，按 Android 界面完成安装。系统提示时，只给你信任且正在使用的安装来源授权。
4. 保留当前浏览器。确认网页、扩展和下载符合预期后，可在「设置 → 常规与网页」中选择默认浏览器。

公开版包名为 `silverpoetry.rainium.browser`。升级前请核对签名和版本号。GitHub 的 Source code 压缩包是项目源码。Gradle 生成的 `.foundation` 应用只用于界面验证，不包含网页内核。

## 从其他版本迁移

开发版和公开版有独立的数据目录，可以同时安装。先在原应用导出所需项目，再在公开版的「设置 → 隐私与数据」中选择导入。核对书签、历史和偏好后再考虑是否移除原应用。

备份不会迁移 Cookie 和网站登录状态，部分站点需要重新登录。备份可能含私人网址，请妥善保管。详见[备份和恢复](privacy.md#备份和恢复)。
