package silverpoetry.rainium.chromium

import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.*
import java.lang.reflect.Proxy

class SourceTransfersTest {
    private val controls = mutableListOf<String>()
    private val mock = Proxy.newProxyInstance(SourceTabs::class.java.classLoader, arrayOf(SourceTabs::class.java)) {
        _, method, args ->
        check(method.name == "transfer")
        controls += args[0].toString()
        true
    } as SourceTabs
    private val transfers = SourceTransfers(mock)

    @Test fun activeRateFollowsTheTaskNotTheVisibleList() {
        var row: WebTransfer? = null
        transfers.progress = { row = it }
        fun emit(bytes: Long, time: Long, phase: DownloadPhase = DownloadPhase.RUNNING) =
            transfers.update("test", "file", bytes, 0, 1, false, phase, true, null, 0, 0, false, time)
        emit(0, 500)
        emit(1200, 1500)
        assertEquals(1200L, row?.rate?.at(1500))
        transfers.watch(BrowsingMode.REGULAR) {
            assertEquals(1200L, it.single().rate?.at(1800))
        }.close()
        emit(1200, 1700, DownloadPhase.PAUSED)
        assertNull(row)
        emit(1200, 3100)
        assertNull(row?.rate?.at(3100))
        emit(1600, 4100)
        assertEquals(400L, row?.rate?.at(4100))
        emit(20, 4800)
        assertNull(row?.rate?.at(4800))
        transfers.removed("test")
        emit(1800, 5800)
        assertNull(row?.rate?.at(5800))
    }

    private fun update(id: String, phase: DownloadPhase?, privateMode: Boolean = false,
                       media: Long = 0, initial: Boolean = false) {
        transfers.update(id, "test.mp4", 100, 200, 1, privateMode, phase, true,
            DownloadLinks.resolve("https://example.org/a", null, null), media, 1, initial)
    }

    @Test fun onlyNewRegularTasksCanTriggerTheNotificationRequest() {
        var requests = 0
        transfers.started = { requests++ }
        val now = System.currentTimeMillis()
        fun emit(id: String, phase: DownloadPhase?, initial: Boolean = false, privateMode: Boolean = false) {
            transfers.update(id, "download.txt", 1, 2, now, privateMode, phase, false,
                null, if (phase == null) 42L else 0L, now, initial)
        }

        update("old", DownloadPhase.RUNNING)
        emit("snapshot", DownloadPhase.RUNNING, initial = true)
        emit("snapshot", DownloadPhase.RUNNING)
        emit("secret", DownloadPhase.RUNNING, privateMode = true)
        emit("secret", null, privateMode = true)
        assertEquals(0, requests)
        repeat(2) { emit("fresh", DownloadPhase.RUNNING) }
        emit("fresh", null)
        assertEquals(1, requests)
        // A short transfer may be complete before we receive its first event.
        repeat(2) { emit("short", null) }
        assertEquals(2, requests)
    }

    @Test fun noCrossProfileActionsOrPrivateNotices() {
        var row: WebTransfer? = null
        var regular = emptyList<WebTransfer>()
        var count = 0
        transfers.progress = { row = it }
        transfers.published = { count++ }
        val observer = transfers.watch(BrowsingMode.REGULAR) { regular = it }
        update("secret", DownloadPhase.RUNNING, true)
        assertNull(row)
        assertTrue(regular.isEmpty())
        assertFalse(transfers.control(BrowsingMode.REGULAR, "secret", DownloadCommand.CANCEL))
        update("secret", null, privateMode = true, media = 9999)
        assertEquals(0, count)
        update("regular", DownloadPhase.RUNNING)
        assertEquals(row, regular.single())
        assertFalse(transfers.control(BrowsingMode.REGULAR, "regular", DownloadCommand.RESUME))
        assertTrue(transfers.control(BrowsingMode.REGULAR, "regular", DownloadCommand.PAUSE))
        assertEquals(listOf("regular"), controls)
        observer.close()
        update("regular", null, media = 3)
        assertNull(row)
        assertEquals("regular", regular.single().id)
        assertEquals(1, count)
    }

    @Test fun snapshotAndRepeatedCompletionDoNotShowOldActions() {
        val notified = mutableListOf<Long>()
        transfers.published = { notified += it }
        update("old", null, media = 2, initial = true)
        update("old", null, media = 2)
        update("new", DownloadPhase.RUNNING)
        repeat(3) { update("new", null, media = 5) }
        assertEquals(listOf(5L), notified)
        fun saved(size: Long, mode: BrowsingMode): DownloadLinks? {
            var result: DownloadLinks? = null
            transfers.resolve(mode, TransferReference.Saved(5, size)) { result = it }
            return result
        }
        assertNotNull(saved(100, BrowsingMode.REGULAR))
        assertNull(saved(101, BrowsingMode.REGULAR))
        assertNull(saved(100, BrowsingMode.PRIVATE))
        transfers.removed("new")
        assertNull(saved(100, BrowsingMode.REGULAR))
    }

    @Test fun staleContentIsNotReplayed() {
        var notices = 0
        transfers.published = { notices++ }
        update("x", DownloadPhase.RUNNING)
        transfers.removed("x")
        assertFalse(transfers.control(BrowsingMode.REGULAR, "x", DownloadCommand.CANCEL))
        update("x", null, media = 3)
        assertEquals(0, notices)
        transfers.close()
    }

    @Test fun reviewReplacesProgressAndRequiresTheRightWindowAndDecision() {
        var running: WebTransfer? = null
        var rows = emptyList<WebTransfer>()
        var pending = emptyList<DownloadReview>()
        var hidden = emptyList<DownloadReview>()
        val answers = mutableListOf<Boolean>()
        val badges = mutableListOf<Pair<Boolean, Boolean>>()
        transfers.attention = { r, p -> badges.add(r to p) }
        transfers.progress = { running = it }
        val regular = BrowsingMode.REGULAR
        val privateMode = BrowsingMode.PRIVATE
        transfers.watch(regular) { rows = it }
        transfers.watchReviews(regular) { pending = it }
        transfers.watchReviews(privateMode) { hidden = it }
        update("download:a", DownloadPhase.RUNNING)
        assertNotNull(running)
        transfers.requestReview("a", "sample.apk", 20, "local.test", false) { answers.add(it) }
        transfers.requestReview("a", "sample.apk", 20, "local.test", false) { fail() }
        val ticket = pending.single()
        update("download:a", DownloadPhase.RUNNING)
        transfers.removed("download:a")
        assertTrue(rows.isEmpty())
        assertNull(running)
        assertTrue(hidden.isEmpty())
        assertFalse(transfers.decide(privateMode, ticket, true))
        assertEquals(true to false, badges.last())
        transfers.requestReview("b", "sample.apk", 20, "local.test", true) { answers.add(it) }
        assertEquals(true to true, badges.last())
        assertTrue(transfers.decide(regular, ticket, true))
        assertFalse(transfers.decide(regular, ticket, true))
        assertTrue(pending.isEmpty())
        assertEquals(false to true, badges.last())
        assertTrue(transfers.decide(privateMode, hidden.single(), false))
        assertEquals(false to false, badges.last())
        assertEquals(listOf(true, false), answers)
    }

    @Test fun terminalEventsAndRecreationInvalidateOldButtons() {
        val mode = BrowsingMode.REGULAR
        var pending = emptyList<DownloadReview>()
        val sub = transfers.watchReviews(mode) { pending = it }
        fun review() = transfers.requestReview("item", "a.apk", 2, "example.org", false) { fail() }
        review()
        val first = pending.single()
        transfers.withdrawReview("item")
        assertTrue(pending.isEmpty())
        review()
        assertFalse(transfers.decide(mode, first, true))
        update("download:item", null, media = 19)
        assertTrue(pending.isEmpty())
        sub.close()
        transfers.removed("download:item")
        review()
        assertTrue(pending.isEmpty())
        transfers.watchReviews(mode) { pending = it }
        val last = pending.single()
        transfers.close()
        assertFalse(transfers.decide(mode, last, false))
    }

    @Test fun completedFilesCannotReturnToRunningOrReview() {
        var running: WebTransfer? = null
        var waiting = emptyList<DownloadReview>()
        transfers.progress = { running = it }
        transfers.watchReviews(BrowsingMode.REGULAR) { waiting = it }
        update("download:finished", null, media = 21)
        update("download:finished", DownloadPhase.RUNNING)
        transfers.requestReview("finished", "done.apk", 42, "example.org", false) { fail() }
        assertTrue(waiting.isEmpty())
        assertNull(running)
    }

    @Test fun sameNamedFilesAndReentrantEventsHaveSeparateDecisions() {
        val mode = BrowsingMode.REGULAR
        var pending = emptyList<DownloadReview>()
        val answers = mutableListOf<String>()
        transfers.watchReviews(mode) { pending = it }
        for (guid in listOf("first", "second")) {
            transfers.requestReview(guid, "file.apk", 65, "example.org", false) { keep ->
                answers += "$guid-$keep"
                transfers.withdrawReview(guid)
            }
        }
        val (first, second) = pending
        assertNotEquals(first.id, second.id)
        assertTrue(transfers.decide(mode, second, false))
        assertEquals(first, pending.single())
        assertFalse(transfers.decide(mode, second, true))
        assertTrue(transfers.decide(mode, first, true))
        assertEquals(listOf("second-false", "first-true"), answers)
    }

    @Test fun pendingNetworkAndDetailedFailureIssuesPreserveResumeAndRetryLinks() {
        var rows = emptyList<WebTransfer>()
        transfers.watch(BrowsingMode.REGULAR) { rows = it }
        val link = DownloadLinks.resolve("https://cdn.example.org/app.apk", null, "https://example.org/")
        transfers.update("LEGACY_DOWNLOAD:wifi", "app.apk", 4096, 8192, 10, false,
            DownloadPhase.PAUSED, true, link, 0, 0, false, 1000, DownloadIssue.WAITING_WIFI)
        val waiting = rows.single()
        assertEquals(DownloadPhase.PAUSED, waiting.phase)
        assertEquals(DownloadIssue.WAITING_WIFI, waiting.issue)
        assertTrue(waiting.permits(DownloadCommand.RESUME))
        assertTrue(transfers.control(BrowsingMode.REGULAR, "LEGACY_DOWNLOAD:wifi", DownloadCommand.RESUME))

        transfers.update("LEGACY_DOWNLOAD:norng", "archive.zip", 1024, 4096, 20, false,
            DownloadPhase.INTERRUPTED, false, link, 0, 0, false, 2000, DownloadIssue.NO_RANGE)
        val failed = rows.first { it.id == "LEGACY_DOWNLOAD:norng" }
        assertEquals(DownloadIssue.NO_RANGE, failed.issue)
        assertFalse(failed.canResume)
        var resolved: DownloadLinks? = null
        transfers.resolve(BrowsingMode.REGULAR, TransferReference.Live("LEGACY_DOWNLOAD:norng")) { resolved = it }
        assertEquals("https://cdn.example.org/app.apk", resolved?.download?.value)
    }
}
