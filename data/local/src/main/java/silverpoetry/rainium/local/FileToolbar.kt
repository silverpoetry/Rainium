package silverpoetry.rainium.local

import android.util.AtomicFile
import org.json.JSONException
import org.json.JSONObject
import silverpoetry.rainium.browser.*
import java.io.File
import java.io.IOException

/** Separate files prevent a compact-window edit from overwriting the wide layout. */
class FileToolbar(
    private val root: File,
    private val initial: (ToolbarKind) -> Toolbar = { Toolbar.initial(it) },
) : ToolbarStore {
    private fun file(kind: ToolbarKind) = AtomicFile(File(root, "toolbar-" + kind.name.lowercase() + ".json"))

    override fun read(kind: ToolbarKind): Toolbar = synchronized(lock) {
        val target = file(kind)
        try {
            val json = target.openRead().use {
                require(it.channel.size() in 1..8192L)
                JSONObject(it.readBytes().toString(Charsets.UTF_8))
            }
            LayoutCodec.toolbar(json, kind)
        } catch (missing: java.io.FileNotFoundException) {
            if (target.baseFile.exists()) throw missing
            initial(kind)
        } catch (invalid: JSONException) {
            throw IOException("Unreadable toolbar", invalid)
        } catch (invalid: IllegalArgumentException) {
            throw IOException("Invalid toolbar", invalid)
        }
    }

    override fun write(toolbar: Toolbar) = synchronized(lock) {
        if (file(toolbar.kind).baseFile.exists()) read(toolbar.kind)
        val bytes = LayoutCodec.toolbar(toolbar).toString().toByteArray()
        if (bytes.size > 8192) throw IOException("Toolbar settings are too large")
        val target = file(toolbar.kind)
        val output = target.startWrite()
        try {
            output.write(bytes)
            output.fd.sync()
            target.finishWrite(output)
        } catch (error: IOException) {
            target.failWrite(output)
            throw error
        }
    }

    private companion object { val lock = Any() }
}
