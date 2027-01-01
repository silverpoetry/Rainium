package silverpoetry.rainium.source;

import android.widget.FrameLayout;
import androidx.activity.ComponentActivity;

import org.chromium.base.Callback;
import org.chromium.build.annotations.Nullable;
import org.chromium.chrome.browser.tab.Tab;
import org.chromium.chrome.browser.tabmodel.TabModelSelector;
import org.chromium.content_public.browser.WebContents;
import org.chromium.ui.base.ActivityWindowAndroid;

import silverpoetry.rainium.SourceLaunch;
import android.view.View;
import android.view.ViewGroup;
import org.chromium.chrome.R;
import org.chromium.chrome.browser.ChromeTabbedActivity;
import org.chromium.chrome.browser.layouts.LayoutType;
import org.chromium.chrome.browser.tab.TabLaunchType;

/** Compatibility adapter for the existing integration build only. */
public final class TabbedPort implements WindowPort {
    private final ChromeTabbedActivity mActivity;
    private final FrameLayout mPane;
    private final ViewGroup mContent;

    public TabbedPort(ChromeTabbedActivity activity) {
        mActivity = activity;
        activity.getLayoutManager().useExternalTopControls();
        if (activity.getLayoutManager().getActiveLayoutType() == LayoutType.HUB) {
            activity.getLayoutManager().showLayout(LayoutType.BROWSING, false);
        }
        activity.getBrowserControlsManager().useExternalTopControls();
        mPane = new FrameLayout(activity);
        mContent = (ViewGroup) activity.findViewById(R.id.coordinator).getParent();
    }

    @Override public ComponentActivity activity() { return mActivity; }
    @Override public ActivityWindowAndroid window() {
        return (ActivityWindowAndroid) mActivity.getWindowAndroid();
    }
    @Override public TabModelSelector tabs() { return mActivity.getTabModelSelector(); }
    @Override public FrameLayout viewport() { return mPane; }
    @Override public SourceLaunch launch() { return mActivity.rainiumLaunch(); }

    @Override public void present(@Nullable Tab tab) {
        if (mPane.getChildCount() != 0) return;
        while (mContent.getChildCount() > 0) {
            View child = mContent.getChildAt(0);
            mContent.removeViewAt(0);
            mPane.addView(child);
        }
    }

    @Override public void presentFrame(WebContents page) {
        var holder = mActivity.getCompositorViewHolderSupplier().get();
        if (holder == null || !holder.isShown() || holder.getWindowVisibility() != View.VISIBLE) return;
        var window = page.getTopLevelNativeWindow();
        if (window != null && window == mActivity.getWindowAndroid()) {
            window.onVisibilityChanged(true);
            holder.requestRender();
        }
    }

    @Override public void fullscreenObserver(Callback<Boolean> listener, boolean add) {
        var state = mActivity.getFullscreenManager().getPersistentFullscreenModeSupplier();
        if (add) state.addSyncObserverAndPostIfNonNull(listener);
        else state.removeObserver(listener);
    }
    @Override public boolean fullscreen() {
        return Boolean.TRUE.equals(
                mActivity.getFullscreenManager().getPersistentFullscreenModeSupplier().get());
    }
    @Override public boolean exitExclusiveAccess() { return mActivity.exitRainiumExclusiveAccess(); }
    @Override public void newTab(boolean privateMode, boolean start) {
        mActivity.getTabCreator(privateMode).launchNtp(TabLaunchType.FROM_CHROME_UI);
    }
    @Override public String homeUrl() { return "chrome://newtab/"; }
    @Override public boolean printPage() {
        return mActivity.onMenuOrKeyboardAction(R.id.print_id, false, null, null);
    }
}
