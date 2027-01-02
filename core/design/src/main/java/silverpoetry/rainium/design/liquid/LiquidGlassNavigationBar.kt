// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package silverpoetry.rainium.design.liquid

// Adapted for Rainium from the Miuix example at 2a19fa6d32c4 (Apache-2.0).
// Adapted from Kyant0/AndroidLiquidGlass — https://github.com/Kyant0/AndroidLiquidGlass (Apache 2.0).

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Alignment.Companion.CenterHorizontally
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.launch
import silverpoetry.rainium.design.LocalGlassSoftness
import silverpoetry.rainium.design.glassBlurDp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

internal data class LiquidTab(val label: String, val icon: ImageVector? = null)

private const val PuckPressedScale = 1.392857f
private const val RestingSelectedTabScale = 1.08f
private const val PuckMagnifiedContentScale = 1.20f

private class CombinedBackdrop(
    private val first: Backdrop,
    private val second: Backdrop,
) : Backdrop {
    override val isCoordinatesDependent: Boolean
        get() = first.isCoordinatesDependent || second.isCoordinatesDependent

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float,
    ) {
        with(first) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
        with(second) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
    }
}

private class ScaledBackdrop(
    private val backdrop: Backdrop,
    private val scaleBlock: GraphicsLayerScope.() -> Unit,
) : Backdrop {
    override val isCoordinatesDependent: Boolean
        get() = backdrop.isCoordinatesDependent

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float,
    ) {
        with(backdrop) { drawBackdrop(density, coordinates, scaleBlock, downscaleFactor) }
    }
}

@Composable
internal fun IosLiquidGlassNavigationBar(
    items: List<LiquidTab>,
    selectedIndex: Int,
    onItemClick: (Int) -> Unit,
    backdrop: LayerBackdrop,
    modifier: Modifier = Modifier,
    height: Dp = 64.dp,
) {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < .5f
    val thumbHeight = height - 8.dp
    val softness = LocalGlassSoftness.current
    val pillShape = remember { CircleShape }
    val railTint = liquidSurfaceTint(isDark, popup = false)
    val accentColor = MiuixTheme.colorScheme.primary
    val tabContentColor = MiuixTheme.colorScheme.onSurface
    val restingSelectionColor = (if (isDark) Color.White else Color.Black).copy(alpha = 0.10f)

    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val animationScope = rememberCoroutineScope()
    val tabsCount = items.size

    var tabWidthPx by remember { mutableFloatStateOf(0f) }
    var totalWidthPx by remember { mutableFloatStateOf(0f) }

    val offsetAnimation = remember { Animatable(0f) }
    val rubberBandPx = with(density) { 4.dp.toPx() }
    val panelOffset by remember(rubberBandPx) {
        computedStateOf {
            if (totalWidthPx == 0f) {
                0f
            } else {
                val fraction = (offsetAnimation.value / totalWidthPx).coerceIn(-1f, 1f)
                rubberBandPx * fraction.sign * EaseOut.transform(abs(fraction))
            }
        }
    }

    var currentIndex by remember(tabsCount) { mutableIntStateOf(selectedIndex) }
    val onItemClickUpdated by rememberUpdatedState(onItemClick)

    fun indexAt(positionX: Float): Int {
        if (tabWidthPx == 0f) return currentIndex
        val horizontalPaddingPx = with(density) { 4.dp.toPx() }
        val logicalX = if (isLtr) positionX else totalWidthPx - positionX
        return ((logicalX - horizontalPaddingPx) / tabWidthPx)
            .toInt()
            .coerceIn(0, tabsCount - 1)
    }

    val spotHolder = remember { object { var value: InteractiveHighlight? = null } }

    val dampedDrag = remember(animationScope, tabsCount, density, isLtr) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = selectedIndex.toFloat(),
            valueRange = 0f..(tabsCount - 1).toFloat(),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = PuckPressedScale,
            canDrag = { position ->
                position.x in 0f..totalWidthPx
            },
            onDragStarted = { position ->
                spotHolder.value?.begin(position)
                updateValue(indexAt(position.x).toFloat())
            },
            onDragStopped = {
                spotHolder.value?.end()
                val targetIndex = targetValue.roundToInt().coerceIn(0, tabsCount - 1)
                if (currentIndex != targetIndex) {
                    currentIndex = targetIndex
                    onItemClickUpdated(targetIndex)
                }
                updateValue(targetIndex.toFloat())
                animationScope.launch {
                    offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                }
            },
            onDragCancelled = {
                spotHolder.value?.end()
                updateValue(currentIndex.toFloat())
                animationScope.launch {
                    offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                }
            },
            onDrag = { _, dragAmount ->
                if (tabWidthPx > 0f && dragAmount.x != 0f) {
                    updateValue(
                        (targetValue + dragAmount.x / tabWidthPx * if (isLtr) 1f else -1f)
                            .coerceIn(0f, (tabsCount - 1).toFloat()),
                    )
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                }
            },
        )
    }

    LaunchedEffect(selectedIndex, dampedDrag) {
        if (currentIndex != selectedIndex) {
            currentIndex = selectedIndex
            dampedDrag.animateToValue(selectedIndex.toFloat())
        }
    }

    fun activateTab(index: Int) {
        if (currentIndex != index) {
            currentIndex = index
            onItemClickUpdated(index)
        }
        dampedDrag.animateToValue(index.toFloat())
    }

    val interactiveHighlight = remember(animationScope, isLtr, dampedDrag) {
        InteractiveHighlight(
            animationScope = animationScope,
            position = { layerSize, _ ->
                Offset(
                    x = if (isLtr) {
                        (dampedDrag.value + 0.5f) * tabWidthPx + panelOffset
                    } else {
                        layerSize.width - (dampedDrag.value + 0.5f) * tabWidthPx + panelOffset
                    },
                    y = layerSize.height / 2f,
                )
            },
        ).also { spotHolder.value = it }
    }

    val railBackdrop = rememberLayerBackdrop()
    val accentBackdrop = rememberLayerBackdrop()
    val puckScaleBlock: GraphicsLayerScope.() -> Unit = remember(dampedDrag) {
        {
            val speed = abs(dampedDrag.velocity)
            val stretchX = (speed / 10f * 0.75f).coerceIn(0f, 0.2f)
            val stretchY = (speed / 10f * 0.25f).coerceIn(0f, 0.2f)
            scaleX = dampedDrag.scaleX / (1f - stretchX)
            scaleY = dampedDrag.scaleY * (1f - stretchY)
        }
    }
    val combinedPuckBackdrop = remember(backdrop, railBackdrop, puckScaleBlock) {
        ScaledBackdrop(CombinedBackdrop(backdrop, railBackdrop), puckScaleBlock)
    }
    val scaledAccentBackdrop = remember(accentBackdrop, puckScaleBlock) {
        ScaledBackdrop(accentBackdrop, puckScaleBlock)
    }

    val baseTabsContent: @Composable RowScope.() -> Unit = {
        items.forEachIndexed { index, item ->
            val selected = index == currentIndex
            val pull = dampedDrag.pressProgress.coerceIn(0f, 1f)
            val ink = lerp(
                if (selected) accentColor else tabContentColor,
                tabContentColor,
                pull,
            )
            Column(
                modifier = Modifier
                    .semantics(mergeDescendants = true) {
                        this.selected = selected
                        role = Role.Tab
                        onClick {
                            activateTab(index)
                            true
                        }
                    }
                    .onKeyEvent { event ->
                        val isActivationKey = event.key == Key.Enter ||
                            event.key == Key.NumPadEnter ||
                            event.key == Key.Spacebar
                        if (isActivationKey) {
                            if (event.type == KeyEventType.KeyUp) activateTab(index)
                            true
                        } else {
                            false
                        }
                    }
                    .focusable()
                    .weight(1f)
                    .fillMaxHeight()
                    .graphicsLayer {
                        val restBoost = if (index == currentIndex) RestingSelectedTabScale - 1f else 0f
                        val s = 1f + restBoost * (1f - dampedDrag.pressProgress.coerceIn(0f, 1f))
                        scaleX = s
                        scaleY = s
                    },
                verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                horizontalAlignment = CenterHorizontally,
            ) {
                CompositionLocalProvider(LocalContentColor provides ink) {
                    item.icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(22.dp), tint = ink) }
                    Text(
                        text = item.label,
                        color = ink,
                        fontSize = if (item.icon == null) 14.sp else 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    val accentTabsContent: @Composable RowScope.() -> Unit = {
        items.forEach { item ->
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .graphicsLayer {
                        val s = lerp(1f, PuckMagnifiedContentScale, dampedDrag.pressProgress.coerceIn(0f, 1f))
                        scaleX = s
                        scaleY = s
                    },
                verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                horizontalAlignment = CenterHorizontally,
            ) {
                CompositionLocalProvider(LocalContentColor provides accentColor) {
                    item.icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(22.dp), tint = accentColor) }
                    Text(
                        text = item.label,
                        color = accentColor,
                        fontSize = if (item.icon == null) 14.sp else 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    val offscreenCaptureLayer: Modifier = Modifier.graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
        blendMode = BlendMode.Dst
    }

    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        // 1. Visible frosted liquid-glass rail (shares exact tint, lens, highlight & 24dp shadow with LiquidSurface).
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { translationX = panelOffset }
                .outerShadow(pillShape)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { pillShape },
                    effects = { liquidBase(softness) },
                    onDrawSurface = { drawRect(railTint) },
                )
                .highlight(pillShape)
                .then(interactiveHighlight.modifier),
        )

        // 2. Offscreen clean rail capture (occludes unscaled base tabs inside the lifted puck).
        Box(
            Modifier
                .matchParentSize()
                .clearAndSetSemantics {}
                .then(offscreenCaptureLayer)
                .drawWithContent {
                    if (dampedDrag.pressProgress > 0f) drawContent()
                }
                .layerBackdrop(railBackdrop)
                .graphicsLayer { translationX = panelOffset }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { pillShape },
                    effects = { liquidBase(softness) },
                    onDrawSurface = { drawRect(railTint) },
                )
                .highlight(pillShape)
                .then(interactiveHighlight.modifier),
        )

        // 3. Offscreen 1.20x magnified accent tab capture (refracted by the lifted puck).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {}
                .then(offscreenCaptureLayer)
                .drawWithContent {
                    if (dampedDrag.pressProgress > 0f) drawContent()
                }
                .layerBackdrop(accentBackdrop)
                .graphicsLayer { translationX = panelOffset }
                .height(height)
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = accentTabsContent,
        )

        // 4. Resting subtle selection pill behind the interactive tab row.
        if (tabWidthPx > 0f) {
            val tabWidthDp = with(density) { tabWidthPx.toDp() }
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .graphicsLayer {
                        val progressOffset = dampedDrag.value * tabWidthPx
                        translationX = if (isLtr) progressOffset + panelOffset else -progressOffset + panelOffset
                    }
                    .drawBehind {
                        val restAlpha = (1f - dampedDrag.pressProgress.coerceIn(0f, 1f))
                        if (restAlpha > 0f) {
                            drawRoundRect(
                                color = restingSelectionColor,
                                cornerRadius = CornerRadius(size.height / 2f),
                                alpha = restAlpha,
                            )
                        }
                    }
                    .height(thumbHeight)
                    .width(tabWidthDp),
            )
        }

        // 5. Interactive tab row owning semantics, focus, and drag/press input.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .onSizeChanged { coords ->
                    totalWidthPx = coords.width.toFloat()
                    val contentWidthPx = totalWidthPx - with(density) { 8.dp.toPx() }
                    tabWidthPx = (contentWidthPx / tabsCount).coerceAtLeast(0f)
                }
                .graphicsLayer { translationX = panelOffset }
                .then(dampedDrag.modifier)
                .height(height)
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = baseTabsContent,
        )

        // 6. Lifted dual-layer refracting & dispersing glass puck (drawn above base tabs, touch-transparent).
        if (tabWidthPx > 0f) {
            val tabWidthDp = with(density) { tabWidthPx.toDp() }
            Box(
                modifier = Modifier
                    .clearAndSetSemantics {}
                    .padding(horizontal = 4.dp)
                    .drawWithContent {
                        if (dampedDrag.pressProgress > 0.001f) drawContent()
                    }
                    .graphicsLayer {
                        val progressOffset = dampedDrag.value * tabWidthPx
                        translationX = if (isLtr) progressOffset + panelOffset else -progressOffset + panelOffset
                    }
                    .graphicsLayer(puckScaleBlock)
                    .outerShadow(pillShape) {
                        val pull = dampedDrag.pressProgress.coerceIn(0f, 1f)
                        if (pull > 0f) OuterShadow(alpha = pull) else null
                    }
                    .drawBackdrop(
                        backdrop = combinedPuckBackdrop,
                        shape = { pillShape },
                        effects = {
                            val pull = dampedDrag.pressProgress.coerceIn(0f, 1f)
                            val railBlurPx = glassBlurDp(softness).dp.toPx()
                            val puckBlurPx = lerp(railBlurPx, 0f, pull)
                            padding = maxOf(padding, 1.5f * puckBlurPx)
                            if (puckBlurPx > 0f) blur(puckBlurPx)
                            lens(
                                refractionHeight = 7.dp.toPx() * pull,
                                refractionAmount = 9.8.dp.toPx() * pull,
                                chromaticAberration = 1f,
                            )
                        },
                    )
                    .drawBackdrop(
                        backdrop = scaledAccentBackdrop,
                        shape = { pillShape },
                        effects = {
                            val pull = dampedDrag.pressProgress.coerceIn(0f, 1f)
                            lens(
                                refractionHeight = 7.dp.toPx() * pull,
                                refractionAmount = 9.8.dp.toPx() * pull,
                                chromaticAberration = 1f,
                            )
                        },
                    )
                    .innerShadow(shape = pillShape) {
                        val pull = dampedDrag.pressProgress.coerceIn(0f, 1f)
                        if (pull > 0f) {
                            val radius = 8.dp * pull
                            InnerShadow(
                                radius = radius,
                                offset = DpOffset(0.dp, radius),
                                color = Color.Black.copy(alpha = 0.15f),
                                alpha = pull,
                            )
                        } else null
                    }
                    .highlight(shape = pillShape) {
                        val pull = dampedDrag.pressProgress.coerceIn(0f, 1f)
                        if (pull > 0f) Highlight(alpha = pull) else null
                    }
                    .height(thumbHeight)
                    .width(tabWidthDp),
            )
        }
    }
}
