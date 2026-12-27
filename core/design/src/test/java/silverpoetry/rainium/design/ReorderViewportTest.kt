package silverpoetry.rainium.design

import org.junit.Assert.assertEquals
import org.junit.Test

class ReorderViewportTest {
    @Test fun staysStillWhenVisibleIncludingOversizedGroups() {
        assertEquals(120, revealOffset(120, 400, 900, 168, 72))
        assertEquals(120, revealOffset(120, 400, 900, 120, 400))
        assertEquals(120, revealOffset(120, 400, 900, 24, 648))
        assertEquals(120, revealOffset(120, 400, 900, 499, 480))
    }
    @Test fun bringsTheDestinationBackIntoViewAfterLongMovesAndUndo() {
        assertEquals(300, revealOffset(900, 400, 900, 464, 72))
        assertEquals(0, revealOffset(900, 400, 900, 80, 60))
        assertEquals(900, revealOffset(0, 400, 900, 1240, 60))
        assertEquals(420, revealOffset(0, 400, 900, 620, 550))
        assertEquals(350, revealOffset(900, 400, 900, 0, 550))
    }
    @Test fun ignoresDetachedAndUnmeasuredContent() {
        assertEquals(2, revealOffset(2, 0, 3, 464, 72))
        assertEquals(2, revealOffset(2, 40, Int.MAX_VALUE, 464, 72))
        assertEquals(2, revealOffset(2, 40, 750, 464, 0))
    }
}
