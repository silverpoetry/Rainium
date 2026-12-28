package silverpoetry.rainium.source;

import android.graphics.Color;
import android.view.View;

import org.chromium.build.NullUtil;
import org.chromium.build.annotations.Nullable;
import org.chromium.chrome.browser.tab.Tab;
import org.chromium.chrome.browser.tab_ui.TabContentManager;
import org.chromium.components.thinwebview.CompositorView;
import org.chromium.components.thinwebview.CompositorViewFactory;
import org.chromium.components.thinwebview.ThinWebViewConstraints;
import org.chromium.ui.base.ActivityWindowAndroid;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import silverpoetry.rainium.chromium.VideoOutput;

/** The player has its own compositor. Only the selected decoder's surface
 * is shared with the tab, never the tab's DOM, backing view or controls. */
final class VideoSurface implements VideoOutput {
    private final Tab mTab;
    private final int mId;
    private final BooleanSupplier mCurrent;
    private final ActivityWindowAndroid mWindow;
    private final CompositorView mOutput;
    private final View.OnLayoutChangeListener mLayout =
            (v, l, t, r, b, pl, pt, pr, pb) -> {
                if (r - l != pr - pl || b - t != pb - pt) update();
            };
    private long @Nullable [] mSurface;
    private boolean mAttached;
    private boolean mClosed;
    private int mRequest;

    VideoSurface(WindowPort port, Tab tab, int id, BooleanSupplier current) {
        mTab = tab;
        mId = id;
        mCurrent = current;
        mWindow = new ActivityWindowAndroid(port.activity(), true,
                NullUtil.assumeNonNull(port.window().getIntentRequestTracker()), null, true);
        var options = new ThinWebViewConstraints();
        options.supportsOpacity = true;
        options.backgroundColor = Color.BLACK;
        mOutput = CompositorViewFactory.create(port.activity(), mWindow, options);
        getView().addOnLayoutChangeListener(mLayout);
    }

    @Override public View getView() { return mOutput.getView(); }

    @Override public void bind(Consumer<Boolean> done) {
        if (mClosed || !mCurrent.getAsBoolean()) {
            done.accept(false);
            return;
        }
        int request = ++mRequest;
        TabContentManager.videoSurface(mTab, mId, true, surface -> {
            if (mClosed || request != mRequest || surface == null || surface.length != 6
                    || !mCurrent.getAsBoolean()) {
                done.accept(false);
                return;
            }
            long[] old = mSurface;
            if (old != null && (old[0] != surface[0] || old[1] != surface[1])) detach();
            mSurface = surface;
            done.accept(update());
        });
    }

    private boolean update() {
        long[] surface = mSurface;
        if (mClosed || surface == null) return false;
        int w = getView().getWidth();
        int h = getView().getHeight();
        if (w <= 0 || h <= 0) return true;
        if (!TabContentManager.presentVideo(mOutput, mWindow, surface, w, h, !mAttached)) return false;
        mAttached = true;
        mOutput.requestRender();
        return true;
    }

    private void detach() {
        if (mAttached && mSurface != null) {
            TabContentManager.presentVideo(mOutput, mWindow, mSurface, 0, 0, false);
        }
        mAttached = false;
        mSurface = null;
    }

    @Override public void close() {
        if (mClosed) return;
        if (mRequest > 0 && !mTab.isDestroyed()) {
            TabContentManager.videoSurface(mTab, mId, false, ignored -> {});
        }
        mClosed = true;
        getView().removeOnLayoutChangeListener(mLayout);
        detach();
        mOutput.destroy();
        mWindow.destroy();
    }
}
