package silverpoetry.rainium.browser

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

/** The host supplies its native history compatibility identifier. */
class SnapshotFormat(engine: String) {
    init { require(engine.matches(Regex("[a-zA-Z0-9._/-]{1,128}"))) }
    internal val header = "window/1/$engine"
    internal val withPins = "window/2/$engine"
}

/** Only regular tabs are represented. Native history stays opaque to window logic. */
class WindowSession(val tabs: List<Tab>, val selected: Int, val pinnedCount: Int = 0) {
    class Tab(val position: HomeHistory.Position, val title: String, val state: ByteArray) {
        init {
            require(title.length <= MAX_TITLE && state.size <= MAX_TAB)
            require((position == HomeHistory.Position.EMPTY) == state.isEmpty())
        }
    }

    init {
        require(tabs.size in 1..MAX_TABS && selected in tabs.indices)
        require(pinnedCount in 0..tabs.size)
        require(tabs.sumOf { it.state.size.toLong() } <= MAX_HISTORY)
    }

    internal fun sameContents(other: WindowSession?): Boolean {
        if (this === other) return true
        if (other == null || selected != other.selected || pinnedCount != other.pinnedCount ||
            tabs.size != other.tabs.size) return false
        return tabs.indices.all { i ->
            val left = tabs[i]
            val right = other.tabs[i]
            left.position == right.position && left.title == right.title &&
                left.state.contentEquals(right.state)
        }
    }

    private fun payload(out: DataOutputStream, format: SnapshotFormat) {
        out.writeUTF(if (pinnedCount == 0) format.header else format.withPins)
        if (pinnedCount > 0) out.writeInt(pinnedCount)
        out.writeInt(selected)
        out.writeInt(tabs.size)
        for (tab in tabs) {
            out.writeUTF(tab.position.name)
            out.writeUTF(tab.title)
            out.writeInt(tab.state.size)
            out.write(tab.state)
        }
    }

    /** Keep the existing checksum prefix without buffering several full copies of the profile.
     * The owner supplies immutable snapshots and closes its own stream after atomic commit. */
    fun writeTo(target: OutputStream, format: SnapshotFormat) {
        val hash = MessageDigest.getInstance("SHA-256")
        payload(DataOutputStream(DigestOutputStream(discard, hash)), format)
        val out = DataOutputStream(target)
        out.write(hash.digest())
        payload(out, format)
        out.flush()
    }

    fun encode(format: SnapshotFormat): ByteArray =
        ByteArrayOutputStream().also { writeTo(it, format) }.toByteArray()

    companion object {
        const val MAX_TITLE = 256
        const val MAX_TABS = 256
        const val MAX_TAB = 1024 * 1024
        const val MAX_HISTORY = 12 * MAX_TAB
        const val MAX_FILE = MAX_HISTORY + 1024 * MAX_TABS
        private val discard = object : OutputStream() {
            override fun write(b: Int) = Unit
            override fun write(b: ByteArray, off: Int, len: Int) = Unit
        }

        fun decode(bytes: ByteArray, format: SnapshotFormat): WindowSession {
            require(bytes.size in 33..MAX_FILE)
            return readFrom(ByteArrayInputStream(bytes), format)
        }

        /** Validate all lengths before allocation, then verify the entire record before
         * returning any opaque bytes to the engine. The file owner bounds the file length. */
        fun readFrom(source: InputStream, format: SnapshotFormat): WindowSession {
            try {
                val expected = ByteArray(32)
                DataInputStream(source).readFully(expected)
                val hash = MessageDigest.getInstance("SHA-256")
                val input = DataInputStream(DigestInputStream(source, hash))
                val pinned = when (input.readUTF()) {
                    format.header -> 0
                    format.withPins -> input.readInt().also { require(it in 1..MAX_TABS) }
                    else -> throw IllegalArgumentException("Incompatible session")
                }
                val selected = input.readInt()
                val count = input.readInt()
                require(count in 1..MAX_TABS && selected in 0 until count && pinned <= count)
                var remaining = MAX_HISTORY
                val tabs = List(count) {
                    val position = HomeHistory.Position.valueOf(input.readUTF())
                    val title = input.readUTF()
                    require(title.length <= MAX_TITLE)
                    val size = input.readInt()
                    require(size in 0..minOf(MAX_TAB, remaining))
                    remaining -= size
                    Tab(position, title, ByteArray(size).also(input::readFully))
                }
                require(input.read() == -1 && MessageDigest.isEqual(expected, hash.digest()))
                return WindowSession(tabs, selected, pinned)
            } catch (error: java.io.EOFException) {
                throw IllegalArgumentException("Incomplete session", error)
            } catch (error: java.io.UTFDataFormatException) {
                throw IllegalArgumentException("Invalid session text", error)
            }
        }
    }
}
