package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test

class SettingEntriesTest {
    @Test fun navigationAndDownloaderSettingsAreSearchableInBothLayouts() {
        for (tablet in listOf(false, true)) {
            for (term in listOf("上滑快捷方式", "液态玻璃", "折射", "主页编辑按钮")) {
                assertTrue(term, SettingPage.BARS.matches(term, tablet))
            }
            assertTrue(SettingPage.WEB.matches("第三方下载器", tablet))
            assertTrue(SettingPage.WEB.matches("默认下载器", tablet))
        }
    }
    @Test fun everyPreferenceHasExactlyOneDestination() {
        val entries = settingsByPage.values.flatten()
        val exposed = Option.entries.toSet() - Option.WEB_VIBRATION
        assertEquals(exposed.size, entries.size)
        assertEquals(exposed, entries.map { it.key }.toSet())
        assertEquals(Option.entries.size, Option.entries.distinctBy { it.key }.size)
        assertTrue(SettingPage.entries.all { it.matches("") })
    }

    @Test fun webTopCanBeFoundOnPhonesAndTablets() {
        for (tablet in listOf(false, true)) {
            for (query in listOf("网页顶栏沉浸", "状态栏 沉浸")) {
                assertEquals(listOf(SettingPage.WEB), SettingPage.entries.filter { it.matches(query, tablet) })
            }
        }
    }

    @Test fun searchUsesLabelsSynonymsAndMultipleWords() {
        fun search(text: String) = SettingPage.entries.filter { it.matches(text) }
        assertEquals(listOf(SettingPage.LICENSES), search("第三方 许可"))
        assertEquals(listOf(SettingPage.WEB), search(" ua  电脑 "))
        assertEquals(listOf(SettingPage.WEB), search("夜间 深色"))
        assertEquals(listOf(SettingPage.BARS), search(" 平板   自动隐藏"))
        assertEquals(listOf(SettingPage.GESTURES), search("音量"))
        assertEquals(listOf(SettingPage.MEDIA), search("锁屏 封面"))
        assertEquals(listOf(SettingPage.VIDEO), search("后台播放"))
        assertEquals(listOf(SettingPage.VIDEO), search("智能播放器"))
        assertEquals(listOf(SettingPage.VIDEO), search("Rainium 播放器"))
        assertEquals(listOf(SettingPage.VIDEO), search("网页视频工具"))
        assertTrue(search("不存在的选项").isEmpty())
    }
}
