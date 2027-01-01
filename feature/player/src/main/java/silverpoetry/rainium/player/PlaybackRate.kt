package silverpoetry.rainium.player

/** Session-only selection. Temporary acceleration never overwrites the chosen rate. */
internal class PlaybackRate {
    var selected = 1f
        private set
    private var temporary: Float? = null
    val boosted get() = temporary != null
    val current get() = temporary ?: selected

    fun select(speed: Float) {
        require(speed.isFinite() && speed > 0)
        selected = speed
        temporary = null
    }

    fun boost(pressed: Boolean, paused: Boolean, rate: Float = 2f) {
        temporary = rate.takeIf { pressed && !paused && it > selected && it <= 3f }
    }
}
