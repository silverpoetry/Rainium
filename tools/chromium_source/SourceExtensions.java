package silverpoetry.rainium.source;

import android.graphics.Bitmap;
import android.view.KeyEvent;
import android.view.View;

import org.chromium.base.version_info.VersionInfo;
import org.chromium.build.NullUtil;
import org.chromium.build.annotations.Nullable;
import androidx.activity.ComponentActivity;
import org.chromium.chrome.browser.profiles.Profile;
import org.chromium.chrome.browser.ui.browser_window.ChromeAndroidTask;
import org.chromium.chrome.browser.ui.browser_window.ChromeAndroidTaskFeature;
import org.chromium.chrome.browser.ui.browser_window.ChromeAndroidTaskFeatureKey;
import org.chromium.chrome.browser.ui.extensions.ExtensionActionPopupContents;
import org.chromium.chrome.browser.ui.extensions.ExtensionsToolbarBridge;
import org.chromium.chrome.browser.ui.extensions.ExtensionUtilBridge;
import org.chromium.chrome.browser.ui.extensions.browser_window_helper.ExtensionBrowserWindowHelperBridge;
import org.chromium.chrome.browser.ui.extensions.browser_window_helper.ExtensionBrowserWindowHelperBridgeFactory;
import org.chromium.chrome.browser.ui.extensions.windowing.ExtensionWindowControllerBridge;
import org.chromium.chrome.browser.ui.extensions.windowing.ExtensionWindowControllerBridgeFactory;
import org.chromium.chrome.browser.ui.toolbar.InvocationSource;
import org.chromium.components.embedder_support.view.ContentView;
import org.chromium.components.thinwebview.ThinWebView;
import org.chromium.components.thinwebview.ThinWebViewAttachParams;
import org.chromium.components.thinwebview.ThinWebViewConstraints;
import org.chromium.components.thinwebview.ThinWebViewFactory;
import org.chromium.content_public.browser.WebContents;
import org.chromium.ui.base.ActivityWindowAndroid;
import org.chromium.ui.base.ViewAndroidDelegate;
import org.chromium.ui.base.ViewUtils;
import org.chromium.ui.modaldialog.ModalDialogManager;

import java.util.ArrayList;
import java.util.List;

import silverpoetry.rainium.chromium.SourceAction;
import silverpoetry.rainium.chromium.SourceViewport;

/** The native profile owns extensions. This presenter is scoped to its task and activity. */
final class SourceExtensions implements ChromeAndroidTaskFeature, ExtensionsToolbarBridge.Observer,
        ExtensionsToolbarBridge.ActionListDelegate {
    private final ComponentActivity mActivity;
    private final ActivityWindowAndroid mWindow;
    private @Nullable ActivityWindowAndroid mPopupWindow;
    private final Profile mProfile;
    private final ExtensionsToolbarBridge mBridge;
    private final Runnable mRefresh;
    private @Nullable SourceViewport mViewport;
    private @Nullable WebContents mPage;
    private @Nullable ExtensionActionPopupContents mPopup;
    private @Nullable String mPopupId;
    private @Nullable ThinWebView mSurface;
    private boolean mRemoved;
    private long mRevision;

    // Each Chromium profile needs a window controller for tabs.get / scripting
    // to resolve tab IDs. addFeature reuses the task's existing profile-window key.
    static void registerWindow(ChromeAndroidTask task, Profile profile, ActivityWindowAndroid window) {
        task.addFeature(new ChromeAndroidTaskFeatureKey(
                ExtensionBrowserWindowHelperBridge.class, profile, window),
                ExtensionBrowserWindowHelperBridgeFactory::create);
        task.addFeature(new ChromeAndroidTaskFeatureKey(
                ExtensionWindowControllerBridge.class, profile, window),
                ExtensionWindowControllerBridgeFactory::create);
    }

    SourceExtensions(ComponentActivity activity, ChromeAndroidTask task, Profile profile,
            ActivityWindowAndroid window, Runnable refresh) {
        mActivity = activity;
        mWindow = window;
        mRefresh = refresh;
        mProfile = profile;
        mBridge = new ExtensionsToolbarBridge(task, profile);
        if (!profile.isOffTheRecord()) ExtensionUtilBridge.ensureBundledActions(profile);
    }

    boolean owns(Profile profile) {
        return !mRemoved && mProfile == profile && profile.isNativeInitialized();
    }

    private boolean allows(String id) {
        return !mRemoved && mViewport != null && mProfile.isNativeInitialized()
                && (!mProfile.isOffTheRecord() || ExtensionUtilBridge.privateActionAllowed(mProfile, id));
    }

    @Override public void onAddedToTask(InitInfo info) {
        mBridge.addObserver(this);
        mBridge.setMenuDelegate(() -> {
            if (mViewport != null) mViewport.closeExtensionsMenu();
        });
        mBridge.setActionListDelegate(this);
    }

    @Override public void onFeatureRemoved() {
        if (mRemoved) return;
        disconnect();
        mRemoved = true;
        mBridge.setActionListDelegate(null);
        mBridge.setMenuDelegate(null);
        mBridge.removeObserver(this);
        mBridge.destroy();
    }

    void disconnect() {
        hideActivePopup();
        mViewport = null;
        mPage = null;
    }

    void focus(SourceViewport viewport, @Nullable WebContents page) {
        if (mRemoved) return;
        if (mPage != page) hideActivePopup();
        mViewport = viewport;
        mPage = page;
    }

    List<SourceAction> actions() {
        if (mRemoved || mViewport == null || !mProfile.isNativeInitialized()) return List.of();
        List<SourceAction> actions = new ArrayList<>();
        for (String id : mBridge.getAllActionIds()) {
            if (!allows(id)) continue;
            var action = mBridge.getAction(id, mPage);
            if (action != null) actions.add(new SourceAction(id, action.getName(), mRevision));
        }
        return actions;
    }

    @Nullable Bitmap icon(String id) {
        if (!allows(id) || (mPage != null && mPage.isDestroyed())) return null;
        return mBridge.getIcon(id, mPage, 24, 24, mActivity.getResources().getDisplayMetrics().density);
    }

    boolean shortcut(WebContents page, KeyEvent event) {
        return !mRemoved && mPopup == null && mPage == page && !page.isDestroyed()
                && mBridge.handleKeyDownEvent(event);
    }

    boolean invoke(String id, @Nullable WebContents page) {
        if (!allows(id) || page == null || page.isDestroyed() || page != mPage || mBridge.getAction(id, page) == null) return false;
        hideActivePopup();
        mBridge.executeUserAction(id, InvocationSource.TOOLBAR_BUTTON);
        return true;
    }

    @Nullable View popup() {
        return mSurface == null ? null : mSurface.getView();
    }

    @Override public void triggerPopup(String id, ExtensionActionPopupContents contents, boolean inspect) {
        hideActivePopup();
        if (!allows(id) || mViewport == null || mPage == null || mPage.isDestroyed() || !mViewport.openPanel(id)) {
            contents.destroy();
            return;
        }
        mPopup = contents;
        mPopupId = id;
        WebContents page = contents.getWebContents();
        ContentView content = ContentView.createContentView(mActivity, page);
        page.setDelegates(VersionInfo.getProductVersion(), ViewAndroidDelegate.createBasicDelegate(content),
                content, mWindow, WebContents.createDefaultInternalsHolder());
        // As in Chromium ExtensionActionPopup, the page delegates belong to
        // the activity but the popup compositor needs its own root layer.
        mPopupWindow = new ActivityWindowAndroid(
                mActivity, true, NullUtil.assumeNonNull(mWindow.getIntentRequestTracker()), null, true) {
            @Override public @Nullable ModalDialogManager getModalDialogManager() {
                return mWindow.getModalDialogManager();
            }
        };
        mSurface = ThinWebViewFactory.create(mActivity, new ThinWebViewConstraints(), mPopupWindow);
        mSurface.attachWebContents(page, content, new ThinWebViewAttachParams.Builder().build());
        contents.setDelegate(new ExtensionActionPopupContents.Delegate() {
            @Override public void resizeDueToAutoResize(int width, int height) {
                if (mPopup != contents || mViewport == null || width <= 0 || height <= 0) return;
                mViewport.panelSize(
                        ViewUtils.dpToPx(mActivity, width), ViewUtils.dpToPx(mActivity, height));
            }
            @Override public void onLoaded() {
                if (mPopup == contents && mViewport != null) mViewport.panelLoaded();
            }
            @Override public boolean handleKeyboardEvent(@Nullable KeyEvent event) {
                return false;
            }
            @Override public void onClose() {
                if (mPopup == contents) hideActivePopup();
            }
        });
        contents.loadInitialPage();
    }

    @Override public void hideActivePopup() {
        if (mPopup == null) return;
        var popup = mPopup;
        mPopup = null;
        mPopupId = null;
        popup.setDelegate(null);
        if (mViewport != null) mViewport.dismissPanel();
        if (mSurface != null) mSurface.destroy();
        mSurface = null;
        if (mPopupWindow != null) mPopupWindow.destroy();
        mPopupWindow = null;
        popup.destroy();
    }

    @Override public boolean hasPoppedOutAction() { return mPopup != null; }
    @Override public boolean hasActivePopup() { return mPopup != null; }
    @Override public void showContextMenu(String id) {}
    @Override public void onActionsInitialized() { mRefresh.run(); }
    private @Nullable String mPendingStoreInstall;
    private long mPendingUntil;

    void pendingStoreInstall(String id) {
        mPendingStoreInstall = id;
        mPendingUntil = android.os.SystemClock.elapsedRealtime() + 120000;
    }

    @Override public void onActionAdded(String id) {
        if (id.equals(mPendingStoreInstall)) {
            mPendingStoreInstall = null;
            if (android.os.SystemClock.elapsedRealtime() < mPendingUntil && allows(id)
                    && !mActivity.isFinishing() && !mProfile.isOffTheRecord()) {
                android.widget.Toast.makeText(mActivity, "已添加到 Rainium，可在扩展管理中查看",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        }
        mRefresh.run();
    }
    @Override public void onActionRemoved(String id) {
        if (id.equals(mPopupId)) hideActivePopup();
        mRefresh.run();
    }
    @Override public void onPinnedActionsChanged() { mRefresh.run(); }
    @Override public void onActionUpdated(String id) { mRevision++; mRefresh.run(); }
    @Override public void onActiveWebContentsChanged(@Nullable WebContents page) { mRefresh.run(); }
}
