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
    KEEP_PRIVATE("keep_private_mode"),
    RESTORE_TABS("restore_tabs_prompt"),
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
    WEB_TOP_UNDERLAY("web_top_underlay"),
    SYSTEM_ZOOM("page_zoom_system", false),
    VIDEO_ASSIST("video_assist"),
    AUTO_PLAYER("video_player_automatic", false),
    AUTO_PIP("video_pip_automatic", false),
    BACKGROUND("background_audio"),
    // Read legacy privacy opt-outs so updating never exposes previously hidden metadata.
    DETAILS("media_details"),
    ARTWORK("media_artwork"),
    SCREEN_ON("keep_screen_on"),
    AUTO_WIDE("landscape_video", false);

    /** Adding an option requires choosing what the user can reset it with. */
    val resetGroup: ResetGroup get() = when (this) {
        MIUIX, DOCK_BLUR, LIQUID_BAR, STRONG_GLASS_BLUR, SWIPE_UP, HOME_EDIT, HOME_EDIT_LEFT, COMPACT_TOP, WIDE_BOTTOM, TAB_LIST,
        TABS_FROM_BOTTOM, WEB_TOP_UNDERLAY -> ResetGroup.APPEARANCE
        PRIVATE_BOOKMARKS, PRIVATE_HISTORY, PRIVATE_SITES, KEEP_PRIVATE, RESTORE_TABS,
        SAVE_HISTORY, SAVE_SEARCH_HISTORY, SUGGEST_HISTORY, SUGGEST_BOOKMARKS, SUGGEST_TABS,
        DESKTOP, WEB_VIBRATION, AUTO_DARK, SYSTEM_ZOOM -> ResetGroup.WEB
        VIDEO_ASSIST, AUTO_PLAYER, AUTO_PIP, BACKGROUND, DETAILS, ARTWORK,
        SCREEN_ON, AUTO_WIDE -> ResetGroup.VIDEO
    }

    companion object {
        /** Transient local flag recording only that the window exited while in private mode. */
        const val ACTIVE_PRIVATE_KEY = "active_private_mode"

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
