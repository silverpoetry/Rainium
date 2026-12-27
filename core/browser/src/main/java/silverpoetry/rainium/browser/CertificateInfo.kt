package silverpoetry.rainium.browser

/** One-shot view of the current certificate. Parse away from the UI; never store the raw chain. */
fun interface CertificateSource {
    fun read(): CertificateInfo?
}

class CertificateInfo(
    val validFrom: Long,
    val validUntil: Long,
    val fingerprint: String,
)
