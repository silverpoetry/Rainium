package silverpoetry.rainium.browser

/** Privacy boundary: no site, account, stack trace, child PID or input text is accepted here. */
enum class BrowserFault(val label: String) {
    ENGINE_LOAD("加载浏览内核"),
    ENGINE_CONTENT("启动网页服务"),
    ENGINE_PROFILE("打开浏览环境"),
    CHILD_BIND("连接网页服务"),
    CHILD_START("启动子进程"),
    RENDERER("网页渲染"),
    SESSION_READ("读取上次会话"),
    SESSION_WRITE("保存标签"),
    SESSION_FORMAT("上次会话不兼容或损坏"),
    TAB_RESTORE("恢复单个标签"),
    SESSION_CLEAR("清除旧标签副本"),
    HISTORY_WRITE("保存历史记录"),
    BOOKMARK_READ("书签记录异常"),
    HISTORY_READ("历史记录异常"),
    STORAGE_FULL("存储空间不足"),
    FILE_WRITE("保存文件"),
}

enum class SessionIssue(val fault: BrowserFault) {
    DAMAGED(BrowserFault.SESSION_FORMAT),
    UNAVAILABLE(BrowserFault.SESSION_READ),
    SAVE_FAILED(BrowserFault.SESSION_WRITE),
    PAGE_REJECTED(BrowserFault.TAB_RESTORE),
}

/** Volatile, process-local summary, shared with the About dialog only on request. */
object BrowserHealth {
    private val counts = IntArray(BrowserFault.entries.size)

    @JvmStatic
    @Synchronized
    fun record(fault: BrowserFault) {
        counts[fault.ordinal] = (counts[fault.ordinal] + 1).coerceAtMost(9999)
    }

    @Synchronized
    fun summary(): List<String> = BrowserFault.entries.mapNotNull { fault ->
        val count = counts[fault.ordinal]
        if (count > 0) fault.label + " × " + count else null
    }
}
