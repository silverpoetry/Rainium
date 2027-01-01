package silverpoetry.rainium.chromium

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.platform.VideoPresentation
import java.net.URI
import java.util.UUID

/** Keep an explicit selection through pause and media events from neighbouring players.
 * Otherwise prefer the audible player and retain a stable target when page order changes. */
internal fun videoTarget(choices: List<VideoChoice>, current: UUID?, picked: UUID?, audible: Set<UUID>): UUID? {
    if (picked != null && choices.any { it.key == picked }) return picked
    return choices.filter { it.playing }.maxByOrNull {
        (if (it.key in audible) 2 else 0) + (if (it.key == current) 1 else 0)
    }?.key ?: current?.takeIf { key -> choices.any { it.key == key } }
}

/** One main-frame document at a time. A page URL is never a playback capability. */
internal class SourceMedia(
    private val source: SourceTabs,
    private val policy: NavigationPolicy,
    private val changed: (PageVideo?) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var address = ""
    private var epoch = -1L
    private var active = true
    private var enabled = true
    private var dismissed = false
    private var expanded = false
    private var generation = 0L
    private var surfaceRevision = 0L
    // Only the selected, playing document decoder owns an external output.
    // A detected element or an independent decoder never keeps a page alive.
    var playingOutput: VideoOutput? = null
        private set
    private var videos = emptyMap<UUID, Item>()
    private var picked: UUID? = null
    private var audible = emptySet<UUID>()
    private class Item(val id: Int, val video: PageVideo, val title: String, val media: DirectMedia?)

    var current: PageVideo? = null
        private set

    fun bind(url: String, document: Long) {
        if (url == address && document == epoch) return
        main.removeCallbacks(scan)
        address = url
        epoch = document
        generation++
        videos = emptyMap()
        picked = null
        audible = emptySet()
        current = null
        playingOutput = null
        dismissed = false
        expanded = false
        detect()
    }

    fun visible(value: Boolean) {
        active = value
        if (!value) {
            surfaceRevision++
            if (!expanded) generation++
            main.removeCallbacks(scan)
        } else detect()
    }

    fun enable(value: Boolean) {
        enabled = value
        if (value) detect() else {
            main.removeCallbacks(scan)
            if (!expanded) select(null)
        }
    }

    private fun select(video: PageVideo?) {
        current = video
        changed(video)
    }

    // One trailing probe after a load or a media event. No timer for background tabs.
    private val scan = Runnable {
        val document = generation
        if (enabled && !expanded && !dismissed) list { choices ->
            if (document != generation || !enabled || expanded || dismissed || !active) return@list
            val target = videoTarget(choices, current?.token, picked, audible)
            select(videos[target]?.video)
        }
    }

    fun detect() {
        main.removeCallbacks(scan)
        if (active && address.isNotEmpty() && enabled && !expanded && !dismissed) {
            main.postDelayed(scan, 180)
        }
    }

    fun list(result: (List<VideoChoice>) -> Unit) {
        val before = generation
        // Preserve the selected media within the bounded result even on long feeds.
        val retained = videos[picked ?: current?.token]?.id ?: 0
        execute(null, "LIST", retained) { json ->
            val rows = json?.optJSONArray("rows")
            if (rows == null || before != generation) {
                result(emptyList())
                return@execute
            }
            val next = mutableMapOf<UUID, Item>()
            val heard = mutableSetOf<UUID>()
            val ids = mutableSetOf<Int>()
            val choices = (0 until minOf(rows.length(), 24)).mapNotNull { i ->
                val row = rows.optJSONObject(i) ?: return@mapNotNull null
                val id = row.optInt("id")
                if (id <= 0 || !ids.add(id)) return@mapNotNull null
                val token = videos.values.firstOrNull { it.id == id }?.video?.token ?: UUID.randomUUID()
                if (row.optBoolean("audible")) heard += token
                val resource = row.optString("src")
                val uri = runCatching { URI(resource) }.getOrNull()
                val origin = uri?.rawAuthority?.let { MediaOrigin.external(address, uri.scheme + "://" + it, policy) }
                val direct = if (resource.isEmpty()) null else runCatching {
                    DirectMedia.from(address, resource, policy, origin)
                }.getOrNull()
                val title = row.optString("title").trim().take(120).ifBlank { "视频 " + (i + 1) }
                val seconds = row.optInt("duration").takeIf { it > 0 }?.div(1000)
                val video = PageVideo(token, row.optBoolean("paused"), speed(row), row.optBoolean("seekable"),
                    direct != null, origin.takeIf { direct != null }, candidateCount = rows.length().coerceIn(1, 24))
                next[token] = Item(id, video, title, direct)
                VideoChoice(token, i, title, seconds, !video.paused)
            }
            if (!expanded) {
                videos = next
                audible = heard
                picked = picked?.takeIf(next::containsKey)
            }
            result(choices)
        }
    }

    fun choose(choice: VideoChoice, result: (PageVideo?) -> Unit) {
        val item = videos[choice.key] ?: return result(null)
        execute(item, "CHECK") { row ->
            val video = videos[choice.key]?.video?.takeIf { row != null && !expanded }
            if (video != null) {
                picked = video.token
                dismissed = false
                select(video)
            }
            result(video)
        }
    }

    fun control(video: PageVideo, action: VideoAction): Boolean {
        val item = videos[video.token] ?: return false
        if (expanded || current?.token != video.token || !video.accepts(action)) return false
        if (action == VideoAction.DISMISS) {
            dismissed = true
            select(null)
        } else execute(item, if (action.percent > 0) "SPEED" else action.name, action.percent) { detect() }
        return true
    }

    fun player(video: PageVideo): VideoPresentation? {
        val item = videos[video.token] ?: return null
        if (current?.token != video.token || expanded) return null
        val layer = source.videoOutput(address, item.id) ?: return null
        expanded = true
        return object : VideoPresentation {
            override val output = layer.view
            override fun readBackdrop(done: (android.graphics.Bitmap?) -> Unit) {
                // A resumed window can be active before its new surface has bound.
                // Never let an old frame finish the single read for a paused video.
                val revision = surfaceRevision
                fun valid() = !closed && active && current?.token == video.token &&
                    boundRevision == revision && surfaceRevision == revision
                if (!valid()) return done(null)
                layer.readBackdrop { image ->
                    if (valid()) done(image) else {
                        image?.recycle()
                        done(null)
                    }
                }
            }
            private var closed = false
            private var dimensions: Pair<Int, Int>? = null
            private var boundRevision = -1L
            override fun command(operation: DocumentPlayer.Operation, positionMs: Int, complete: (DocumentFrame?) -> Unit) {
                if (closed) return complete(null)
                execute(item, operation.name, positionMs, layer) { row ->
                    val frame = row?.takeUnless { closed }?.let {
                        DocumentFrame(it.optInt("position"), it.optInt("duration"), it.optBoolean("paused"),
                            it.optBoolean("muted"), speed(it).toFloat(), it.optInt("width"), it.optInt("height"),
                            it.optInt("buffered"), it.optBoolean("waiting"), it.optBoolean("boosted"))
                    }
                    if (closed || current?.token != video.token) return@execute complete(null)
                    playingOutput = layer.takeIf { frame?.paused == false }
                    if (frame == null) return@execute complete(null)
                    val size = frame.width to frame.height
                    val revision = surfaceRevision
                    if (!active || size == dimensions && boundRevision == revision) return@execute complete(frame)
                    // Also rebind after a stopped window loses its compositor surface.
                    layer.bind { bound ->
                        if (!closed && bound && current?.token == video.token) {
                            dimensions = size
                            boundRevision = revision
                            complete(frame)
                        } else complete(null)
                    }
                }
            }

            override fun close() {
                if (closed) return
                closed = true
                if (playingOutput === layer) playingOutput = null
                layer.close()
                if (current?.token != video.token) return
                execute(item, "CLOSE") {}
                expanded = false
                detect()
            }
        }
    }

    fun handoff(video: PageVideo): VideoHandoff? {
        val item = videos[video.token] ?: return null
        if (item.media == null || current?.token != video.token || expanded) return null
        expanded = true
        return object : VideoHandoff {
            override val videoTitle = item.title
            private var released = false
            private var taking = false
            override fun source(ready: (DirectMedia?) -> Unit) {
                if (released) return ready(null)
                execute(item, "CHECK") { row -> ready(item.media.takeIf { row != null && !released }) }
            }

            override fun take(ready: (TransferPoint?) -> Unit) {
                if (released || taking) return ready(null)
                taking = true
                execute(item, "TAKE") { row ->
                    ready(row?.takeUnless { released }?.let {
                        TransferPoint(it.optInt("position"), it.optBoolean("paused"),
                            it.optDouble("volume", 1.0).toFloat(), speed(it).toFloat())
                    })
                }
            }

            override fun release(positionMs: Int?, paused: Boolean) {
                if (released) return
                released = true
                if (current?.token != video.token) return
                if (taking) execute(item, when {
                    positionMs == null -> "ROLLBACK"
                    paused -> "RETURN_PAUSED"
                    else -> "RETURN_PLAYING"
                }, positionMs ?: 0) {}
                expanded = false
                detect()
            }
        }
    }

    private fun speed(row: JSONObject) = row.optDouble("speed", 1.0).takeIf { it.isFinite() && it > 0 } ?: 1.0

    private fun execute(item: Item?, operation: String, position: Int = 0,
        output: VideoOutput? = null, done: (JSONObject?) -> Unit) {
        if (address.isEmpty() || item != null && videos[item.video.token]?.id != item.id) return done(null)
        if (!active && (output == null || !expanded || item == null ||
                operation !in setOf("PAUSE", "STATUS", "OPEN"))) return done(null)
        val before = generation
        var waiting = true
        val timeout = Runnable {
            waiting = false
            done(null)
        }
        main.postDelayed(timeout, 2000)
        // The script receives only local enum names and integers. Page strings never enter code.
        val command = "('$operation',${item?.id ?: 0},${position.coerceAtLeast(0)})"
        val completed = java.util.function.Consumer<String?> { response ->
            if (!waiting) return@Consumer
            main.removeCallbacks(timeout)
            waiting = false
            val json = if (response == null || before != generation) null
                else runCatching { JSONObject(response) }.getOrNull()
            done(json)
        }
        if (output == null) source.evaluatePage(address, SCRIPT + command, completed)
        else output.evaluate(SCRIPT + command, completed)
    }

    private companion object {
        // Renderer-local identity survives list reordering. Never move a video to
        // another parent (that restarts a number of MSE players) or export a blob.
        val SCRIPT = """
            ((op, id, pos) => {
              const store = globalThis.__rainiumVideo ||= {next: 1, items: new WeakMap()};
              function item(v) {
                let state = store.items.get(v);
                if (!state || state.src !== v.currentSrc || state.stream !== v.srcObject) {
                  if (state?.close) state.close();
                  state = {id: store.next++, src: v.currentSrc, stream: v.srcObject};
                  store.items.set(v, state);
                }
                return state;
              }
              const ms = n => Number.isFinite(n) ? Math.min(2147483647, Math.round(n * 1000)) : 0;
              // Preserve light DOM order. Consult Blink's document-local media
              // registry lazily, without walking every node or opening roots.
              function* candidates() {
                const light = document.getElementsByTagName('video');
                for (let i=0; i<Math.min(96,light.length); ++i) yield light[i];
                const shadow = globalThis.__rainiumShadowVideos?.();
                if (shadow) yield* shadow;
              }
              const rows = [];
              let v, s;
              for (const node of candidates()) {
                const record = item(node);
                if (id) {
                  if (id === record.id) { v = node; s = record; break; }
                } else if (!node.error && (node.currentSrc || node.srcObject || node.readyState)) {
                  const paused = node.paused || node.ended;
                  if (rows.length === 24) {
                    if (paused && record.id !== pos) continue;
                    const drop = rows.findLastIndex(row => row.paused && row.id !== pos);
                    if (drop < 0 && record.id !== pos) continue;
                    rows.splice(drop, 1);
                  }
                  const src = record.src;
                  const caption = node.title || node.getAttribute('aria-label') ||
                    node.closest('figure')?.querySelector('figcaption')?.textContent || document.title;
                  rows.push({id: record.id, paused, speed: node.playbackRate,
                    audible: !node.muted && node.volume > 0,
                    seekable: !!node.seekable.length, duration: ms(node.duration),
                    title: caption.slice(0,120),
                    src: !node.mediaKeys && !node.srcObject && src.length <= 8192 &&
                        /^https?:/.test(src) ? src : ''});
                }
              }
              if (op === 'LIST') return {rows};
              if (op === 'CLOSE' && globalThis.__rainiumSelectedId === id) {
                store.items.get(globalThis.__rainiumSelectedVideo)?.close?.();
                return null;
              }
              if (!v) return null;
              const play = () => v.play().catch(() => {});
              const seek = t => { if (v.seekable.length) v.currentTime = Math.max(v.seekable.start(0),
                  Math.min(t, v.seekable.end(v.seekable.length-1))); };
              const unboost = () => { if (s.boost) { v.playbackRate = s.boost; delete s.boost; } };
              const frame = () => ({
                position: ms(v.currentTime), duration: ms(v.duration), paused: v.paused, muted: v.muted,
                speed: v.playbackRate, width: v.videoWidth, height: v.videoHeight,
                buffered: v.buffered.length ? ms(v.buffered.end(v.buffered.length-1)) : 0,
                waiting: v.readyState < 3, boosted: !!s.boost, volume: v.muted ? 0 : v.volume
              });
              switch (op) {
                case 'OPEN': {
                  if (v.mediaKeys || s.close) return null;
                  // Only the browser's isolated world can refer to this element.
                  // Its DOM position, CSS, controls and fullscreen owner never change.
                  globalThis.__rainiumSelectedVideo = v;
                  globalThis.__rainiumSelectedId = id;
                  const close = s.close = () => {
                    unboost();
                    if (globalThis.__rainiumSelectedVideo === v) {
                      delete globalThis.__rainiumSelectedVideo;
                      delete globalThis.__rainiumSelectedId;
                    }
                    delete s.close;
                    removeEventListener('pagehide', close);
                    v.removeEventListener('emptied', close);
                  };
                  addEventListener('pagehide', close);
                  v.addEventListener('emptied', close);
                  if (v.paused) play();
                  break;
                }
                case 'STATUS': if (!s.close || globalThis.__rainiumSelectedVideo !== v || v.mediaKeys) return null; break;
                case 'TAKE': {
                  if (v.mediaKeys || v.srcObject || s.taken) return null;
                  const start = frame();
                  s.taken = start;
                  v.pause();
                  return start;
                }
                case 'RETURN_PLAYING': case 'RETURN_PAUSED': case 'ROLLBACK':
                  if (!s.taken) return null;
                  if (op !== 'ROLLBACK') seek(pos/1000);
                  if (op === 'RETURN_PLAYING' || (op === 'ROLLBACK' && !s.taken.paused)) play();
                  delete s.taken;
                  break;
                case 'TOGGLE': if (v.paused) play(); else v.pause(); break;
                case 'PLAY': play(); break;
                case 'PAUSE': v.pause(); break;
                case 'MUTE': v.muted = !v.muted; break;
                case 'UNMUTE': v.muted = false; break;
                case 'REWIND': seek(v.currentTime-10); break;
                case 'FORWARD': seek(v.currentTime+10); break;
                case 'SEEK': seek(pos/1000); break;
                case 'SPEED':
                  unboost();
                  if (pos >= 75 && pos <= 300) v.playbackRate = pos / 100;
                  break;
                case 'BOOST':
                  if (!v.paused && pos <= 300 && pos / 100 > v.playbackRate) {
                    s.boost ||= v.playbackRate;
                    v.playbackRate = pos / 100;
                  }
                  break;
                case 'RELEASE': unboost(); break;
              }
              return frame();
            })
        """.trimIndent()
    }
}
