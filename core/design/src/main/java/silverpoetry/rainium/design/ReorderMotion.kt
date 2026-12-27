package silverpoetry.rainium.design

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

internal const val ReorderMillis = 172

/** Slot coordinates are measured once and never follow a translated child. Read
 * displacement in a graphics layer, not in composition or the parent's measure pass. */
@Stable
class ReorderMotion internal constructor(val count: Int, private val scope: CoroutineScope,
    internal val elastic: Boolean = false) {
    private class Item {
        var offset by mutableStateOf(Offset.Zero)
        var velocity = Offset.Zero
        var goal = Offset.Zero
        var flight: Job? = null
    }

    private val slots = List(count) { Item() }
    private var completion: Job? = null
    private var pending: (() -> Unit)? = null
    var source by mutableIntStateOf(-1)
        private set
    var target by mutableIntStateOf(-1)
        private set
    var settling by mutableStateOf(false)
        private set
    val active get() = source >= 0
    fun offset(index: Int) = slots[index].offset

    fun pick(index: Int): Boolean {
        if (active || index !in slots.indices) return false
        source = index
        target = index
        return true
    }

    fun follow(offset: Offset) {
        if (active && !settling) slots[source].offset = offset
    }

    /** Also accepts a custom neighbour plan for unequal-sized home widgets. */
    fun preview(index: Int, translation: (Int) -> Offset) {
        if (!active || settling) return
        target = index
        for (i in slots.indices) if (i != source) glide(i, translation(i))
    }

    fun finish(destination: Offset, complete: () -> Unit) {
        if (!active || settling) return
        settling = true
        glide(source, destination)
        pending = complete
        completion = scope.launch {
            slots.mapNotNull { it.flight }.joinAll()
            publish()
        }
    }

    /** Back may arrive between pointer-up and landing. A deliberate close must not
     * lose a released edit. An interrupted drag has no pending edit to publish. */
    fun settleNow() {
        if (!settling) return
        completion?.cancel()
        publish()
    }

    private fun publish() {
        val finished = pending ?: return
        pending = null
        try { finished() } finally { clear() }
    }

    fun cancel(complete: () -> Unit = {}) {
        if (!active || settling) return
        preview(source) { Offset.Zero }
        finish(Offset.Zero, complete)
    }

    private fun glide(index: Int, destination: Offset) {
        val slot = slots[index]
        if (slot.goal == destination && (slot.flight?.isActive == true || slot.offset == destination)) return
        slot.flight?.cancel()
        slot.goal = destination
        val from = slot.offset
        if (from == destination) {
            slot.velocity = Offset.Zero
            return
        }
        slot.flight = scope.launch {
            if (elastic) {
                // Retarget with the actual velocity. Stop at first contact with
                // the destination plane so a neighbour never bounces through
                // its slot while a finger is hovering at a selection boundary.
                val distance = destination - from
                AnimationState(Offset.VectorConverter, from, slot.velocity).animateTo(
                    destination, spring(dampingRatio = .84f, stiffness = 410f, visibilityThreshold = Offset(.5f, .5f))
                ) {
                    val remaining = destination - value
                    if (remaining.x * distance.x + remaining.y * distance.y <= 0f) cancelAnimation()
                    else {
                        slot.offset = value
                        slot.velocity = velocity
                    }
                }
                slot.offset = destination
                slot.velocity = Offset.Zero
            } else {
                animate(0f, 1f, animationSpec = tween(ReorderMillis, easing = FastOutSlowInEasing)) { progress, _ ->
                    slot.offset = lerp(from, destination, progress)
                }
            }
        }
    }

    /** Drop all transient coordinates on reconfiguration. Never invoke a deferred save. */
    internal fun dispose() {
        completion?.cancel()
        clear()
    }

    private fun clear() {
        pending = null
        completion = null
        slots.forEach {
            it.flight?.cancel()
            it.flight = null
            it.offset = Offset.Zero
            it.goal = Offset.Zero
            it.velocity = Offset.Zero
        }
        source = -1
        target = -1
        settling = false
    }
}

@Composable
fun rememberReorderMotion(count: Int, identity: Any?, elastic: Boolean = false): ReorderMotion {
    val scope = rememberCoroutineScope()
    val motion = remember(count, identity, elastic) { ReorderMotion(count, scope, elastic) }
    DisposableEffect(motion) { onDispose { motion.dispose() } }
    return motion
}
