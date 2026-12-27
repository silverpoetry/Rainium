package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class TabMatchesTest {
    private val current = TabInfo(TabId(), BrowsingMode.REGULAR)
    private val privateTab = TabInfo(TabId(), BrowsingMode.PRIVATE)
    private val first = TabInfo(TabId(), BrowsingMode.REGULAR)
    private val second = TabInfo(TabId(), BrowsingMode.REGULAR)
    private val window = WindowState(
        tabs = listOf(current, privateTab, first, second), selected = current,
        titles = mapOf(first.id to "Example 主页", privateTab.id to "Example 私密", current.id to "Example"),
        origins = mapOf(second.id to IconOrigin.from("https://example.org"), privateTab.id to IconOrigin.from("https://example.com")),
    )

    @Test fun sameHostAndTitleOnDifferentPortsStayDistinct() {
        val ports = window.copy(origins = mapOf(first.id to IconOrigin.from("https://box.example:8443/path"),
            second.id to IconOrigin.from("https://box.example:9443/other")))
        val url = "https://box.example:8443/path"
        val same = { id: TabId, candidate: String -> id == first.id && candidate == url }
        assertFalse(ports.matchesOpenPage(listOf(first), "https://box.example:9443/path", same))
        assertFalse(ports.matchesOpenPage(listOf(first), "$url/second", same))
        assertFalse(ports.matchesOpenPage(listOf(first), "$url?next=1", same))
        assertTrue(ports.matchesOpenPage(listOf(first), url, same))
        assertFalse(ports.copy(selected = privateTab).matchesOpenPage(listOf(first), url, same))
        assertEquals(listOf(second), ports.matchingTabs("box.example:9443"))
        assertTrue(ports.matchingTabs("path").isEmpty())
    }

    @Test fun neverCrossGroupBoundary() {
        assertTrue(window.matchingTabs("私密").isEmpty())
        assertTrue(window.copy(selected = privateTab).matchingTabs("example").isEmpty())
        assertTrue(window.copy(selected = null).matchingTabs("example").isEmpty())
    }

    @Test fun hostPriorityAndHomeResume() {
        assertEquals(listOf(second, first), window.matchingTabs("EXAMPLE"))
        assertEquals(listOf(first), window.matchingTabs("主页"))
        assertEquals(listOf(second), window.matchingTabs("https://example.org/"))
        assertTrue(window.copy(home = true).matchingTabs("Example").contains(current))
        assertTrue(window.matchingTabs(" ").isEmpty())
    }
}
