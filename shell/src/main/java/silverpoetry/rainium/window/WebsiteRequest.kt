package silverpoetry.rainium.window

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import silverpoetry.rainium.browser.SiteFeature
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import silverpoetry.rainium.design.BrowserPalette
import silverpoetry.rainium.design.RainTheme
import silverpoetry.rainium.design.browserVerticalScroll
import java.util.function.BiConsumer
import kotlin.math.roundToInt

/** A presentation only. Chromium owns the request, its lifetime and OS grants. */
class WebsiteRequest(
    activity: Activity, miuix: Boolean, privateMode: Boolean, message: String, originEnd: Int, feature: SiteFeature?,
    deny: String, once: String, allow: String, accuracy: Int, guard: Long,
    private val filtered: Runnable, answer: BiConsumer<Int, Boolean>,
) : ComponentDialog(activity) {
    private var blocked = false

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) blocked = false
        if (!blocked && event.flags and (MotionEvent.FLAG_WINDOW_IS_OBSCURED or
                MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED) != 0) {
            blocked = true
            filtered.run()
        }
        return blocked || super.dispatchTouchEvent(event)
    }

    init {
        val density = activity.resources.displayMetrics.density
        val width = activity.window.decorView.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
        val tablet = width / density >= 600
        val compact = activity.resources.configuration.screenHeightDp < 390
        val view = ComposeView(activity)
        view.setContent {
            RainTheme {
                BrowserPalette(miuix, PrivateBrowserColors.takeIf { privateMode }) {
                    RequestCard(message, originEnd, feature, deny, once, allow, accuracy, guard, answer)
                }
            }
        }
        setContentView(view)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(.18f)
            if (privateMode) addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            val margin = (12 * density).roundToInt()
            setLayout(minOf((420 * density).roundToInt(), (width - 2 * margin).coerceAtLeast(1)),
                WindowManager.LayoutParams.WRAP_CONTENT)
            if (miuix && !tablet && !compact) {
                setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                attributes = attributes.apply { y = margin }
            } else setGravity(Gravity.CENTER)
        }
    }
}

@Composable
private fun RequestCard(message: String, originEnd: Int, feature: SiteFeature?, deny: String, once: String,
    allow: String, accuracy: Int, guard: Long, answer: BiConsumer<Int, Boolean>) {
    var precise by remember { mutableStateOf(accuracy == 1) }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        delay(guard)
        ready = true
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val quiet = colors.onSurface.copy(alpha = .065f)
    val choices = listOf(0 to if (deny == "一律不允许" || deny == "屏蔽") "拒绝" else deny, 1 to once,
        2 to if (allow == "在访问期间允许") "访问时允许" else allow).filter { it.second.isNotEmpty() }
    Surface(shape = RoundedCornerShape(28.dp), color = colors.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().browserVerticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Only abbreviate the ordinary, single-origin requests. Chromium
            // supplies the security-formatted origin, including nonstandard ports.
            val title = when (feature) {
                SiteFeature.LOCATION -> "允许获取位置吗？"
                SiteFeature.CAMERA -> "允许使用摄像头吗？"
                SiteFeature.MICROPHONE -> "允许使用麦克风吗？"
                SiteFeature.NOTIFICATIONS -> "允许发送通知吗？"
                SiteFeature.CLIPBOARD -> "允许读取剪贴板吗？"
                else -> null
            }
            val short = title != null && originEnd in 1 until message.length &&
                message.substring(originEnd).trimStart().startsWith("想")
            val originStyle = type.bodyMedium.copy(fontFeatureSettings = "'liga' 0, 'clig' 0",
                textDirection = TextDirection.Content)
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (feature != null) {
                    Box(Modifier.size(40.dp).background(quiet, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(feature.symbol, null, Modifier.size(22.dp), tint = colors.onSurface)
                    }
                }
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() },
                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (short) {
                        Text(checkNotNull(title), style = type.titleMedium, fontWeight = FontWeight.Medium)
                        Text(message.substring(0, originEnd), style = originStyle, color = colors.onSurfaceVariant)
                    } else {
                        Text(message, style = originStyle.copy(fontSize = type.titleMedium.fontSize),
                            fontWeight = FontWeight.Medium, color = colors.onSurface)
                    }
                }
            }
            if (accuracy >= 0) {
                Row(Modifier.fillMaxWidth().selectableGroup().background(quiet, CircleShape).padding(3.dp)) {
                    listOf("大致位置", "精确位置").forEachIndexed { index, label ->
                        val active = precise == (index == 1)
                        Box(Modifier.weight(1f).clip(CircleShape)
                            .background(if (active) colors.surfaceContainerLowest else androidx.compose.ui.graphics.Color.Transparent)
                            .selectable(active, role = Role.RadioButton) { if (ready) precise = index == 1 }
                            .heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                            Text(label, color = if (active) colors.onSurface else colors.onSurfaceVariant,
                                style = type.bodyMedium, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            @Composable fun button(choice: Pair<Int, String>, modifier: Modifier) {
                val (id, label) = choice
                val highlight = id == if (once.isEmpty()) 2 else 1
                Box(modifier.clip(CircleShape).background(if (highlight) colors.primary.copy(alpha = .09f) else quiet)
                    .clickable(role = Role.Button) {
                        if (ready) {
                            ready = false
                            answer.accept(id, precise)
                        }
                    }.heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center) {
                    Text(label, color = if (highlight) colors.primary else colors.onSurface, style = type.labelLarge,
                        textAlign = TextAlign.Center)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val fontScale = LocalDensity.current.fontScale
                val needed = (choices.maxOf { it.second.length } * 15 + 18).coerceAtLeast(92)
                if (maxWidth / fontScale < (choices.size * needed).dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        choices.forEach { button(it, Modifier.fillMaxWidth()) }
                    }
                } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { button(it, Modifier.weight(1f)) }
                }
            }
        }
    }
}
