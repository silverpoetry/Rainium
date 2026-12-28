package silverpoetry.rainium.browser

/** Data-bearing items (accounts, sessions, custom search definitions, bookmarks,
 * history, extensions, files and site shortcuts) are never a reset group. */
enum class ResetGroup(val updates: BackupSection?) {
    APPEARANCE(BackupSection.OPTIONS), WEB(BackupSection.OPTIONS), VIDEO(BackupSection.OPTIONS),
    PHONE(BackupSection.TOOLBARS), TABLET(BackupSection.TOOLBARS),
    HOME(BackupSection.HOME), CLOCK(BackupSection.HOME), WALLPAPER(BackupSection.HOME),
    SEARCH(BackupSection.SEARCH), DOWNLOAD(null),
}

fun interface SettingsReset {
    /** One independently verifiable write. Caller owns the IO dispatcher. */
    fun reset(group: ResetGroup)
}

/** Home layout, clock and pictures are separate preferences. Keep shortcuts
 * and every unselected setting, even when several groups are reset in order. */
fun HomeLayout.resetHomeGroup(group: ResetGroup): HomeLayout {
    val defaults = HomeStyle()
    return when (group) {
        ResetGroup.HOME -> HomeLayout(sites = sites, style = style.copy(spacing = defaults.spacing))
        ResetGroup.CLOCK -> copy(style = style.copy(face = defaults.face, clockSize = defaults.clockSize))
        ResetGroup.WALLPAPER -> copy(style = style.copy(regular = defaults.regular, incognito = defaults.incognito))
        else -> throw IllegalArgumentException("Expected a home setting")
    }
}
