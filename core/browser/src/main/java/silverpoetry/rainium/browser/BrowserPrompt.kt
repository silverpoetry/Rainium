package silverpoetry.rainium.browser

/** One-shot native confirmation, owned by the originating window. */
class BrowserPrompt(
    val title: String, val paragraphs: List<String>, val positive: String, val negative: String,
    val checkbox: String?, val checked: Boolean,
    private var callback: java.util.function.BiConsumer<Boolean?, Boolean>?,
) {
    /** Only the native diagnostics action can opt into the grouped information layout. */
    var diagnostics: Boolean = false
        private set

    fun asDiagnostics(): BrowserPrompt = apply { diagnostics = true }

    /** Only the download bridge can designate a native file offer. Web alerts stay modal. */
    var downloadBytes: Long? = null
        private set

    fun asDownload(bytes: Long): BrowserPrompt = apply { downloadBytes = bytes.coerceAtLeast(0) }

    /** Optional transient text. Never save website-provided input to instance state. */
    var input: String? = null
        private set

    fun editInput(value: String) {
        if (input != null && callback != null && value.length <= MAX_INPUT) input = value
    }

    fun withInput(initial: String?): BrowserPrompt = apply {
        if (callback != null) input = initial?.take(MAX_INPUT)
    }

    var extension: ExtensionReview? = null
        private set
    var sameExtension: Boolean = false
        private set
    fun withExtension(review: ExtensionReview, present: Boolean): BrowserPrompt = apply {
        if (callback != null) {
            extension = review
            sameExtension = present
        }
    }

    /** The engine owns the icon. It lives only for the lifetime of this prompt. */
    class DesktopInstall<T : Any>(val name: String, val icon: T)
    var desktop: DesktopInstall<*>? = null
        private set
    fun <T : Any> withDesktopInstall(name: String, icon: T, editable: Boolean) = apply {
        if (callback != null) {
            desktop = DesktopInstall(name, icon)
            if (editable) withInput(name)
        }
    }

    var install: InstallConsent? = null
        private set
    fun withInstall(consent: InstallConsent) = apply {
        if (callback != null) install = consent
    }

    var applications: AppSelection? = null
        private set

    fun withApplications(choices: AppSelection) = apply {
        if (callback != null) applications = choices
    }

    var devices: DeviceChoices? = null
        private set
    var field: PageField? = null
        private set
    var authentication: HttpLogin? = null
        private set

    fun invalidate() {
        callback = null
        input = null
        extension = null
        sameExtension = false
        install = null
        desktop = null
        applications = null
        devices?.close()
        devices = null
        field?.withdraw()
        field = null
        authentication?.invalidate()
        authentication = null
    }

    companion object {
        @JvmStatic
        fun picker(field: PageField): BrowserPrompt =
            BrowserPrompt("网页输入", emptyList(), "确定", "取消", null, false) { _, _ ->
                field.cancel()
            }.apply { this.field = field }

        @JvmStatic
        fun authenticate(message: String, login: HttpLogin): BrowserPrompt =
            BrowserPrompt("网站登录", listOf(message), "登录", "取消", null, false) { _, _ ->
                login.cancel()
            }.apply { authentication = login }

        @JvmStatic
        fun usb(origin: String, choices: DeviceChoices, complete: java.util.function.Consumer<String?>): BrowserPrompt =
            BrowserPrompt("连接 USB 设备", listOf(origin, "网站只能连接你选择的设备。"),
                "连接", "取消", null, false) { accepted, _ ->
                complete.accept(if (accepted == true) choices.result() else null)
            }.apply { devices = choices }

        const val MAX_INPUT = 32768

        @JvmStatic
        fun repost(complete: java.util.function.Consumer<Boolean>) = BrowserPrompt(
            "重新提交表单？", listOf("刷新会再次发送已填写的内容，可能造成重复下单或付款。"),
            "重新提交", "取消", null, false,
        ) { accepted, _ -> complete.accept(accepted == true) }
    }

    fun answer(accepted: Boolean?, selected: Boolean) {
        val respond = callback ?: return
        callback = null
        try {
            respond.accept(accepted, selected)
        } finally {
            invalidate()
        }
    }
}
