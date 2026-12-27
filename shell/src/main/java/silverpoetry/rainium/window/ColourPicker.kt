package silverpoetry.rainium.window

import androidx.compose.foundation.lazy.rememberLazyListState
import silverpoetry.rainium.design.scrollSemantics
import silverpoetry.rainium.design.NamedIconButton
import silverpoetry.rainium.design.browserVerticalScroll
import silverpoetry.rainium.design.BrowserField
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import silverpoetry.rainium.browser.PageField

private fun Int.hex() = (this and 0xffffff).toString(16).padStart(6, '0').uppercase()
private fun Int.hsv() = FloatArray(3).also { AndroidColor.colorToHSV(this, it) }

@Composable
internal fun ColourPicker(field: PageField.Colour, choose: (Double) -> Unit, cancel: () -> Unit) {
    var hsv by remember { mutableStateOf(field.initial.hsv()) }
    var hex by remember { mutableStateOf(field.initial.hex()) }
    val focus = LocalFocusManager.current
    val current = AndroidColor.HSVToColor(hsv)
    fun select(color: Int) {
        hsv = color.hsv()
        hex = color.hex()
    }
    Column(Modifier.fillMaxWidth()) {
        Text("选择颜色", Modifier.padding(start = 24.dp, top = 24.dp), style = MaterialTheme.typography.headlineSmall)
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).browserVerticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(52.dp).background(Color(current), CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
                BrowserField(hex, { input ->
                    val text = input.trim().removePrefix("#").uppercase()
                    if (text.length <= 6 && text.all { it in '0'..'9' || it in 'A'..'F' }) {
                        hex = text
                        if (text.length == 6) hsv = (0xff000000.toInt() or text.toInt(16)).hsv()
                    }
                }, modifier = Modifier.weight(1f), singleLine = true, label = "十六进制",
                    prefix = { Text("#") }, keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii))
                TextButton(onClick = { select(field.initial) }, contentPadding = PaddingValues(4.dp)) { Text("还原") }
            }
            val suggestions = rememberLazyListState()
            if (field.suggestions.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().scrollSemantics(suggestions),
                state = suggestions) {
                items(field.suggestions) { item ->
                    val argb = item.value.toInt()
                    val label = item.label.ifBlank { "#" + argb.hex() }
                    NamedIconButton(label, { select(argb) }) {
                        Box(Modifier.size(32.dp)
                            .background(Color(argb), CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
                    }
                }
            }
            for (index in 0..2) {
                val name = when (index) { 0 -> "色相"; 1 -> "饱和度"; else -> "亮度" }
                val limit = if (index == 0) 360f else 1f
                val gradient = remember(index, hsv.getOrNull((index + 1) % 3), hsv.getOrNull((index + 2) % 3)) {
                    Brush.horizontalGradient((0..12).map { point ->
                        val sample = if (index == 0) floatArrayOf(0f, 1f, 1f) else hsv.copyOf()
                        sample[index] = limit * point / 12f
                        Color(AndroidColor.HSVToColor(sample))
                    })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(name, style = MaterialTheme.typography.labelLarge)
                    val value = if (index == 0) hsv[0].toInt().toString() + "°" else
                        (100 * hsv[index]).toInt().toString() + "%"
                    Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(14.dp).background(gradient, CircleShape))
                    Slider(value = hsv[index], onValueChange = { value: Float ->
                        focus.clearFocus()
                        hsv = hsv.copyOf().apply { set(index, value) }
                        hex = AndroidColor.HSVToColor(hsv).hex()
                    }, valueRange = 0f..limit, modifier = Modifier.fillMaxWidth().semantics { contentDescription = name },
                        colors = SliderDefaults.colors(activeTrackColor = Color.Transparent,
                            inactiveTrackColor = Color.Transparent, activeTickColor = Color.Transparent,
                            inactiveTickColor = Color.Transparent))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(end = 16.dp, bottom = 10.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = cancel) { Text("取消") }
            TextButton(onClick = { choose(current.toDouble()) }, enabled = hex.length == 6) { Text("确定") }
        }
    }
}
