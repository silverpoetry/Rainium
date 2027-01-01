package silverpoetry.rainium.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import silverpoetry.rainium.design.liquid.liquidBase
import top.yukonga.miuix.kmp.blur.drawBackdrop

/** The sample and thumb are independent consumers. Neither records itself.
 * Only the preview follows the pointer. Commit one integer on release. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSoftnessSlider(percent: Int, enabled: Boolean, commit: (Int) -> Unit) {
    var draft by remember(percent) { mutableIntStateOf(percent) }
    val fraction = draft / 100f
    val scheme = MaterialTheme.colorScheme
    val label = "玻璃模糊程度"
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text("$draft%", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        CompositionLocalProvider(LocalGlassSoftness provides fraction) { GlassPreview() }
        val touch = remember { MutableInteractionSource() }
        val down by touch.collectIsPressedAsState()
        val dragged by touch.collectIsDraggedAsState()
        val lift by animateFloatAsState(if (down || dragged) 1f else 0f, spring(.82f, 600f), label = "Glass thumb")
        val track = rememberGlassSource()
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Box(Modifier.fillMaxWidth().padding(top = 5.dp).height(48.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize().glassSource(track)) {
                val inset = 4.dp.toPx()
                val dx = (size.width - 40.dp.toPx()).coerceAtLeast(0f) * fraction + 20.dp.toPx()
                val width = 6.dp.toPx()
                drawLine(scheme.onSurface.copy(alpha = .12f), Offset(inset, center.y),
                    Offset(size.width - inset, center.y), width, StrokeCap.Round)
                drawLine(scheme.primary, Offset(if (rtl) size.width - inset else inset, center.y),
                    Offset(if (rtl) size.width - dx else dx, center.y), width, StrokeCap.Round)
            }
            val slider = remember { androidx.compose.material3.SliderState(fraction, 0, 0f..1f) }
            slider.value = fraction
            Slider(state = slider, onValueChange = { draft = (it * 100).roundToInt().coerceIn(0, 100) },
                onValueChangeFinished = { commit(draft) }, interactionSource = touch, enabled = enabled,
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = label
                    stateDescription = "$draft%"
                }, track = { Spacer(Modifier.fillMaxWidth().height(6.dp)) }, thumb = {
                    Box(Modifier.size(40.dp, 26.dp).graphicsLayer {
                        scaleX = 1f + .13f * lift
                        scaleY = 1f + .21f * lift
                    }.dropShadow(CircleShape, Shadow(5.dp, color = Color.Black, alpha = .20f))
                        .drawWithContent {
                            drawContent()
                            drawRoundRect(Color.White, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                                alpha = .98f - .74f * lift)
                        }.drawBackdrop(backdrop = track.layer, shape = { CircleShape },
                            effects = { liquidBase(0f, dark = false, pull = lift, lensOnly = true) },
                            onDrawFront = {
                                drawRoundRect(Color.White.copy(alpha = .8f),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                            }))
                })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("通透", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            Text("柔和", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GlassPreview() {
    val scene = rememberGlassSource()
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < .5f
    // Fine lines make the blur visible. Broad colour boundaries show the
    // refraction. Use the actual search material, not a pre-rendered swatch.
    Box(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(18.dp))
        .clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize().glassSource(scene)) {
            val w = size.width
            val h = size.height
            drawRect(Brush.linearGradient(if (dark) listOf(Color(0xFF151D43), Color(0xFF4968CF), Color(0xFF513072))
                else listOf(Color(0xFFB7DCFF), Color(0xFF8198FC), Color(0xFFFFCCC4))))
            drawCircle(if (dark) Color(0xFF8461DC) else Color(0xFFFFBCAC), .94f * h, Offset(w * .85f, h * 1.16f))
            drawCircle(if (dark) Color(0xFF162D60) else Color(0xFF548AEA), .91f * h, Offset(w * .18f, -.21f * h))
            for (i in 0..8) {
                val start = w * .10f + i * w * .045f
                drawLine(Color.White.copy(.46f), Offset(start, h), Offset(start + h * .65f, 0f), 1.3.dp.toPx())
            }
        }
        CompositionLocalProvider(LocalGlassSource provides scene, LocalPageInk provides scheme.onSurface) {
            FloatingSurface(Modifier.fillMaxWidth(.78f).height(48.dp), scheme.surface) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center) {
                    androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_search),
                        null, Modifier.size(19.dp), tint = scheme.onSurface)
                    Spacer(Modifier.width(6.dp))
                    Text("搜索", color = scheme.onSurface, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                }
            }
        }
    }
}
