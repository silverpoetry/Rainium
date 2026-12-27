# 纸间 · 阅读排版

一个无需构建的 Manifest V3 示例。打开支持的文章后，点击「菜单 → 扩展 → 纸间」，选择「舒展」或「大字」。选择「原文」可以移除排版样式。

1. 从 [Release](https://github.com/silverpoetry/Rainium/releases/tag/v0.1.0-preview.1) 下载 `Rainium-Paper.zip` 并解压，或使用仓库中的本目录。
2. 在普通标签中打开「菜单 → 扩展 → 扩展管理」，启用开发者模式，加载包含 `manifest.json` 的文件夹。
3. 刷新一篇[维基百科文章](https://zh.wikipedia.org/wiki/湖泊)或 [MDN 文档](https://developer.mozilla.org/zh-CN/docs/Web/HTML)，打开扩展面板切换样式。

[清单](manifest.json)限定维基百科文章、MDN 和回环地址下的本地测试页。扩展仅在本机保存一个排版选项，选择应用于所有匹配页面。它不读取浏览历史，不向网络发送数据。站点的 DOM 结构或样式变化可能影响效果。
