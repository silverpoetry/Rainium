package silverpoetry.rainium.browser

enum class ClockFace { MODERN, SERIF, MONO }

enum class WallpaperSet { DUSK, MOUNTAINS }

/** A null picture selects this mode's illustration from the bundled pair.
 * Imported pictures get distinct local keys, even when the file is the same. */
data class WallpaperStyle(
    val picture: String? = null,
    val credit: String = "",
    val horizontal: Int = 50,
    val vertical: Int = 50,
    val shade: Int = 25,
    val artwork: WallpaperSet = WallpaperSet.DUSK,
    /** Opaque RGB. A solid owns no file in either profile. */
    val solid: Int? = null,
    /** Optional second swatch. Browsing mode and system appearance are independent. */
    val darkSolid: Int? = null,
) {
    init {
        require(darkSolid == null || (solid != null && darkSolid in 0..0xFFFFFF))
        require(solid == null || (solid in 0..0xFFFFFF && picture == null))
        require(picture == null || picture.matches(Regex("[a-f0-9]{32}")))
        require(credit.length <= 512 && (credit.isEmpty() || picture != null))
        require(horizontal in 0..100 && vertical in 0..100 && shade in 0..80)
    }

    fun forAppearance(dark: Boolean) = if (dark && darkSolid != null)
        copy(solid = darkSolid, darkSolid = null) else this
}

data class HomeStyle(
    val regular: WallpaperStyle = WallpaperStyle(),
    val incognito: WallpaperStyle = WallpaperStyle(),
    val face: ClockFace = ClockFace.MODERN,
    val clockSize: Int = 68,
    val spacing: Int = 30,
) {
    init {
        require(regular.picture == null || regular.picture != incognito.picture)
        require(clockSize in 40..84 && spacing in 8..52)
    }

    fun wallpaper(privateMode: Boolean) = if (privateMode) incognito else regular

    fun withWallpaper(privateMode: Boolean, wallpaper: WallpaperStyle) =
        if (privateMode) copy(incognito = wallpaper) else copy(regular = wallpaper)

    val wallpaperKeys: Set<String> get() = setOfNotNull(regular.picture, incognito.picture)
}
