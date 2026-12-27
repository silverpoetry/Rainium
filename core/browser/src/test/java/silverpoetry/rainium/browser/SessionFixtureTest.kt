package silverpoetry.rainium.browser

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.UUID

class SessionFixtureTest {
    private val first = SessionFixture.Tab(UUID.randomUUID(), "08090abcdabe002f", byteArrayOf(1, 2))
    private val second = SessionFixture.Tab(UUID.randomUUID(), "001234abcdeffdc0", byteArrayOf(4, 3))
    private val run = UUID.randomUUID()
    private val writer = UUID.randomUUID()

    @Test fun orderAndSelectionSurvive() {
        val input = SessionFixture(run, writer, 1, listOf(first, second))
        val output = SessionFixture.decode(input.encode())
        assertEquals(run, output.run)
        assertEquals(writer, output.writer)
        assertEquals(1, output.selected)
        assertEquals(listOf(first.id, second.id), output.tabs.map { it.id })
        assertEquals(first.previousNonce, output.tabs[0].previousNonce)
        assertArrayEquals(second.state, output.tabs[1].state)
    }

    @Test fun corruptedOrOversizedSnapshotIsRejected() {
        val bytes = SessionFixture(run, writer, 0, listOf(second, first)).encode()
        val changed = bytes.clone().apply { this[lastIndex] = 9 }
        for (invalid in listOf(bytes.copyOf(20), bytes.copyOf(bytes.lastIndex), changed,
                ByteArray(SessionFixture.MAX_FILE + 1))) {
            assertThrows(IllegalArgumentException::class.java) { SessionFixture.decode(invalid) }
        }
    }

    @Test fun invalidSelectionAndExtraTabsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            SessionFixture(run, writer, 2, listOf(first, second))
        }
        assertThrows(IllegalArgumentException::class.java) {
            SessionFixture(run, writer, 0, listOf(first, second, first))
        }
        assertThrows(IllegalArgumentException::class.java) {
            SessionFixture(run, writer, 0, listOf(first, first))
        }
    }
}
