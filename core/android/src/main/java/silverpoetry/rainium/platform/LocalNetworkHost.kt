package silverpoetry.rainium.platform

/** Requests the OS permission after a user asks to visit a local origin. Never persists destinations. */
interface LocalNetworkHost {
    fun requestLocalAccess(authority: String, result: (Boolean) -> Unit)
}
