package silverpoetry.rainium.browser

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class HomePlacementTest {
    @Test fun originalOrderAndDeviceIsolation() {
        val blocks = HomeBlock.entries
        val sizes = intArrayOf(90, 60, 110)
        fun positions(layout: HomeLayout, kind: ToolbarKind) =
            HomePlacement.positions(blocks, sizes, 600, 50, 20, layout.anchors[kind].orEmpty())
        val original = HomeLayout()
        val moved = original.place(ToolbarKind.PHONE, HomeBlock.CLOCK, 1001)
        assertArrayEquals(intArrayOf(50, 160, 240), positions(moved, ToolbarKind.TABLET))
        assertArrayEquals(intArrayOf(510, 160, 240), positions(moved, ToolbarKind.PHONE))
        assertEquals(original, moved.resetPlacement(ToolbarKind.PHONE))
    }

    @Test fun freeSpaceSnapsAndUnrelatedItemsStayInPlace() {
        val blocks = HomeBlock.entries
        val sizes = intArrayOf(90, 60, 110)
        val phone = ToolbarKind.PHONE
        val original = HomeLayout().place(ToolbarKind.TABLET, HomeBlock.CLOCK, 820)
        fun drag(y: Int) = HomePlacement.drop(original, phone, HomeBlock.CLOCK, y.toFloat(),
            blocks, sizes, 600, 50, 20, 24)
        assertSame(original, drag(98))
        assertEquals(drag(490), drag(492))
        val lower = drag(490)
        assertEquals(original.anchors[ToolbarKind.TABLET], lower.anchors[ToolbarKind.TABLET])
        fun y(model: HomeLayout) = HomePlacement.positions(blocks, sizes, 600, 50, 20, model.anchors.getValue(phone))
        assertArrayEquals(intArrayOf(456, 160, 240), y(lower))
        val across = y(drag(220))
        assertTrue(across[1] < across[0])
        assertEquals(240, across[2])
    }

    @Test fun enteringTheSameGridSlotAtDifferentSpeedsDoesNotNudgeTheStack() {
        val heights = intArrayOf(311, 169, 231)
        val blocks = HomeBlock.entries
        val kind = ToolbarKind.PHONE
        fun drag(top: Int) = HomePlacement.drop(HomeLayout(), kind, HomeBlock.CLOCK, top + 155.5f,
            blocks, heights, 1800, 274, 75, 70)
        // The last neighbour ends at 1135. Row 17 is at 1190, just short of
        // the required 75 px gap. Its entire touch interval must use the free edge.
        val model = drag(1190)
        for (top in 1155..1224) assertEquals("entry y=$top", model, drag(top))
        val y = HomePlacement.positions(blocks, heights, 1800, 274, 75, model.anchors.getValue(kind))
        assertEquals(660, y[1])
        assertEquals(904, y[2])
        assertTrue(y[0] >= 1210)
    }

    @Test fun packedLastRowUsesTheAvailablePixelsRatherThanPushingOneMoreGridLine() {
        val heights = intArrayOf(311, 169, 231)
        val kind = ToolbarKind.PHONE
        val blocks = HomeBlock.entries
        val initial = HomeLayout()
        fun position(model: HomeLayout) = HomePlacement.positions(blocks, heights, 1376, 132, 76,
            model.anchors[kind].orEmpty())
        assertArrayEquals(intArrayOf(132, 519, 764), position(initial))
        val moved = HomePlacement.drop(initial, kind, HomeBlock.CLOCK, 1220.5f,
            blocks, heights, 1376, 132, 76, 70)
        val y = position(moved)
        // The 647 dp high phone window has a six-pixel shortage. Snapping to
        // 1050 would shift both neighbours by 21 px instead of six.
        assertTrue(kotlin.math.abs(y[0] - 1065) <= 1)
        assertTrue(kotlin.math.abs(y[1] - 513) <= 1)
        assertTrue(kotlin.math.abs(y[2] - 758) <= 1)
        val again = HomePlacement.drop(moved, kind, HomeBlock.SEARCH, 397f,
            blocks, heights, 1376, 132, 76, 70)
        assertEquals(y[2], position(again)[2])
        assertEquals(y[0], position(again)[0])
    }

    @Test fun tabletClockPassingSearchNeverMovesTheNextRowByARoundingPixel() {
        val blocks = HomeBlock.entries
        val sizes = intArrayOf(147, 80, 112)
        val kind = ToolbarKind.TABLET
        // At height 1189 the clock needs centre 427. The two nearest
        // persisted anchors round to 426 and 428, on either side of the gap.
        for (height in 1189..2230) {
            val model = HomePlacement.drop(HomeLayout(), kind, HomeBlock.CLOCK, 491f,
                blocks, sizes, height, 238, 36, 33, insertion = 1)
            val actual = HomePlacement.positions(blocks, sizes, height, 238, 36, model.anchors.getValue(kind))
            assertTrue(actual[1] + sizes[1] + 36 <= actual[0])
            assertTrue(actual[0] + sizes[0] + 36 <= actual[2])
            assertEquals("height=" + height, 537, actual[2])
        }
    }

    @Test fun packedRowsCanSwapInBothDirectionsAndKeepHiddenPreferences() {
        val kind = ToolbarKind.TABLET
        val original = HomeLayout()
        val blocks = HomeBlock.entries
        val heights = intArrayOf(60, 60, 60)
        val down = HomePlacement.drop(original, kind, HomeBlock.CLOCK, 200f, blocks, heights, 200, 0, 10, 24)
        fun y(model: HomeLayout) = HomePlacement.positions(blocks, heights, 200, 0, 10, model.anchors.getValue(kind))
        assertArrayEquals(intArrayOf(140, 0, 70), y(down))
        val up = HomePlacement.drop(down, kind, HomeBlock.CLOCK, 0f, blocks, heights, 200, 0, 10, 24)
        assertArrayEquals(intArrayOf(0, 70, 140), y(up))
        val hidden = up.toggle(HomeBlock.SITES).place(kind, HomeBlock.SITES, 775)
        val second = HomePlacement.drop(hidden, kind, HomeBlock.CLOCK, 112f, blocks.take(2), heights.copyOf(2),
            130, 0, 10, 24)
        assertEquals(775, second.anchors.getValue(kind)[HomeBlock.SITES])
        assertEquals(hidden.hidden, second.hidden)
        assertSame(up, HomePlacement.drop(up, kind, HomeBlock.CLOCK, Float.NaN, blocks, heights, 200, 0, 10, 24))
    }

    @Test fun crowdedMovesRespectBoundsAndDoNotCascadePastTheTouchedInterval() {
        val random = Random(496)
        val kind = ToolbarKind.PHONE
        repeat(6500) {
            val blocks = HomeBlock.entries.shuffled(random)
            val h = IntArray(3) { random.nextInt(45, 490) }
            val gap = random.nextInt(5, 65)
            val height = h.sum() + gap * 2 + random.nextInt(0, 1240)
            val anchor = blocks.associateWith { random.nextInt(1001) }
            val layout = HomeLayout(anchors = mapOf(kind to anchor))
            val before = HomePlacement.positions(blocks, h, height, 60, gap, anchor)
            val source = random.nextInt(3)
            val requested = random.nextInt(-200, height + 200).toFloat()
            val next = HomePlacement.drop(layout, kind, blocks[source], requested, blocks, h, height, 60, gap, 24)
            val after = HomePlacement.positions(blocks, h, height, 60, gap, next.anchors.getValue(kind))
            var cursor = 0
            for (i in blocks.indices.sortedBy { after[it] }) {
                assertTrue(after[i] >= cursor)
                assertTrue(after[i] + h[i] <= height)
                cursor = after[i] + h[i] + gap
                val crossed = (before[i] < before[source]) != (after[i] < after[source])
                if (i != source && !crossed) assertTrue(kotlin.math.abs(after[i] - before[i]) <= 4)
            }
        }
    }


    @Test fun shortAndCrowdedCanvasesHaveNoOverlap() {
        val random = Random(489)
        repeat(3000) {
            val blocks = HomeBlock.entries.shuffled(random).take(random.nextInt(1, 4))
            val heights = IntArray(blocks.size) { random.nextInt(1, 480) }
            val gap = random.nextInt(8, 53)
            val height = maxOf(random.nextInt(120, 1600), heights.sum() + gap * (blocks.size - 1))
            val anchors = blocks.filter { random.nextBoolean() }.associateWith { random.nextInt(1001) }
            val y = HomePlacement.positions(blocks, heights, height, 110, gap, anchors)
            var cursor = 0
            for (index in y.indices.sortedBy { y[it] }) {
                assertTrue(y[index] >= cursor)
                assertTrue(y[index] + heights[index] <= height)
                cursor = y[index] + heights[index] + gap
            }
        }
    }
}
