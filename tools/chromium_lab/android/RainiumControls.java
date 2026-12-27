package silverpoetry.rainium.lab;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.chromium.base.Log;
import org.chromium.build.annotations.NullMarked;
import org.chromium.build.annotations.Nullable;
import org.chromium.chrome.browser.ActivityTabProvider;
import org.chromium.chrome.browser.browser_controls.BrowserControlsStateProvider;
import org.chromium.chrome.browser.tab.Tab;
import org.chromium.content_public.browser.LoadUrlParams;
import org.chromium.content_public.browser.NavigationController;
import org.chromium.content_public.browser.NavigationHandle;
import org.chromium.content_public.browser.WebContents;

/** Instrumented GN sample. Only the loopback lab pages receive an extra navigation surface. */
@NullMarked
public final class RainiumControls extends ActivityTabProvider.ActivityTabTabObserver
        implements BrowserControlsStateProvider.Observer {
    private static final String TAG = "RainiumLab";
    private static final String SITE = "http://127.0.0.1:18765/lab/";
    private static final int BAR_HEIGHT_DP = 48;
    private static final int BOTTOM_MARGIN_DP = 104;
    private final ActivityTabProvider mTabs;
    private final BrowserControlsStateProvider mControls;
    private final LinearLayout mBar;
    private final TextView mBack;
    private final TextView mForward;
    private final TextView mReload;
    private final float mDensity;
    private boolean mObserving;
    private boolean mDestroyed;
    private int mChanges;
    private float mPeakTop;
    private float mPeakBottom;

    public RainiumControls(
            ViewGroup root, ActivityTabProvider tabs, BrowserControlsStateProvider controls) {
        super(tabs);
        mTabs = tabs;
        mControls = controls;
        Context context = root.getContext();
        mDensity = context.getResources().getDisplayMetrics().density;
        mBar = new LinearLayout(context);
        mBar.setOrientation(LinearLayout.HORIZONTAL);
        mBar.setVisibility(View.GONE);
        boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        GradientDrawable surface = new GradientDrawable();
        surface.setCornerRadius(dp(28));
        surface.setColor(dark ? 0xF526272A : 0xF5FAFAFC);
        surface.setStroke(Math.max(1, dp(1)), dark ? 0x44FFFFFF : 0x25000000);
        mBar.setBackground(surface);
        int color = dark ? Color.WHITE : Color.BLACK;
        mBack = action("←", "后退", color, v -> {
            WebContents page = page();
            if (page != null && page.getNavigationController().canGoBack()) {
                page.getNavigationController().goBack();
            }
        });
        mForward = action("→", "前进", color, v -> {
            WebContents page = page();
            if (page != null && page.getNavigationController().canGoForward()) {
                page.getNavigationController().goForward();
            }
        });
        action("主页", "返回测试主页", color, v -> {
            WebContents page = page();
            if (page != null) {
                page.getNavigationController().loadUrl(new LoadUrlParams(SITE + "index"));
            }
        });
        mReload = action("↻", "刷新", color, v -> {
            WebContents page = page();
            if (page == null) return;
            if (page.isLoading()) page.stop();
            else page.getNavigationController().reload(true);
        });
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        params.bottomMargin = dp(BOTTOM_MARGIN_DP);
        root.addView(mBar, params);
        update();
    }

    private int dp(int value) {
        return Math.round(value * mDensity);
    }

    private TextView action(String label, String description, int color, View.OnClickListener click) {
        TextView view = new TextView(mBar.getContext());
        view.setText(label);
        view.setTextSize(label.length() == 1 ? 22 : 15);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        view.setContentDescription(description);
        view.setOnClickListener(click);
        mBar.addView(view, dp(56), dp(BAR_HEIGHT_DP));
        return view;
    }

    private @Nullable WebContents page() {
        if (mDestroyed) return null;
        Tab tab = mTabs.get();
        if (tab == null || tab.isDestroyed() || tab.isClosing() || tab.isHidden()) return null;
        WebContents page = tab.getWebContents();
        if (page == null || page.isDestroyed()
                || !page.getLastCommittedUrl().getSpec().startsWith(SITE)) return null;
        return page;
    }

    private static void setAvailable(TextView button, boolean enabled) {
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : .32f);
    }

    private void update() {
        WebContents page = page();
        boolean visible = page != null;
        if (visible != mObserving) {
            mObserving = visible;
            mBar.setVisibility(visible ? View.VISIBLE : View.GONE);
            if (visible) mControls.addObserver(this);
            else mControls.removeObserver(this);
        }
        if (page == null) return;
        NavigationController controller = page.getNavigationController();
        setAvailable(mBack, controller.canGoBack());
        setAvailable(mForward, controller.canGoForward());
        mReload.setText(page.isLoading() ? "×" : "↻");
        mReload.setContentDescription(page.isLoading() ? "停止" : "刷新");
        applyOffsets(mControls.getTopControlOffset(), mControls.getBottomControlOffset());
    }

    private static float hidden(int height, int min, int displacement) {
        return height <= min ? 0f : Math.min(1f, Math.max(0f, (float) displacement / (height - min)));
    }

    private void applyOffsets(int top, int bottom) {
        if (!mObserving) return;
        float t = hidden(mControls.getTopControlsHeight(), mControls.getTopControlsMinHeight(), -top);
        float b = hidden(mControls.getBottomControlsHeight(), mControls.getBottomControlsMinHeight(), bottom);
        mPeakTop = Math.max(mPeakTop, t);
        mPeakBottom = Math.max(mPeakBottom, b);
        // Follow Chromium's offset without changing WebContents bounds. At the
        // collapsed endpoint leave both the last line and the footer reachable.
        float fraction = Math.max(t, b);
        mBar.setTranslationY((dp(BOTTOM_MARGIN_DP) + dp(BAR_HEIGHT_DP)) * fraction);
        int visibility = fraction == 1f ? View.INVISIBLE : View.VISIBLE;
        if (mBar.getVisibility() != visibility) mBar.setVisibility(visibility);
    }

    @Override
    public void onControlsOffsetChanged(
            int top, int topMin, boolean topChanged, int bottom, int bottomMin,
            boolean bottomChanged, boolean requestNewFrame, boolean forced) {
        mChanges++;
        applyOffsets(top, bottom);
    }

    @Override
    protected void onObservingDifferentTab(@Nullable Tab tab) {
        update();
    }

    @Override
    public void onNavigationStateChanged() {
        update();
    }

    @Override
    public void onContentChanged(Tab tab) {
        update();
    }

    @Override
    public void onShown(Tab tab, int type) {
        update();
    }

    @Override
    public void onHidden(Tab tab, int type) {
        update();
    }

    @Override
    public void onDidFinishNavigationInPrimaryMainFrame(Tab tab, NavigationHandle navigation) {
        update();
    }

    @Override
    public void onLoadStopped(Tab tab, boolean different) {
        update();
    }

    @Override
    public void destroy() {
        if (mDestroyed) return;
        mDestroyed = true;
        update();
        super.destroy();
        if (mBar.getParent() instanceof ViewGroup parent) parent.removeView(mBar);
        Log.i(TAG, "Released offsets=%d peakTop=%f peakBottom=%f", mChanges, mPeakTop, mPeakBottom);
    }
}
