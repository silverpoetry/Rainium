package silverpoetry.rainium.feature.search

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import silverpoetry.rainium.search.*

data class SettingsState(
    val catalog: SearchCatalog? = null,
    val icons: Map<String, Bitmap> = emptyMap(),
    val busy: Boolean = false,
    val error: String? = null,
)

class SearchModel(private val store: CatalogStore, private val files: EngineIcons) : ViewModel() {
    private val current = MutableStateFlow(SettingsState())
    val state = current.asStateFlow()

    init { load() }

    fun load() = transact("无法读取搜索设置") {
        val catalog = store.read()
        val icons = buildMap {
            for (item in catalog.engines.filterNot { it.builtIn }) {
                try {
                    files.read(item)?.let(IconImage::decode)?.let { put(item.id, it) }
                } catch (_: IOException) {
                    // A missing thumbnail must not prevent loading the search catalog.
                }
            }
        }
        SettingsState(catalog, icons)
    }

    // The animation ends at the new order. Publish that order before asynchronous
    // persistence so the old one cannot flash back between release and disk completion.
    private fun reordered(next: SearchCatalog): SearchCatalog? {
        val old = current.value.catalog ?: return null
        return next.takeIf { old.engines != it.engines && old.engines.toSet() == it.engines.toSet() &&
            old.copy(engines = it.engines) == it }
    }

    fun save(next: SearchCatalog) = transact("保存失败，已保留原设置", reordered(next)) { before ->
        val old = before.catalog?.engines.orEmpty().associateBy { it.id }
        val images = before.icons.filterKeys { id ->
            val item = next.engines.find { it.id == id }
            item != null && item.iconKey() == old[id]?.iconKey()
        }
        store.write(next)
        files.retain(next)
        SettingsState(next, images)
    }

    fun changeIcon(id: String, source: (() -> InputStream?)?) = transact("图标保存失败，请选择 8 MB 以内的图片") { before ->
        val engine = before.catalog?.engines?.singleOrNull { it.id == id && !it.builtIn }
            ?: throw IOException("Unknown engine")
        val bytes = if (source == null) null else source()?.use(IconImage::normalize)
            ?: throw IOException("Cannot open image")
        val icons = before.icons.toMutableMap()
        if (bytes == null) icons.remove(id)
        else icons[id] = IconImage.decode(bytes) ?: throw IOException("Invalid thumbnail")
        files.replace(engine, bytes)
        SettingsState(before.catalog, icons)
    }

    private fun transact(message: String, preview: SearchCatalog? = null, block: (SettingsState) -> SettingsState) {
        val before = current.value
        if (before.busy) return
        current.value = before.copy(catalog = preview ?: before.catalog, busy = true, error = null)
        viewModelScope.launch {
            current.value = try {
                withContext(Dispatchers.IO) { block(before) }
            } catch (_: IOException) {
                before.copy(error = message)
            } catch (_: SecurityException) {
                before.copy(error = message)
            }
        }
    }
}
