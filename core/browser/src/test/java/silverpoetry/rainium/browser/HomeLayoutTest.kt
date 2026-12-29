package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.HomeBlock.*

class HomeLayoutTest {
    @Test fun solidWallpapersAreOpaqueFileFreeAndIndependent() {
        val style = HomeStyle().withWallpaper(false, WallpaperStyle(solid = 0xFFFFFF))
            .withWallpaper(true, WallpaperStyle(solid = 0))
        assertEquals(0xFFFFFF, style.wallpaper(false).solid)
        assertEquals(0, style.wallpaper(true).solid)
        assertTrue(style.wallpaperKeys.isEmpty())
        val adaptive = style.withWallpaper(false, WallpaperStyle(solid = 0xFFFFFF, darkSolid = 0x141C2A))
        assertEquals(0xFFFFFF, adaptive.regular.forAppearance(false).solid)
        assertEquals(0x141C2A, adaptive.regular.forAppearance(true).solid)
        assertEquals(0, adaptive.incognito.forAppearance(true).solid)
        assertEquals(0xFFFFFF, adaptive.regular.solid)
        assertThrows(IllegalArgumentException::class.java) { WallpaperStyle(darkSolid = 0) }
        assertThrows(IllegalArgumentException::class.java) { WallpaperStyle(solid = -1) }
        assertThrows(IllegalArgumentException::class.java) { WallpaperStyle(solid = 0x1000000) }
        assertThrows(IllegalArgumentException::class.java) { WallpaperStyle(picture = "a".repeat(32), solid = 1) }
    }

    @Test fun resetHomeGroupsIndependently() {
        val layout = HomeLayout(
            style = HomeStyle(regular = WallpaperStyle(picture = "a".repeat(32)),
                incognito = WallpaperStyle(artwork = WallpaperSet.MOUNTAINS),
                face = ClockFace.MONO, clockSize = 83, spacing = 12),
            hidden = setOf(HomeBlock.SITES),
        )
        val defaults = HomeStyle()
        val clock = layout.resetHomeGroup(ResetGroup.CLOCK)
        assertEquals(layout.copy(style = layout.style.copy(face = defaults.face, clockSize = defaults.clockSize)), clock)
        val wallpaper = layout.resetHomeGroup(ResetGroup.WALLPAPER)
        assertEquals(layout.copy(style = layout.style.copy(regular = defaults.regular, incognito = defaults.incognito)), wallpaper)
        val widgets = layout.resetHomeGroup(ResetGroup.HOME)
        assertEquals(HomeLayout(style = layout.style.copy(spacing = defaults.spacing)), widgets)
        assertEquals(HomeLayout(), clock.resetHomeGroup(ResetGroup.WALLPAPER).resetHomeGroup(ResetGroup.HOME))
    }

    @Test fun wallpaperKeyIsNeverAnArbitraryPath() {
        assertThrows(IllegalArgumentException::class.java) { WallpaperStyle(picture = "../history") }
        assertThrows(IllegalArgumentException::class.java) { WallpaperStyle(horizontal = 101) }
        assertThrows(IllegalArgumentException::class.java) { WallpaperStyle(shade = -1) }
        val styled = HomeLayout(style = HomeStyle(regular = WallpaperStyle(picture = "f".repeat(32)), face = ClockFace.MONO))
        assertEquals(styled.style, styled.moveBlock(0, 1).toggle(SEARCH).style)
    }

    private val first = HomeSite("文档", "https://example.org/a")
    private val second = HomeSite("天气", "https://example.org/b")
    private val initial = HomeLayout(sites = listOf(first, second))

    @Test fun reorderAndHideAreIndependentAndReversible() {
        val edited = initial.moveBlock(2, -1).toggle(SEARCH).moveSite(0, 1)
        assertEquals(listOf(CLOCK, SITES), edited.visible(false))
        assertEquals(listOf(CLOCK), edited.visible(true))
        assertEquals(listOf(second, first), edited.sites)
        assertEquals(initial, edited.moveSite(1, -1).toggle(SEARCH).moveBlock(1, 1))
        assertEquals(listOf(CLOCK, SEARCH), HomeLayout().visible(false))
    }

    @Test fun safeShortcutsOnly() {
        assertEquals(HomeSite("example.org", "https://example.org/a"), HomeSite.parse("", " example.org/a "))
        val local = "http://nas:8080/photos?year=2026#today"
        assertEquals(HomeSite("图库", local), HomeSite.parse("图库", local))
        listOf("", "http://user:pass@nas", "https://user:pass@example.org", "file:///test",
            "javascript:alert(1)", "https://example.org:0", "data:text/html,test").forEach {
            assertNull(HomeSite.parse("test", it))
        }
        assertNull(HomeSite.parse("a\nb", first.url))
    }

    @Test fun duplicatesAndFullGridCannotOverwriteOtherEntries() {
        assertNull(initial.putSite(null, first))
        assertNull(initial.putSite(1, first))
        val full = HomeLayout(sites = List(HomeLayout.MAX_SITES) { HomeSite("site", "https://example.org/$it") })
        assertNull(full.putSite(null, first))
        assertEquals(first, full.putSite(1, first)!!.sites[1])
        assertEquals(1, initial.removeSite(1).sites.size)
    }

    @Test fun folderMovesKeepMembersAndExistingNames() {
        val work = first.copy(folder = "工作")
        val third = HomeSite("邮件", "https://example.org/c", "工作")
        val current = HomeLayout(sites = listOf(work, second, third))
        assertEquals(listOf(listOf(work, third), listOf(second)), current.tiles())
        assertEquals(listOf(second, work, third), current.moveTile(0, 1).sites)
        assertEquals(current, current.pin(first.copy(name = "新标题")))
        assertEquals(current, current.toggle(SITES).pin(first))
        assertEquals(listOf(second, third), current.removeSite(0).sites)
    }

    @Test fun folderReorderChangesMemberOrderWithoutMovingTheGroup() {
        val work = listOf(first.copy(folder = "工作"), second.copy(folder = "工作"),
            HomeSite("邮箱", "https://mail.example.org/", "工作"))
        val other = HomeSite("文档", "https://projects.example.org/", "个人")
        val item = HomeSite("本地", "http://127.0.0.1:5000/")
        val start = HomeLayout(sites = listOf(work[0], other, work[1], item, work[2]))
        val edited = start.moveInFolder("工作", 0, 2)
        assertEquals(listOf(work[1], other, work[2], item, work[0]), edited.sites)
        assertEquals(listOf(listOf(work[1], work[2], work[0]), listOf(other), listOf(item)), edited.tiles())
        assertEquals(start, edited.moveInFolder("工作", 2, 0))
        assertEquals(listOf(other, item, work[1], work[2], work[0]), edited.moveTile(0, 2).sites)
        assertSame(start, start.moveInFolder("工作", -1, 1))
        assertSame(start, start.moveInFolder("工作", 1, 3))
        assertSame(start, start.moveInFolder("", 0, 1))
        assertSame(start, start.moveInFolder("已删除", 0, 1))
    }

    @Test fun pinPreservesUrlAndCleansTitle() {
        val url = "https://example.org/Case?token=a#section"
        assertEquals(HomeSite("example.org", url), HomeSite.shortcut("\n", url))
        assertEquals("a".repeat(39), HomeSite.shortcut("a".repeat(39) + "🌦", url)?.name)
        assertNull(HomeSite.shortcut("bad", "file:///private"))
        assertNull(HomeSite.shortcut("bad", "example.org"))
        assertThrows(IllegalArgumentException::class.java) { first.copy(folder = "a\nb") }
    }

    @Test fun invalidOrderCannotHideEditor() {
        assertThrows(IllegalArgumentException::class.java) { HomeLayout(order = listOf(CLOCK, CLOCK, SEARCH)) }
        val empty = HomeLayout(hidden = HomeBlock.entries.toSet())
        assertTrue(empty.visible(false).isEmpty())
        assertEquals(listOf(SITES), empty.putSite(null, first)!!.visible(false))
    }
}
