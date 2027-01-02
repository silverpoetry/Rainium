package silverpoetry.rainium.window

import top.yukonga.miuix.kmp.nav.core.NavKey
import silverpoetry.rainium.design.R as Icons

/** Settings search and both playback entry points use the same labels and preference keys. */
internal enum class SettingPage(val title: String, val summary: String, val icon: Int, val keywords: String) : NavKey {
    SEARCH("搜索与地址栏", "搜索引擎、搜索历史、输入建议", Icons.drawable.ic_search, "搜索联想 搜索建议 联网建议 关键词 网址 收藏 默认搜索引擎 主页搜索引擎 管理搜索引擎 本机建议"),
    WEB("常规与网页", "起始页、下载、网页显示", R.drawable.ic_page, "起始页 空白页 新建标签 指定网址 主页 恢复标签页 恢复提示 恢复上次 继续浏览 启动恢复 默认浏览器 UA 桌面版 电脑版 默认下载器 第三方下载器 系统下载 下载方式 下载位置 保存路径 每次下载前询问 保存前确认文件来源 下载后再次确认 保存安装包前再次确认 确认保存 文件类型 APK 下载通知 下载进度 下载完成 提醒 通知权限 密码 自动填充 暗色 黑夜 夜间模式 深色网页"),
    ACCESSIBILITY("无障碍", "网页缩放、系统字号与网站例外", R.drawable.ic_zoom_in,
        "网页显示 文字大小 字体大小 字体缩放 百分比 放大 缩小 默认比例 网站设置 单独缩放 页面缩放"),
    BARS("外观与操作", "界面风格、工具栏与菜单、标签页", R.drawable.ic_toolbar,
        "界面设置 地址栏位置 界面与材质 编辑工具栏 顶栏模式 编辑悬浮底栏 工具栏与菜单 编辑菜单 位置 自定义 前进 后退 刷新 常驻 风格 外观 主题 样式 Material MIUIX 小米 悬浮底栏 紧凑 平板模式 顶栏 手机 导航 卡片 标签页 扩展按钮 固定扩展 地址栏固定 滚动 收起 自动隐藏 长按"),
    DATA("隐私与数据", "网站权限、打开其他应用、数据清理与备份", R.drawable.ic_history,
        "无痕模式 保持无痕 默认无痕 退出保留无痕 无痕扩展 插件 收藏夹 主页图标 桌面图标 快捷方式 历史记录 最近关闭 清理 缓存 浏览记录 Cookie 登录状态 网站权限 权限设置 默认拒绝 使用时询问 默认行为 外部应用 打开App 跳转 链接 记住 授权 拦截 通知 摄像头 相机 麦克风 位置 定位 传感器 剪贴板 局域网 本地网络设备 本机服务 恢复默认设置 重置 网站存储 空间用量 导出 导入 恢复 书签 资料 备份 迁移"),
    UPDATES("检查更新", "Rainium 与已安装扩展", R.drawable.ic_refresh, "升级 自动检查更新 自动更新 扩展更新 新版本 GitHub"),
    LICENSES("开源许可", "Chromium、界面和媒体组件", R.drawable.ic_page,
        "关于 授权 第三方 声明 版权 credits license MIUIX AndroidX Media3"),
    EXTENSIONS("扩展管理", "已安装、权限与商店", R.drawable.ic_extensions, "插件 本地安装 CRX 已解压 扩展权限 纸间 翻译 Dark Reader 添加扩展"),
    GUIDE("设置向导", "主页、浏览与无痕", R.drawable.ic_settings, "首次设置 新手 引导 快速设置 壁纸 必应"),
    VIDEO("智能播放器", "网页视频工具、播放行为与长按倍率", R.drawable.ic_playback,
        "网页视频工具 编辑工具栏 长按倍率 播放速度 系统画中画 独立播放 Rainium 快进 倍速 快退 滑动 长按 锁屏 音频")
}

/** The index order also determines the initial pane on wide screens. */
internal val settingGroups = listOf(
    listOf(SettingPage.BARS, SettingPage.SEARCH, SettingPage.WEB, SettingPage.ACCESSIBILITY),
    listOf(SettingPage.VIDEO, SettingPage.EXTENSIONS, SettingPage.DATA),
    listOf(SettingPage.GUIDE, SettingPage.UPDATES, SettingPage.LICENSES),
)

internal data class ToggleEntry(val key: Option, val title: String, val description: String? = null)

internal val settingsByPage = mapOf(
    SettingPage.BARS to listOf(
        ToggleEntry(Option.MIUIX, "界面风格", "Material MIUIX"),
        ToggleEntry(Option.TAB_LIST, "标签页视图", "列表 卡片"),
        ToggleEntry(Option.TABS_FROM_BOTTOM, "从底部排列标签页", "单手操作 从下往上 底部起排 标签页顺序"),
        ToggleEntry(Option.DOCK_BLUR, "背景模糊", "底栏背景模糊 悬浮底栏 顶栏背景模糊 主页工具栏 搜索建议 毛玻璃 滑动地址栏切换标签页"),
        ToggleEntry(Option.LIQUID_BAR, "液态玻璃", "导航栏 搜索框 菜单 折射 高光 透明 通透 柔光 玻璃模糊程度 模糊强度 柔和 清晰"),
        ToggleEntry(Option.SWIPE_UP, "上滑快捷方式", "上滑手势 上划 地址栏 搜索 主页 菜单 多标签页 卡片"),
        ToggleEntry(Option.HOME_EDIT, "主页编辑按钮", "自定义主页 隐藏 铅笔"),
        ToggleEntry(Option.HOME_EDIT_LEFT, "编辑按钮位置", "左侧 右侧"),
        ToggleEntry(Option.WEB_TOP_UNDERLAY, "网页顶栏沉浸", "让网页背景和滚动内容延伸到状态栏和悬浮顶栏下方"),
        ToggleEntry(Option.COMPACT_TOP, "顶栏模式", "平板模式 顶部标签和地址栏"),
        ToggleEntry(Option.WIDE_BOTTOM, "顶栏模式", "平板模式 宽窗口改用底栏"),
    ),
    SettingPage.DATA to listOf(
        ToggleEntry(Option.KEEP_PRIVATE, "退出后保持无痕模式", "在无痕模式下退出后，下次启动仍默认进入无痕主页，不保留上次的无痕标签"),
        ToggleEntry(Option.PRIVATE_BOOKMARKS, "显示书签"),
        ToggleEntry(Option.PRIVATE_HISTORY, "显示历史记录"),
        ToggleEntry(Option.PRIVATE_SITES, "显示主页图标", "同步显示普通主页的网站和文件夹"),
    ),
    SettingPage.SEARCH to listOf(
        ToggleEntry(Option.SAVE_HISTORY, "保存浏览历史", "关闭后，已有记录仍会保留"),
        ToggleEntry(Option.SAVE_SEARCH_HISTORY, "保存搜索历史", "将搜索结果页加入浏览历史"),
        ToggleEntry(Option.SUGGEST_HISTORY, "历史记录"),
        ToggleEntry(Option.SUGGEST_BOOKMARKS, "书签"),
        ToggleEntry(Option.SUGGEST_TABS, "已打开的标签页"),
    ),
    SettingPage.ACCESSIBILITY to listOf(
        ToggleEntry(Option.SYSTEM_ZOOM, "跟随系统字号", "按系统字体大小缩放整个网页"),
    ),
    SettingPage.WEB to listOf(
        ToggleEntry(Option.RESTORE_TABS, "提示恢复上次的标签页", "启动浏览器时，在主页显示上次未关闭的普通标签页"),
        ToggleEntry(Option.DESKTOP, "默认使用电脑版", "新打开且未单独设置的网站默认请求电脑版网页"),
        ToggleEntry(Option.AUTO_DARK, "自动深色网页", "系统开启深色模式时，用 Chromium 将浅色网页转为深色。可为单个网站关闭"),
    ),
    SettingPage.VIDEO to listOf(
        ToggleEntry(Option.VIDEO_ASSIST, "显示网页视频工具", "播放视频时，可从浮动工具条切换到 Rainium 播放器"),
        ToggleEntry(Option.AUTO_PLAYER, "自动切换到 Rainium 播放器", "仅接管普通标签中正在播放的同源视频"),
        ToggleEntry(Option.AUTO_PIP, "切换应用时进入画中画", "播放中生效，需要系统允许画中画"),
        ToggleEntry(Option.BACKGROUND, "后台播放", "切换应用或锁屏后，Rainium 播放器继续播放。无痕标签始终暂停"),
        ToggleEntry(Option.SCREEN_ON, "播放时保持亮屏"),
        ToggleEntry(Option.AUTO_WIDE, "横向视频自动横屏", "下次打开播放器时生效"),
    )
)

internal val privateDisplayKeys = setOf(Option.PRIVATE_BOOKMARKS, Option.PRIVATE_HISTORY, Option.PRIVATE_SITES)
internal val videoEntryOptions = setOf(Option.VIDEO_ASSIST, Option.AUTO_PLAYER)
internal val playerGroups = linkedMapOf(
    "网页视频工具" to videoEntryOptions,
    "播放行为" to setOf(Option.AUTO_PIP, Option.BACKGROUND, Option.SCREEN_ON, Option.AUTO_WIDE),

)

private val separator = Regex("\\s+")

internal fun SettingPage.matches(query: String, tablet: Boolean? = null): Boolean {
    if (query.isBlank()) return true
    if (query.trim() == "无痕" || query.trim() == "无痕模式") return this == SettingPage.DATA
    val terms = query.trim().split(separator)
    // Both positions can be chosen on every window size. A hidden position
    // must remain searchable so the user can switch to it.
    val index = listOf(title, summary, keywords) + settingsByPage[this].orEmpty().flatMap {
        listOf(it.title, it.description.orEmpty())
    }
    return terms.all { word -> index.any { it.contains(word, ignoreCase = true) } }
}
