package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test

class SettingEntriesTest {
    @Test fun horizontalRefractionIsReversibleAndBounded() {
        assertEquals(0f, lensTravel(0f), 0f)
        assertEquals(0f, lensVelocity(1f, 1800f), 0f)
        assertEquals(-8f, lensVelocity(.3f, -1800f), 0f)
        assertEquals(3f, lensVelocity(.5f, 260f), .001f)
        for (i in 1..220) {
            assertEquals(-lensTravel(i.toFloat()), lensTravel(-i.toFloat()), 0.0001f)
            assertTrue(lensTravel(i.toFloat()) > lensTravel(i - 1f))
            assertTrue(lensTravel(i.toFloat()) < 1f)
        }
    }

    @Test fun navigationAndDownloaderSettingsAreSearchableInBothLayouts() {
        for (tablet in listOf(false, true)) {
            for (term in listOf("上滑快捷方式", "液态玻璃", "折射", "柔光", "玻璃模糊程度", "通透", "主页编辑按钮", "从底部排列标签页", "单手操作")) {
                assertTrue(term, SettingPage.BARS.matches(term, tablet))
            }
            for (query in listOf("保存前确认文件来源", "下载后再次确认", "确认保存", "保存安装包前再次确认", "文件类型")) {
                assertTrue(SettingPage.WEB.matches(query, tablet))
            }
            assertTrue(SettingPage.WEB.matches("第三方下载器", tablet))
            assertTrue(SettingPage.WEB.matches("默认下载器", tablet))
        }
    }
    @Test fun indexAndPlayerSectionsHaveOneOwner() {
        assertEquals(SettingPage.entries.toSet(), settingGroups.flatten().toSet())
        assertEquals(SettingPage.entries.size, settingGroups.flatten().size)
        assertEquals(settingsByPage.getValue(SettingPage.VIDEO).map { it.key }, playerGroups.values.flatten())
        for (text in listOf("保存搜索历史", "搜索引擎", "输入建议")) {
            assertEquals(listOf(SettingPage.SEARCH), settingGroups.flatten().filter { it.matches(text) })
        }
    }

    @Test fun privateControlsAreSearchableAndThePlayerUsesOneDestination() {
        for (text in listOf("无痕", "无痕扩展", "桌面图标", "收藏夹", "保持无痕", "默认无痕"))
            assertEquals(listOf(SettingPage.DATA), settingGroups.flatten().filter { it.matches(text) })
        for (text in listOf("恢复上次的标签页", "恢复提示"))
            assertEquals(listOf(SettingPage.WEB), settingGroups.flatten().filter { it.matches(text) })
        assertEquals("example.com", "[*.]example.com".displaySite())
        assertEquals("https://example.com", "https://example.com:443".displaySite())
        assertEquals(1, settingGroups.flatten().count { it == SettingPage.ACCESSIBILITY })
        assertTrue(SettingPage.GUIDE.matches("必应"))
        assertTrue(SettingPage.EXTENSIONS.matches("扩展权限"))
        assertEquals(1, settingGroups.flatten().count { it == SettingPage.VIDEO })
    }

    @Test fun scaleControlsHaveOneOwnerAndRespectSystemSize() {
        for (term in listOf("网页缩放", "系统字号", "缩小", "百分比", "字体大小")) {
            assertEquals(listOf(SettingPage.ACCESSIBILITY), settingGroups.flatten().filter { it.matches(term) })
        }
        val reading = silverpoetry.rainium.browser.PageReading
        assertEquals(85, reading.systemZoom(.85f))
        assertEquals(115, reading.systemZoom(1.15f))
        assertEquals(100, reading.systemZoom(Float.NaN))
        assertEquals(220, reading.systemZoom(3f))
    }

    @Test fun everyPreferenceHasExactlyOneDestination() {
        val entries = settingsByPage.values.flatten()
        val exposed = Option.entries.toSet() - setOf(Option.WEB_VIBRATION, Option.DETAILS, Option.ARTWORK,
            Option.STRONG_GLASS_BLUR) // Legacy boolean, now read only for migration.
        assertEquals(exposed.size, entries.size)
        assertEquals(exposed, entries.map { it.key }.toSet())
        assertEquals(Option.entries.size, Option.entries.distinctBy { it.key }.size)
        assertTrue(SettingPage.entries.all { it.matches("") })
    }

    @Test fun webTopCanBeFoundOnPhonesAndTablets() {
        for (tablet in listOf(false, true)) {
            for (query in listOf("网页顶栏沉浸", "状态栏 沉浸")) {
                assertEquals(listOf(SettingPage.BARS), SettingPage.entries.filter { it.matches(query, tablet) })
            }
        }
    }

    @Test fun searchUsesLabelsSynonymsAndMultipleWords() {
        fun search(text: String) = SettingPage.entries.filter { it.matches(text) }
        assertEquals(listOf(SettingPage.LICENSES), search("第三方 许可"))
        assertEquals(listOf(SettingPage.WEB), search(" ua  电脑 "))
        assertEquals(listOf(SettingPage.WEB), search("夜间 深色"))
        assertEquals(listOf(SettingPage.BARS), search(" 平板   自动隐藏"))
        assertTrue(search("右侧滑动调系统音量").isEmpty())
        assertTrue(search("锁屏 封面").isEmpty())
        assertEquals(listOf(SettingPage.VIDEO), search("长按倍率"))
        assertEquals(listOf(SettingPage.VIDEO), search("后台播放"))
        assertEquals(listOf(SettingPage.VIDEO), search("智能播放器"))
        assertEquals(listOf(SettingPage.VIDEO), search("Rainium 播放器"))
        assertEquals(listOf(SettingPage.VIDEO), search("网页视频工具"))
        assertTrue(search("不存在的选项").isEmpty())
    }
}
