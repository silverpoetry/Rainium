package silverpoetry.rainium.window

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalDensity
import silverpoetry.rainium.design.BrowserSwitch
import silverpoetry.rainium.design.R as Glyphs
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import silverpoetry.rainium.browser.VideoAction
import silverpoetry.rainium.design.playbackSurface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private enum class QuickPage(val title: String) {
    MAIN("播放选项"), TIMER("定时暂停"), HOLD("长按倍率"), RATE("播放速度")
}

/** Only the menu moves, never the video. Taps outside dismiss without seeking. */
@Composable
internal fun PlayerQuickControls(
    panel: PlayerPanel, options: BrowserPreferences, timer: PauseTimer, mode: PictureMode, scale: (PictureMode) -> Unit,
    open: (PlayerPanel?) -> Unit, quick: List<VideoTool>, invoke: (VideoTool) -> Unit, rate: Float, speed: (Int) -> Unit,
) {
    var afterClose by remember { mutableStateOf<(() -> Unit)?>(null) }
    val motion = rememberPanelMotion(true) {
        open(null)
        afterClose?.invoke()
    }
    fun finish(action: () -> Unit) {
        if (motion.closing) return
        afterClose = action
        motion.close()
    }
    val direction = LocalLayoutDirection.current
    var page by remember(panel) { mutableStateOf(if (panel == PlayerPanel.SPEED) QuickPage.RATE else QuickPage.MAIN) }
    val nested = page == QuickPage.TIMER || page == QuickPage.HOLD
    BackHandler { if (nested) page = QuickPage.MAIN else motion.close() }
    val colors = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Spacer(Modifier.matchParentSize().pointerInput(motion) { detectTapGestures { motion.close() } })
            val wide = maxWidth > maxHeight
            val width = if (wide) (maxWidth * .42f).coerceIn(320.dp, 356.dp) else 360.dp
            Column(Modifier.align(if (wide) Alignment.CenterEnd else Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp).width(width)
                .graphicsLayer {
                    val progress = motion.progress
                    alpha = progress
                    translationX = (1f - progress) * 32.dp.toPx() * if (direction == LayoutDirection.Ltr) 1f else -1f
                }.blockMovingTouches(motion.closing).semantics { paneTitle = page.title }
                .playbackSurface(RoundedCornerShape(26.dp), popup = true)
                .verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = if (nested) 4.dp else 20.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (nested) IconButton(onClick = { page = QuickPage.MAIN }) {
                        Icon(painterResource(Glyphs.drawable.ic_back), "返回播放选项", Modifier.size(21.dp))
                    }
                    Text(page.title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = motion::close) {
                        Icon(painterResource(R.drawable.ic_close), "关闭播放选项", Modifier.size(21.dp))
                    }
                }
                AnimatedContent(page, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) },
                    label = "播放选项") { current ->
                    if (current != QuickPage.MAIN) {
                        val entries = if (current == QuickPage.RATE) VideoAction.speeds else VideoAction.holdSpeeds
                        if (current == QuickPage.TIMER) {
                            QuickChoices(PauseTimer.presets, timer.preset, 2, { if (it == 0) "关闭" else "$it 分钟" }) {
                                timer.schedule(it, android.os.SystemClock.elapsedRealtime())
                                page = QuickPage.MAIN
                            }
                        } else {
                            val hold = current == QuickPage.HOLD
                            val selected = if (hold) options.holdRate else entries.find { it.percent == (rate * 100).toInt() }
                            QuickChoices(entries, selected, if (hold) 3 else 4, { it.rateLabel }) {
                                if (hold) {
                                    options.chooseRate(it)
                                    page = QuickPage.MAIN
                                } else finish { speed(it.percent) }
                            }
                        }
                    } else Column {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).selectableGroup()
                            .semantics { contentDescription = "画面比例" },
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (item in PictureMode.entries) {
                                val selected = item == mode
                                MenuTile(item.title, true, false, Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                    .background(if (selected) colors.primary.copy(.52f) else colors.onSurface.copy(.065f))
                                    .selectable(selected, role = Role.RadioButton) { finish { scale(item) } }, false, 1) {
                                    val icon = when (item) {
                                        PictureMode.FIT -> R.drawable.player_fit
                                        PictureMode.CROP -> R.drawable.player_fill
                                        PictureMode.ORIGINAL -> R.drawable.player_original
                                    }
                                    Icon(painterResource(icon), null)
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        QuickPair {
                            ValueAction("定时暂停", if (timer.preset == 0) "关闭" else "${timer.preset} 分钟") {
                                page = QuickPage.TIMER
                            }
                            ValueAction("长按倍率", options.holdRate.rateLabel) { page = QuickPage.HOLD }
                        }
                        QuickPair {
                            ToggleAction("保持亮屏", options, Option.SCREEN_ON)
                            if (timer.allowBackground) ToggleAction("后台播放", options, Option.BACKGROUND)
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                            color = colors.onSurface.copy(.10f))
                        val actions = quick.map { tool -> QuickCommand(tool.icon, tool.label) { finish { invoke(tool) } } } +
                            listOf(QuickCommand(R.drawable.ic_edit, "编辑工具栏") { finish { open(PlayerPanel.EDIT) } },
                                QuickCommand(R.drawable.ic_settings, "播放设置") { finish { open(PlayerPanel.DETAILS) } })
                        val columns = if (actions.size == 4) 2 else 3
                        for (row in actions.chunked(columns)) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                                for (item in row) {
                                    MenuTile(item.label, true, false, Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                        .clickable(role = Role.Button, onClick = item.onClick), false, 1) {
                                        Icon(painterResource(item.icon), null)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private class QuickCommand(val icon: Int, val label: String, val onClick: () -> Unit)

@Composable
private fun QuickPair(content: @Composable RowScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (maxWidth.value >= 290 * LocalDensity.current.fontScale) 2 else 1,
            content = { content() })
    }
}

@Composable
private fun RowScope.ValueAction(label: String, value: String, onClick: () -> Unit) {
    Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        Text(value, style = MaterialTheme.typography.bodySmall, color = quiet)
        Icon(painterResource(Glyphs.drawable.ic_arrow), null, Modifier.size(16.dp), tint = quiet)
    }
}

@Composable
private fun RowScope.ToggleAction(label: String, options: BrowserPreferences, option: Option) {
    val checked = options[option]
    Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
        .toggleable(checked, role = Role.Switch) { options.set(option, it) }
        .heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        BrowserSwitch(checked, null)
    }
}

@Composable
private fun <T> QuickChoices(values: List<T>, selected: T?, columns: Int, label: (T) -> String, choose: (T) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (line in values.chunked(columns)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (value in line) {
                    val active = value == selected
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .background(if (active) colors.primary.copy(.52f) else colors.onSurface.copy(.065f))
                        .selectable(active, role = Role.RadioButton) { choose(value) }
                        .heightIn(min = 48.dp).padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                        Text(label(value), style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface)
                    }
                }
            }
        }
    }
}
