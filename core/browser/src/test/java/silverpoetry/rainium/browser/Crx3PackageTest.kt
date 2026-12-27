package silverpoetry.rainium.browser

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class Crx3PackageTest {
    private fun little(n: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array()
    private fun variable(value: Int): ByteArray = if (value < 128) byteArrayOf(value.toByte())
        else byteArrayOf((128 or (value and 127)).toByte()) + variable(value ushr 7)
    private fun field(number: Int, bytes: ByteArray) = variable(8 * number + 2) + variable(bytes.size) + bytes

    @Test fun signedContainerRequiresMatchingIdentifierAndUnmodifiedContent() {
        val key = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val signed = field(1, MessageDigest.getInstance("SHA-256").digest(key.public.encoded).copyOf(16))
        val id = Crx3Package.keyId(key.public.encoded)
        val zip = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { stream ->
                stream.putNextEntry(ZipEntry("manifest.json"))
                stream.write("{}".toByteArray())
                stream.closeEntry()
            }
        }.toByteArray()
        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(key.private)
        signer.update("CRX3 SignedData\u0000".toByteArray() + little(signed.size) + signed + zip)
        val proof = field(1, key.public.encoded) + field(2, signer.sign())
        val header = field(2, proof) + field(10000, signed)
        val input = "Cr24".toByteArray() + little(3) + little(header.size) + header + zip
        val target = File.createTempFile("crx-positive", ".zip")
        try {
            assertEquals(id, Crx3Package.extract(input.inputStream(), target, id))
            assertArrayEquals(zip, target.readBytes())
        } finally { target.delete() }
        fun reject(data: ByteArray, expected: String = id) {
            val invalid = File.createTempFile("crx-negative", ".zip")
            assertThrows(Exception::class.java) { Crx3Package.extract(data.inputStream(), invalid, expected) }
            assertFalse(invalid.exists())
        }
        reject(input, "a".repeat(32))
        reject(input.copyOf().apply { set(lastIndex, (last().toInt() xor 1).toByte()) })
        reject(input.copyOf(14))
        reject(input + byteArrayOf(3))
        reject("Cr24".toByteArray() + little(3) + little(Int.MAX_VALUE))
    }

    @Test fun externalFixtureIfSupplied() {
        // Public test package stays outside git. Verify the actual signed payload, never run it here.
        val fixture = File("../../.work/daily/fixture/edge-immersive.crx")
        org.junit.Assume.assumeTrue(fixture.isFile)
        val target = File.createTempFile("edge-review", ".zip")
        try {
            val expected = "amkbmndfnliijdhojkpoglbnaaahippg"
            fixture.inputStream().use { assertEquals(expected, Crx3Package.extract(it, target, expected)) }
            java.util.zip.ZipFile(target).use { assertNotNull(it.getEntry("manifest.json")) }
        } finally { target.delete() }
    }
}
