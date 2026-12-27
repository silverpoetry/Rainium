package silverpoetry.rainium.window

import android.text.Html
import androidx.core.text.htmlEncode
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.Bookmark
import silverpoetry.rainium.browser.Bookmarks
import silverpoetry.rainium.browser.UnreadableLibrary
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Local document picker only. No broad storage permissions and no network fetches. */
internal class BookmarkFiles(val read: () -> Unit, val write: () -> Unit)

@Composable
internal fun rememberBookmarkFiles(store: Bookmarks, outcome: (String) -> Unit): BookmarkFiles {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val report by rememberUpdatedState(outcome)
    fun run(action: String, block: suspend () -> String) {
        scope.launch {
            try { report(withContext(Dispatchers.IO) { block() }) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: UnreadableLibrary) { report("部分书签无法读取，导出未完成。原书签已保留。") }
            catch (_: Exception) { report(action + "失败，请检查文件及访问权限") }
        }
    }
    val read = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run("导入") {
            val items = resolver.openInputStream(uri)?.use { BookmarkHtml.parse(it) } ?: throw IOException()
            val count = store.importNew(items)
            "导入 $count 条，跳过 ${items.size - count} 条重复书签"
        }
    }
    val write = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        if (uri != null) run("导出") {
            val rows = mutableListOf<Bookmark>()
            var cursor: Long? = null
            do {
                val page = store.exportPage(cursor)
                rows.addAll(page.map { it.value })
                cursor = page.lastOrNull()?.id
            } while (page.size == Bookmarks.PAGE_SIZE)
            resolver.openOutputStream(uri, "wt")?.use { BookmarkHtml.write(it, rows) } ?: throw IOException()
            "已导出 ${rows.size} 条书签"
        }
    }
    return BookmarkFiles({ read.launch(arrayOf("text/html", "application/xhtml+xml")) }, { write.launch("书签.html") })
}

internal object BookmarkHtml {
    private val heading = Regex("""<H3\b[^>]*>([^<]*)</H3>""", RegexOption.IGNORE_CASE)
    private val link = Regex("""<A\s+[^>]*?\bHREF\s*=\s*["']([^"']+)["'][^>]*>([^<]*)</A>""", RegexOption.IGNORE_CASE)

    fun parse(stream: InputStream): List<Bookmark> {
        val bytes = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val size = stream.read(buffer)
            if (size < 0) break
            if (bytes.size() + size > 16 * 1024 * 1024) throw IOException()
            bytes.write(buffer, 0, size)
        }
        fun decode(s: String) = Html.fromHtml(s, Html.FROM_HTML_MODE_COMPACT).toString().trim()
        val folders = mutableListOf<String>()
        val rows = mutableListOf<Bookmark>()
        for (line in bytes.toString("UTF-8").lineSequence()) {
            if (line.length > 65536) throw IOException()
            if (line.contains("</DL>", true)) folders.removeLastOrNull()
            heading.find(line)?.let { folders.add(decode(it.groupValues[1]).take(Bookmark.MAX_FOLDER)) }
            for (m in link.findAll(line)) {
                val url = decode(m.groupValues[1])
                val title = decode(m.groupValues[2]).ifBlank { url }.take(Bookmark.MAX_TITLE)
                val folder = folders.lastOrNull().orEmpty()
                if (Bookmark.valid(url, title, folder)) rows.add(Bookmark(url, title, folder))
            }
        }
        if (rows.isEmpty()) throw IOException()
        return rows
    }

    fun write(stream: OutputStream, rows: List<Bookmark>) {
        stream.bufferedWriter().use { writer ->
            writer.appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
            writer.appendLine("""<META HTTP-EQUIV="Content-Type" CONTENT="text/html; charset=UTF-8">""")
            writer.appendLine("<TITLE>书签</TITLE><H1>书签</H1><DL><p>")
            for ((folder, items) in rows.groupBy { it.folder }) {
                if (folder.isNotEmpty()) writer.appendLine("<DT><H3>${folder.htmlEncode()}</H3>\n<DL><p>")
                for (item in items) writer.appendLine("""<DT><A HREF="${item.url.htmlEncode()}">${item.title.htmlEncode()}</A>""")
                if (folder.isNotEmpty()) writer.appendLine("</DL><p>")
            }
            writer.appendLine("</DL><p>")
        }
    }
}
