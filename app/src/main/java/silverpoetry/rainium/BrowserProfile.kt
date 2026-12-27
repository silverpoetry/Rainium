package silverpoetry.rainium

import android.content.Context
import android.graphics.Bitmap
import java.util.function.Consumer
import java.io.File
import silverpoetry.rainium.local.FileSiteIcons
import silverpoetry.rainium.local.LocalBookmarks
import silverpoetry.rainium.local.LocalHistory
import silverpoetry.rainium.local.LocalProfileTransfer
import silverpoetry.rainium.platform.BrowserViewport

/** Open the same stores regardless of which activity supplies the compositor. */
internal class BrowserProfile(context: Context, root: File, presentation: Boolean, session: BrowserViewport,
    localIcon: (String, Consumer<Bitmap?>) -> Unit) {
    private val app = context.applicationContext
    private val log = LocalHistory(app, presentation)
    val books = LocalBookmarks(app, root)
    val transfer = LocalProfileTransfer(app, root, books, log, context.browserOptions)

    init {
        session.historyStore = log
        session.icons = FileSiteIcons(
            File(app.cacheDir, if (presentation) "presentation-icons" else "site-icons"),
            File(root, if (presentation) "presentation-home-icons" else "home-site-icons"),
            localIcon,
        )
    }
}
