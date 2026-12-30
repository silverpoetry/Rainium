package silverpoetry.rainium.window

import androidx.compose.runtime.Composable

@Composable
internal fun PrivateSettings(actions: BrowserActions) {
    SettingsGroup("在无痕模式下显示") { SettingsSwitches(SettingPage.DATA, actions.options) }
    ExtensionNote("仅查看已有内容。打开网站时仍使用无痕标签，不保存浏览和搜索历史。")
    PrivateExtensionGroup(rememberExtensionManager(actions))
}
