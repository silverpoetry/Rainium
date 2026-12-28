package silverpoetry.rainium.window

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import kotlin.math.sin
import kotlin.random.Random
import silverpoetry.rainium.browser.WallpaperSet

internal fun DrawScope.drawWallpaper(artwork: WallpaperSet, privateMode: Boolean) {
    if (size.isEmpty()) return
    when (artwork) {
        WallpaperSet.DUSK -> drawRain(privateMode)
        WallpaperSet.MOUNTAINS -> drawLake(privateMode)
    }
}

private fun DrawScope.drawLake(night: Boolean) {
    val w = size.width
    val h = size.height
    val horizon = h * .685f
    val sky = if (night) listOf(Color(0xFF0C142F), Color(0xFF28385C), Color(0xFF926C89))
        else listOf(Color(0xFF154C70), Color(0xFF487E9F), Color(0xFFF4BC91))
    drawRect(Brush.verticalGradient(sky, endY = horizon))
    val random = Random(23)
    if (night) repeat(75) {
        drawCircle(Color.White.copy(alpha = random.nextFloat() * .6f + .2f),
            (.25f + random.nextFloat() * .65f).dp.toPx(), Offset(w * random.nextFloat(), h * random.nextFloat() * .5f))
    }
    val sun = Offset(w * .72f, h * .59f)
    val radius = size.minDimension * .059f
    drawCircle(Brush.radialGradient(listOf(Color(0x77FFF0B7), Color.Transparent), sun, radius * 4),
        radius * 4, sun)
    drawCircle(if (night) Color(0xFFE9EFFB) else Color(0xFFFFEDC7), radius, sun)
    fun ridge(color: Color, vararg points: Pair<Float, Float>) {
        val path = Path()
        path.moveTo(0f, h)
        for ((x, y) in points) path.lineTo(x * w, y * h)
        path.lineTo(w, h)
        path.close()
        drawPath(path, color)
    }
    ridge(if (night) Color(0xFF42456A) else Color(0xFF768AA1), 0f to .54f, .08f to .56f,
        .17f to .527f, .23f to .565f, .32f to .585f, .42f to .55f, .54f to .598f,
        .63f to .612f, .72f to .642f, .89f to .56f, 1f to .584f)
    ridge(if (night) Color(0xFF243451) else Color(0xFF456C87), 0f to .568f, .13f to .595f,
        .2f to .589f, .39f to .641f, .55f to .633f, .67f to .66f, .84f to .632f,
        .95f to .58f, 1f to .566f)
    val water = if (night) listOf(Color(0xFF50537A), Color(0xFF101D32))
        else listOf(Color(0xFF96ADC0), Color(0xFF225776))
    drawRect(Brush.verticalGradient(water, horizon, h), Offset(0f, horizon), Size(w, h - horizon))
    repeat(130) {
        val t = random.nextFloat()
        val x = sun.x + (random.nextFloat() - .5f) * radius * (2f + 2f * t)
        val y = horizon + t * (h - horizon)
        drawLine(Color(0xFFFDE6C6).copy(alpha = .36f * (1f - t)), Offset(x, y),
            Offset(x + radius * random.nextFloat(), y), 1.dp.toPx())
    }
    val forest = if (night) Color(0xFF101B2D) else Color(0xFF193E51)
    fun shore(x: Float) = .588f + x * .26f + .009f * sin(x * 13f)
    val edge = Path().apply {
        moveTo(0f, .79f * h)
        for (i in 0..120) {
            val x = i / 196f
            lineTo(x * w, shore(x) * h)
        }
        quadraticTo(.38f * w, .76f * h, 0f, .79f * h)
        close()
    }
    drawPath(edge, forest)
    val trees = Path()
    val count = (w / 4.dp.toPx()).toInt().coerceAtLeast(36)
    repeat(count) {
        val x = it * .59f / count
        val base = (shore(x) + .008f) * h
        val height = (.04f + .16f * random.nextFloat()) * size.minDimension * (1f - 1.53f * x)
        val center = x * w
        for (branch in 0..3) {
            val width = height * (.08f + branch * .035f)
            val top = base - height * (1f - branch * .19f)
            trees.moveTo(center, top)
            trees.lineTo(center + width, top + .43f * height)
            trees.lineTo(center - width, top + .43f * height)
            trees.close()
        }
    }
    drawPath(trees, forest)
    ridge(forest, 0f to .85f, .28f to .91f, .54f to .94f, .74f to .88f,
        .8f to .869f, .93f to .80f, 1f to .77f)
}
