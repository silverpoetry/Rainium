package silverpoetry.rainium.window

import android.database.SQLException
import androidx.compose.runtime.*
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.platform.BrowserViewport

/** Activity-scoped coordinator. The website snapshot never becomes saved UI state. */
internal class ProfileDataActions(private val browser: BrowserViewport,
    private val appDecisions: AppDecisions? = null) {
    val history get() = browser.historyStore
    val profile get() = browser.browsingData()
    var busy by mutableStateOf(false)
        private set
    var revision by mutableIntStateOf(0)
        private set
    var result by mutableStateOf<String?>(null)
        private set

    fun acknowledge() { result = null }

    private suspend fun perform(operation: suspend (BrowsingData) -> String) {
        if (busy) return
        val data = profile ?: run {
            result = "请先切换到普通标签页"
            return
        }
        busy = true
        result = null
        // Once the user confirms an erase, closing the settings page must not
        // silently skip the local half of an already accepted native operation.
        try {
            withContext(NonCancellable) {
                result = operation(data)
                revision++
            }
        } catch (_: SQLException) {
            result = "网页数据已处理，历史列表清理失败。请检查设备空间后重试。"
            revision++
        } finally {
            busy = false
        }
    }

    suspend fun remove(site: StoredSite) = perform { data ->
        val status = suspendCoroutine { next -> data.clearSite(site, next::resume) }
        if (status == ClearingResult.FINISHED) "已清理 " + site.host else status.message
    }

    suspend fun clear(period: DataPeriod, selection: Set<DataCategory>) = perform { data ->
        if (selection.isEmpty()) return@perform "请先选择要清除的数据"
        val since = period.since(System.currentTimeMillis())
        val status = suspendCoroutine { next -> data.clear(period, selection, next::resume) }
        if (status != ClearingResult.FINISHED) return@perform status.message
        if (DataCategory.PERMISSIONS in selection) appDecisions?.clearSince(since)
        if (DataCategory.HISTORY in selection) {
            val store = history ?: return@perform "网页数据已处理，历史列表暂时无法访问"
            store.clearSince(since)
            browser.forgetClosed(since)
        }
        if (period == DataPeriod.ALL && (DataCategory.HISTORY in selection || DataCategory.CACHE in selection))
            browser.icons?.clear()
        "已清除" + period.label + "的所选数据"
    }

    private val ClearingResult.message get() = when (this) {
        ClearingResult.BUSY -> "清理正在进行，请稍候"
        ClearingResult.UNCONFIRMED -> "未收到清理结果，请重新检查存储用量"
        ClearingResult.STALE -> "资料范围已变化，请刷新后重试"
        ClearingResult.FINISHED -> "清理完成"
    }
}

internal val DataPeriod.label: String get() = when (this) {
    DataPeriod.MINUTES_15 -> "最近 15 分钟"
    DataPeriod.HOUR -> "最近 1 小时"
    DataPeriod.DAY -> "最近 24 小时"
    DataPeriod.WEEK -> "最近 7 天"
    DataPeriod.FOUR_WEEKS -> "最近 4 周"
    DataPeriod.ALL -> "全部时间"
}
