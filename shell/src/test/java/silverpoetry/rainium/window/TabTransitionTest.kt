package silverpoetry.rainium.window

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.window.NewTabRequest.Phase.*

class TabTransitionTest {
    private val first = TabInfo(TabId(), BrowsingMode.REGULAR)
    private val second = TabInfo(TabId(), BrowsingMode.REGULAR)
    private val home = WindowState(tabs = listOf(first, second), selected = first, home = true)
    private val document = home.copy(home = false, address = "https://example.test/Aa", documentEpoch = 5)

    @Test fun delayedCreationDoesNotAnimateTheSourceOrAnUnrelatedTab() {
        val origin = TransformOrigin(.1f, .9f)
        val pending = NewTabRequest(home, BrowsingMode.REGULAR, origin)
        val created = TabInfo(TabId(), BrowsingMode.REGULAR)
        val inserted = home.copy(tabs = home.tabs + created)
        val activated = inserted.copy(selected = created)
        assertEquals(WAITING, pending.phase(home))
        assertEquals(WAITING, pending.phase(inserted))
        assertEquals(WAITING, pending.phase(activated.copy(home = false)))
        assertEquals(ARRIVING, pending.phase(activated))
        assertEquals(origin, pending.origin)
        assertEquals(CANCELLED, pending.phase(inserted.copy(selected = second)))
        assertEquals(CANCELLED, pending.phase(activated.copy(home = false, address = document.address)))
        assertEquals(CANCELLED, NewTabRequest(home, BrowsingMode.PRIVATE, origin).phase(activated))
    }

    @Test fun privateHomeCanArriveButIsNeverCaptured() {
        val created = TabInfo(TabId(), BrowsingMode.PRIVATE)
        val activated = home.copy(tabs = home.tabs + created, selected = created)
        assertEquals(ARRIVING, NewTabRequest(home, created.mode, TransformOrigin.Center).phase(activated))
        assertNull(PreviewOwner.from(activated))
        assertNull(PreviewOwner.from(document.copy(selected = created)))
        assertNull(PreviewOwner.from(document.copy(awaitingFirstFrame = true)))
        assertNull(PreviewOwner.from(document.copy(extensionManager = true)))
        assertNull(PreviewOwner.from(document.copy(failure = PageFailure.RELOADABLE)))
    }

    @Test fun overviewWaitsForPublicationAndStaysOpenForARemovedTarget() = runBlocking {
        val activated = home.copy(selected = second)
        val removed = home.copy(tabs = listOf(first))
        assertTrue(awaitSelection(second, flowOf(home, document, activated)))
        assertFalse(awaitSelection(second, flowOf(home, removed, activated)))
        val request = NewTabRequest(removed, BrowsingMode.REGULAR, TransformOrigin.Center)
        assertTrue(request.awaitHome(flowOf(removed, home, activated)))
        assertFalse(request.awaitHome(flowOf(removed, activated.copy(home = false, address = document.address))))
    }

    @Test fun overviewWaitsForTheSelectedWallpaperAndDiscardsAnObsoleteHome() = runBlocking {
        val presentation = OverviewPresentation()
        presentation.presentedHome = second
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { presentation.awaitHome(first) { home } }
        assertFalse(waiting.isCompleted)
        presentation.presentedHome = first
        Snapshot.sendApplyNotifications()
        assertTrue(waiting.await())
        assertFalse(presentation.awaitHome(first) { home.copy(selected = second) })
        presentation.presentedHome = null
        assertTrue(presentation.awaitHome(first) { document })
    }

    @Test fun homeCardExpandsOneLiveWindowToIdentityWithBothSystemInsets() {
        val window = Rect(0f, 0f, 1200f, 2608f)
        val viewport = Rect(0f, 144f, 1200f, 2544f)
        val target = Rect(64f, 310f, 544f, 805f)
        val card = HomeCard(first, target)
        assertTrue(card.matches(home))
        assertFalse(card.matches(document))
        assertFalse(card.matches(home.copy(selected = second)))
        val privateTab = TabInfo(TabId(), BrowsingMode.PRIVATE)
        assertFalse(HomeCard(privateTab, target).matches(home.copy(selected = privateTab)))
        val grid = card.frame(window, viewport, 1f)
        assertEquals(target, grid.clip)
        assertEquals(.4f, grid.scale, .001f)
        assertEquals(target.top, grid.y + viewport.top * grid.scale, .001f)
        assertEquals(target.center.x, grid.x + viewport.center.x * grid.scale, .001f)
        var previous = grid
        for (tick in 99 downTo 0) {
            val next = card.frame(window, viewport, tick / 100f)
            assertTrue(next.scale >= previous.scale)
            assertTrue(next.clip.width > previous.clip.width && next.clip.height > previous.clip.height)
            previous = next
        }
        assertEquals(HomeFrame(window, 1f, 0f, 0f), previous)
    }

    @Test fun beginningOfPullStaysNearFingerBeforeFramingATallOrWideCard() {
        val window = Rect(0f, 0f, 1200f, 2608f)
        val target = Rect(65f, 340f, 567f, 933f)
        assertEquals(window, interpolateBounds(window, target, -1f))
        assertEquals(target, interpolateBounds(window, target, 1.1f))
        val lifted = interpolateBounds(window, target, .16f)
        assertEquals(window.width / window.height, lifted.width / lifted.height, .001f)
        assertTrue(lifted.bottom < window.bottom)
        assertTrue(lifted.center.x > window.center.x + (target.center.x - window.center.x) * .16f)
        val wide = Rect(0f, 0f, 2240f, 1400f)
        assertEquals(wide, interpolateBounds(wide, target, 0f))
        for (tick in 1..100) {
            val frame = interpolateBounds(wide, target, tick / 100f)
            assertTrue(frame.width > 0 && frame.height > 0)
        }
    }

    @Test fun aWarmHomeMustMatchTheVisibleClockAndWindow() {
        val layout = Any()
        val view = Rect(0f, 0f, 1200f, 2608f)
        val frame = HomePreviewStamp(layout, view, 119_990L)
        assertTrue(frame.matches(layout, view, 119_999L))
        assertFalse(frame.matches(layout, view, 120_000L))
        assertFalse(frame.matches(layout, view, 59_999L))
        assertFalse(frame.matches(Any(), view, 119_999L))
        assertFalse(frame.matches(layout, Rect(0f, 0f, 2240f, 1400f), 119_999L))
    }

    @Test fun pullReleasesFromLastVisiblePositionOrSkipsAnInvisibleDrag() = runBlocking {
        val beforeLayout = OverviewPull(first, 400f)
        beforeLayout.seek(180f)
        beforeLayout.finish(false)
        val motion = OverviewMotion()
        assertFalse(motion.follow(beforeLayout))
        assertEquals(0f, motion.progress.value)
        val drag = OverviewPull(first, 400f)
        val open = async(start = CoroutineStart.UNDISPATCHED) { motion.follow(drag) }
        drag.seek(170f)
        val visible = motion.progress.value
        assertTrue(visible > 0f)
        drag.finish(true, 170f, 740f)
        drag.finish(false)
        drag.seek(0f)
        assertTrue(open.await())
        assertEquals(visible, motion.progress.value)
        assertTrue(drag.velocity > 0f)
    }

    @Test fun newTabOverrideReleasesGridWithoutAnimatingLocalHome() = runBlocking {
        val request = NewTabRequest(home, BrowsingMode.REGULAR, TransformOrigin.Center)
        val third = TabInfo(TabId(), BrowsingMode.REGULAR)
        val selected = home.copy(selected = third, tabs = home.tabs + third, home = false,
            address = "chrome-extension://aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa/index.html")
        assertTrue(request.awaitDestination(flowOf(home, selected)))
        assertEquals(CANCELLED, request.phase(selected))
        assertFalse(request.awaitDestination(flowOf(selected.copy(selected = second))))
        assertFalse(request.awaitDestination(flowOf(selected.copy(address = "https://example.test/"))))
        assertFalse(NewTabRequest(home, BrowsingMode.PRIVATE, TransformOrigin.Center)
            .awaitDestination(flowOf(selected)))
    }

    @Test fun noOpaquePlaceholderExpandsOverAPrivateOrEvictedHome() {
        for (tick in 0..100) {
            val progress = tick / 100f
            assertEquals(0f, cardOpacity(progress, captured = false, home = true))
            assertTrue(cardOpacity(progress, captured = true, home = true) in 0f..1f)
        }
        assertEquals(0f, cardOpacity(0f, captured = true, home = true))
        assertEquals(1f, cardOpacity(1f, captured = true, home = true))
        assertEquals(1f, cardOpacity(.5f, captured = false, home = false))
    }

    @Test fun reloadAndAddressCollisionExpireFramesButReactivationAloneDoesNot() {
        val frame = checkNotNull(PreviewOwner.from(document))
        val switched = PreviewOwner.from(home.copy(selected = second))
        val reactivated = document.copy(documentEpoch = 7)
        val collision = reactivated.copy(address = "https://example.test/BB")
        assertEquals(document.address.hashCode(), collision.address.hashCode())
        assertTrue(frame.valid(reactivated, switched, PreviewOwner.from(reactivated)))
        assertFalse(frame.valid(reactivated, frame, PreviewOwner.from(reactivated)))
        assertFalse(frame.valid(collision, switched, PreviewOwner.from(collision)))
        assertFalse(frame.valid(document.copy(appearanceRevision = 1), frame, frame))
        assertFalse(frame.valid(home.copy(selected = second, tabs = listOf(second)), frame, switched))
    }

    @Test fun backgroundNavigationDropsBothWebAndHomePreviews() {
        val background = home.copy(selected = second)
        val web = checkNotNull(PreviewOwner.from(document))
        val local = checkNotNull(PreviewOwner.from(home))
        assertTrue(web.matchesBackground(background) { id, url -> id == first.id && url == document.address })
        assertFalse(web.matchesBackground(background) { _, _ -> false })
        val navigated = background.copy(titles = mapOf(first.id to ""))
        assertFalse(local.matchesBackground(navigated) { _, _ -> error("Local homes have no document URL") })
    }

    private class Clock(val limit: Int = Int.MAX_VALUE) : MonotonicFrameClock {
        var frames = 0
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            if (frames >= limit) throw CancellationException("Back")
            return onFrame(++frames * 5_000_000L)
        }
    }

    @Test fun backDuringEntryReturnsFromTheCurrentPixelAndHonorsReducedMotion() {
        val motion = OverviewMotion()
        try {
            runBlocking(Clock(8)) { motion.settle(true) }
            fail("Expected interruption")
        } catch (_: CancellationException) { }
        val partial = motion.progress.value
        assertTrue(partial > 0f && partial < 1f)
        val clock = Clock()
        runBlocking(clock) { motion.settle(false) }
        assertEquals(0f, motion.progress.value)
        assertEquals(partial * BrowserMotion.overview(false).durationMillis, (clock.frames - 1) * 5f, 5.1f)
        val disabled = object : MotionDurationScale { override val scaleFactor = 0f }
        runBlocking(Clock(2) + disabled) { motion.settle(true) }
        assertEquals(1f, motion.progress.value)
    }
}
