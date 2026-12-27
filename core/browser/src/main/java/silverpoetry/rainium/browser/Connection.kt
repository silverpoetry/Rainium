package silverpoetry.rainium.browser

/** Security belongs to the committed document. The URL scheme alone is insufficient. */
enum class Connection { UNKNOWN, ENCRYPTED, HTTP, WARNING, DANGEROUS }

enum class NetworkProblem {
    NO_INTERNET, NAME, REFUSED, UNREACHABLE, TIMEOUT, DISCONNECTED, PROXY, ACCESS, HTTP_POLICY,
    TLS, CERTIFICATE, CERT_AUTHORITY, CERT_NAME, CERT_DATE, REDIRECTS, EMPTY_RESPONSE, OTHER;

    val certificate get() = this == CERTIFICATE || this == CERT_AUTHORITY || this == CERT_NAME || this == CERT_DATE
}

/** Separate from renderer termination. Never retry a submission on behalf of the user. */
data class NetworkFailure(val problem: NetworkProblem, val retryable: Boolean, val replacePage: Boolean = false)

/** One-use, in-memory capability for the displayed certificate warning. Never serialize it. */
class CertificateWarning(
    val authority: String,
    val problem: NetworkProblem,
    val error: Int,
    val status: Status,
) {
    enum class Status { CHECKING, CAN_CONTINUE, BLOCKED, UNKNOWN, SUBMITTED }
    enum class Action { LEAVE, CONTINUE, SHOW_ORIGINAL }
}
