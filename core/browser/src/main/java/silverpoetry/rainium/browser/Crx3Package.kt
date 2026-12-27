package silverpoetry.rainium.browser

import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * Bounded CRX3 import. The verifier uses Android/JCA implementations. Every presented proof
 * must verify, including a proof whose public key matches the signed extension id.
 * See Chromium components/crx_file/crx3.proto and crx_verifier.cc.
 */
object Crx3Package {
    const val MAX_ARCHIVE = 32 * 1024 * 1024
    private const val MAX_HEADER = 1024 * 1024
    const val MAX_FILE = MAX_ARCHIVE + MAX_HEADER + 12

    private class Proof(val keyId: String, val signature: Signature, val value: ByteArray)

    // The fields needed by this version of CRX are length-delimited. Unknown wire types
    // are not interpreted as keys or data. Reject ambiguous and oversized encodings.
    private class Message(bytes: ByteArray) {
        private val fields = mutableMapOf<Int, MutableList<ByteArray>>()
        private val buffer = ByteBuffer.wrap(bytes)
        private fun number(): Int {
            var result = 0L
            for (shift in 0..28 step 7) {
                require(buffer.hasRemaining())
                val value = buffer.get().toInt() and 255
                result = result or ((value and 127).toLong() shl shift)
                if (value < 128) {
                    require(result <= Int.MAX_VALUE && (shift == 0 || value != 0))
                    return result.toInt()
                }
            }
            throw IllegalArgumentException("Invalid CRX field size")
        }

        init {
            var count = 0
            while (buffer.hasRemaining()) {
                require(++count <= 32)
                val tag = number()
                val field = tag ushr 3
                require(field > 0 && (tag and 7) == 2)
                val length = number()
                require(length <= buffer.remaining())
                fields.getOrPut(field) { mutableListOf() }.add(ByteArray(length).also { buffer.get(it) })
            }
        }

        fun all(id: Int): List<ByteArray> = fields[id].orEmpty()
        fun one(id: Int) = requireNotNull(all(id).singleOrNull())
    }

    private fun extensionId(bytes: ByteArray): String {
        require(bytes.size == 16)
        return buildString(32) {
            for (byte in bytes) {
                append('a' + ((byte.toInt() ushr 4) and 15))
                append('a' + (byte.toInt() and 15))
            }
        }
    }

    fun keyId(encoded: ByteArray) = extensionId(
        MessageDigest.getInstance("SHA-256").digest(encoded).copyOf(16))

    private fun proof(data: ByteArray, rsa: Boolean): Proof {
        val fields = Message(data)
        val publicKey = fields.one(1)
        val signature = fields.one(2)
        require(publicKey.size in 32..8192 && signature.size in 32..8192)
        val key = KeyFactory.getInstance(if (rsa) "RSA" else "EC")
            .generatePublic(X509EncodedKeySpec(publicKey))
        val verifier = Signature.getInstance(if (rsa) "SHA256withRSA" else "SHA256withECDSA")
        verifier.initVerify(key)
        return Proof(keyId(publicKey), verifier, signature)
    }

    /** Target is a fresh, private empty file. Never run or publish a payload on error. */
    fun extract(input: InputStream, target: File, expectedId: String? = null): String {
        require(target.isFile && target.length() == 0L)
        var verified = false
        try {
            val stream = DataInputStream(input.buffered())
            require(stream.readInt() == 0x43723234 && Integer.reverseBytes(stream.readInt()) == 3)
            val size = Integer.reverseBytes(stream.readInt())
            require(size in 1..MAX_HEADER)
            val header = Message(ByteArray(size).also(stream::readFully))
            val signed = header.one(10000)
            val id = extensionId(Message(signed).one(1))
            require(expectedId == null || id == expectedId)
            val rsa = header.all(2)
            val ec = header.all(3)
            require(rsa.size + ec.size in 1..8)
            val proofs = rsa.map { proof(it, true) } + ec.map { proof(it, false) }
            require(proofs.any { it.keyId == id })
            val length = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(signed.size).array()
            for (proof in proofs) {
                proof.signature.update("CRX3 SignedData\u0000".toByteArray(Charsets.US_ASCII))
                proof.signature.update(length)
                proof.signature.update(signed)
            }
            val buffer = ByteArray(64 * 1024)
            var total = 0
            target.outputStream().buffered().use { output ->
                stream.readFully(buffer, 0, 4)
                require(ByteBuffer.wrap(buffer, 0, 4).int == 0x504b0304)
                var count = 4
                while (count != -1) {
                    total += count
                    require(count > 0 && total <= MAX_ARCHIVE)
                    for (proof in proofs) proof.signature.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                    count = stream.read(buffer)
                }
            }
            require(proofs.all { it.signature.verify(it.value) })
            verified = true
            return id
        } finally {
            if (!verified) target.delete()
        }
    }
}
