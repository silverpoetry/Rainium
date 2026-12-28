package silverpoetry.rainium.source;

import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import java.util.List;
import org.chromium.chrome.browser.externalnav.ExternalNavigationDelegateImpl;
import org.chromium.chrome.browser.tab.Tab;
import org.chromium.chrome.browser.tab.TabLaunchType;
import org.chromium.components.external_intents.ExternalNavigationHandler;
import org.chromium.components.external_intents.ExternalNavigationParams;
import org.chromium.components.external_intents.ExternalNavigationParams.AsyncActionTakenParams;
import org.chromium.content_public.browser.WebContents;
import org.chromium.url.GURL;

/** A page can request an app. Only the foreground Rainium window can choose and launch it. */
final class PageNavigation extends ExternalNavigationHandler implements ExternalNavigationHandler.AppLinkHandler {
    private final RainiumActivity mOwner;
    private final Tab mTab;
    private long mNavigation = -1;

    PageNavigation(RainiumActivity owner, Tab tab) {
        super(new ExternalNavigationDelegateImpl(tab) {
            @Override public boolean shouldDisableExternalIntentRequestsForUrl(
                    ExternalNavigationParams params, Intent intent) {
                // Do not turn an ordinary website, redirect or form submission into an
                // Android intent just because a package has registered for the domain.
                String scheme = params.getUrl().getScheme();
                return "https".equals(scheme) || "http".equals(scheme)
                        || super.shouldDisableExternalIntentRequestsForUrl(params, intent);
            }
        });
        mOwner = owner;
        mTab = tab;
    }

    @Override public void onNavigationStarted(long id) {
        super.onNavigationStarted(id);
        if (mNavigation != -1 && mNavigation != id) {
            mNavigation = -1;
            var host = mOwner.rainiumHost();
            if (host != null) host.appLinks().cancelFor(mTab.getId());
        }
    }

    @Override public OverrideUrlLoadingResult offerAppLink(ExternalNavigationParams params,
            Intent intent, List<ResolveInfo> matches, GURL fallback) {
        var host = mOwner.rainiumHost();
        var chain = params.getRedirectHandler();
        WebContents page = mTab.getWebContents();
        if (host == null || page == null || page.isDestroyed() || !host.ownsAppLink(mTab, page)
                || !params.isMainFrame() || params.isBackgroundTabNavigation()
                || params.isHiddenCrossFrameNavigation() || params.isSandboxedMainFrame()
                || !params.isRendererInitiated() || !params.hasUserGesture()
                || !chain.isOnNavigation() || !chain.getInitialNavigationState().hasUserGesture
                || chain.shouldNotOverrideUrlLoading() || chain.isNavigationChainExpired()) {
            return OverrideUrlLoadingResult.forNoOverride();
        }
        var initiator = params.getInitiatorOrigin();
        var frame = page.getMainFrame();
        if (initiator == null || initiator.isOpaque()) return OverrideUrlLoadingResult.forNoOverride();
        // A target=_blank external link has no committed web document of its own.
        // Match the initiating origin against the live opener, never an HTTP referrer.
        boolean child = mTab.getLaunchType() == TabLaunchType.FROM_LINK
                && page.getNavigationController().isInitialNavigation();
        Tab sourceTab = child ? mOwner.tabs().getTabById(mTab.getParentId()) : mTab;
        if (sourceTab == null || sourceTab.isClosing() || sourceTab.isDestroyed()
                || sourceTab.isOffTheRecord() != mTab.isOffTheRecord()) {
            return OverrideUrlLoadingResult.forNoOverride();
        }
        var sourcePage = sourceTab.getWebContents();
        if (sourcePage == null || sourcePage.isDestroyed()) return OverrideUrlLoadingResult.forNoOverride();
        var sourceFrame = sourcePage.getMainFrame();
        if (sourceFrame == null || !initiator.equals(sourceFrame.getLastCommittedOrigin())) {
            return OverrideUrlLoadingResult.forNoOverride();
        }
        // Never run the chooser twice on this redirect chain. Post until Chromium
        // has installed its RequiredCallback for the asynchronous result.
        chain.setShouldNotOverrideUrlLoadingOnCurrentRedirectChain();
        long id = params.getNavigationId();
        mNavigation = id;
        String source = sourcePage.getLastCommittedUrl().getSpec();
        java.util.function.BooleanSupplier valid = () -> id == mNavigation
                && !page.isDestroyed() && host.ownsAppLink(mTab, page) && page.getMainFrame() == frame
                && !sourceTab.isDestroyed() && !sourceTab.isClosing() && sourcePage == sourceTab.getWebContents()
                && !sourcePage.isDestroyed() && sourcePage.getMainFrame() == sourceFrame
                && initiator.equals(sourceFrame.getLastCommittedOrigin());
        new Handler(Looper.getMainLooper()).post(() -> {
            var callback = params.getRequiredAsyncActionTakenCallback();
            if (callback == null) return;
            if (!valid.getAsBoolean()) {
                callback.onResult(AsyncActionTakenParams.forNoAction());
                return;
            }
            List<ResolveInfo> candidates = matches;
            // An intent: wrapper can also contain an ordinary HTTPS address.
            // Never offer a generic browser as the app for that address.
            if ("http".equals(intent.getScheme()) || "https".equals(intent.getScheme())) {
                var specialized = getSpecializedHandlersWithFilter(matches, null);
                candidates = new java.util.ArrayList<>();
                for (var match : matches) {
                    if (match.activityInfo != null && specialized.contains(match.activityInfo.packageName)) {
                        candidates.add(match);
                    }
                }
            }
            host.appLinks().open(mTab.getId(), source, mTab.isOffTheRecord(), intent, candidates,
                    fallback.getSpec(), valid, (opened, url) -> {
                        boolean removeBlank = child && !opened && url == null && valid.getAsBoolean();
                        if (id == mNavigation) mNavigation = -1;
                        if (opened) callback.onResult(AsyncActionTakenParams.forExternalIntentLaunched(true, params));
                        else if (url != null) callback.onResult(AsyncActionTakenParams.forNavigate(new GURL(url), params));
                        else callback.onResult(AsyncActionTakenParams.forNoAction());
                        if (removeBlank && host.ownsAppLink(mTab, page)
                                && page.getNavigationController().isInitialNavigation()) mOwner.closePage(mTab);
                    });
        });
        return OverrideUrlLoadingResult.forAsyncAction();
    }
}
