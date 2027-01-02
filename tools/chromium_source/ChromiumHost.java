package silverpoetry.rainium.source;

import android.graphics.Bitmap;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;

import org.chromium.build.annotations.Nullable;
import org.chromium.cc.mojom.RootScrollOffsetUpdateFrequency;
import org.chromium.chrome.browser.common.ChromeIsolatedWorldIds;
import org.chromium.chrome.browser.media.ui.MediaSessionTabHelper;
import org.chromium.components.browser_ui.media.MediaNotificationListener;
import org.chromium.media_session.mojom.MediaSessionAction;
import org.chromium.services.media_session.MediaMetadata;
import org.chromium.services.media_session.MediaPosition;
import silverpoetry.rainium.platform.MediaPlaybackState;
import silverpoetry.rainium.platform.MediaTransport;
import org.chromium.chrome.browser.tab.TabObserver;
import org.chromium.components.find_in_page.FindInPageBridge;
import org.chromium.components.find_in_page.FindNotificationDetails;
import org.chromium.components.javascript_dialogs.JavascriptModalDialog;
import silverpoetry.rainium.browser.BrowserPrompt;
import silverpoetry.rainium.browser.WebChoice;
import silverpoetry.rainium.browser.ClosedGroup;
import org.chromium.content_public.browser.HostZoomMap;
import org.chromium.content_public.browser.WebContentsObserver;
import androidx.activity.ComponentActivity;
import org.chromium.chrome.browser.ui.browser_window.ChromeAndroidTask;
import org.chromium.chrome.browser.ui.browser_window.ChromeAndroidTaskFeatureKey;
import org.chromium.chrome.browser.ui.extensions.ExtensionUi;
import org.chromium.chrome.browser.ui.extensions.ExtensionUtilBridge;
import silverpoetry.rainium.browser.ExtensionCatalog;
import org.chromium.chrome.browser.ui.favicon.FaviconHelper;
import org.chromium.chrome.browser.recent_tabs.RecentlyClosedBridge;
import org.chromium.chrome.browser.recent_tabs.RecentlyClosedBulkEvent;
import org.chromium.chrome.browser.recent_tabs.RecentlyClosedGroup;
import org.chromium.chrome.browser.recent_tabs.RecentlyClosedTab;
import org.chromium.chrome.browser.recent_tabs.SessionRecentlyClosedEntry;
import org.chromium.chrome.browser.tab.Tab;
import org.chromium.chrome.browser.tab.TabLaunchType;
import org.chromium.chrome.browser.tab.TabSelectionType;
import org.chromium.chrome.browser.tabmodel.TabClosureParams;
import org.chromium.chrome.browser.tabmodel.TabModel;
import org.chromium.chrome.browser.tabmodel.TabModelObserver;
import org.chromium.chrome.browser.tabmodel.TabModelSelector;
import org.chromium.chrome.browser.tabmodel.TabModelSelectorTabObserver;
import org.chromium.components.embedder_support.util.UrlConstants;
import org.chromium.components.embedder_support.util.UrlUtilities;
import org.chromium.components.security_state.ConnectionSecurityLevel;
import org.chromium.components.security_state.SecurityStateModel;
import org.chromium.content_public.browser.GestureListenerManager;
import org.chromium.content_public.browser.GestureStateListener;
import org.chromium.content_public.browser.LoadUrlParams;
import org.chromium.content_public.browser.NavigationHandle;
import org.chromium.content_public.browser.WebContents;
import org.chromium.url.GURL;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import silverpoetry.rainium.chromium.ScrollTracking;
import silverpoetry.rainium.chromium.VideoOutput;
import silverpoetry.rainium.chromium.SourceTab;
import silverpoetry.rainium.chromium.SourceTabs;
import silverpoetry.rainium.chromium.SourceViewport;
import silverpoetry.rainium.SourceWindow;

/** Activity-local port. All calls and Chromium model notifications run on the UI thread. */
public final class ChromiumHost implements SourceTabs {
    private final ComponentActivity mActivity;
    private final WindowPort mPort;
    private final TabModelSelector mSelector;
    private final View mRoot;
    private final SourceWindow mWindow;
    SourceWindow shell() { return mWindow; }
    private final @Nullable NativeSession mSession;
    private final SourceSettings mSettings;
    private @Nullable RecentlyClosedBridge mRecent;
    private @Nullable FaviconHelper mHomeFavicons;
    private final SourceDownloads mDownloads = new SourceDownloads();
    private final Runnable mDispatch = this::dispatch;
    private @Nullable WebContents mPendingSurface;
    private @Nullable Runnable mSurfaceCommit;
    private final org.chromium.base.Callback<Boolean> mFullscreen = value -> schedule();
    private @Nullable SourceViewport mViewport;
    private @Nullable TabModelSelectorTabObserver mObserver;
    private @Nullable GestureListenerManager mGestures;
    private @Nullable PageSelection mSelection;
    private void bindSelection(@Nullable Tab tab, @Nullable WebContents page) {
        if (mSelection != null && mSelection.matches(tab, page)) return;
        if (mSelection != null) mSelection.release();
        mSelection = tab != null && page != null && mViewport != null
                ? new PageSelection(tab, page, mViewport) : null;
    }
    private boolean mActive = true;
    private boolean mPosted;
    private ScrollTracking mTracking = ScrollTracking.OFF;
    private int mExternal = Tab.INVALID_TAB_ID;
    private @Nullable String mSharedText;

    // Only the original external ACTION_VIEW navigation can lack a renderer gesture.
    // A committed page, a different tab or an earlier handoff invalidates this match.
    private @Nullable String mExternalUrl;

    private boolean takeExternalDownload(Tab tab, String url) {
        if (!mActive || tab != current() || tab.getId() != mExternal || tab.isOffTheRecord()
                || tab.getLaunchType() != TabLaunchType.FROM_EXTERNAL_APP
                || !url.equals(mExternalUrl)) return false;
        mExternalUrl = null;
        return true;
    }

    void deliver(Tab tab, @Nullable String text, @Nullable String address) {
        mExternalUrl = address;
        mExternal = tab.getId();
        mSharedText = text;
        mWindow.dismissOverlays();
        schedule();
    }

    // Give the focused document the same one-shot close request for native
    // dialogs, popovers and extension readers, including external entry tabs.
    private boolean closeDocumentOverlay() {
        var page = currentPage();
        if (page == null) return false;
        var frame = page.getFocusedFrame();
        if (frame == null) frame = page.getMainFrame();
        return frame.isRenderFrameLive() && frame.signalCloseWatcherIfActive();
    }

    @Override public boolean leaveExternal() {
        Tab tab = current();
        if (tab == null || tab.getId() != mExternal || tab.canGoBack() ||
                tab.isOffTheRecord() || tab.getLaunchType() != TabLaunchType.FROM_EXTERNAL_APP)
            return false;
        if (closeDocumentOverlay()) return true;
        mExternal = Tab.INVALID_TAB_ID;
        mExternalUrl = null;
        return mActivity.moveTaskToBack(true);
    }
    private boolean mRestoreSurface = true;
    private final Runnable mSyncSurface = this::syncSurface;
    private boolean mScrolling;
    private @Nullable MediaSessionTabHelper mPlayerTab;
    private @Nullable PlayerControls mPlayerControls;
    private @Nullable Tab mFinding;
    private @Nullable FindInPageBridge mFind;
    private @Nullable WebContents mFindPage;
    private final TabObserver mFindResults = new TabObserver() {
        @Override public void onFindResultAvailable(FindNotificationDetails result) {
            if (mViewport != null && mFinding == current()) {
                mViewport.found(result.activeMatchOrdinal, result.numberOfMatches, result.finalUpdate);
            }
        }
        @Override public void onDestroyed(Tab tab) { finishFind(); }
    };
    private final WebContentsObserver mMedia = new WebContentsObserver(null) {
        @Override public void mediaStartedPlaying(int id, boolean audio, boolean video) {
            if (video && mViewport != null) mViewport.mediaChanged();
        }
        @Override public void mediaStoppedPlaying(int id) {
            if (mViewport != null) mViewport.mediaChanged();
        }
    };

    private final @Nullable ChromeAndroidTask mTask;
    private @Nullable SourceExtensions mExtensions;
    private boolean mLibraryBound;

    public ChromiumHost(WindowPort port, @Nullable ChromeAndroidTask task) {
        this(port, task, null);
    }

    ChromiumHost(WindowPort port, @Nullable ChromeAndroidTask task, @Nullable SourceWindow launcher) {
        mPort = port;
        mTask = task;
        mActivity = port.activity();
        mRoot = mActivity.getWindow().getDecorView();
        mSelector = port.tabs();
        mSession = port.managesSessions() ? new NativeSession(mActivity, mSelector, this::schedule) : null;
        mSettings = new SourceSettings(mActivity, this::current, this::refreshThemes, this::syncCurrentDesktop);
        mWindow = launcher != null ? launcher
                : new SourceWindow(mActivity, this, port.viewport(), port.launch(),
                        silverpoetry.rainium.resources.Icons.notices,
                        org.chromium.base.version_info.VersionInfo.getProductVersion());
    }

    silverpoetry.rainium.AppLinkRouter appLinks() { return mWindow.getAppLinks(); }

    // Site controls have no key until the active document finishes loading.
    // Keep at most one notice for that document, never a permission request.
    private int mDeniedTab = Tab.INVALID_TAB_ID;
    private int mDeniedType;

    void siteDenied(WebContents page, int type) {
        Tab tab = current();
        if (tab == null || !ownsAppLink(tab, page)) return;
        if (mDeniedTab == tab.getId()) return;
        mDeniedTab = tab.getId();
        mDeniedType = type;
        if (!tab.isLoading()) schedule();
    }

    private void deliverDenial(Tab tab, @Nullable WebContents page) {
        if (mDeniedTab == Tab.INVALID_TAB_ID) return;
        if (mDeniedTab != tab.getId() || page == null || !ownsAppLink(tab, page)) {
            mDeniedTab = Tab.INVALID_TAB_ID;
            return;
        }
        if (tab.isLoading()) return;
        mDeniedTab = Tab.INVALID_TAB_ID;
        var feature = SourceSettings.permission(mDeniedType);
        if (feature != null) mWindow.siteDenied(page.getLastCommittedUrl().getSpec(), feature);
    }

    private void cancelDocumentRequests(Tab tab) {
        if (mDeniedTab == tab.getId()) mDeniedTab = Tab.INVALID_TAB_ID;
        appLinks().cancelFor(tab.getId());
    }

    boolean ownsAppLink(Tab tab, WebContents page) {
        return mActive && mViewport != null && !tab.isClosing() && !tab.isDestroyed()
                && tab == current() && page == currentPage() && !mActivity.isInPictureInPictureMode();
    }

    public void visible(boolean visible) {
        mWindow.setVisible(visible);
    }

    public void stopped() {
        if (mSession != null) mSession.save();
        mWindow.stopped();
    }

    boolean presentsVideo(WebContents page) {
        return mViewport != null && mViewport.backgroundVideoOutput() instanceof VideoSurface output
                && output.presents(page);
    }

    public void destroy() {
        publishPlayback(null);
        if (mSession != null) mSession.close();
        mWindow.close();
    }

    @Override public int restoreCount() { return mSession == null ? 0 : mSession.count(); }
    @Override public void restoreWindow() {
        if (mSession != null && mActive) mSession.restore();
    }
    @Override public void clearWindow() {
        if (mSession != null) mSession.clear();
    }
    @Override public void setRestoreEnabled(boolean enabled) {
        if (mSession != null) mSession.setEnabled(enabled);
    }
    private void sessionChanged() {
        if (mSession != null && mViewport != null) mSession.changed();
        schedule();
    }

    private final TabModelObserver mModels = new TabModelObserver() {
        @Override public void didSelectTab(Tab tab, int type, int lastId) {
            if (lastId != tab.getId()) {
                mDeniedTab = Tab.INVALID_TAB_ID;
                appLinks().cancel();
                // Creation can start the request before the selector changes.
                // Give the incoming renderer its dimensions in this callback,
                // without waiting for the coalesced window update or attachment.
                mPort.prepareViewport(tab.getWebContents());
            }
            sessionChanged();
        }
        @Override public void didMoveTab(Tab tab, int newIndex, int oldIndex) { sessionChanged(); }
        @Override public void tabRemoved(Tab tab) { sessionChanged(); }
    };

    @Override
    public void attach(SourceViewport viewport) {
        mViewport = viewport;
        mDownloads.attach(viewport.getDownloads());
        mObserver = new TabModelSelectorTabObserver(mSelector) {
            @Override protected void onTabRegistered(Tab tab) { sessionChanged(); }
            @Override protected void onTabUnregistered(Tab tab) {
                cancelDocumentRequests(tab);
                sessionChanged();
            }
            @Override public void onShown(Tab tab, int type) {
                mPort.prepareViewport(tab.getWebContents());
                schedule();
            }
            @Override public void onContentChanged(Tab tab) {
                if (tab == current()) mPort.prepareViewport(tab.getWebContents());
                cancelDocumentRequests(tab);
                schedule();
            }
            @Override public void onUrlUpdated(Tab tab) { schedule(); }
            @Override public void onLoadStarted(Tab tab, boolean different) {
                if (different && tab == current()) mPort.prepareViewport(tab.getWebContents());
                viewport.pageLoading(tab.getId());
                schedule();
            }
            @Override
            public void onLoadStopped(Tab tab, boolean different) {
                // Reload and same-title navigation do not necessarily emit onTitleUpdated.
                onTitleUpdated(tab);
                if (tab == current()) {
                    viewport.mediaChanged();
                    viewport.pageFrame();
                }
            }
            @Override public void didFirstVisuallyNonEmptyPaint(Tab tab) {
                viewport.pagePainted(tab.getId());
                schedule();
                if (tab == current()) viewport.pageFrame();
                var launch = mPort.launch();
                int key = tab.getId();
                if (tab != current() || !launch.waitingFor(key)) return;
                visual(ok -> {
                    if (ok && tab == current()) launch.documentReady(key);
                });
            }
            // TabWebContentsDelegateAndroidImpl forwards CloseWatcher changes
            // to TabObserver, not to the activity's TabDelegateFactory. A modal
            // can be injected by an extension without a tap in the document.
            @Override public void onDidChangeCloseSignalInterceptStatus() {
                if (mActive && mViewport == viewport) viewport.pageFrame();
            }
            @Override public void onDidChangeThemeColor(Tab tab, int color) {
                if (tab == current()) viewport.pageFrame();
            }
            @Override public void onBackgroundColorChanged(Tab tab, int color) {
                if (tab == current()) viewport.pageFrame();
            }
            @Override public void onPageLoadFailed(Tab tab, int errorCode) {
                mPort.launch().documentReady(tab.getId());
            }
            @Override public void onCrash(Tab tab) {
                viewport.pageCrashed(tab.getId());
                mPort.launch().documentReady(tab.getId());
                schedule();
            }

            @Override
            public void onTitleUpdated(Tab tab) {
                if (!tab.isOffTheRecord()) {
                    viewport.titleChanged(tab.getId(), tab.getUrl().getSpec(), tab.getTitle());
                }
                sessionChanged();
            }

            @Override
            public void onFaviconUpdated(Tab tab, @Nullable Bitmap image, @Nullable GURL iconUrl) {
                if (!tab.isOffTheRecord() && image != null) {
                    viewport.iconChanged(tab.getUrl().getSpec(), image);
                }
            }

            @Override
            public void onDidFinishNavigationInPrimaryMainFrame(Tab tab, NavigationHandle handle) {
                if (!handle.hasCommitted()) return;
                if (tab.getId() == mExternal) mExternalUrl = null;
                cancelDocumentRequests(tab);
                if (!handle.isSameDocument()) {
                    viewport.committed(tab.getId(), tab.isOffTheRecord() || handle.isErrorPage(),
                            handle.getUrl().getSpec(), mSelector.getCurrentTab() == tab,
                            handle.isErrorPage() ? handle.errorCode() : 0, handle.isPost());
                }
                sessionChanged();
            }
        };
        mSelector.addObserverToAllModels(mModels);
        mPort.fullscreenObserver(mFullscreen, true);
        schedule();
    }

    @Override
    public void detach() {
        bindSelection(null, null);
        setActive(false);
        mPort.fullscreenObserver(mFullscreen, false);
        mSelector.removeObserverFromAllModels(mModels);
        if (mObserver != null) mObserver.destroy();
        mObserver = null;
        mDownloads.detach();
        if (mHomeFavicons != null) mHomeFavicons.destroy();
        mHomeFavicons = null;
        if (mRecent != null) mRecent.destroy();
        mRecent = null;
        if (mExtensions != null) mExtensions.disconnect();
        mExtensions = null;
        mViewport = null;
    }

    @Override
    public void setActive(boolean active) {
        mActive = active;
        if (active) {
            mRestoreSurface = true;
            // The scroll subscription can survive a pause, the native listener cannot.
            if (mTracking != ScrollTracking.OFF && mViewport != null) bindGestures(currentPage());
            schedule();
        } else {
            bindGestures(null);
            mDeniedTab = Tab.INVALID_TAB_ID;
            appLinks().cancel();
            mMedia.observe(null);
            cancelSurfaceCommit();
            mRoot.removeCallbacks(mDispatch);
            mRoot.removeCallbacks(mSyncSurface);
            mPosted = false;
        }
    }

    void publishInitialTab() {
        mRoot.removeCallbacks(mDispatch);
        dispatch();
    }

    private void schedule() {
        if (!mPosted && mActive && mViewport != null) mPosted = mRoot.post(mDispatch);
    }

    private static boolean live(@Nullable Tab tab) {
        return tab != null && !tab.isClosing() && !tab.isDestroyed();
    }

    private @Nullable Tab current() {
        Tab tab = mSelector.getCurrentTab();
        return live(tab) ? tab : null;
    }

    // Recover missing shortcuts from this profile's existing favicon DB only.
    // Request the exact page: host fallback could return another port's icon.
    @Override
    public void localFavicon(String url, Consumer<Bitmap> done) {
        Tab tab = current();
        if (mViewport == null || tab == null || tab.isOffTheRecord()) {
            done.accept(null);
            return;
        }
        if (mHomeFavicons == null) mHomeFavicons = new FaviconHelper();
        if (!mHomeFavicons.getLocalFaviconImageForURL(tab.getProfile(), new GURL(url), 96, false,
                    (image, iconUrl) -> done.accept(image))) {
            done.accept(null);
        }
    }

    // Chromium can retain a virtual new-tab URL for a tab opened by an
    // extension while the renderer has committed its new-tab document.
    private GURL displayUrl(Tab tab) {
        GURL visible = tab.getUrl();
        if (tab.isOffTheRecord() || !UrlUtilities.isNtpUrl(visible)
                || tab.getNativePage() != null) return visible;
        WebContents page = tab.getWebContents();
        if (page == null || page.isDestroyed()) return visible;
        GURL document = page.getLastCommittedUrl();
        return "chrome-extension".equals(document.getScheme()) ? document : visible;
    }

    private boolean homeTab(Tab tab, GURL url) {
        if (mPort.homeUrl().equals(url.getSpec())) {
            // A new window can hold the opener's live about:blank document.
            // Keep it attached while the opener writes into it or navigates it.
            int launch = tab.getLaunchType();
            if (launch == TabLaunchType.FROM_LINK || launch == TabLaunchType.FROM_LONGPRESS_BACKGROUND) {
                WebContents child = tab.getWebContents();
                if (child != null && !child.isDestroyed()) {
                    var controller = child.getNavigationController();
                    int index = controller.getLastCommittedEntryIndex();
                    if (index < 0 || controller.isInitialNavigation()) return false;
                    if (index == 0) {
                        var first = controller.getEntryAtIndex(index);
                        if (first != null && first.isInitialEntry()) return false;
                    }
                }
            }
            return true;
        }
        var page = tab.getNativePage();
        return UrlUtilities.isNtpUrl(url) || (page != null && UrlUtilities.isNtpUrl(page.getUrl()));
    }

    private boolean homeTab(Tab tab) {
        return homeTab(tab, displayUrl(tab));
    }

    private void collect(TabModel model, List<SourceTab> rows) {
        for (int i = 0; i < model.getCount(); i++) {
            Tab tab = model.getTabAt(i);
            if (tab == null || !live(tab)) continue;
            GURL url = displayUrl(tab);
            rows.add(new SourceTab(tab.getId(), tab.isOffTheRecord(),
                    tab.getTitle(), url.getSpec(), homeTab(tab, url), tab.getIsPinned()));
        }
    }

    private void cancelSurfaceCommit() {
        var callback = mSurfaceCommit;
        mPendingSurface = null;
        mSurfaceCommit = null;
        if (callback != null) {
            mRoot.removeCallbacks(callback);
            if (android.os.Build.VERSION.SDK_INT >= 29 && mRoot.getViewTreeObserver().isAlive()) {
                mRoot.getViewTreeObserver().unregisterFrameCommitCallback(callback);
            }
        }
    }

    // ThinWebView clears its SurfaceView synchronously on attachment. Wait for
    // the window covering it to submit a frame first, including on 120 Hz panels.
    private void handoffSurface(Tab tab, WebContents page) {
        mPort.prepareViewport(page);
        mPendingSurface = page;
        Runnable commit = new Runnable() {
            @Override public void run() {
                if (mSurfaceCommit != this) return;
                cancelSurfaceCommit();
                if (mActive && mViewport != null && current() == tab && currentPage() == page
                        && !mActivity.isFinishing() && !mActivity.isDestroyed()) {
                    mPort.present(tab);
                    mPort.presentFrame(page);
                    schedule();
                }
            }
        };
        mSurfaceCommit = commit;
        mRoot.postOnAnimation(() -> {
            if (mSurfaceCommit != commit) return;
            if (android.os.Build.VERSION.SDK_INT >= 29 && mRoot.isHardwareAccelerated()
                    && mRoot.isAttachedToWindow()) {
                mRoot.getViewTreeObserver().registerFrameCommitCallback(commit);
                mRoot.invalidate();
            } else {
                mRoot.postOnAnimation(commit);
            }
        });
        // Do not strand a restored activity if Android skips a frame while hidden.
        mRoot.postDelayed(commit, 180);
    }

    private void dispatch() {
        mPosted = false;
        if (!mActive || mViewport == null || mActivity.isFinishing() || mActivity.isDestroyed()) return;
        Tab tab = current();
        if (tab == null) {
            mDeniedTab = Tab.INVALID_TAB_ID;
            cancelSurfaceCommit();
            bindSelection(null, null);
            bindGestures(null);
            mMedia.observe(null);
            finishFind();
            return;
        }
        List<SourceTab> rows = new ArrayList<>();
        collect(mSelector.getModel(false), rows);
        collect(mSelector.getModel(true), rows);
        WebContents page = tab.getWebContents();
        if (page != null && page.isDestroyed()) page = null;
        boolean web = page != null && !homeTab(tab);
        if (mPendingSurface != null && (!web || mPendingSurface != page)) cancelSurfaceCommit();
        boolean waitForWindow = web && tab.isLoading() && mViewport.needsSurfaceHandoff(tab.getId());
        if (!waitForWindow && mPendingSurface == null) mPort.present(web ? tab : null);
        bindSelection(tab, web ? page : null);
        bindGestures(web && mTracking != ScrollTracking.OFF ? page : null);
        mMedia.observe(web ? page : null);
        if (mFinding != null && (tab != mFinding || page != mFindPage)) finishFind();
        // Each profile owns a separate native toolbar, commands and popup. The
        // Android task reuses and destroys these features with their profile.
        var profile = tab.getProfile();
        if (mExtensions != null && !mExtensions.owns(profile)) {
            mExtensions.disconnect();
            mExtensions = null;
        }
        if (mTask != null && mExtensions == null) {
            if (ExtensionUi.isEnabled(profile)) {
                if (!mLibraryBound && !tab.isOffTheRecord()) {
                    mWindow.bindLibrary(new SourceLibrary(profile));
                    mLibraryBound = true;
                }
                var window = mPort.window();
                SourceExtensions.registerWindow(mTask, profile, window);
                mExtensions = (SourceExtensions) mTask.addFeature(
                        new ChromeAndroidTaskFeatureKey(SourceExtensions.class, profile, window),
                        () -> new SourceExtensions(mActivity, mTask, profile, window, this::schedule));
            }
        }
        if (mExtensions != null) {
            mExtensions.focus(mViewport, currentPage());
        }
        mViewport.update(rows, tab.getId(), tab.canGoBack(), tab.canGoForward(), tab.isLoading(),
                web ? page.getNavigationController().getUseDesktopUserAgent() : null,
                web ? SecurityStateModel.getSecurityLevelForWebContents(page) : 0,
                web && (page.isFullscreenForCurrentTab() || mPort.fullscreen()));
        if (mDeniedTab != Tab.INVALID_TAB_ID) deliverDenial(tab, web ? page : null);
        if (waitForWindow && page != null) handoffSurface(tab, page);
        if (tab.getId() != mExternal) {
            mExternal = Tab.INVALID_TAB_ID;
            mExternalUrl = null;
            mSharedText = null;
        } else if (mSharedText != null && !tab.isOffTheRecord() && homeTab(tab)) {
            String text = mSharedText;
            mSharedText = null;
            mWindow.editSharedText(text);
        }
        if (!web) mRestoreSurface = true;
        if (web && mRestoreSurface) {
            mRestoreSurface = false;
            mRoot.removeCallbacks(mSyncSurface);
            mRoot.postOnAnimation(mSyncSurface);
        }
    }

    // A resumed activity can already have an attached SurfaceView. There is then
    // no new window-visibility event when Compose reveals the child viewport.
    private void syncSurface() {
        WebContents page = currentPage();
        if (page != null && mActive) {
            mPort.presentFrame(page);
            // Returning to a retained surface can expose its old buffer until
            // the renderer presents the first visible frame. Recheck then.
            visual(ok -> {
                if (ok && mViewport != null) mViewport.pageFrame();
            });
        }
    }

    @Override
    public void open(boolean privateMode, boolean start) {
        mPort.newTab(privateMode, start);
    }

    /** Return to an existing tab without recreating a player or reloading the document. */
    void resumeFromSystem(int key) {
        Tab tab = mSelector.getTabById(key);
        Tab visible = current();
        if (tab == null || !live(tab)) return;
        // A system card cannot reveal a background private window from regular mode.
        if (tab.isOffTheRecord() && (visible == null || !visible.isOffTheRecord())) return;
        if (tab != visible) {
            mWindow.dismissOverlays();
            select(key);
        }
    }

    @Override
    public void select(int key) {
        Tab tab = mSelector.getTabById(key);
        if (tab == null || !live(tab)) return;
        TabModel model = mSelector.getModel(tab.isOffTheRecord());
        int index = model.indexOf(tab);
        if (index < 0) return;
        mSelector.selectModel(tab.isOffTheRecord());
        model.setIndex(index, TabSelectionType.FROM_USER);
        schedule();
    }

    @Override
    public boolean remove(int key) {
        Tab tab = mSelector.getTabById(key);
        if (tab == null || !live(tab)) return false;
        TabModel model = mSelector.getModel(tab.isOffTheRecord());
        boolean reopenPrivate = false;
        if (model.getCount() == 1) {
            if (tab.isOffTheRecord() && mSelector.getModel(false).getCount() > 0) {
                mSelector.selectModel(false);
            } else if (tab.isOffTheRecord() && mWindow.keepPrivateOnClose()
                    && org.chromium.chrome.browser.incognito.IncognitoUtils
                            .isIncognitoModeEnabled(tab.getProfile().getOriginalProfile())) {
                reopenPrivate = true;
            } else {
                open(false, true);
            }
        }
        model.getTabRemover().closeTabs(
                TabClosureParams.closeTab(tab).allowUndo(false).build(), true);
        if (reopenPrivate) open(true, true);
        schedule();
        return true;
    }

    @Override
    public boolean move(int key, int index) {
        Tab tab = mSelector.getTabById(key);
        if (tab == null || !live(tab)) return false;
        TabModel model = mSelector.getModel(tab.isOffTheRecord());
        if (index < 0 || index >= model.getCount()) return false;
        model.moveTab(key, index > model.indexOf(tab) ? index + 1 : index);
        return true;
    }

    @Override
    public boolean matches(int key, String url) {
        Tab tab = mSelector.getTabById(key);
        return tab != null && live(tab) && !tab.isOffTheRecord() && tab.getUrl().getSpec().equals(url);
    }

    // Site permissions belong to the selected document in either profile.
    // Document recovery above must still exclude private tabs.
    @Override
    public boolean matchesCurrentSite(int key, String url, boolean privateMode) {
        Tab tab = current();
        if (tab == null || tab.getId() != key || tab.isOffTheRecord() != privateMode) return false;
        WebContents page = tab.getWebContents();
        return page != null && !page.isDestroyed() && tab.getUrl().getSpec().equals(url)
                && page.getLastCommittedUrl().getSpec().equals(url);
    }

    @Override
    public boolean goBack() {
        Tab tab = current();
        if (tab == null) return false;
        if (mPort.exitExclusiveAccess() || closeDocumentOverlay()) return true;
        if (!tab.canGoBack()) {
            // A script-created child with no remaining history returns to its
            // live opener. Never cross profiles, or evict a pinned tab.
            if (tab.getLaunchType() != TabLaunchType.FROM_LINK
                    || tab.getIsPinned() || tab.getParentId() == Tab.INVALID_TAB_ID) return false;
            Tab parent = mSelector.getTabById(tab.getParentId());
            if (parent == null || parent == tab || !live(parent)
                    || parent.isOffTheRecord() != tab.isOffTheRecord()) return false;
            if (!remove(tab.getId())) return false;
            select(parent.getId());
            return true;
        }
        tab.goBack();
        return true;
    }

    @Override
    public void goForward() {
        Tab tab = current();
        if (tab != null && tab.canGoForward()) tab.goForward();
    }

    @Override
    public void reloadOrStop() {
        Tab tab = current();
        if (tab == null) return;
        if (tab.isLoading()) tab.stopLoading();
        else tab.reload();
    }

    @Override
    public void home() {
        Tab tab = current();
        if (tab != null && !homeTab(tab)) tab.loadUrl(new LoadUrlParams(mPort.homeUrl()));
    }

    @Override
    public boolean load(String url) {
        Tab tab = current();
        if (tab == null) return false;
        SourceSettings.prepareStore(tab.getProfile(), url);
        tab.loadUrl(new LoadUrlParams(url));
        return true;
    }

    @Override
    public boolean desktop(int key, String address, boolean enabled) {
        Tab tab = current();
        if (tab == null || tab.getId() != key || !tab.getUrl().getSpec().equals(address)) return false;
        WebContents page = tab.getWebContents();
        if (page == null || page.isDestroyed()) return false;
        if (!mSettings.setSiteDesktop(tab.getProfile(), tab.getUrl(),
                enabled ? silverpoetry.rainium.browser.SiteRule.ALLOW
                        : silverpoetry.rainium.browser.SiteRule.BLOCK)) {
            return false;
        }
        page.getNavigationController().setUseDesktopUserAgent(
                enabled, !homeTab(tab) && !tab.isNativePage(), false);
        schedule();
        return true;
    }

    private void syncCurrentDesktop() {
        Tab tab = current();
        WebContents page = currentPage();
        if (tab == null || page == null) return;
        boolean shouldUseDesktop = org.chromium.chrome.browser.desktop_site.DesktopSiteUtils
                .shouldOverrideDesktopSite(tab.getProfile(), tab.getUrl(), mActivity);
        if (shouldUseDesktop != page.getNavigationController().getUseDesktopUserAgent()) {
            page.getNavigationController().setUseDesktopUserAgent(shouldUseDesktop, true, false);
            schedule();
        }
    }

    private @Nullable WebContents currentPage() {
        Tab tab = current();
        if (!mActive || tab == null || homeTab(tab) || tab.getNativePage() != null) return null;
        WebContents page = tab.getWebContents();
        return page != null && !page.isDestroyed() ? page : null;
    }

    @Override public void pixels(int width, int height, int depth, Consumer<@Nullable Bitmap> done) {
        Tab tab = current();
        WebContents page = currentPage();
        boolean cover = depth == -1 && width == 29 && height == 2;
        if (tab == null || page == null || (depth == -1 && !cover) || depth < -8192 || (cover && mScrolling)) {
            done.accept(null);
            return;
        }
        var frame = page.getMainFrame();
        org.chromium.chrome.browser.tab_ui.TabContentManager.readViewportBand(
                tab, depth, width, height, bitmap -> {
                    if (current() == tab && page == currentPage() && page.getMainFrame() == frame
                            && (!cover || !mScrolling)) {
                        done.accept(bitmap);
                    } else {
                        if (bitmap != null) bitmap.recycle();
                        done.accept(null);
                    }
                });
    }

    @Override public void insetViewport(int top, int bottom, int dock) {
        mPort.insetViewport(top, bottom, dock);
    }

    @Override public void confirmDocumentScroll(Consumer<Boolean> done) {
        Tab tab = current();
        WebContents page = currentPage();
        if (tab == null || page == null || !mActive || !page.getMainFrame().isRenderFrameLive()) {
            done.accept(false);
            return;
        }
        var frame = page.getMainFrame();
        org.chromium.chrome.browser.tab_ui.TabContentManager.confirmDocumentScroll(tab, ownsClip ->
                done.accept(ownsClip && mActive && current() == tab && currentPage() == page
                        && page.getMainFrame() == frame));
    }

    @Override public void edges(Consumer<int @Nullable []> done) {
        Tab tab = current();
        WebContents page = currentPage();
        if (tab == null || page == null || !mActive || !page.getMainFrame().isRenderFrameLive()) {
            done.accept(null);
            return;
        }
        var frame = page.getMainFrame();
        org.chromium.chrome.browser.tab_ui.TabContentManager.readViewportEdges(tab, values ->
                done.accept(mActive && current() == tab && currentPage() == page
                        && page.getMainFrame() == frame ? values : null));
    }

    @Override public void visual(Consumer<Boolean> done) {
        WebContents page = currentPage();
        if (page == null || !page.getMainFrame().isRenderFrameLive()) {
            done.accept(false);
            return;
        }
        var frame = page.getMainFrame();
        frame.insertVisualStateCallback(ok -> done.accept(
                ok && currentPage() == page && page.getMainFrame() == frame));
    }

    // Switching the decoder changes only the listener on the tab's normal
    // notification. No second Android session, channel or foreground service.
    private final class PlayerControls implements MediaNotificationListener {
        final MediaTransport target;
        PlayerControls(MediaTransport controls) { target = controls; }
        @Override public void onPlay(int source) {
            if (mPlayerControls == this) target.playing(true);
        }
        @Override public void onPause(int source) {
            if (mPlayerControls == this) target.playing(false);
        }
        @Override public void onStop(int source) {
            if (mPlayerControls == this) target.stop();
        }
        @Override public void onMediaSessionSeekTo(long position) {
            if (mPlayerControls == this) target.seek(position);
        }
        @Override public void onMediaSessionAction(int action) {
            if (mPlayerControls != this) return;
            if (action == MediaSessionAction.SEEK_BACKWARD) target.skip(-10000);
            if (action == MediaSessionAction.SEEK_FORWARD) target.skip(10000);
        }
    }

    @Override public void publishPlayback(@Nullable MediaPlaybackState state) {
        if (state == null) {
            mPlayerControls = null;
            if (mPlayerTab != null) mPlayerTab.setRainiumPlayback(null);
            mPlayerTab = null;
            return;
        }
        if (mPlayerControls == null || mPlayerControls.target != state.getControls()) {
            Tab tab = current();
            if (tab == null || tab.isOffTheRecord()) return;
            MediaSessionTabHelper next = MediaSessionTabHelper.from(tab);
            if (next == null) return;
            if (mPlayerTab != null && mPlayerTab != next) mPlayerTab.setRainiumPlayback(null);
            mPlayerTab = next;
            mPlayerControls = new PlayerControls(state.getControls());
        }
        var owner = mPlayerTab;
        var listener = mPlayerControls;
        if (owner == null || listener == null) return;
        String site = state.getSite() == null ? "" : state.getSite();
        var info = owner.createMediaNotificationInfoBuilder()
                .setMetadata(new MediaMetadata(state.getTitle(), site, ""))
                .setOrigin(site)
                .setPaused(state.getPaused())
                .setPrivate(false)
                .setNotificationLargeIcon(state.getCover())
                .setMediaSessionImage(state.getCover())
                .setContentIntent(owner.createBringTabToFrontIntent())
                .setListener(listener);
        if (state.getDuration() > 0) {
            info.setMediaPosition(new MediaPosition(state.getDuration(),
                    Math.min(state.getPosition(), state.getDuration()), state.getSpeed(),
                    android.os.SystemClock.elapsedRealtime()));
            info.setMediaSessionActions(java.util.Set.of(MediaSessionAction.SEEK_FORWARD,
                    MediaSessionAction.SEEK_BACKWARD, MediaSessionAction.SEEK_TO));
        }
        owner.setRainiumPlayback(info.build());
    }

    @Override public @Nullable VideoOutput videoOutput(String address, int id) {
        Tab tab = current();
        WebContents page = currentPage();
        if (tab == null || page == null || id <= 0 ||
                !address.equals(page.getLastCommittedUrl().getSpec())) return null;
        var frame = page.getMainFrame();
        return new VideoSurface(mPort, tab, page, id,
                () -> !mActivity.isDestroyed() && !mActivity.isFinishing() && tab == current()
                        && page == tab.getWebContents() && !page.isDestroyed()
                        && frame == page.getMainFrame() && frame.isRenderFrameLive()
                        && address.equals(page.getLastCommittedUrl().getSpec()));
    }

    @Override public void evaluatePage(String address, String script, Consumer<@Nullable String> done) {
        WebContents page = currentPage();
        if (page == null || !page.getMainFrame().isRenderFrameLive()
                || !address.equals(page.getLastCommittedUrl().getSpec())
                || !(address.startsWith("http://") || address.startsWith("https://"))) {
            done.accept(null);
            return;
        }
        var frame = page.getMainFrame();
        frame.executeJavaScriptInIsolatedWorld(script,
                ChromeIsolatedWorldIds.ISOLATED_WORLD_ID_CHROME_INTERNAL,
                result -> done.accept(page == currentPage() && page.getMainFrame() == frame ? result : null));
    }

    // A renderer cannot invoke this. Recheck the committed document after
    // the asynchronous download, including same-tab redirects and TLS errors.
    private @Nullable Tab storeTab(String id) {
        Tab tab = current();
        WebContents page = currentPage();
        if (!mActive || tab == null || tab.isOffTheRecord() || page == null || mExtensions == null
                || page.isDestroyed()
                || SecurityStateModel.getSecurityLevelForWebContents(page) != ConnectionSecurityLevel.SECURE) {
            return null;
        }
        String listing = page.getLastCommittedUrl().getSpec();
        if (!listing.equals(tab.getUrl().getSpec())
                || ExtensionCatalog.identify(listing) != ExtensionCatalog.EDGE
                || !id.equals(ExtensionCatalog.detailId(listing))) return null;
        return tab;
    }

    @Override public int storeState(String id) {
        Tab tab = storeTab(id);
        return tab == null ? -1 : ExtensionUtilBridge.installedState(tab.getProfile(), id);
    }

    private @Nullable WebContents mLocalInstaller;
    private @Nullable String mLocalId;

    boolean installLocalPackage(String id, String path, Consumer<String> done) {
        Tab tab = current();
        if (!mActive || tab == null || tab.isOffTheRecord() || tab.isClosing() || mLocalInstaller != null
                || mExtensions == null || !id.matches("[a-p]{32}")) return false;
        WebContents page = tab.getWebContents();
        java.io.File file = new java.io.File(path);
        if (page == null || page.isDestroyed() || !file.getName().matches("local-[0-9]+[.]crx")
                || !mActivity.getCacheDir().equals(file.getParentFile())) return false;
        if (ExtensionUtilBridge.installedState(tab.getProfile(), id) != 0) {
            done.accept("此扩展已安装，请在扩展管理中查看");
            return true;
        }
        mLocalInstaller = page;
        mLocalId = id;
        ExtensionUtilBridge.installPackage(page, id, path, true, result -> {
            mLocalInstaller = null;
            mLocalId = null;
            schedule();
            done.accept(result);
        });
        return true;
    }

    @Override public boolean installStoreFile(String id, String path, Consumer<String> done) {
        Tab tab = storeTab(id);
        if (tab == null || tab.getWebContents() == null) return false;
        ExtensionUtilBridge.installPackage(tab.getWebContents(), id, path, false, result -> {
            schedule();
            done.accept(result);
        });
        return true;
    }

    @Override public boolean pin(int key, boolean pinned) {
        Tab tab = mSelector.getTabById(key);
        if (tab == null || !live(tab)) return false;
        TabModel model = mSelector.getModel(tab.isOffTheRecord());
        if (pinned) model.pinTab(key, true);
        else model.unpinTab(key);
        sessionChanged();
        return true;
    }

    @Override public boolean find(String text, boolean forward) {
        WebContents page = currentPage();
        Tab tab = current();
        if (page == null || tab == null) return false;
        if (page != mFindPage || mFinding != tab || mFind == null) {
            finishFind();
            mFinding = tab;
            mFindPage = page;
            mFind = new FindInPageBridge(page);
            tab.addObserver(mFindResults);
        }
        mFind.startFinding(text, forward, false);
        return true;
    }

    @Override public void finishFind() {
        if (mFinding != null && !mFinding.isDestroyed()) mFinding.removeObserver(mFindResults);
        mFinding = null;
        if (mFind != null) {
            if (mFindPage != null && !mFindPage.isDestroyed()) mFind.stopFinding(true);
            mFind.destroy();
        }
        mFind = null;
        mFindPage = null;
    }

    @Override public int defaultZoom() {
        Tab tab = current();
        if (tab == null) return 0;
        double level = HostZoomMap.getDefaultZoomLevel(tab.getProfile().getOriginalProfile());
        return (int) Math.round(100 * Math.pow(1.2, level));
    }

    @Override public boolean setDefaultZoom(int percent) {
        Tab tab = current();
        if (tab == null || percent < 60 || percent > 220) return false;
        if (defaultZoom() == percent) return true;
        HostZoomMap.setDefaultZoomLevel(tab.getProfile().getOriginalProfile(),
                Math.log(percent / 100.0) / Math.log(1.2));
        return true;
    }

    @Override public Map<String, Integer> zoomExceptions() {
        Tab tab = current();
        Map<String, Integer> result = new HashMap<>();
        if (tab == null || tab.isOffTheRecord()) return result;
        HostZoomMap.getAllHostZoomLevels(tab.getProfile()).forEach((host, level) -> {
            if (!host.isEmpty()) result.put(host, (int) Math.round(100 * Math.pow(1.2, level)));
        });
        return result;
    }

    @Override public boolean setHostZoom(String host, int percent) {
        Tab tab = current();
        if (tab == null || tab.isOffTheRecord() || host.isEmpty() || percent < 60 || percent > 220)
            return false;
        // An exception equal to the exact profile default is removed by Chromium.
        double level = percent == defaultZoom() ? HostZoomMap.getDefaultZoomLevel(tab.getProfile())
                : Math.log(percent / 100.0) / Math.log(1.2);
        HostZoomMap.setZoomLevelForHost(tab.getProfile(), host, level);
        return true;
    }

    @Override public int zoom() {
        WebContents page = currentPage();
        return page == null ? 0 : (int) Math.round(100 * Math.pow(1.2, HostZoomMap.getZoomLevel(page)));
    }

    @Override public boolean zoomTo(int percent) {
        WebContents page = currentPage();
        if (page == null) return false;
        HostZoomMap.setZoomLevel(page, Math.log(percent / 100.0) / Math.log(1.2));
        return true;
    }

    // HyperOS can silently refuse a request after Android returns true. Only
    // check the confirmed id, once, and only offer help on the originating page.
    boolean presentWebInstall(WebContents page, String title, String origin, Bitmap icon,
            boolean shortcut, boolean editable, Consumer<String> accept, Runnable cancel) {
        var viewport = mViewport;
        var tab = current();
        if (viewport == null || tab == null || tab.isOffTheRecord() || !ownsAppLink(tab, page)
                || tab.isShowingErrorPage()) return false;
        GURL url = page.getLastCommittedUrl();
        if (!"https".equals(url.getScheme()) && !"http".equals(url.getScheme())) return false;
        String site = origin == null || origin.isBlank() ? url.getHost() : origin;
        String name = title == null || title.isBlank() ? url.getHost() : title;
        final class Install {
            final BrowserPrompt prompt = new BrowserPrompt(shortcut ? "创建快捷方式" : "安装网页应用",
                    List.of(site), shortcut ? "添加" : "安装", "取消", null, false, this::answer)
                    .withDesktopInstall(name, icon, editable);
            void answer(@Nullable Boolean yes, boolean unused) {
                viewport.withdraw(prompt);
                String label = editable ? prompt.getInput() : name;
                if (!Boolean.TRUE.equals(yes) || label == null || label.trim().isEmpty()
                        || !ownsAppLink(tab, page) || page.isDestroyed()
                        || !url.equals(page.getLastCommittedUrl())) {
                    cancel.run();
                    return;
                }
                watchDesktopPin(tab);
                mWindow.showInstallMessage(shortcut ? "正在添加到桌面" : "正在安装网页应用");
                accept.accept(label.trim());
            }
        }
        return viewport.prompt(tab.getId(), new Install().prompt);
    }

    private void watchDesktopPin(Tab tab) {
        if (!"Xiaomi".equalsIgnoreCase(android.os.Build.MANUFACTURER)) return;
        var owner = new java.lang.ref.WeakReference<>(this);
        int key = tab.getId();
        var document = new java.lang.ref.WeakReference<>(tab.getWebContents());
        org.chromium.chrome.browser.ShortcutHelper.observeNextPin(id -> {
            ChromiumHost host = owner.get();
            if (host == null) return;
            host.mRoot.postDelayed(() -> org.chromium.base.task.PostTask.postTask(
                    org.chromium.base.task.TaskTraits.USER_VISIBLE_MAY_BLOCK, () -> {
                var app = host.mActivity.getApplicationContext();
                var manager = app.getSystemService(android.content.pm.ShortcutManager.class);
                if (manager == null) return;
                try {
                    for (var item : manager.getPinnedShortcuts()) {
                        if (id.equals(item.getId())) return;
                    }
                } catch (IllegalStateException | SecurityException ignored) {
                    return;
                }
                host.mRoot.post(() -> {
                    if (!host.mActive || host.mActivity.isDestroyed() || !host.mActivity.hasWindowFocus()) return;
                    Tab current = host.current();
                    var page = document.get();
                    if (page != null && current != null && current.getId() == key
                            && !current.isOffTheRecord() && host.ownsAppLink(current, page)) {
                        host.mWindow.showDesktopHelp(true);
                    }
                });
            }), 2600);
        });
    }

    @Override public byte @Nullable [] currentCertificate() {
        var page = currentPage();
        if (page == null || page.isDestroyed()
                || !"https".equals(page.getLastCommittedUrl().getScheme())) return null;
        byte[][] chain = org.chromium.components.page_info.CertificateChainHelper.getCertificateChain(page);
        return chain == null || chain.length == 0 ? null : chain[0];
    }

    @Override public boolean addToDesktop(boolean install) {
        Tab tab = current();
        if (tab == null || tab.isOffTheRecord() || currentPage() == null || tab.isShowingErrorPage()) {
            return false;
        }
        String scheme = tab.getUrl().getScheme();
        if (!"https".equals(scheme) && !"http".equals(scheme)) return false;
        var window = mPort.window();
        var dialogs = window.getModalDialogManager();
        if (dialogs == null || mActivity.isFinishing() || mActivity.isDestroyed()) return false;
        if (!org.chromium.components.webapps.WebappsUtils.isAddToHomeIntentSupported()) return false;
        // Keep URL shortcuts distinct from Chromium's standalone install flow.
        return org.chromium.chrome.browser.webapps.AppInstallMenuHandler.doAddToHomescreen(
                mActivity, window, dialogs, tab,
                install ? org.chromium.chrome.browser.banners.AppMenuVerbiage.APP_MENU_OPTION_INSTALL
                        : org.chromium.chrome.browser.banners.AppMenuVerbiage.APP_MENU_OPTION_ADD_TO_HOMESCREEN);
    }

    @Override public boolean printDocument() {
        return currentPage() != null && mPort.printPage();
    }

    @Override public boolean download(int key, String url) {
        Tab tab = current();
        if (tab == null || tab.getId() != key || tab.isOffTheRecord() || tab.getWebContents() == null) return false;
        org.chromium.chrome.browser.download.DownloadController.downloadUrl(url, tab);
        return true;
    }

    @Override public boolean transfer(String id, silverpoetry.rainium.browser.DownloadCommand command) {
        return mDownloads.control(id, command);
    }

    @Override public List<String> extensionInventory() {
        Tab tab = current();
        return !mActive || tab == null ? List.of()
                : ExtensionUtilBridge.extensionInventory(tab.getProfile().getOriginalProfile());
    }

    @Override public boolean changeExtension(String id, String version, String command) {
        Tab tab = current();
        if (!mActive || tab == null || (tab.isOffTheRecord() && !id.isEmpty())) return false;
        if ("options".equals(command)) {
            String page = ExtensionUtilBridge.optionsUrl(tab.getProfile(), id, version);
            return !page.isEmpty() && load(page);
        }
        boolean result = ExtensionUtilBridge.changeExtension(
                tab.getProfile().getOriginalProfile(), id, version, command);
        schedule();
        return result;
    }

    @Override public List<String> privateExtensions() {
        Tab tab = current();
        return tab == null ? List.of()
                : ExtensionUtilBridge.privateExtensions(tab.getProfile().getOriginalProfile());
    }

    @Override public boolean setPrivateAccess(String id, String version, boolean enable) {
        Tab tab = current();
        if (!mActive || tab == null) return false;
        boolean saved = ExtensionUtilBridge.setPrivateAccess(
                tab.getProfile().getOriginalProfile(), id, version, enable);
        schedule();
        return saved;
    }

    @Override public boolean matchesAction(int key, String url) {
        Tab tab = current();
        return mActive && tab != null && tab.getId() == key && mExtensions != null
                && mExtensions.owns(tab.getProfile()) && tab.getUrl().getSpec().equals(url);
    }

    @Override public List<silverpoetry.rainium.chromium.SourceAction> actions() {
        return mExtensions == null ? List.of() : mExtensions.actions();
    }

    @Override public @Nullable Bitmap actionIcon(String id) {
        return mExtensions == null ? null : mExtensions.icon(id);
    }

    boolean extensionShortcut(WebContents page, android.view.KeyEvent event) {
        return mExtensions != null && page == currentPage() && mExtensions.shortcut(page, event);
    }

    @Override public boolean invoke(String id) {
        return mExtensions != null && currentPage() != null && mExtensions.invoke(id, currentPage());
    }

    @Override public @Nullable View popup() {
        return mExtensions == null ? null : mExtensions.popup();
    }

    @Override public void closePopup() {
        if (mExtensions != null) mExtensions.hideActivePopup();
    }

    public @Nullable PageDialogs pageDialogs() {
        var owner = current();
        var page = currentPage();
        var viewport = mViewport;
        if (viewport == null || page == null || owner == null || owner.isClosing()) return null;
        return new PageDialogs(viewport, owner, page,
                () -> current() == owner && currentPage() == page && !owner.isClosing());
    }

    boolean presentOverride(String title, String message, String restore, String keep,
            org.chromium.base.Callback<Integer> reply) {
        SourceViewport viewport = mViewport;
        Tab owner = current();
        if (!mActive || viewport == null || owner == null || owner.isOffTheRecord()) return false;
        final class OverrideChoice {
            final BrowserPrompt mPrompt = new BrowserPrompt(title, List.of(message), restore, keep,
                    null, false, this::answer);
            void answer(@Nullable Boolean decision, boolean ignored) {
                viewport.withdraw(mPrompt);
                reply.onResult(decision == null || !mActive || owner != current() ? 0 : decision ? 1 : 2);
            }
        }
        return viewport.prompt(owner.getId(), new OverrideChoice().mPrompt);
    }

    boolean presentInstall(@Nullable WebContents source, String id, String version,
            android.graphics.Bitmap icon, String title, String positive, String negative, String[] apis,
            String[] sites, List<String> warnings, boolean withhold, boolean supportsPrivate, long guard,
            java.util.function.BiConsumer<Boolean, Boolean> respond) {
        SourceViewport viewport = mViewport;
        Tab owner = current();
        if (!mActive || viewport == null || owner == null || owner.isOffTheRecord()) return false;
        // A home tab owns a WebContents too. Only the matching local request may
        // use it to display an install prompt, never a renderer or a store page.
        boolean local = id.equals(mLocalId) && owner.getWebContents() == mLocalInstaller;
        WebContents page = local ? mLocalInstaller : currentPage();
        if (page == null || page.isDestroyed() || (source != null && source != page)) return false;
        int[] pixels = new int[96 * 96];
        android.graphics.Bitmap.createScaledBitmap(icon, 96, 96, true)
                .getPixels(pixels, 0, 96, 0, 0, 96, 96);
        var registry = viewport.extensionInventory();
        boolean allowed = registry != null && registry.getPrivateEnabled();
        if (registry != null) {
            for (var entry : registry.getItems()) {
                if (entry.getItem().getId().equals(id)) allowed = entry.getItem().getAllowed();
            }
        }
        var consent = new silverpoetry.rainium.browser.InstallConsent(id, version, pixels,
                java.util.Arrays.asList(apis), java.util.Arrays.asList(sites), withhold,
                supportsPrivate && allowed, guard);
        GURL origin = page.getLastCommittedUrl();
        final class Install {
            final BrowserPrompt mPrompt = new BrowserPrompt(title, warnings, positive, negative,
                    null, withhold, this::answer).withInstall(consent);
            void answer(@Nullable Boolean accept, boolean restrict) {
                viewport.withdraw(mPrompt);
                boolean confirmed = Boolean.TRUE.equals(accept) && mActive && owner == current()
                        && page == (local ? owner.getWebContents() : currentPage()) && !page.isDestroyed()
                        && (!local || (page == mLocalInstaller && id.equals(mLocalId)))
                        && origin.equals(page.getLastCommittedUrl());
                if (confirmed && !local && mExtensions != null
                        && ExtensionCatalog.identify(origin.getSpec()) == ExtensionCatalog.CHROME
                        && ExtensionUtilBridge.installedState(owner.getProfile(), id) == 0) {
                    mExtensions.pendingStoreInstall(id);
                }
                respond.accept(confirmed, withhold && restrict);
            }
        }
        return viewport.prompt(owner.getId(), new Install().mPrompt);
    }

    public JavascriptModalDialog.@Nullable Presentation scriptDialog(String title, String message,
            @Nullable String input, String positive, String negative, boolean canSuppress,
            JavascriptModalDialog.Response response) {
        SourceViewport viewport = mViewport;
        Tab owner = current();
        if (viewport == null || !mActive || owner == null) return null;
        final class Dialog implements JavascriptModalDialog.Presentation {
            final BrowserPrompt mPrompt = new BrowserPrompt(title, List.of(message), positive, negative,
                    canSuppress ? "不再允许此页面显示对话框" : null, false, this::answer).withInput(input);
            void answer(@Nullable Boolean accepted, boolean suppress) {
                String value = input();
                viewport.withdraw(mPrompt);
                response.answer(owner == current() ? accepted : null, value, canSuppress && suppress);
            }
            @Override public String input() {
                String value = mPrompt.getInput();
                return value == null ? "" : value;
            }
            @Override public void withdraw() {
                viewport.withdraw(mPrompt);
                mPrompt.invalidate();
            }
        }
        var dialog = new Dialog();
        return viewport.prompt(owner.getId(), dialog.mPrompt) ? dialog : null;
    }

    public boolean canChooseDownloader(WebContents page, String url) {
        Tab owner = current();
        return mActive && owner != null && !owner.isOffTheRecord() && page == currentPage()
                && mWindow.canChooseDownloader(url);
    }

    public boolean offerLinkDownload(WebContents page, String url, boolean explicit) {
        return canChooseDownloader(page, url) && mWindow.chooseDownloader(url, explicit, null);
    }

    public boolean offerNavigationDownload(Tab tab, WebContents page, String url, boolean gesture) {
        if (!takeExternalDownload(tab, url)) {
            return gesture && offerLinkDownload(page, url, false);
        }
        if (!canChooseDownloader(page, url)) return false;
        // Don't destroy WebContents inside Chromium's download callback. A
        // chooser or a failed handoff must keep its owning tab.
        return mWindow.chooseDownloader(url, false, () -> mRoot.post(() -> {
            if (mViewport == null || page.isDestroyed() || current() != tab || tab.getId() != mExternal
                    || tab.getWebContents() != page || tab.canGoBack()
                    || !page.getLastCommittedUrl().getSpec().isEmpty()) return;
            remove(tab.getId());
        }));
    }

    public @Nullable Runnable presentPageActions(WebContents page, String title, List<WebChoice.Row> rows,
            Consumer<@Nullable Integer> reply) {
        SourceViewport viewport = mViewport;
        Tab owner = current();
        if (viewport == null || !mActive || owner == null || currentPage() != page) return null;
        final class Menu {
            final WebChoice mRequest = new WebChoice(rows, false, this::finish).asActions(title);
            void finish(int @Nullable [] picked) {
                viewport.dismissMenu(mRequest);
                reply.accept(owner == current() && currentPage() == page && picked != null ? picked[0] : null);
            }
        }
        var menu = new Menu();
        return viewport.menu(owner.getId(), menu.mRequest) ? menu.mRequest::cancel : null;
    }

    private @Nullable RecentlyClosedBridge recentBridge() {
        Tab tab = current();
        if (tab == null || tab.isOffTheRecord() || !mActive) return null;
        if (mRecent == null) mRecent = new RecentlyClosedBridge(tab.getProfile(), mSelector);
        return mRecent;
    }

    @Override public List<ClosedGroup> recent() {
        var bridge = recentBridge();
        if (bridge == null) return List.of();
        var rows = bridge.getRecentlyClosedEntries(12);
        if (rows == null) return List.of();
        List<ClosedGroup> result = new ArrayList<>();
        for (var entry : rows) {
            if (!(entry instanceof SessionRecentlyClosedEntry session)) continue;
            if (entry instanceof RecentlyClosedTab tab) {
                if (!UrlUtilities.isNtpUrl(tab.getUrl())) {
                    result.add(new ClosedGroup(session.getSessionId(), tab.getTitle(), 1));
                }
            } else if (entry instanceof RecentlyClosedGroup group) {
                result.add(new ClosedGroup(session.getSessionId(), group.getTitle(), group.getTabs().size()));
            } else if (entry instanceof RecentlyClosedBulkEvent bulk && !bulk.getTabs().isEmpty()) {
                result.add(new ClosedGroup(session.getSessionId(), bulk.getTabs().get(0).getTitle(),
                        bulk.getTabs().size()));
            }
        }
        return result;
    }

    @Override public boolean reopen(long key) {
        var bridge = recentBridge();
        if (bridge == null) return false;
        var rows = bridge.getRecentlyClosedEntries(12);
        if (rows == null) return false;
        for (var entry : rows) {
            if (entry instanceof SessionRecentlyClosedEntry session && session.getSessionId() == key) {
                return bridge.openRecentlyClosedEntry(mSelector.getModel(false), entry);
            }
        }
        return false;
    }

    @Override public void forget() {
        var bridge = recentBridge();
        if (bridge != null) bridge.clearRecentlyClosedEntries();
    }

    @Override public void suspendMedia(boolean privateOnly) {
        for (boolean privateMode : new boolean[] {false, true}) {
            if (privateOnly && !privateMode) continue;
            TabModel model = mSelector.getModel(privateMode);
            for (int i = 0; i < model.getCount(); i++) {
                Tab tab = model.getTabAt(i);
                if (tab == null || !live(tab)) continue;
                WebContents page = tab.getWebContents();
                if (page != null && !page.isDestroyed()) page.suspendAllMediaPlayers();
            }
        }
    }

    @Override public void defaultDesktop(boolean enabled) {
        mSettings.defaultDesktop(enabled);
        syncCurrentDesktop();
    }

    @Override public void darkPages(boolean automatic) {
        mSettings.darkPages(automatic);
        refreshThemes();
    }

    private void refreshThemes() {
        for (boolean privateMode : new boolean[] {false, true}) {
            TabModel model = mSelector.getModel(privateMode);
            for (int i = 0; i < model.getCount(); i++) {
                Tab tab = model.getTabAt(i);
                if (tab == null || !live(tab)) continue;
                WebContents page = tab.getWebContents();
                if (page != null && !page.isDestroyed()) page.notifyRendererPreferenceUpdate();
            }
        }
    }

    @Override public SourceSettings profile() { return mSettings; }


    @Override
    public boolean extensions() {
        Tab tab = current();
        return tab != null && !tab.isOffTheRecord() && load(UrlConstants.CHROME_EXTENSIONS_URL);
    }

    @Override
    public @Nullable SurfaceView surface() {
        return findSurface(mPort.viewport());
    }

    private static @Nullable SurfaceView findSurface(@Nullable View view) {
        if (view == null || !view.isShown()) return null;
        if (view instanceof SurfaceView surface) return surface;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                SurfaceView surface = findSurface(group.getChildAt(i));
                if (surface != null) return surface;
            }
        }
        return null;
    }

    @Override
    public void trackScroll(ScrollTracking tracking) {
        if (mTracking == tracking) return;
        mTracking = tracking;
        // The same page may now require a different notification frequency.
        // Rebind just the gesture observer, without rebuilding both tab models.
        bindGestures(null);
        if (tracking != ScrollTracking.OFF && mActive && mViewport != null) {
            bindGestures(currentPage());
        }
    }

    @Override public boolean isPageFlinging() {
        return mActive && mTracking == ScrollTracking.OFFSETS && mGestures != null
                && mGestures.hasActiveFlingScroll();
    }

    private void bindGestures(@Nullable WebContents page) {
        GestureListenerManager next = page == null ? null : GestureListenerManager.fromWebContents(page);
        if (mGestures == next) return;
        if (mGestures != null) mGestures.removeListener(mListener);
        mScrolling = next != null && (next.isScrollInProgress() || next.hasActiveFlingScroll());
        mGestures = next;
        if (next == null) return;
        if (mTracking == ScrollTracking.OFFSETS) {
            next.addListener(mListener, RootScrollOffsetUpdateFrequency.ALL_UPDATES);
        } else {
            next.addListener(mListener);
        }
    }

    private final GestureStateListener mListener = new GestureStateListener() {
        @Override public void onSingleTap(boolean consumed) {
            // Fixed footers and page tints can change without any scroll event.
            if (mViewport != null) mViewport.pageFrame();
        }
        @Override public void onPinchEnded() {
            if (mViewport != null) mViewport.pageFrame();
        }
        @Override public void onScrollStarted(int y, int extent, boolean up) {
            // The offset is measured in root pixels, even for an inner scroller.
            // Start the gesture with a fresh baseline, including after a tab switch.
            if (mTracking == ScrollTracking.OFFSETS && mViewport != null) {
                mViewport.scrolled(y, false);
            }
            mScrolling = true;
        }
        @Override public void onFlingStartGesture(int y, int extent, boolean up) {
            mScrolling = true;
            // The ACK may arrive after the final touch-driven copy has finished.
            if (mTracking == ScrollTracking.OFFSETS && mViewport != null) mViewport.scrolled(y, true);
        }
        @Override public void onScrollEnded(int y, int extent) {
            mScrolling = false;
            if (mViewport != null) mViewport.pageFrame();
        }
        @Override public void onFlingEndGesture(int y, int extent) {
            mScrolling = false;
            if (mViewport == null) return;
            if (mTracking == ScrollTracking.OFFSETS) mViewport.scrolled(y, false);
            mViewport.pageFrame();
        }
        @Override public void onDestroyed() { mGestures = null; }
        @Override
        public void onScrollOffsetOrExtentChanged(int y, int extent) {
            if (mTracking == ScrollTracking.OFFSETS && mViewport != null) {
                mViewport.scrolled(y, mScrolling);
            }
        }
    };
}
