package silverpoetry.rainium.browser

enum class ClockFace { MODERN, SERIF, MONO }

data class HomeStyle(
    val picture: String? = null,
    val credit: String = "",
    val horizontal: Int = 50,
    val vertical: Int = 50,
    val shade: Int = 25,
    val face: ClockFace = ClockFace.MODERN,
    val clockSize: Int = 68,
    val spacing: Int = 30,
) {
    init {
        require(picture == null || picture.matches(Regex("[a-f0-9]{32}")))
        require(credit.length <= 512 && (credit.isEmpty() || picture != null))
        require(horizontal in 0..100 && vertical in 0..100 && shade in 0..80)
        require(clockSize in 40..84 && spacing in 8..52)
    }
}
