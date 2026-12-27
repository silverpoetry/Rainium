package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class HomeDragTargetsTest {
    private val blocks = listOf(HomeBlock.SITES, HomeBlock.SEARCH)
    private val phone = ToolbarKind.PHONE

    @Test fun packedCanvasHasReachableDropsFromEitherSide() {
        val heights = intArrayOf(300, 52)
        val home = HomeLayout(hidden = setOf(HomeBlock.CLOCK))
        val below = HomeDragTargets(0, intArrayOf(0, 312), heights, 24)
        // The tall widget cannot put its centre on the short widget's centre (338).
        // Its last legal centre is 214, with both widgets packed and a 12 px gap.
        assertEquals(0, below.move(169f))
        val toEnd = below.move(214f)
        assertEquals(1, toEnd)
        val down = HomePlacement.drop(home, phone, HomeBlock.SITES, 214f, blocks, heights, 364, 0, 12, 24, toEnd)
        fun positions(value: HomeLayout) = HomePlacement.positions(
            blocks, heights, 364, 0, 12, value.anchors[phone].orEmpty())
        assertArrayEquals(intArrayOf(64, 0), positions(down))
        val above = HomeDragTargets(0, positions(down), heights, 24)
        val toStart = above.move(150f)
        assertEquals(0, toStart)
        val up = HomePlacement.drop(down, phone, HomeBlock.SITES, 150f, blocks, heights, 364, 0, 12, 24, toStart)
        assertArrayEquals(intArrayOf(0, 312), positions(up))
        assertEquals(home.hidden, up.hidden)
    }

    @Test fun aSmallReversalNearTheBoundaryDoesNotShuffleTheGrid() {
        val targets = HomeDragTargets(0, intArrayOf(100, 0, 200), intArrayOf(64, 64, 64), 24)
        assertEquals(1, targets.rank)
        assertEquals(2, targets.move(233f))
        assertEquals(2, targets.move(226f))
        assertEquals(1, targets.move(222f))
        assertEquals(0, targets.move(29f))
        assertEquals(0, targets.move(38f))
        assertEquals(1, targets.move(50f))
        assertEquals(0, targets.move(0f))
        assertEquals(2, targets.move(290f))
    }

    @Test fun firstFullOverlapOfATallNeighbourWorksFromEitherDirection() {
        for (height in listOf(64, 128, 300, 960, 3000)) {
            val small = 56
            val gap = 12
            val fromAbove = HomeDragTargets(0, intArrayOf(0, small + gap), intArrayOf(small, height), 24)
            val lower = small + gap + small / 2f
            assertEquals(0, fromAbove.move(lower - 1))
            assertEquals(1, fromAbove.move(lower))
            assertEquals(1, fromAbove.move(lower - 7))
            assertEquals(0, fromAbove.move(lower - 8))
            val fromBelow = HomeDragTargets(0, intArrayOf(height + gap, 0), intArrayOf(small, height), 24)
            val upper = height - small / 2f
            assertEquals(1, fromBelow.move(upper + 1))
            assertEquals(0, fromBelow.move(upper))
            assertEquals(0, fromBelow.move(upper + 7))
            assertEquals(1, fromBelow.move(upper + 8))
        }
    }

    @Test fun noNeighboursLeavesOnlyTheGrid() {
        val single = HomeDragTargets(0, intArrayOf(20), intArrayOf(120), 24)
        for (center in listOf(-1000f, 20f, 1000f)) assertEquals(0, single.move(center))
    }
}
