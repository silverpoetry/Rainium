package silverpoetry.rainium.window

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.CaptureState

@Composable
internal fun ActiveCapture(state: CaptureState, modifier: Modifier, stop: () -> Unit) {
    val items = buildList {
        if (state.tab) add("标签页")
        if (state.audio) add("麦克风")
        if (state.video) add("摄像头")
    }
    Surface(modifier.widthIn(max = 400.dp).semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("正在共享" + items.joinToString("、"), Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = stop) { Text("停止", color = MaterialTheme.colorScheme.onErrorContainer) }
        }
    }
}
