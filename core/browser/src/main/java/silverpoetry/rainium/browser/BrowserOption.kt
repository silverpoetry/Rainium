package silverpoetry.rainium.browser

/** Complete, portable browser defaults. No identity, sessions, search text or per-site consent. */
enum class BrowserOption(val key: String, val initial: Boolean = true) {
    MIUIX("appearance_miuix"),
    DOCK_BLUR("dock_blur"),
    LIQUID_BAR("liquid_navigation", false),
    STRONG_GLASS_BLUR("strong_glass_blur", false),
    SWIPE_UP("toolbar_swipe_up"),
    HOME_EDIT("home_edit_button"),
    HOME_EDIT_LEFT("home_edit_left", false),
    COMPACT_TOP("top_bar_in_compact_windows", false),
    WIDE_BOTTOM("bottom_bar_in_wide_windows", false),
    TAB_LIST("tab_overview_list", false),
    TABS_FROM_BOTTOM("tab_overview_from_bottom", false),
    PRIVATE_BOOKMARKS("private_show_bookmarks"),
    PRIVATE_HISTORY("private_show_history"),
    PRIVATE_SITES("private_show_sites"),
    SAVE_HISTORY("save_browser_history"),
    SAVE_SEARCH_HISTORY("save_search_history"),
    SUGGEST_HISTORY("suggest_history"),
    SUGGEST_BOOKMARKS("suggest_bookmarks"),
    SUGGEST_TABS("suggest_open_tabs"),
    DESKTOP("new_tab_desktop", false),
    // Preserve the serialized key for existing profile backups. Chromium
    // provides no matching per-window control in this build.
    WEB_VIBRATION("web_vibration", false),
    AUTO_DARK("auto_dark_web"),
    WEB_TOP_UNDERLAY("web_top_underlay", false),
    VIDEO_ASSIST("video_assist"),
    VIDEO_EXPAND("video_tools_expanded"),
    AUTO_PLAYER("video_player_automatic", false),
    AUTO_PIP("video_pip_automatic", false),
    BACKGROUND("background_audio"),
    DETAILS("media_details"),
    ARTWORK("media_artwork"),
    SCREEN_ON("keep_screen_on"),
    AUTO_WIDE("landscape_video", false),
    VOLUME("swipe_volume"),
    BRIGHTNESS("swipe_brightness"),
    SCRUB("swipe_seek"),
    BOOST("hold_speed");

    /** Adding an option requires choosing what the user can reset it with. */
    val resetGroup: ResetGroup get() = when (this) {
        MIUIX, DOCK_BLUR, LIQUID_BAR, STRONG_GLASS_BLUR, SWIPE_UP, HOME_EDIT, HOME_EDIT_LEFT, COMPACT_TOP, WIDE_BOTTOM, TAB_LIST,
        TABS_FROM_BOTTOM -> ResetGroup.APPEARANCE
        PRIVATE_BOOKMARKS, PRIVATE_HISTORY, PRIVATE_SITES,
        SAVE_HISTORY, SAVE_SEARCH_HISTORY, SUGGEST_HISTORY, SUGGEST_BOOKMARKS, SUGGEST_TABS,
        DESKTOP, WEB_VIBRATION, AUTO_DARK, WEB_TOP_UNDERLAY -> ResetGroup.WEB
        VIDEO_ASSIST, VIDEO_EXPAND, AUTO_PLAYER, AUTO_PIP, BACKGROUND, DETAILS, ARTWORK,
        SCREEN_ON, AUTO_WIDE, VOLUME, BRIGHTNESS, SCRUB, BOOST -> ResetGroup.VIDEO
    }

    companion object {
        /** One immutable read for the window, backup and rollback. A missing option gets
         * its default. An incompatible stored value must never enable a capability. */
        fun snapshot(values: Map<String, *>, includeDefaults: Boolean = true): Map<BrowserOption, Boolean> =
            buildMap {
                for (option in BrowserOption.entries) {
                    if (option.key in values) put(option, values[option.key] as? Boolean ?: false)
                    else if (includeDefaults) put(option, option.initial)
                }
            }
    }
}
