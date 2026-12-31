package silverpoetry.rainium.browser

/** One-shot view of the current certificate. Parse away from the UI; never store the raw chain. */
fun interface CertificateSource {
    fun read(): CertificateInfo?
}

class CertificateInfo(
    val validFrom: Long,
    val validUntil: Long,
    val fingerprint: String,
    val subject: String = "",
    val issuer: String = "",
) {
    companion object {
        /** Parse only the leaf from this document. The engine provides the trust decision. */
        fun decode(encoded: ByteArray): CertificateInfo? {
            if (encoded.isEmpty() || encoded.size > 256 * 1024) return null
            return try {
                val certificate = java.security.cert.CertificateFactory.getInstance("X.509")
                    .generateCertificate(encoded.inputStream()) as java.security.cert.X509Certificate
                val fingerprint = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(certificate.encoded).joinToString(":") { "%02X".format(it) }
                CertificateInfo(certificate.notBefore.time, certificate.notAfter.time, fingerprint,
                    certificate.subjectX500Principal.name, certificate.issuerX500Principal.name)
            } catch (_: java.security.GeneralSecurityException) {
                null
            }
        }
    }
}
