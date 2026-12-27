package silverpoetry.rainium.browser

import java.util.function.BiConsumer
import java.util.function.Consumer

/** One HTTP challenge on the UI thread. Form fields live in the dialog, never in the browser model. */
class HttpLogin(private var complete: BiConsumer<String?, String?>?) {
    private class Suggestion(val user: String, val secret: String)
    private var suggestion: Suggestion? = null
    private var observer: Consumer<Boolean>? = null

    /** Chromium can suggest a matching credential. Selection and submission are separate user actions. */
    fun suggest(user: String?, secret: String?) {
        if (complete == null || user == null || secret == null) return
        suggestion = Suggestion(user, secret)
        observer?.accept(true)
    }

    fun observe(listener: Consumer<Boolean>): AutoCloseable {
        observer = listener
        listener.accept(suggestion != null)
        return AutoCloseable { if (observer === listener) observer = null }
    }

    fun useSuggestion(fill: BiConsumer<String, String>) {
        val proposal = suggestion ?: return
        suggestion = null
        observer?.accept(false)
        fill.accept(proposal.user, proposal.secret)
    }

    fun submit(user: String, secret: String) = finish(user, secret)
    fun cancel() = finish(null, null)
    private fun finish(user: String?, secret: String?) {
        val once = complete ?: return
        invalidate()
        once.accept(user, secret)
    }

    fun invalidate() {
        complete = null
        observer = null
        suggestion = null
    }

    override fun toString() = "HTTP challenge"
}
