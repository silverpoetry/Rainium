package silverpoetry.rainium.browser

/** Data-bearing items (accounts, sessions, custom search definitions, bookmarks,
 * history, extensions, files and site shortcuts) are never a reset group. */
enum class ResetGroup(val updates: BackupSection?) {
    APPEARANCE(BackupSection.OPTIONS), WEB(BackupSection.OPTIONS), VIDEO(BackupSection.OPTIONS),
    PHONE(BackupSection.TOOLBARS), TABLET(BackupSection.TOOLBARS),
    HOME(BackupSection.HOME), WALLPAPER(BackupSection.HOME),
    SEARCH(BackupSection.SEARCH), DOWNLOAD(null),
}

fun interface SettingsReset {
    /** One independently verifiable write. Caller owns the IO dispatcher. */
    fun reset(group: ResetGroup)
}
