package silverpoetry.rainium.browser

/** Coordinates are relative to the page viewport in pixels. The selected text stays in
 * the engine until a user explicitly asks to copy it or edit a search. */
class WebSelection(
    val centerX: Int,
    val top: Int,
    val bottom: Int,
    val actions: Set<Action>,
    private val delegate: Delegate,
    private val close: Runnable,
) {
    enum class Action { COPY, LINK_OPTIONS, CUT, PASTE, PASTE_PLAIN, ALL, SEARCH, SHARE, SAVE_IMAGE, COPY_IMAGE_LINK, OPEN_LINK, COPY_LINK, SHARE_LINK, SAVE_LINK }
    fun interface Delegate {
        fun run(action: Action, search: java.util.function.Consumer<String>): Boolean
    }

    /** This callback belongs to this selection only, never to the page underneath. */
    fun dismiss() = close.run()

    fun perform(action: Action, search: (String) -> Unit): Boolean =
        action in actions && delegate.run(action, search)
}
