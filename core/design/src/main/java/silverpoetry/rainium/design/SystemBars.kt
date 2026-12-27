package silverpoetry.rainium.design

import android.graphics.Color
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.core.view.WindowCompat

/** Backgrounds reach the window edges. Each screen applies safe insets to its controls. */
@Suppress("DEPRECATION")
fun Window.useTransparentSystemBars() {
    WindowCompat.setDecorFitsSystemWindows(this, false)
    statusBarColor = Color.TRANSPARENT
    navigationBarColor = Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= 28) {
        attributes = attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30)
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        navigationBarDividerColor = Color.TRANSPARENT
    }
    if (Build.VERSION.SDK_INT >= 29) {
        isStatusBarContrastEnforced = false
        isNavigationBarContrastEnforced = false
    }
}

/** true selects dark glyphs for a light background. Bar visibility belongs to fullscreen mode. */
fun Window.applySystemBarAppearance(darkStatusGlyphs: Boolean, darkNavigationGlyphs: Boolean) {
    val controller = WindowCompat.getInsetsController(this, decorView)
    controller.isAppearanceLightStatusBars = darkStatusGlyphs
    controller.isAppearanceLightNavigationBars = darkNavigationGlyphs
}
