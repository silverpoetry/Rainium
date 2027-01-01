package silverpoetry.rainium.scanner

import org.junit.Assert.*
import org.junit.Test

class MeteringTest {
    private val sensor = SensorArea(32, 16, 4000, 3000)

    @Test fun centerCropAndTouchCompensateSensorRotation() {
        val crop = sensor.crop(2f)
        assertEquals(SensorArea(1032, 766, 2000, 1500), crop)
        fun tap(x: Float, y: Float, angle: Int) = crop.meter(x, y, 400, 800, 1280, 720, angle)
        val center = tap(200f, 400f, 90)
        assertEquals(center, tap(200f, 400f, 0))
        assertTrue(tap(40f, 400f, 90).top > center.top)
        assertTrue(tap(40f, 400f, 270).top < center.top)
        assertTrue(tap(40f, 400f, 180).left > center.left)
        assertTrue(tap(40f, 400f, 0).left < center.left)
    }

    @Test fun cornersStayWithinTheActiveArrayAtEveryOrientationAndZoom() {
        for (angle in listOf(0, 90, 180, 270)) for (factor in listOf(1f, 2.3f, 8f)) {
            val crop = sensor.crop(factor)
            for (x in listOf(0f, 844f)) for (y in listOf(0f, 390f)) {
                val zone = crop.meter(x, y, 844, 390, 1280, 720, angle)
                assertTrue(zone.left >= crop.left && zone.top >= crop.top)
                assertTrue(zone.left + zone.width <= crop.left + crop.width)
                assertTrue(zone.top + zone.height <= crop.top + crop.height)
            }
        }
    }
}
