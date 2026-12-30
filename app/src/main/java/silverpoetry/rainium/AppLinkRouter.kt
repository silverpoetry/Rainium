package silverpoetry.rainium

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import java.util.function.BiConsumer
import java.util.function.BooleanSupplier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import silverpoetry.rainium.address.WebAddress
import silverpoetry.rainium.browser.*
import silverpoetry.rainium.chromium.SourceViewport

/** One request per window. Chromium supplies the already filtered recipients and owns navigation. */
class AppLinkRouter(
    private val host: ComponentActivity,
    private val viewport: SourceViewport,
    private val decisions: AppDecisions,
    private val showFailure: (String?, (Boolean) -> Unit) -> (() -> Unit),
) {
    private var pending: Request? = null

    fun cancel() { pending?.finish() }
    fun cancelFor(owner: Int) { pending?.takeIf { it.owner == owner }?.finish() }

    fun open(owner: Int, source: String, privateMode: Boolean, intent: Intent, matches: List<ResolveInfo>,
             alternative: String, valid: BooleanSupplier, done: BiConsumer<Boolean, String?>) {
        cancel()
        val page = WebAddress.parse(source)
        val data = intent.data
        val scheme = data?.scheme?.lowercase()
        if (page == null || page.origin.length > 384 || scheme == null || !AppLink.validScheme(scheme) ||
            intent.action != Intent.ACTION_VIEW || intent.selector != null || scheme in Reserved.schemes) {
            done.accept(false, null)
            return
        }
        // Do not forward arbitrary Android flags, components, grants, extras or browser metadata.
        val view = Intent(Intent.ACTION_VIEW, data).addCategory(Intent.CATEGORY_BROWSABLE)
        val policy = AppLinkPolicy(page, scheme, if (privateMode) null else decisions)
        val fallback = AppLink.webAlternative(page, alternative)
        val request = Request(owner, valid, done)
        pending = request
        request.job = host.lifecycleScope.launch {
            val (targets, plan) = withContext(Dispatchers.IO) {
                val targets = recipients(matches, intent.`package`)
                targets to policy.plan(targets.map { it.app })
            }
            if (!request.live()) return@launch request.finish()
            fun unavailable() {
                if (!request.live()) return request.finish()
                if (fallback == null) {
                    // There is no navigation to hold open while a notice is visible.
                    showFailure(null) {}
                    return request.finish()
                }
                request.hideFailure = showFailure(fallback.authority) { open ->
                    request.finish(url = fallback.value.takeIf { open && request.live() })
                }
                // Even if the UI is interrupted, Chromium must get a terminal reply.
                request.expiry = host.lifecycleScope.launch {
                    kotlinx.coroutines.delay(12_000)
                    request.finish()
                }
            }
            fun launchApp(item: AppRecipient, remember: Boolean) {
                if (!request.live()) return request.finish()
                val target = targets.first { it.app === item }
                val outgoing = Intent(view).setComponent(target.component)
                if (!stillInstalled(target, view)) return unavailable()
                try {
                    host.startActivity(outgoing)
                } catch (_: RuntimeException) {
                    return unavailable()
                }
                if (remember) policy.remember(item, true)
                request.finish(opened = true)
            }
            when {
                targets.isEmpty() -> unavailable()
                plan.choices.isEmpty() -> request.finish()
                plan.automatic != null -> launchApp(requireNotNull(plan.automatic), false)
                else -> {
                    val choice = AppSelection(plan.choices)
                    val remember = plan.choices.all(policy::canRemember)
                    val label = if (remember) "记住对此应用的选择" else null
                    val origin = page.scheme + "://" + page.authority
                    val details = if (privateMode) "无痕浏览中，应用仍会收到完整链接，可能保留访问记录。"
                        else "应用将收到完整链接。"
                    val prompt = BrowserPrompt("打开其他应用？",
                        listOf("$origin 请求打开应用。$details"), "打开", "拒绝", label, false,
                    ) { yes, checked ->
                        request.withdraw()
                        val selected = choice.selected
                        if (!request.live()) request.finish()
                        else if (yes == true) launchApp(selected, remember && checked)
                        else {
                            if (yes == false && remember && checked) policy.remember(selected, false)
                            request.finish()
                        }
                    }.withApplications(choice)
                    request.show(prompt)
                }
            }
        }
    }

    private inner class Request(
        val owner: Int, val valid: BooleanSupplier, val done: BiConsumer<Boolean, String?>,
    ) {
        var job: Job? = null
        var expiry: Job? = null
        var hideFailure: (() -> Unit)? = null
        var shown: BrowserPrompt? = null

        fun live() = pending === this && host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            !host.isFinishing && !host.isDestroyed && valid.asBoolean

        fun show(prompt: BrowserPrompt) {
            shown = prompt
            if (!live() || !viewport.prompt(owner, prompt)) finish()
        }

        fun withdraw() {
            shown?.let { viewport.withdraw(it) }
            shown = null
        }

        fun finish(opened: Boolean = false, url: String? = null) {
            if (pending !== this) return
            pending = null
            job?.cancel()
            expiry?.cancel()
            hideFailure?.invoke()
            shown?.invalidate()
            withdraw()
            done.accept(opened, url)
        }
    }

    private class Target(val app: AppRecipient, val component: ComponentName)

    @Suppress("DEPRECATION")
    private fun recipients(matches: List<ResolveInfo>, requested: String?): List<Target> {
        val pm = host.packageManager
        return matches.mapNotNull { it.activityInfo }.filter {
            it.enabled && it.exported && it.applicationInfo.enabled &&
                it.packageName != host.packageName && it.applicationInfo.uid != host.applicationInfo.uid &&
                (requested == null || it.packageName == requested) && AppLink.validPackage(it.packageName)
        }.distinctBy { it.packageName }.mapNotNull { activity ->
            try {
                val name = activity.packageName
                val installed = pm.getPackageInfo(name, 0).firstInstallTime
                val label = activity.applicationInfo.loadLabel(pm).toString().filterNot {
                    it.isISOControl() || it.category == CharCategory.FORMAT
                }.trim().take(48).ifBlank { name }
                Target(AppRecipient(name, label, installed), ComponentName(name, activity.name))
            } catch (_: PackageManager.NameNotFoundException) {
                null
            } catch (_: RuntimeException) { null }
        }
    }

    @Suppress("DEPRECATION")
    private fun stillInstalled(target: Target, view: Intent): Boolean = try {
        val pm = host.packageManager
        val id = target.app.packageId
        pm.getPackageInfo(id, 0).firstInstallTime == target.app.installed &&
            pm.queryIntentActivities(Intent(view).setPackage(id), PackageManager.MATCH_DEFAULT_ONLY).any {
                val info = it.activityInfo
                info != null && info.exported && info.enabled && info.packageName == id &&
                    info.name == target.component.className && info.applicationInfo.enabled
            }
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: RuntimeException) { false }

    private object Reserved {
        val schemes = setOf("file", "content", "javascript", "data", "about", "blob", "intent",
            "android-app", "chrome", "chrome-native", "chrome-extension", "devtools", "filesystem")
    }
}
