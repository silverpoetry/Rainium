package silverpoetry.rainium.chromium

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import silverpoetry.rainium.browser.*
import java.net.URI
import java.util.UUID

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
    private var videos = emptyMap<UUID, Item>()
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
        current = null
        dismissed = false
        expanded = false
        detect()
    }

    fun visible(value: Boolean) {
        active = value
        if (!value) {
            generation++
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
        if (enabled && !expanded && !dismissed) list { choices ->
            if (!enabled || expanded || dismissed || !active) return@list
            val choice = choices.firstOrNull { it.playing } ?: choices.firstOrNull { it.key == current?.token }
            select(videos[choice?.key]?.video)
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
        execute(null, "LIST") { json ->
            val rows = json?.optJSONArray("rows")
            if (rows == null || before != generation) {
                result(emptyList())
                return@execute
            }
            val next = mutableMapOf<UUID, Item>()
            val choices = (0 until minOf(rows.length(), 24)).mapNotNull { i ->
                val row = rows.optJSONObject(i) ?: return@mapNotNull null
                val id = row.optInt("id")
                val token = videos.values.firstOrNull { it.id == id }?.video?.token ?: UUID.randomUUID()
                val resource = row.optString("src")
                val uri = runCatching { URI(resource) }.getOrNull()
                val origin = uri?.rawAuthority?.let { MediaOrigin.external(address, uri.scheme + "://" + it, policy) }
                val direct = if (resource.isEmpty()) null else runCatching {
                    DirectMedia.from(address, resource, policy, origin)
                }.getOrNull()
                val title = row.optString("title").trim().take(120).ifBlank { "视频 " + (i + 1) }
                val seconds = row.optInt("duration").takeIf { it > 0 }?.div(1000)
                val video = PageVideo(token, row.optBoolean("paused"), speed(row), row.optBoolean("seekable"),
                    direct != null, origin.takeIf { direct != null })
                next[token] = Item(id, video, title, direct)
                VideoChoice(token, i, title, seconds, !video.paused)
            }
            if (!expanded) videos = next
            result(choices)
        }
    }

    fun choose(choice: VideoChoice, result: (PageVideo?) -> Unit) {
        val item = videos[choice.key] ?: return result(null)
        execute(item, "CHECK") { row ->
            val video = item.video.takeIf { row != null && !expanded }
            if (video != null) {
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
        } else execute(item, action.name) { detect() }
        return true
    }

    fun player(video: PageVideo): DocumentPlayer? {
        val item = videos[video.token] ?: return null
        if (current?.token != video.token || expanded) return null
        expanded = true
        return object : DocumentPlayer {
            var closed = false
            override fun command(operation: DocumentPlayer.Operation, positionMs: Int, complete: (DocumentFrame?) -> Unit) {
                if (closed) return complete(null)
                execute(item, operation.name, positionMs) { row ->
                    complete(row?.takeUnless { closed }?.let {
                        DocumentFrame(it.optInt("position"), it.optInt("duration"), it.optBoolean("paused"),
                            it.optBoolean("muted"), speed(it).toFloat(), it.optInt("width"), it.optInt("height"),
                            it.optInt("buffered"), it.optBoolean("waiting"), it.optBoolean("boosted"))
                    })
                }
            }

            override fun close() {
                if (closed) return
                closed = true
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

    private fun execute(item: Item?, operation: String, position: Int = 0, done: (JSONObject?) -> Unit) {
        if (!active || address.isEmpty() || item != null && videos[item.video.token]?.id != item.id) return done(null)
        val before = generation
        var waiting = true
        val timeout = Runnable {
            waiting = false
            done(null)
        }
        main.postDelayed(timeout, 2000)
        // The script receives only local enum names and integers. Page strings never enter code.
        val command = "('$operation',${item?.id ?: 0},${position.coerceAtLeast(0)})"
        source.evaluatePage(address, SCRIPT + command) { response ->
            if (!waiting) return@evaluatePage
            main.removeCallbacks(timeout)
            waiting = false
            val json = if (response == null || before != generation) null
                else runCatching { JSONObject(response) }.getOrNull()
            done(json)
        }
    }

    private companion object {
        // Renderer-local identity survives list reordering. Never move a video to
        // another parent (that restarts a number of MSE players) or export a blob.
        val SCRIPT = """
            ((op, id, pos) => {
              const store = globalThis.__rainiumVideo ||= {next: 1, items: new WeakMap()};
              function item(v) {
                let state = store.items.get(v);
                if (!state || state.src !== v.currentSrc) {
                  if (state?.close) state.close();
                  state = {id: store.next++, src: v.currentSrc};
                  store.items.set(v, state);
                }
                return state;
              }
              const ms = n => Number.isFinite(n) ? Math.min(2147483647, Math.round(n * 1000)) : 0;
              const videos = document.getElementsByTagName('video');
              const rows = [];
              let v, s;
              for (let i=0; i<Math.min(96,videos.length); ++i) {
                const node = videos[i], record = item(node);
                if (id) {
                  if (id === record.id) { v = node; s = record; break; }
                } else if (node.currentSrc || node.srcObject || node.readyState) {
                  const src = record.src;
                  rows.push({id: record.id, paused: node.paused || node.ended, speed: node.playbackRate,
                    seekable: !!node.seekable.length, duration: ms(node.duration),
                    title: (node.title || node.getAttribute('aria-label') || document.title).slice(0,120),
                    src: !node.mediaKeys && !node.srcObject && src.length <= 8192 &&
                        /^https?:/.test(src) ? src : ''});
                  if (rows.length === 24) break;
                }
              }
              if (op === 'LIST') return {rows};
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
                  if (s.close || v.hasAttribute('popover')) return null;
                  const old = v.getAttribute('style'), controls = v.controls;
                  s.close = () => {
                    unboost();
                    if (v.matches(':popover-open')) v.hidePopover();
                    v.removeAttribute('popover');
                    if (old === null) v.removeAttribute('style'); else v.setAttribute('style', old);
                    v.controls = controls;
                    delete s.close;
                    removeEventListener('pagehide', close);
                  };
                  const close = s.close;
                  addEventListener('pagehide', close);
                  try {
                    v.setAttribute('popover','manual');
                    v.controls = false;
                    for (const [k,value] of Object.entries({position:'fixed',inset:'0',width:'100vw',
                        height:'100dvh','max-width':'none','max-height':'none',margin:'0',border:'0',
                        padding:'0','object-fit':'contain',background:'black',opacity:'1',transform:'none'}))
                      v.style.setProperty(k,value,'important');
                    v.showPopover();
                    if (!v.matches(':popover-open')) { close(); return null; }
                    if (v.paused) play();
                  } catch { close(); return null; }
                  break;
                }
                case 'STATUS': if (!s.close || !v.matches(':popover-open')) return null; break;
                case 'CLOSE': s.close?.(); break;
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
                case 'NORMAL': v.playbackRate = 1; break;
                case 'FAST': v.playbackRate = 1.5; break;
                case 'DOUBLE': v.playbackRate = 2; break;
                case 'SPEED': v.playbackRate = [1,1.25,1.5,2].find(x => x > v.playbackRate) || 1; break;
                case 'BOOST': s.boost ||= v.playbackRate; v.playbackRate = 2; break;
                case 'RELEASE': unboost(); break;
                case 'FIT': case 'CROP': case 'ORIGINAL':
                  v.style.setProperty('object-fit', {FIT:'contain', CROP:'cover', ORIGINAL:'none'}[op], 'important');
                  break;
              }
              return frame();
            })
        """.trimIndent()
    }
}
