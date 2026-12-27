package silverpoetry.rainium.window

import silverpoetry.rainium.design.NamedIconButton
import android.widget.Toast
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.platform.HomeImages
import silverpoetry.rainium.platform.ShortcutPicture
import silverpoetry.rainium.design.R
import java.io.IOException

internal fun interface HomePins {
    fun pin(site: HomeSite?, picture: ShortcutPicture?)
    fun add(title: String, url: String) = pin(HomeSite.shortcut(title, url), null)
}

@Composable
internal fun rememberHomePins(store: HomeImages, updated: (HomeLayout) -> Unit): HomePins {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val onUpdate by rememberUpdatedState(updated)
    return remember(store, context, scope) {
        val writes = Mutex()
        HomePins { site, photo ->
            scope.launch {
                val message = if (site == null) "此网址无法添加到主页" else try {
                    val status = writes.withLock {
                        val result = withContext(Dispatchers.IO) { store.pin(site, photo) }
                        onUpdate(result.layout)
                        result.status
                    }
                    when (status) {
                        PinResult.Status.ADDED -> "已添加到主页"
                        PinResult.Status.EXISTING -> "主页已有该网站"
                        PinResult.Status.FULL -> "主页最多添加 ${HomeLayout.MAX_SITES} 个网站"
                    }
                } catch (_: IOException) {
                    "未能保存主页，请稍后重试"
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
internal fun HomePinButton(pins: HomePins, title: String, url: String) {
    NamedIconButton("添加到主页 " + title, { pins.add(title, url) }) {
        Icon(painterResource(R.drawable.ic_home), null)
    }
}
