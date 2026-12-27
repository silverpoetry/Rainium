package silverpoetry.rainium.browser

/** The browser window determines its layout once. A settings pane, popup,
 * keyboard or editor may be much narrower and must inherit that decision. */
data class WindowLayout private constructor(
    val expanded: Boolean, val kind: ToolbarKind, val floating: Boolean, val floatingTop: Boolean,
) {
    val tablet get() = kind == ToolbarKind.TABLET
    val switch get() = if (expanded) BrowserOption.WIDE_BOTTOM else BrowserOption.COMPACT_TOP
    fun overrideForTablet(enabled: Boolean) = if (expanded) !enabled else enabled

    companion object {
        fun resolve(widthDp: Float, heightDp: Float, enabled: (BrowserOption) -> Boolean): WindowLayout {
            val expanded = widthDp >= 640f && heightDp >= 480f
            val top = if (expanded) !enabled(BrowserOption.WIDE_BOTTOM) else enabled(BrowserOption.COMPACT_TOP)
            return WindowLayout(expanded, if (top) ToolbarKind.TABLET else ToolbarKind.PHONE,
                !top && enabled(BrowserOption.MIUIX), top && enabled(BrowserOption.MIUIX))
        }
    }
}
