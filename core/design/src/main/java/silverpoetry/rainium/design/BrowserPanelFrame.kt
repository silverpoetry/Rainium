package silverpoetry.rainium.design

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.glass.GlassIconButton

/** Use as leading content padding on the scrolling body, so it leaves with the first row. */
val LocalPanelHeaderPadding = staticCompositionLocalOf { 0.dp }

@Composable
fun Modifier.panelVerticalScroll(state: ScrollState): Modifier =
    browserVerticalScroll(state).padding(top = LocalPanelHeaderPadding.current)

/** One recording of the scrolling body supplies both the fixed header and its close button. */
@Composable
fun BrowserPanelFrame(
    onClose: (() -> Unit)? = null,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = if (LocalMiuix.current) modalSurfaceColor() else MaterialTheme.colorScheme.surfaceContainerHigh,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.titleMedium.copy(color = colors.onSurface, fontSize = 18.sp,
        lineHeight = 24.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    val headerHeight = maxOf(54.dp, with(LocalDensity.current) { style.lineHeight.toDp() } * 2 + 6.dp)
    val fadeLength = 22.dp
    val fadeHeight = headerHeight + fadeLength
    val source = if (feedbackGlassEnabled() && supportsGlass()) rememberGlassSource { drawRect(containerColor) } else null

    Box(modifier.fillMaxWidth().clipToBounds()) {
        Box(Modifier.fillMaxWidth().padding(bottom = 12.dp).glassSource(source)) {
            CompositionLocalProvider(LocalPanelHeaderPadding provides headerHeight + 8.dp, content = content)
        }
        val fade = Modifier.fillMaxWidth().height(fadeHeight).align(Alignment.TopCenter)
        if (source != null) {
            LiquidEdge(source, containerColor, fade, fadeLength = fadeLength)
        } else {
            Spacer(fade.background(Brush.verticalGradient(
                0f to containerColor,
                (headerHeight.value / fadeHeight.value) to containerColor,
                1f to containerColor.copy(alpha = 0f),
            )))
        }
        Box(Modifier.fillMaxWidth().height(headerHeight).padding(horizontal = 10.dp)
            .align(Alignment.TopCenter), contentAlignment = Alignment.Center) {
            Box(Modifier.padding(horizontal = if (onClose == null) 16.dp else 52.dp).semantics { heading() }) {
                ProvideTextStyle(style, content = title)
            }
            if (onClose != null) {
                val mark: @Composable () -> Unit = {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = colors.onSurface)
                }
                val button = Modifier.align(Alignment.CenterStart)
                if (source != null) {
                    GlassIconButton(onClick = onClose, modifier = button, backdrop = source.layer, size = 48.dp,
                        material = toolbarMaterial(), content = mark)
                } else {
                    FilledTonalIconButton(onClick = onClose, modifier = button.size(48.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = colors.surfaceContainerHighest, contentColor = colors.onSurface),
                        content = mark)
                }
            }
        }
    }
}
