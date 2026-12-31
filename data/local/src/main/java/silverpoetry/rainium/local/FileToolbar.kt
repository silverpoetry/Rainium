package silverpoetry.rainium.local

import android.util.AtomicFile
import org.json.JSONException
import org.json.JSONObject
import silverpoetry.rainium.browser.*
import java.io.File
import java.io.IOException

/** One atomic record. Legacy files remain intact until the first shared
 * edit and are never consulted again once the new record exists. */
class FileToolbar(private val root: File) : ToolbarStore {
    private val target = AtomicFile(File(root, "toolbar.json"))

    private fun readFile(file: AtomicFile, legacy: ToolbarKind? = null): Toolbar? {
        try {
            val json = file.openRead().use {
                require(it.channel.size() in 1..8192L)
                JSONObject(it.readBytes().toString(Charsets.UTF_8))
            }
            return LayoutCodec.toolbar(json, legacy ?: ToolbarKind.valueOf(json.getString("placement")))
        } catch (missing: java.io.FileNotFoundException) {
            if (file.baseFile.exists()) throw missing
            return null
        } catch (invalid: JSONException) {
            throw IOException("Unreadable toolbar", invalid)
        } catch (invalid: IllegalArgumentException) {
            throw IOException("Invalid toolbar", invalid)
        }
    }

    private fun current(): Toolbar = readFile(target) ?: sharedToolbar(
        ToolbarKind.entries.mapNotNull { kind ->
            val old = AtomicFile(File(root, "toolbar-" + kind.name.lowercase() + ".json"))
            readFile(old, kind)?.let { old.baseFile.lastModified() to it }
        }.sortedByDescending { it.first }.map { it.second }
    )

    override fun read(kind: ToolbarKind): Toolbar = synchronized(lock) { current().forPlacement(kind) }

    override fun write(toolbar: Toolbar) = synchronized(lock) {
        current() // Do not overwrite an unreadable layout.
        val bytes = LayoutCodec.toolbar(toolbar).put("placement", toolbar.kind.name).toString().toByteArray()
        if (bytes.size > 8192) throw IOException("Toolbar settings are too large")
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
