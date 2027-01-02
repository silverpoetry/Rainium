package silverpoetry.rainium.window

import androidx.compose.runtime.Composable

@Composable
internal fun PrivateSettings(actions: BrowserActions) {
    SettingsGroup("启动与退出") { SettingsSwitches(SettingPage.DATA, actions.options, keys = setOf(Option.KEEP_PRIVATE)) }
    SettingsGroup("在无痕模式下显示") { SettingsSwitches(SettingPage.DATA, actions.options, keys = privateDisplayKeys) }
    ExtensionNote("仅查看已有内容。打开网站时仍使用无痕标签，不保存浏览和搜索历史。")
    PrivateExtensionGroup(rememberExtensionManager(actions))
}
