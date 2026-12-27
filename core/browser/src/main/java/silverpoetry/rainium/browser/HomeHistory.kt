package silverpoetry.rainium.browser

/** A local start page has no Chromium history entry. Keep the document alive when it is covered. */
class HomeHistory(initial: Position = Position.EMPTY, val enabled: Boolean = true) {
    enum class Position { EMPTY, PAGE, HOME_AFTER_PAGE, HOME_BEFORE_PAGE }

    var position = initial
        private set

    val onHome get() = enabled && position != Position.PAGE
    val hasPrevious get() = enabled && (position == Position.HOME_AFTER_PAGE || position == Position.PAGE)
    val hasNext get() = enabled && position == Position.HOME_BEFORE_PAGE

    fun visit() { position = Position.PAGE }

    fun discardDocument() { position = Position.EMPTY }

    fun reveal(): Boolean {
        if (!onHome || position == Position.EMPTY) return false
        visit()
        return true
    }

    fun home() {
        if (enabled && !onHome) position = Position.HOME_AFTER_PAGE
    }

    /** Called only when the page itself has no back entry or is hidden. */
    fun back(): Boolean {
        if (!hasPrevious) return false
        position = when (position) {
            Position.HOME_AFTER_PAGE -> Position.PAGE
            Position.PAGE -> Position.HOME_BEFORE_PAGE
            else -> return false
        }
        return true
    }

    fun forward(): Boolean {
        if (!hasNext) return false
        position = Position.PAGE
        return true
    }
}
