package silverpoetry.rainium.platform

import android.content.Intent
import android.graphics.Bitmap

/** Short lived. Neither notification bodies nor site callbacks enter the tab database. */
class WebsiteNotice(
    val tag: String,
    val channel: String,
    val origin: String,
    val title: String,
    val body: String,
    val image: Bitmap?,
    val icon: Bitmap?,
    val timestamp: Long,
    val renotify: Boolean,
    val silent: Boolean,
    val buttons: List<Button>,
) {
    class Button(val index: Int, val caption: String, val replyHint: String?)
    interface Events {
        fun selected(index: Int, reply: String?)
        fun dismissed()
    }
}

/** Only an application with a platform notification implementation can offer website grants. */
interface WebsiteNotices {
    fun publish(notice: WebsiteNotice, events: WebsiteNotice.Events): Boolean
    fun withdraw(tag: String)
    fun removeChannel(channel: String)
    /** A cold tap can return a sanitized origin. All other events are handled locally. */
    fun activate(input: Intent): String?
    companion object { const val CLICK = "silverpoetry.rainium.WEB_NOTICE" }
}
