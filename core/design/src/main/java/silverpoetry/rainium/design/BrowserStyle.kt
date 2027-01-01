package silverpoetry.rainium.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDark
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLight

val LocalMiuix = staticCompositionLocalOf { false }

/** Keep the composition tree stable across a live theme change. The window,
 * tabs, navigation stack and any open editor belong to the browser. */
@Composable
fun BrowserStyle(miuix: Boolean, privateColors: ColorScheme?, popupBlur: Boolean = true, content: @Composable () -> Unit) {
    BrowserPalette(miuix, privateColors) {
        BrowserOverlayHost(popupBlur) { CommandMenuHost(popupBlur, content) }
    }
}

/** A local preview needs the same glass material and text colors as the real tab,
 * without another window, overlay host, or command menu. */
@Composable
fun BrowserPalette(miuix: Boolean, privateColors: ColorScheme?,
    dark: Boolean = isSystemInDarkTheme() || privateColors != null, content: @Composable () -> Unit) {
    val original = MaterialTheme.colorScheme
    val palette = remember(dark, privateColors) {
        when {
            privateColors != null -> miuixDark(
                primary = privateColors.primary, onPrimary = privateColors.onPrimary,
                background = privateColors.surfaceContainerLow, onBackground = privateColors.onSurface,
                surface = privateColors.surfaceContainerLowest, onSurface = privateColors.onSurface,
                surfaceContainer = privateColors.surfaceContainer, onSurfaceSecondary = privateColors.onSurfaceVariant, onSurfaceVariantSummary = privateColors.onSurfaceVariant)
            dark -> miuixDark(background = Color.Black, surface = Color(0xFF1C1C1E),
                surfaceContainer = Color(0xFF2C2C2E), surfaceContainerHigh = Color(0xFF303032),
                surfaceContainerHighest = Color(0xFF3B3B3D), onSurfaceVariantSummary = Color(0xFFB3B3B5))
            else -> miuixLight(background = Color(0xFFF3F3F3), surface = Color.White,
                surfaceContainer = Color(0xFFEFEFEF), surfaceContainerHigh = Color(0xFFECECEC),
                surfaceContainerHighest = Color(0xFFE5E5E5), onSurfaceVariantSummary = Color(0xFF666666))
        }
    }
    val scheme = remember(original, miuix, privateColors, palette, dark) {
        privateColors ?: if (miuix) palette.material(dark) else if (dark && original.surface.luminance() > .5f) darkColorScheme() else original
    }
    CompositionLocalProvider(LocalMiuix provides miuix) {
        MiuixTheme(colors = palette) {
            val originalType = MaterialTheme.typography
            val type = MiuixTheme.textStyles
            val typography = remember(miuix, originalType, type) {
                if (!miuix) originalType else originalType.copy(
                    titleMedium = type.headline1, titleSmall = type.body1,
                    bodyLarge = type.main, bodyMedium = type.body1, bodySmall = type.body2,
                    labelLarge = type.body1, labelMedium = type.body2, labelSmall = type.footnote1,
                )
            }
            MaterialTheme(colorScheme = scheme, typography = typography, content = content)
        }
    }
}

/** Map content not owned by a preference row (including feature modules
 * and dialogs) to the same neutral surfaces and accents as the chosen skin. */
private fun Colors.material(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val accent = lerp(surface, primary, if (dark) .22f else .10f)
    val quiet = onSurfaceVariantSummary
    return base.copy(
        primary = primary, onPrimary = onPrimary,
        primaryContainer = accent, onPrimaryContainer = onSurface,
        secondary = primary, onSecondary = onPrimary,
        secondaryContainer = accent, onSecondaryContainer = onSurface,
        tertiary = primary, onTertiary = onPrimary,
        tertiaryContainer = accent, onTertiaryContainer = onSurface,
        surfaceTint = Color.Transparent, background = background, onBackground = onBackground,
        surface = surface, onSurface = onSurface, surfaceVariant = surfaceVariant, onSurfaceVariant = quiet,
        surfaceContainerLowest = surface, surfaceContainerLow = background, surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh, surfaceContainerHighest = surfaceContainerHighest,
        outline = quiet, outlineVariant = lerp(surface, onSurface, .16f),
        error = error, onError = onError, errorContainer = errorContainer, onErrorContainer = onErrorContainer,
    )
}

@Composable
fun PreferenceHeading(title: String, modifier: Modifier = Modifier) = SmallTitle(
    text = title, modifier = modifier.semantics { heading() },
    textColor = if (MaterialTheme.colorScheme.surface.luminance() > .5f) Color(0xFF8088A2) else Color(0xFFA0A8BD),
    insideMargin = PaddingValues(start = 16.dp, bottom = 13.dp))

@Composable
fun MiuixPreferenceGroup(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (!title.isNullOrEmpty()) PreferenceHeading(title)
        Card(Modifier.fillMaxWidth(), cornerRadius = if (title.isNullOrEmpty()) 20.dp else 16.dp,
            colors = CardDefaults.defaultColors(color = MaterialTheme.colorScheme.surfaceContainerLowest,
                contentColor = MaterialTheme.colorScheme.onSurface),
            insideMargin = PaddingValues(0.dp), content = content)
    }
}

@Composable
fun MiuixToggle(
    title: String, description: String?, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit,
) {
    SwitchPreference(checked = checked, onCheckedChange = change, title = title, summary = description,
        enabled = enabled, insideMargin = PreferencePadding)
}

private val PreferencePadding = PaddingValues(16.dp)

@Composable
fun MiuixLink(
    title: String, description: String?, enabled: Boolean = true, arrow: Boolean = true, current: Boolean = false,
    action: () -> Unit,
) {
    if (arrow) ArrowPreference(title = title, summary = description, enabled = enabled,
        insideMargin = PreferencePadding, onClick = action)
    else BasicComponent(title = title, summary = description, enabled = enabled, onClick = action,
        modifier = Modifier.semantics { selected = current }.then(
            if (current) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier),
        insideMargin = PreferencePadding)
}

@Composable
fun MiuixChoice(
    title: String, entries: List<String>, index: Int, enabled: Boolean = true, onChoice: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    GlassDropdownPreference(items = entries, selectedIndex = index, title = title,
        backdrop = overlayBackdrop(modal = false, active = expanded), onExpandedChange = { expanded = it },
        insideMargin = PreferencePadding, enabled = enabled, showValue = true, onSelectedIndexChange = onChoice)
}

@Composable
fun PreferenceSlider(value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier, enabled: Boolean = true, steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null) {
    if (LocalMiuix.current) top.yukonga.miuix.kmp.basic.Slider(value = value, onValueChange = onChange,
        enabled = enabled, valueRange = range, modifier = modifier.heightIn(min = 48.dp),
        steps = steps, onValueChangeFinished = onValueChangeFinished)
    else Slider(value, onChange, enabled = enabled, valueRange = range, modifier = modifier,
        steps = steps, onValueChangeFinished = onValueChangeFinished)
}


/** Tonal sections belong to the dialog body. Keep actions and scrolling in the host. */
@Composable
fun DialogGroup(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (LocalMiuix.current) {
        Card(Modifier.fillMaxWidth(), cornerRadius = 18.dp,
            colors = CardDefaults.defaultColors(
                color = when {
                    LocalSheet.current -> colors.surfaceContainerLowest
                    colors.surface.luminance() < .5f -> colors.surfaceContainerHighest
                    else -> colors.surfaceContainerLow
                },
                contentColor = colors.onSurface), insideMargin = PaddingValues(0.dp), content = content)
    } else {
        Surface(shape = MaterialTheme.shapes.large,
            color = if (LocalSheet.current) colors.surfaceContainerLowest else colors.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
fun DiagnosticsInfo(entries: List<String>, mark: @Composable () -> Unit) {
    val type = MaterialTheme.typography
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            mark()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                entries.getOrNull(0)?.let { Text(it, color = scheme.onSurface,
                    style = type.titleMedium.copy(fontWeight = FontWeight.SemiBold)) }
                entries.getOrNull(1)?.let { Text(it, color = scheme.onSurfaceVariant, style = type.bodyMedium) }
            }
        }
        if (entries.size > 2) DialogGroup {
            entries.forEachIndexed { index, text ->
                if (index < 2) return@forEachIndexed
                if (index > 2) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = scheme.outlineVariant)
                Column(Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(when (index) {
                        2 -> "内核版本"
                        3 -> "系统与设备"
                        else -> "进程退出记录"
                    },
                        modifier = Modifier.semantics { heading() }, color = scheme.onSurface,
                        style = type.titleSmall.copy(fontWeight = FontWeight.Medium))
                    Text(text, color = scheme.onSurfaceVariant,
                        style = type.bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp))
                }
            }
        }
    }
}
