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

窗口背景和页面转场覆盖全屏。状态栏、刘海和手势区的边距在需要避让的控件或列表内处理。网页顶栏沉浸默认关闭。开启时，[BrowserScreen](../shell/src/main/java/silverpoetry/rainium/window/BrowserScreen.kt) 将遮挡高度交给内核，Blink 保持首行与吸顶控件的安全位置，并把主文档的绘制范围扩展到顶边。[PageTouchPane](../tools/chromium_source/PageTouchPane.java) 在手势开始时记下文档原点，连续触摸使用同一坐标系。菜单与工具栏各自判断是否需要网页背景。

### 扩展和媒体

[扩展接入](../tools/chromium_source/SourceExtensions.java) 使用 Chromium 扩展任务、工具栏和弹窗。窗口注册由任务生命周期管理，扩展权限由 Chromium 决定。[纸间](../examples/paper)的阅读视图和排版设置完全在扩展侧实现。扩展按需加载本地 Readability 与提取脚本。优先采用明确标注的正文区，再对结构复杂的文章做候选区评分。输出只重建允许的文本和结构元素，图片在用户点按后加载。

[网页视频](../engine/chromium/src/main/java/silverpoetry/rainium/chromium/SourceMedia.kt) 在隔离环境中识别视频，仅在满足条件时交给[独立播放器](../feature/player)。不能直接交接的媒体有不同限制，见[使用指南](features.md#智能播放器)。

[主页](../shell/src/main/java/silverpoetry/rainium/window/LocalHome.kt)在独立绘图层记录[路径与渐变](../shell/src/main/java/silverpoetry/rainium/window/RainArtwork.kt)。两种窗口使用独立构图，横竖屏共用等比坐标系。编辑器的模糊背景使用同一绘图入口。

网页解码的播放器在主框架的隔离环境确认选中元素，由单独的合成器显示视频表面。播放期间冻结网页视口，退出后再恢复系统栏占位。网页控制权、原始播放器的 DOM 层级、全屏状态和样式保持不变。

### 网页浮层和悬浮工具栏

网页的布局边界停在悬浮底栏上方。普通页面允许滚动内容绘制到工具栏背后。打开全屏对话框时，标签页的 CloseWatcher 通知触发边缘更新，Blink 在布局就绪后识别顶层对话框的边界和底色。命中覆盖全屏的普通固定层时，也会检查它自己的背景。浏览器把底色延伸到工具栏下方，展开或收起工具栏时保持同一视口高度。这个判断不依赖站点或扩展 ID。

悬浮按钮、地址栏和标签栏使用同一套控件阴影。渐隐时，图层按阴影半径和偏移量向外留出绘制空间。触控范围、网页视口和模糊取样范围不随阴影扩大。平板只裁切退出的固定工具栏，让悬浮控件的阴影延伸到网页边缘。

在隔离显示中打开本地测试页 `/lab/toolbar`，上滑约 35 dp 后保持，分别截取手机、平板单标签和平板多标签的画面。用[阴影检查脚本](../tools/chromium_lab/verify_toolbar_shadow.py)沿圆角控件外沿检测阴影丢失和突变。展开状态与反向拖动至同一位置也要检查。

### 网页请求和对话框

普通网页导航留在标签内。应用链接由 [PageNavigation](../tools/chromium_source/PageNavigation.java) 核对用户操作和来源，再交给 [AppLinkRouter](../app/src/main/java/silverpoetry/rainium/AppLinkRouter.kt) 选择应用。网页表单和设备选择共用当前标签的对话框。各类入口及测试方法见[网页交互检查表](native-ui.md)。

## 内置扩展

[打包脚本](../tools/chromium_source/package_ui.py)中的 `BUILTINS` 列出每个已审查的目录、固定 ID 和文件清单。添加扩展时提供独立的 MV3 清单、公钥和操作入口。版本更新要提高 `version` 并保持原公钥。构建检查 ID、权限与文件清单，生成内置文件和来源标识。公钥只用于稳定 ID，文件随 Rainium 安装包一同签名。

普通用户配置的扩展系统就绪后，[内置安装器](../tools/chromium_source/builtins.cc.in)在后台准备文件，交给 Chromium 注册。它没有来自网页的路径、网址或安装包参数。只更新身份匹配的旧版默认扩展，不接管用户加载的同名副本。已经移除的项目不会随启动补装。扩展管理页根据安装位置、默认安装标记、ID、公钥和版本识别本次随包提供的版本。商店安装由内核继续校验，Rainium 在普通安装确认阶段显示所请求的权限。本地已解压的扩展仍从开发者工具加载。

菜单从 Chromium 的可用操作列表生成，用户隐藏过的 ID 和自定义位置单独保存。新增同类能力不必在窗口里再写一套入口、设置和弹层。

## 为什么只维护一份产品仓库

[构建助手](../tools/chromium_source/build_browser.py) 固定上游 Chromium 和 depot_tools 的提交及 DEPS 摘要。[接入脚本](../tools/chromium_source/apply_source.py) 核对原文件，生成差异并接入 GN。仓库只保存 Rainium 的实现和接入改动，上游完整历史从原项目获取。此设计让每个标签都能定位对应的内核输入，也避免用户把不同版本的内核和外壳混装。
