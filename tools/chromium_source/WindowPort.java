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

/** A single owner of the Android window and the content surface for this task. */
public interface WindowPort {
    ComponentActivity activity();
    ActivityWindowAndroid window();
    TabModelSelector tabs();
    FrameLayout viewport();
    default void insetViewport(int top, int bottom, int dock) {
        viewport().setPadding(0, top, 0, bottom);
    }
    SourceLaunch launch();
    default void prepareViewport(@Nullable WebContents page) {}
    void present(@Nullable Tab tab);
    void presentFrame(WebContents page);
    void fullscreenObserver(Callback<Boolean> listener, boolean add);
    boolean fullscreen();
    boolean exitExclusiveAccess();
    void newTab(boolean privateMode, boolean start);
    String homeUrl();
    default boolean managesSessions() { return false; }
    boolean printPage();
}
