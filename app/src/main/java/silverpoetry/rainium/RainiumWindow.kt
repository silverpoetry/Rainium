package silverpoetry.rainium

import android.content.Context
import android.content.SharedPreferences
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import silverpoetry.rainium.browser.ToolbarStore
import silverpoetry.rainium.browser.WindowState
import silverpoetry.rainium.feature.search.SearchIcons
import silverpoetry.rainium.feature.search.SearchModel
import silverpoetry.rainium.platform.BrowserViewport
import silverpoetry.rainium.platform.HomeImages
import silverpoetry.rainium.window.BrowserActions
import silverpoetry.rainium.window.BrowserKeyHost
import silverpoetry.rainium.window.BrowserScreen
import silverpoetry.rainium.window.scrollPerformance
import silverpoetry.rainium.browser.BrowserOption
import silverpoetry.rainium.design.BrowserStyle
import silverpoetry.rainium.design.RainTheme

internal val Context.browserOptions: SharedPreferences
    get() = getSharedPreferences("browser-options", Context.MODE_PRIVATE)

/** Activity-owned prompts must enter through BrowserScreen, under the live tab's
 * style. This root exposes no slot outside that scope. */
internal fun ComponentActivity.setBrowserWindow(
    browser: BrowserViewport, state: () -> WindowState, commands: BrowserActions,
    home: HomeImages, bars: ToolbarStore, searchModel: SearchModel,
    overlays: @Composable () -> Unit,
    container: android.view.ViewGroup? = null,
    firstLayout: () -> silverpoetry.rainium.window.FirstLayout? = { null },
    bind: (silverpoetry.rainium.platform.MediaPlaybackState?) -> Unit,
) {
    val content = ComposeView(this)
    content.setContent {
        // Dialog state, import feedback and draft changes belong to SearchSettings.
        val (catalog, icons) = remember(searchModel) {
            searchModel.state.map { it.catalog to it.icons }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = searchModel.state.value.let { it.catalog to it.icons }).value
        RainTheme {
            SearchIcons(icons) {
                BrowserScreen(browser, state(), catalog, ::finish, commands, home, bars, window,
                    searchModel, overlays = overlays, publishMedia = bind, initial = remember { firstLayout() })
            }
        }
    }
    val keys = BrowserKeyHost(this, commands).apply { addView(content) }
    // Chromium already installed its edge-to-edge wrapper. Do not ask AppCompat to wrap it again.
    if (container == null) setContentView(keys) else container.addView(keys)
}

/** For independent tasks and pre-session recovery. These windows have no tab,
 * but should react to a style change in the main task without losing edits. */
internal fun ComponentActivity.setRainiumContent(content: @Composable () -> Unit) {
    val preferences = browserOptions
    val style = BrowserOption.MIUIX
    fun selected() = preferences.all[style.key] as? Boolean ?: style.initial
    setContent {
        var miuix by remember { mutableStateOf(selected()) }
        DisposableEffect(preferences) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key == style.key) miuix = selected()
            }
            preferences.registerOnSharedPreferenceChangeListener(listener)
            miuix = selected()
            onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        RainTheme {
            Box(Modifier.scrollPerformance(window), propagateMinConstraints = true) {
                BrowserStyle(miuix, privateColors = null, content = content)
            }
        }
    }
}
