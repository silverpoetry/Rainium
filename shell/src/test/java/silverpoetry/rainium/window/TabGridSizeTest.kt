package silverpoetry.rainium.window

import org.junit.Assert.*
import org.junit.Test

class TabGridSizeTest {
    @Test fun smallWindowsKeepTwoRowsAboveTheAddButton() {
        for ((width, height) in listOf(320 to 444, 360 to 525, 390 to 780, 430 to 635,
            600 to 750, 840 to 540, 1024 to 493, 1320 to 588)) {
            for (ratio in listOf(.34f, .8f, 1.6f, 2.4f)) {
                val grid = TabGridSize.fit(width.toFloat(), height.toFloat(), ratio)
                with(TabGridSize) {
                    val usable = (width - edge * 2 - spacing * (grid.columns - 1f)) / grid.columns - 2 * inset
                    val preview = usable / grid.previewRatio
                    val rows = (preview + heading + inset + edge) * 2 + 110f
                    assertTrue("$width × $height > $rows", rows <= height + .5f)
                    assertTrue(preview in 55f..224.1f)
                }
            }
        }
    }

    @Test fun columnsMatchAvailableSpaceAndCompactModeHasNoDivisionByZero() {
        for ((width, cols) in listOf(0 to 1, 295 to 1, 308 to 2, 431 to 2, 600 to 3, 840 to 4, 1010 to 5, 1200 to 6)) {
            val result = TabGridSize.fit(width.toFloat(), 0f, 0f)
            assertEquals(cols, result.columns)
            assertTrue(result.previewRatio.isFinite() && result.previewRatio > 0)
        }
    }

    @Test fun bothDirectionsHaveIdenticalDismissalAndFlingRules() {
        for (dp in listOf(1f, 2.75f, 3f)) for (direction in listOf(-1f, 1f)) {
            fun swipe(amount: Int, speed: Int, vertical: Int = 0) = TabDismissPolicy.commit(
                direction * dp * amount, direction * dp * speed, dp * vertical, 170 * dp, dp)
            assertFalse(swipe(12, 1500))
            assertFalse(swipe(47, 300))
            assertFalse(swipe(100, -1300))
            assertFalse(swipe(41, 990, 1500))
            assertTrue(swipe(40, 1000))
            assertTrue(swipe(67, 0))
            assertFalse(TabDismissPolicy.horizontal(direction * 11f, 13f, 7f))
            assertTrue(TabDismissPolicy.horizontal(direction * 20f, 6f, 7f))
        }
    }
}
