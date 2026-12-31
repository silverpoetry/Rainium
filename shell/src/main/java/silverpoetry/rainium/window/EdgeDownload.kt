package silverpoetry.rainium.window

import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.design.BrowserMessage
import silverpoetry.rainium.design.MessageAction
import silverpoetry.rainium.design.MessageLabel
import silverpoetry.rainium.platform.BrowserViewport
import java.io.File
import java.io.IOException

internal fun WindowState.extensionOfferPage(): Boolean =
    selected?.mode == BrowsingMode.REGULAR && storeNotice() &&
        address.startsWith("https://microsoftedge.microsoft.com/", true)

internal fun WindowState.storeNotice(): Boolean =
    selected != null && !home && !extensionManager &&
        connection == Connection.ENCRYPTED && certificateWarning == null && networkFailure == null &&
        (address.startsWith("https://microsoftedge.microsoft.com/", true) ||
            (selected?.mode == BrowsingMode.PRIVATE && address.startsWith("https://chromewebstore.google.com/", true))) && ExtensionCatalog.detailId(address) != null

/** A browser-owned action, independent of the store's Edge-only install button.
 * Neither a navigation nor a script on the page can authorize a download. */
@Composable
internal fun EdgeDownload(browser: BrowserViewport, state: WindowState, catalog: StoreCatalog?, modifier: Modifier, manage: () -> Unit) {
    if (Build.VERSION.SDK_INT < 29 || !state.storeNotice() || catalog == null) return
    if (state.selected?.mode == BrowsingMode.PRIVATE) {
        BrowserMessage(modifier.widthIn(max = 340.dp), leading = {
            Icon(Icons.Outlined.Extension, null, Modifier.size(21.dp))
        }, action = {}) { MessageLabel("安装扩展请使用普通标签页", "无痕模式") }
        return
    }
    if (!state.extensionOfferPage()) return
    val product = remember(state.address) { EdgeProduct.fromPage(state.address) } ?: return
    key(state.selected, state.documentEpoch, product.id) {
        EdgeProductAction(browser, product, catalog, modifier, manage)
    }
}

@Composable
private fun EdgeProductAction(browser: BrowserViewport, product: EdgeProduct, catalog: StoreCatalog, modifier: Modifier, manage: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var installing by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(-1) }
    var error by remember { mutableStateOf<String?>(null) }
    var installed by remember { mutableIntStateOf(browser.storeState(product.id)) }

    fun install() {
        if (job != null || installing) return
        installed = browser.storeState(product.id)
        if (installed > 0) return
        if (installed < 0) {
            error = "请等待商店详情页加载完成"
            return
        }
        progress = -1
        error = null
        job = scope.launch {
            val result = CompletableDeferred<String>()
            try {
                val version = catalog.productVersion()
                withContext(Dispatchers.IO) {
                    val file = File.createTempFile("edge-", ".crx", context.cacheDir)
                    var handedOff = false
                    try {
                        val transfer = coroutineContext
                        product.fetchPackage(version, file) { percent ->
                            transfer.ensureActive()
                            if (percent != progress) progress = percent
                        }
                        withContext(Dispatchers.Main.immediate) {
                            ensureActive()
                            // Handoff requires the same top-level document a second time.
                            handedOff = browser.installStoreFile(product.id, file.absolutePath) { result.complete(it) }
                            if (!handedOff) throw IOException()
                            installing = true
                        }
                    } finally {
                        // Chromium owns deletion after handoff, even if this composable is disposed.
                        if (!handedOff) file.delete()
                    }
                }
                val outcome = result.await()
                installed = browser.storeState(product.id)
                error = when (outcome) {
                    "" -> if (installed > 0) null else "请在扩展管理中查看安装状态"
                    "cancel" -> null
                    "changed" -> "商店页面已切换，请重试"
                    "failed" -> "此扩展无法安装"
                    else -> outcome.take(180)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                error = "未能获取扩展，请检查网络后重试"
            } catch (_: SecurityException) {
                error = "无法访问扩展下载服务"
            } finally {
                installing = false
                job = null
            }
        }
    }

    val busy = job != null
    val label = when {
        installing -> "正在检查扩展"
        busy && progress >= 0 -> "正在下载扩展 $progress%"
        busy -> "正在下载扩展"
        installed == 1 -> "已添加到 Rainium"
        installed == 2 -> "已安装，尚未启用"
        error != null -> "未能安装扩展"
        else -> "在 Rainium 中安装"
    }
    BrowserMessage(modifier.widthIn(max = 340.dp), leading = {
        if (busy) {
            if (progress in 0..99 && !installing) CircularProgressIndicator(
                { progress / 100f }, Modifier.size(20.dp), strokeWidth = 2.dp)
            else CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else Icon(Icons.Outlined.Extension, null, Modifier.size(21.dp))
    }, action = {
        when {
            installing -> Unit
            busy -> MessageAction("取消", { job?.cancel() })
            installed > 0 -> MessageAction("管理", manage)
            else -> MessageAction(if (error == null) "安装" else "重试", ::install)
        }
    }) {
        MessageLabel(label, error ?: "Microsoft Edge 加载项")
    }
}
