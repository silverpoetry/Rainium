package silverpoetry.rainium.window

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import silverpoetry.rainium.design.LocalMiuix
import silverpoetry.rainium.design.R as Icons
import androidx.compose.material3.Icon

/** The same index is used for search results, phone navigation and the tablet master pane. */
@Composable
internal fun SettingIndexRow(page: SettingPage?, value: String?, current: Boolean, arrow: Boolean, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val miuix = LocalMiuix.current
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .background(if (current) colors.primaryContainer else Color.Transparent)
        .semantics { if (!arrow) selected = current }
        .clickable(role = Role.Button, onClick = open)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (miuix) SettingBadge(page)
        else Icon(painterResource(page?.icon ?: R.drawable.ic_page), null, Modifier.size(24.dp), tint = colors.primary)
        Spacer(Modifier.width(16.dp))
        Text(page?.title ?: "关于与诊断", Modifier.weight(1f), color = colors.onSurface,
            style = if (miuix) MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium) else MaterialTheme.typography.titleMedium)
        if (!value.isNullOrBlank() && LocalDensity.current.fontScale <= 1.24f && arrow) {
            Text(value, Modifier.padding(start = 8.dp).widthIn(max = 96.dp), color = colors.onSurface.copy(alpha = .46f),
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        }
        if (arrow) Icon(painterResource(Icons.drawable.ic_arrow), null, Modifier.padding(start = 6.dp).size(16.dp),
            tint = colors.onSurface.copy(alpha = .32f))
    }
}

/** All paths use the same 28 unit grid and optical stroke. No bitmaps or theme-dependent tint. */
@Composable
private fun SettingBadge(page: SettingPage?) {
    val fill = when (page) {
        SettingPage.EXTENSIONS -> Color(0xFF14B7AE)
        SettingPage.GUIDE -> Color(0xFF508AFF)
        SettingPage.BARS -> Color(0xFF7667EE)
        SettingPage.WEB, SettingPage.SEARCH -> Color(0xFF4B80F7)
        SettingPage.ACCESSIBILITY -> Color(0xFF3684DC)
        SettingPage.VIDEO -> Color(0xFFFF8246)
        SettingPage.DATA -> Color(0xFF5CC955)
        SettingPage.UPDATES -> Color(0xFF408BFF)
        SettingPage.LICENSES, null -> Color(0xFF909EAF)
    }
    Canvas(Modifier.size(28.dp)) {
        scale(size.width / 28f, pivot = Offset.Zero) {
            val white = Color.White
            val stroke = Stroke(1.95f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val center = Offset(14f, 14f)
            fun line(x: Float, y: Float, u: Float, v: Float) =
                drawLine(white, Offset(x, y), Offset(u, v), stroke.width, cap = StrokeCap.Round)
            drawRoundRect(fill, size = Size(28f, 28f), cornerRadius = CornerRadius(8f))
            when (page) {
                SettingPage.BARS -> {
                    drawRoundRect(white, Offset(7f, 5f), Size(14f, 7f), CornerRadius(2f))
                    drawPath(Path().apply {
                        moveTo(7.5f, 13.4f); lineTo(20.5f, 13.4f)
                        quadraticTo(20.5f, 15.6f, 16f, 16f); lineTo(15.7f, 22f)
                        quadraticTo(14f, 24.7f, 12.3f, 22f); lineTo(12f, 16f)
                        quadraticTo(7.5f, 15.6f, 7.5f, 13.4f); close()
                    }, white)
                }
                SettingPage.GUIDE -> {
                    drawCircle(white, 8.7f, center, style = stroke)
                    drawPath(Path().apply {
                        moveTo(19.2f, 8.8f); lineTo(16.1f, 16.1f); lineTo(8.8f, 19.2f)
                        lineTo(11.9f, 11.9f); close()
                    }, white)
                    drawCircle(fill, 1.15f, center)
                }
                SettingPage.EXTENSIONS -> {
                    for (left in listOf(5.5f, 15.5f)) for (top in listOf(5.5f, 15.5f)) {
                        if (left > 10f && top < 10f) {
                            line(19f, 5.7f, 19f, 12.1f); line(15.8f, 8.9f, 22.2f, 8.9f)
                        } else drawRoundRect(white, Offset(left, top), Size(7f, 7f), CornerRadius(2f))
                    }
                }
                SettingPage.ACCESSIBILITY -> {
                    drawCircle(white, 2.45f, Offset(14f, 6.7f))
                    line(5.8f, 10.1f, 14f, 11.2f)
                    line(14f, 11.2f, 22.2f, 10.1f)
                    line(14f, 11.2f, 14f, 15.8f)
                    line(14f, 15.8f, 9.5f, 23f)
                    line(14f, 15.8f, 18.5f, 23f)
                }
                SettingPage.SEARCH -> {
                    drawCircle(white, 6.5f, Offset(12.4f, 12.4f), style = stroke)
                    line(17.3f, 17.3f, 22f, 22f)
                }
                SettingPage.WEB -> {
                    drawCircle(white, 8f, center, style = stroke)
                    drawOval(white, Offset(10.6f, 6f), Size(6.8f, 16f), style = stroke)
                    line(6f, 14f, 22f, 14f)
                }
                SettingPage.VIDEO -> {
                    drawRoundRect(white, Offset(5f, 7f), Size(18f, 14f), CornerRadius(3.2f), style = stroke)
                    drawPath(Path().apply {
                        moveTo(12f, 10.2f); lineTo(18f, 14f); lineTo(12f, 17.8f); close()
                    }, white)
                }
                SettingPage.DATA -> {
                    drawPath(Path().apply {
                        moveTo(14f, 5f); lineTo(21.3f, 7.8f); lineTo(21.3f, 13f)
                        quadraticTo(21.3f, 19.8f, 14f, 23f); quadraticTo(6.7f, 19.8f, 6.7f, 13f)
                        lineTo(6.7f, 7.8f); close()
                    }, white, style = stroke)
                    line(10.5f, 13.6f, 13f, 16f); line(13f, 16f, 17.6f, 11.6f)
                }
                SettingPage.UPDATES -> {
                    drawCircle(white, 8.4f, center, style = stroke)
                    line(14f, 18.5f, 14f, 9.5f); line(10f, 13.5f, 14f, 9.5f); line(14f, 9.5f, 18f, 13.5f)
                }
                SettingPage.LICENSES -> {
                    drawRoundRect(white, Offset(7f, 5.5f), Size(14f, 17f), CornerRadius(2.5f), style = stroke)
                    line(10.8f, 10f, 17.2f, 10f); line(10.8f, 14f, 17.2f, 14f); line(10.8f, 18f, 14.5f, 18f)
                }
                null -> {
                    drawCircle(white, 8f, center, style = stroke)
                    drawCircle(white, 1.2f, Offset(14f, 10f)); line(14f, 14f, 14f, 18f)
                }
            }
        }
    }
}
