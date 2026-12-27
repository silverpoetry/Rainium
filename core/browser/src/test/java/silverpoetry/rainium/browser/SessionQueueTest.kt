package silverpoetry.rainium.browser

import org.junit.Assert.*
import org.junit.Test

class SessionQueueTest {
    private val pending = ArrayDeque<Runnable>()
    private val queue = SessionQueue { pending.addLast(it) }
    private val events = mutableListOf<String>()
    private val writer = SessionQueue.Writer {
        events.add(it?.tabs?.first()?.title ?: "clear")
        true
    }

    private fun page(label: String, value: Byte = 1) = WindowSession(
        listOf(WindowSession.Tab(HomeHistory.Position.PAGE, label, byteArrayOf(value))), 0,
    )
    private fun runAll() {
        while (pending.isNotEmpty()) pending.removeFirst().run()
    }

    @Test fun rapidUpdatesQueueJustTheLatestAndReadSeesPriorFinalWrite() {
        repeat(300) { queue.write(writer, page("before-$it")) }
        assertEquals(1, pending.size)
        queue.read { events.add("read") }
        repeat(300) { queue.write(writer, page("after-$it")) }
        assertEquals(3, pending.size)
        runAll()
        assertEquals(listOf("before-299", "read", "after-299"), events)
    }

    @Test fun enqueueDuringWriteDoesNotMutateTheInFlightSnapshot() {
        lateinit var sink: SessionQueue.Writer
        sink = SessionQueue.Writer { current ->
            if (events.isEmpty()) repeat(200) { queue.write(sink, page("next-$it")) }
            events.add(current!!.tabs.single().title)
            true
        }
        queue.write(sink, page("first"))
        runAll()
        assertEquals(listOf("first", "next-199"), events)
    }

    @Test fun clearAndDistinctWindowsAreBarriers() {
        val second = SessionQueue.Writer { events.add("other"); true }
        queue.write(writer, page("initial"))
        queue.write(writer, null)
        queue.write(writer, page("initial"))
        queue.write(second, page("initial"))
        queue.write(writer, page("initial"))
        runAll()
        assertEquals(listOf("initial", "clear", "initial", "other", "initial"), events)
    }

    @Test fun repeatedCheckpointSkipsOnlyAnUnchangedSuccessfulSave() {
        val initial = page("A")
        val changed = page("A", 2)
        val pin = WindowSession(changed.tabs, 0, 1)
        for (next in listOf(initial, page("A"), changed, pin, page("B"))) {
            queue.write(writer, next)
            runAll()
        }
        assertEquals(listOf("A", "A", "A", "B"), events)
        var calls = 0
        val intermittent = SessionQueue.Writer { ++calls != 1 }
        repeat(3) { queue.write(intermittent, initial); runAll() }
        assertEquals(2, calls)
        queue.read { events.add("read") }
        queue.write(intermittent, initial)
        runAll()
        assertEquals(3, calls)
    }

    @Test fun selectionOrderAndHomePositionCountAsChanges() {
        val a = page("a").tabs.single()
        val b = page("b").tabs.single()
        val first = WindowSession(listOf(a, b), 0)
        val home = WindowSession.Tab(HomeHistory.Position.HOME_BEFORE_PAGE, a.title, a.state)
        assertFalse(first.sameContents(WindowSession(listOf(a, b), 1)))
        assertFalse(first.sameContents(WindowSession(listOf(b, a), 0)))
        assertFalse(first.sameContents(WindowSession(listOf(home, b), 0)))
        assertFalse(first.sameContents(WindowSession(listOf(a), 0)))
    }
}
