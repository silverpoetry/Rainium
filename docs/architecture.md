# 从界面到内核

[构建指南](build.md) · [发布校验](release-signing.md) · [第三方声明](../THIRD_PARTY_NOTICES.md)

一个 Git 标签同时确定 Rainium 的 Kotlin 界面、浏览器契约、Chromium 接入代码和上游修订。一个 Android 安装包包含它们的运行产物。升级内核时，应一同复核窗口、扩展、视口和资源接口。

```mermaid
flowchart TD
    UI["Compose · MIUIX 界面"] --> API["浏览器契约"]
    UI --> Features["搜索 · 下载 · 播放器 · 文档"]
    API --> Adapter["SourceViewport"]
    Adapter --> Host["ChromiumHost"]
    Activity["RainiumActivity"] --> Host
    Host --> Tabs["Chromium 标签模型与 WebContents"]
    Host --> Services["扩展 · 下载 · 网站权限"]
    Tabs --> Blink["Blink · 合成器"]
```

## 模块和入口

| 路径 | 职责 |
|---|---|
| [app](../app) 与 [shell](../shell) | 主界面、地址栏、标签预览、菜单、设置和弹层 |
| [core/browser](../core/browser) | 标签、导航、页面请求和用户操作的契约 |
| [feature](../feature) 与 [data/local](../data/local) | 搜索、下载、视频、文件查看和本地存储 |
| [engine/chromium](../engine/chromium) | Kotlin 视口和会话适配，管理页面切换、媒体及颜色状态 |
| [tools/chromium_source](../tools/chromium_source) | Android 窗口、Java 接入、上游补丁、依赖装配及 GN 构建 |
| [tools/chromium_lab](../tools/chromium_lab) | 固定修订、上游对照与隔离验证工具 |

### 窗口和网页

[RainiumActivity](../tools/chromium_source/RainiumActivity.java) 管理系统栏、启动和窗口生命周期。[ChromiumHost](../tools/chromium_source/ChromiumHost.java) 将当前标签关联到 [SourceViewport](../engine/chromium/src/main/java/silverpoetry/rainium/chromium/SourceViewport.kt)。网页由 Chromium WebContents 渲染，悬浮栏由界面层绘制。切换标签时需要撤销旧页面的回调和弹层。

### 扩展和媒体

[扩展接入](../tools/chromium_source/SourceExtensions.java) 使用 Chromium 扩展任务、工具栏和弹窗。窗口注册由任务生命周期管理，扩展权限由 Chromium 决定。可用[纸间示例](../examples/paper)复核内容脚本、弹窗及本地设置。

[网页视频](../engine/chromium/src/main/java/silverpoetry/rainium/chromium/SourceMedia.kt) 在隔离环境中识别视频，仅在满足条件时交给[独立播放器](../feature/player)。不能直接交接的媒体有不同限制，见[使用指南](features.md#智能播放器)。

## 为什么只维护一份产品仓库

[构建助手](../tools/chromium_source/build_browser.py) 固定上游 Chromium 和 depot_tools 的提交及 DEPS 摘要。[接入脚本](../tools/chromium_source/apply_source.py) 核对原文件，生成差异并接入 GN。仓库只保存 Rainium 的实现和接入改动，上游完整历史从原项目获取。此设计让每个标签都能定位对应的内核输入，也避免用户把不同版本的内核和外壳混装。
