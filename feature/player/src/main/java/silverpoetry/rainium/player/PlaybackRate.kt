package silverpoetry.rainium.player

/** Session-only selection. Temporary acceleration never overwrites the chosen rate. */
internal class PlaybackRate {
    var selected = 1f
        private set
    var boosted = false
        private set
    val current get() = if (boosted) maxOf(selected, if (selected >= 2f) 3f else 2f) else selected

    fun select(speed: Float) {
        require(speed.isFinite() && speed > 0)
        selected = speed
        boosted = false
    }

    fun cycle() = select(steps.firstOrNull { it > selected } ?: steps.first())

    fun boost(pressed: Boolean, paused: Boolean) {
        boosted = pressed && !paused && selected < 3f
    }

    private companion object {
        val steps = floatArrayOf(.75f, 1f, 1.25f, 1.5f, 2f)
    }
}
