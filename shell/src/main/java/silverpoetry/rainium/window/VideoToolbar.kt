package silverpoetry.rainium.window

import silverpoetry.rainium.browser.VideoPreferences

/** Each optional command has one owner for a given presentation. Transport,
 * return and the editor remain accessible for every toolbar configuration. */
internal enum class VideoTool(val label: String, val icon: Int) {
    SPEED("播放速度", R.drawable.player_rate),
    PIP("系统画中画", R.drawable.ic_pip),
    MINI("网页小窗", R.drawable.player_mini),
    PLAYER("打开播放器", R.drawable.player_open),
    AUDIO("静音与取消静音", R.drawable.player_volume),
    PLAY("播放与暂停", R.drawable.player_play),
    BACK("后退十秒", R.drawable.player_back),
    NEXT("前进十秒", R.drawable.player_next),
}

internal data class VideoToolbar(
    val pinned: List<VideoTool> = standard,
    val bottom: List<VideoTool> = transport,
    val inline: List<VideoTool> = web,
) {
    init {
        require(pinned.distinct() == pinned && header.containsAll(pinned))
        require(bottom.distinct() == bottom && transport.containsAll(bottom) && VideoTool.PLAY in bottom)
        require(inline.distinct() == inline && page.containsAll(inline) && VideoTool.PLAYER in inline)
    }
    fun layout(system: Boolean, small: Boolean, slots: Int): Placement {
        val supported = header.filter { when (it) {
            VideoTool.PIP -> system
            VideoTool.MINI -> small
            else -> true
        } }
        val visible = pinned.filter { it in supported }.take(slots)
        return Placement(visible, supported - visible.toSet())
    }

    data class Placement(val bar: List<VideoTool>, val quick: List<VideoTool>)
    companion object {
        val standard = listOf(VideoTool.SPEED, VideoTool.PIP)
        val header = standard + VideoTool.MINI
        val transport = listOf(VideoTool.BACK, VideoTool.PLAY, VideoTool.NEXT, VideoTool.AUDIO)
        val web = listOf(VideoTool.PLAYER, VideoTool.PLAY, VideoTool.SPEED)
        val page = web + listOf(VideoTool.BACK, VideoTool.NEXT)
        fun read(values: Map<String, *>): VideoToolbar {
            fun parse(key: String, allowed: List<VideoTool>, preset: List<VideoTool>): List<VideoTool> {
                val value = values[key] as? String ?: return preset
                return value.take(128).split(',').mapNotNull { name -> allowed.find { it.name == name } }.distinct()
            }
            return VideoToolbar(parse(VideoPreferences.TOOLS, header, standard),
                parse(VideoPreferences.TRANSPORT, transport, transport).takeIf { VideoTool.PLAY in it } ?: transport,
                parse(VideoPreferences.INLINE_TOOLS, page, web).takeIf { VideoTool.PLAYER in it } ?: web)
        }
    }
}

/** A session edits positions and visibility independently. Hiding a button
 * keeps its place until Done. The persisted model contains visible tools only. */
internal data class ToolSlots(
    val order: List<VideoTool>, val shown: Set<VideoTool>, val fixed: VideoTool?,
) {
    val visible get() = order.filter(shown::contains)

    fun toggle(tool: VideoTool): ToolSlots = when {
        tool == fixed || tool !in order -> this
        tool in shown -> copy(shown = shown - tool)
        else -> copy(shown = shown + tool)
    }

    fun move(from: Int, to: Int): ToolSlots {
        if (from == to || from !in order.indices || to !in order.indices) return this
        return copy(order = order.toMutableList().apply { add(to, removeAt(from)) })
    }

    companion object {
        fun from(active: List<VideoTool>, all: List<VideoTool>, fixed: VideoTool? = null) =
            ToolSlots(active + (all - active.toSet()), active.toSet(), fixed)
    }
}

internal data class VideoDraft(
    val top: ToolSlots, val bottom: ToolSlots, val page: ToolSlots,
) {
    constructor(toolbar: VideoToolbar) : this(
        ToolSlots.from(toolbar.pinned, VideoToolbar.header),
        ToolSlots.from(toolbar.bottom, VideoToolbar.transport, VideoTool.PLAY),
        ToolSlots.from(toolbar.inline, VideoToolbar.page, VideoTool.PLAYER),
    )
    fun layout() = VideoToolbar(top.visible, bottom.visible, page.visible)
}
