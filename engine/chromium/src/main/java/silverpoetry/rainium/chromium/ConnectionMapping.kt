package silverpoetry.rainium.chromium

import silverpoetry.rainium.browser.Connection
import silverpoetry.rainium.browser.NetworkProblem

/** Chromium net/base/net_error_list.h. Never classify an HTTP 4xx or 5xx as a transport failure. */
internal fun networkProblem(code: Int): NetworkProblem? = when (code) {
    0, -3 -> null
    -106 -> NetworkProblem.NO_INTERNET
    -105, -137 -> NetworkProblem.NAME
    -102 -> NetworkProblem.REFUSED
    -109, -108 -> NetworkProblem.UNREACHABLE
    -7, -118 -> NetworkProblem.TIMEOUT
    -21, -100, -101, -103, -356 -> NetworkProblem.DISCONNECTED
    -111, -115, -130, -136 -> NetworkProblem.PROXY
    -10, -20, -22, -138 -> NetworkProblem.ACCESS
    -29 -> NetworkProblem.HTTP_POLICY
    -107, -112, -113 -> NetworkProblem.TLS
    -200 -> NetworkProblem.CERT_NAME
    -201 -> NetworkProblem.CERT_DATE
    -202, -219 -> NetworkProblem.CERT_AUTHORITY
    in -299..-200 -> NetworkProblem.CERTIFICATE
    -310 -> NetworkProblem.REDIRECTS
    -324 -> NetworkProblem.EMPTY_RESPONSE
    else -> NetworkProblem.OTHER
}

/** components/security_state/core/security_state.h. Unknown levels never get a secure indicator. */
internal fun connectionFor(address: String, level: Int, failure: NetworkProblem?): Connection = when {
    failure?.certificate == true || level == 5 -> Connection.DANGEROUS
    failure != null -> Connection.UNKNOWN
    address.startsWith("http://") -> Connection.HTTP
    level == 6 -> Connection.WARNING
    level == 3 && address.startsWith("https://") -> Connection.ENCRYPTED
    else -> Connection.UNKNOWN
}
