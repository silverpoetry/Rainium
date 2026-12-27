package silverpoetry.rainium.browser

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.util.UUID

/** Two synthetic page states for exercising snapshot decoding without real profiles. */
internal class SessionFixture(
    val run: UUID,
    val writer: UUID,
    val selected: Int,
    val tabs: List<Tab>,
) {
    class Tab(val id: UUID, val previousNonce: String, val state: ByteArray)

    init {
        require(tabs.size == COUNT && tabs.map { it.id }.distinct().size == COUNT)
        require(selected in tabs.indices)
        require(tabs.all { it.state.size in 1..MAX_TAB && it.previousNonce.matches(NONCE) })
    }

    fun encode(): ByteArray {
        val storage = ByteArrayOutputStream()
        DataOutputStream(storage).use { out ->
            out.writeUTF(FORMAT)
            out.writeUTF(run.toString())
            out.writeUTF(writer.toString())
            out.writeInt(selected)
            tabs.forEach {
                out.writeUTF(it.id.toString())
                out.writeUTF(it.previousNonce)
                out.writeInt(it.state.size)
                out.write(it.state)
            }
        }
        val payload = storage.toByteArray()
        return digest(payload) + payload
    }

    companion object {
        const val MAX_TAB = 64 * 1024
        const val MAX_FILE = 2 * MAX_TAB + 512
        private const val FORMAT = "test/session/synthetic-v1"
        private const val COUNT = 2
        private val NONCE = Regex("[0-9a-f]{16}")
        private fun digest(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

        fun decode(bytes: ByteArray): SessionFixture {
            require(bytes.size in 33..MAX_FILE)
            val payload = bytes.copyOfRange(32, bytes.size)
            require(MessageDigest.isEqual(bytes.copyOf(32), digest(payload))) { "Corrupt session fixture" }
            return DataInputStream(ByteArrayInputStream(payload)).use { input ->
                require(input.readUTF() == FORMAT)
                val run = UUID.fromString(input.readUTF())
                val writer = UUID.fromString(input.readUTF())
                val selected = input.readInt()
                val tabs = List(COUNT) {
                    val id = UUID.fromString(input.readUTF())
                    val nonce = input.readUTF()
                    val length = input.readInt()
                    require(length in 1..MAX_TAB)
                    Tab(id, nonce, ByteArray(length).also(input::readFully))
                }
                check(input.read() == -1)
                SessionFixture(run, writer, selected, tabs)
            }
        }
    }
}
