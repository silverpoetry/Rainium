package silverpoetry.rainium.chromium

import org.junit.Assert.*
import org.junit.Test

class SourceCoverTest {
    private val green = 0xff193c40.toInt()
    private val page = 0xfff3f7f5.toInt()

    private fun solid(color: Int) = IntArray(SourceCover.WIDTH * SourceCover.HEIGHT) { color }

    @Test fun interruptedReadDoesNotPublishTheCanvasOrPreventAnotherAttempt() {
        val palette = SourceCover()
        palette.resolve(400, 800, page, true, { it(null) }) { assertNull(it) }
        palette.resolve(400, 800, page, false, { it(solid(green)) }) { assertEquals(green, it) }
        palette.resolve(400, 800, page, true, { it(null) }) { assertEquals(green, it) }
        palette.resolve(400, 800, page, true, { it(solid(green + 1)) }) { assertEquals(green + 1, it) }
    }

    @Test fun twoReadersShareTheSameDelayedBandEvenAfterTheHomeDeadline() {
        val palette = SourceCover()
        var pending: ((IntArray?) -> Unit)? = null
        val received = mutableListOf<Int?>()
        palette.resolve(400, 800, page, true, { pending = it }) { received.add(it) }
        palette.resolve(400, 800, page, true, { fail("Second read") }) { received.add(it) }
        assertTrue(received.isEmpty())
        checkNotNull(pending)(solid(green))
        assertEquals(listOf(green, green), received)
    }

    @Test fun compositorClearColorNeedsConfirmationButWhitePagesStayWhite() {
        val palette = SourceCover()
        palette.resolve(400, 800, page, true, { it(solid(-1)) }) { assertNull(it) }
        palette.resolve(400, 800, page, true, { it(solid(green)) }) { assertEquals(green, it) }
        palette.reset()
        palette.resolve(400, 800, page, true, { it(solid(-1)) }) { assertNull(it) }
        palette.resolve(400, 800, page, true, { it(solid(-1)) }) { assertEquals(-1, it) }
        palette.resolve(400, 800, page, true, { fail("Already confirmed") }) { assertEquals(-1, it) }
    }

    @Test fun rejectedBandIsNotResampledAfterEveryTap() {
        val palette = SourceCover()
        val stripes = IntArray(SourceCover.WIDTH * SourceCover.HEIGHT) { if (it % 2 == 0) green else page }
        palette.resolve(400, 800, page, true, { it(stripes) }) { assertEquals(page, it) }
        palette.resolve(400, 800, page, true, { fail("Unexpected readback") }) { assertEquals(page, it) }
    }

    @Test fun acceptsSmoothAndSolidCoversButRejectsContentAndThinRules() {
        val n = SourceCover.WIDTH
        val rows = IntArray(n * 2) { green + (it % n - 14) * 0x010000 }
        assertEquals(green, SourceCover.representative(rows))
        assertEquals(green, SourceCover.representative(IntArray(n * 2) { green }))
        assertNull(SourceCover.representative(IntArray(n * 2) { if (it % 2 == 0) green else page }))
        assertNull(SourceCover.representative(IntArray(n * 2) { if (it < n) green else page }))
        assertNull(SourceCover.representative(IntArray(n * 2)))
    }

    @Test fun coverAndScrolledHeaderAreIndependentAndNotReadOnEachGesture() {
        val hero = SourceCover()
        val sticky = SourceCover()
        var reads = 0
        fun query(cache: SourceCover, base: Int, expected: Int, loading: Boolean = false) {
            cache.resolve(1100, 800, base, !loading, { reads++; it(solid(expected)) }) {
                assertEquals(expected, it)
            }
        }
        query(hero, page, green, loading = true)
        query(hero, page, green)
        repeat(30) {
            query(sticky, page, green + 1)
            query(hero, page, green)
        }
        assertEquals(3, reads)
        query(sticky, green, page)
        assertEquals(4, reads)
    }

    @Test fun aReplyFromAnotherDocumentCannotOverpaintTheCurrentOne() {
        val palette = SourceCover()
        var pending: ((IntArray?) -> Unit)? = null
        palette.resolve(400, 800, page, true, { pending = it }) { assertNull(it) }
        palette.reset()
        palette.resolve(400, 800, page, true, { it(solid(green)) }) { assertEquals(green, it) }
        checkNotNull(pending)(solid(page))
        palette.resolve(400, 800, page, true, { fail("Unexpected readback") }) { assertEquals(green, it) }
    }
}
