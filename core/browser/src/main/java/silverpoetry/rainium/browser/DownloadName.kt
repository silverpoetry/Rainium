package silverpoetry.rainium.browser

/** The UI may change only the basename. Never change the type Chromium evaluated. */
object DownloadName {
    private fun extension(name: String) = name.substringAfterLast('.', "")
    @JvmStatic fun valid(original: String, name: String): Boolean =
        name.isNotBlank() && name == name.trim() && name.toByteArray().size <= 255 &&
            !name.startsWith('.') && !name.endsWith('.') &&
            name.none { it in "\\/:*?\"<>|" || it.isISOControl() || it.category == CharCategory.FORMAT } &&
            extension(name).equals(extension(original), ignoreCase = true)
}
