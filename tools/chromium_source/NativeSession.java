package silverpoetry.rainium.source;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;

import androidx.activity.ComponentActivity;

import org.chromium.base.version_info.VersionInfo;
import org.chromium.build.annotations.Nullable;
import org.chromium.chrome.browser.tab.Tab;
import org.chromium.chrome.browser.tab.TabIdManager;
import org.chromium.chrome.browser.tab.TabLaunchType;
import org.chromium.chrome.browser.tab.TabSelectionType;
import org.chromium.chrome.browser.tab.TabState;
import org.chromium.chrome.browser.tab.TabStateExtractor;
import org.chromium.chrome.browser.tab.TabUserAgent;
import org.chromium.chrome.browser.tab.WebContentsState;
import org.chromium.chrome.browser.tabmodel.TabClosureParams;
import org.chromium.chrome.browser.tabmodel.TabModel;
import org.chromium.chrome.browser.tabmodel.TabModelSelector;
import org.chromium.content_public.browser.LoadUrlParams;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.concurrent.Executors;

import kotlin.Unit;
import silverpoetry.rainium.browser.HomeHistory.Position;
import silverpoetry.rainium.browser.SessionQueue;
import silverpoetry.rainium.browser.SnapshotFormat;
import silverpoetry.rainium.browser.WindowSession;

/** One regular window. Only the UI thread touches Chromium tabs or native metadata. */
final class NativeSession {
    private static final String HOME = "about:blank";
    private static final int VERSION = WebContentsState.CONTENTS_STATE_CURRENT_VERSION;
    private static final SnapshotFormat FORMAT = new SnapshotFormat(
            "chromium-" + VersionInfo.getProductVersion() + "/state-" + VERSION);
    // Keep a new Activity's initial read behind the previous Activity's final checkpoint.
    private static final SessionQueue QUEUE = new SessionQueue(Executors.newSingleThreadExecutor());

    private static final class Store implements SessionQueue.Writer {
        private final Context mApp;

        Store(Context app) { mApp = app; }

        private AtomicFile file() {
            return new AtomicFile(new File(mApp.getNoBackupFilesDir(), "regular-window.bin"));
        }

        @Nullable WindowSession read() {
            try (var stream = file().openRead()) {
                if (stream.getChannel().size() > WindowSession.MAX_FILE) return null;
                var saved = WindowSession.Companion.readFrom(new BufferedInputStream(stream), FORMAT);
                for (var tab : saved.getTabs()) {
                    if (tab.getState().length != 0) return saved;
                }
            } catch (IOException | IllegalArgumentException ignored) {
                // First launch, truncated checkpoint or incompatible native history.
            }
            return null;
        }

        @Override public boolean persist(@Nullable WindowSession saved) {
            AtomicFile target = file();
            if (saved == null) {
                target.delete();
                return !target.getBaseFile().exists();
            }
            FileOutputStream stream = null;
            try {
                stream = target.startWrite();
                saved.writeTo(new BufferedOutputStream(stream), FORMAT);
                target.finishWrite(stream);
                return true;
            } catch (IOException | RuntimeException error) {
                if (stream != null) target.failWrite(stream);
                return false;
            }
        }
    }

    private final Store mStore;
    private final TabModelSelector mSelector;
    private final Runnable mRefresh;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final Runnable mCheckpoint = this::save;
    // A frozen tab's immutable contents can be reused until Chromium replaces or consumes them.
    private final WeakHashMap<WebContentsState, WindowSession.Tab> mFrozen = new WeakHashMap<>();
    private @Nullable WindowSession mPending;
    private boolean mEnabled = true;
    private boolean mAcceptRead = true;
    private boolean mOwnsCheckpoint;
    private boolean mDirty = true;
    private boolean mClosed;

    NativeSession(ComponentActivity activity, TabModelSelector selector, Runnable changed) {
        mStore = new Store(activity.getApplicationContext());
        mSelector = selector;
        mRefresh = changed;
        QUEUE.read(() -> {
            WindowSession saved = mStore.read();
            mMain.post(() -> {
                if (mClosed || !mEnabled || !mAcceptRead || saved == null) return;
                mPending = saved;
                mRefresh.run();
            });
            return Unit.INSTANCE;
        });
    }

    private static boolean emptyHome(Tab tab) {
        return HOME.equals(tab.getUrl().getSpec()) && !tab.isFrozen()
                && !tab.canGoBack() && !tab.canGoForward();
    }

    void setEnabled(boolean enabled) {
        if (mClosed || mEnabled == enabled) return;
        mEnabled = enabled;
        if (!enabled) {
            clear();
        } else {
            mOwnsCheckpoint = true;
            changed();
        }
    }

    int count() {
        if (mClosed || !mEnabled || mPending == null) return 0;
        Tab tab = mSelector.getCurrentTab();
        return tab != null && !tab.isDestroyed() && !tab.isClosing() && !tab.isOffTheRecord()
                && emptyHome(tab) ? mPending.getTabs().size() : 0;
    }

    @SuppressWarnings("deprecation") // This Chromium revision still reads TabState.rootId.
    private @Nullable Tab create(TabModel model, Tab home, WindowSession.Tab saved, boolean pinned) {
        byte[] bytes = saved.getState();
        WebContentsState contents;
        if (bytes.length == 0) {
            contents = WebContentsState.createSingleNavigationWebContentsState(
                    home.getProfile(), "", new LoadUrlParams(HOME));
        } else {
            ByteBuffer buffer = ByteBuffer.allocateDirect(bytes.length);
            buffer.put(bytes);
            buffer.flip();
            contents = new WebContentsState(buffer, VERSION);
        }
        if (contents == null) return null;
        var metadata = contents.getMetadata();
        if (metadata == null || metadata.isOffTheRecord || metadata.virtualUrl.isEmpty()) return null;
        int id = TabIdManager.getInstance().generateValidId(Tab.INVALID_TAB_ID);
        var state = new TabState();
        state.contentsState = contents;
        state.rootId = id;
        state.tabLaunchTypeAtCreation = TabLaunchType.FROM_RESTORE;
        state.userAgent = TabUserAgent.DEFAULT;
        state.isPinned = pinned;
        Tab tab = model.getTabCreator().createFrozenTab(state, id, model.getCount());
        if (tab != null && tab.isFrozen()) mFrozen.put(contents, saved);
        return tab;
    }

    void restore() {
        if (count() == 0) return;
        Tab home = mSelector.getCurrentTab();
        WindowSession saved = mPending;
        if (home == null || saved == null) return;
        mPending = null;
        TabModel model = mSelector.getModel(false);
        Tab selected = null;
        Position position = Position.EMPTY;
        // Match the existing home action: a selected blank home restores the
        // last document, leaving the other tabs frozen until they are selected.
        boolean preferred = false;
        for (int i = 0; i < saved.getTabs().size(); i++) {
            var entry = saved.getTabs().get(i);
            Tab tab = create(model, home, entry, i < saved.getPinnedCount());
            if (tab != null && entry.getPosition() != Position.EMPTY
                    && !preferred) {
                preferred = i == saved.getSelected();
                selected = tab;
                position = entry.getPosition();
            }
        }
        if (selected == null) {
            clear();
            return;
        }
        mOwnsCheckpoint = true;
        model.setIndex(model.indexOf(selected), TabSelectionType.FROM_USER);
        if (position == Position.HOME_AFTER_PAGE && selected.canGoBack()) selected.goBack();
        if (position == Position.HOME_BEFORE_PAGE && selected.canGoForward()) selected.goForward();
        model.getTabRemover().closeTabs(TabClosureParams.closeTabs(List.of(home))
                .allowUndo(false).saveToTabRestoreService(false).build(), false);
        changed();
        mRefresh.run();
    }

    /** Coalesce bursts of navigation, title and tab model changes. Never called by scroll. */
    void changed() {
        if (mClosed || !mEnabled) return;
        mDirty = true;
        mMain.removeCallbacks(mCheckpoint);
        mMain.postDelayed(mCheckpoint, 1500);
    }

    private WindowSession.@Nullable Tab capture(Tab tab, int remaining) {
        if (emptyHome(tab)) return new WindowSession.Tab(Position.EMPTY, "", new byte[0]);
        WebContentsState contents = TabStateExtractor.getWebContentsState(tab);
        if (contents == null || contents.version() != VERSION) return null;
        var cached = mFrozen.get(contents);
        if (cached != null) return cached.getState().length <= remaining ? cached : null;
        ByteBuffer buffer = contents.buffer().duplicate();
        if (buffer.remaining() == 0 || buffer.remaining() > Math.min(remaining, WindowSession.MAX_TAB)) {
            return null;
        }
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);
        String title = tab.getTitle();
        Position position = Position.PAGE;
        if (HOME.equals(tab.getUrl().getSpec())) {
            if (tab.canGoBack()) position = Position.HOME_AFTER_PAGE;
            else if (tab.canGoForward()) position = Position.HOME_BEFORE_PAGE;
        }
        return new WindowSession.Tab(position,
                title.substring(0, Math.min(title.length(), WindowSession.MAX_TITLE)), bytes);
    }

    void save() {
        if (mClosed || !mEnabled || !mDirty) return;
        mMain.removeCallbacks(mCheckpoint);
        mDirty = false;
        TabModel model = mSelector.getModel(false);
        int active = model.index();
        var tabs = new TreeMap<Integer, WindowSession.Tab>();
        int remaining = WindowSession.MAX_HISTORY;
        int pinned = 0;
        boolean skipped = false;
        // Give the last regular selection first claim on the budget, then restore model order.
        for (int n = -1; n < model.getCount() && tabs.size() < WindowSession.MAX_TABS; n++) {
            int i = n < 0 ? active : n;
            if (i < 0 || n == active) continue;
            Tab tab = model.getTabAt(i);
            if (tab == null || tab.isDestroyed() || tab.isClosing() || tab.isOffTheRecord()) continue;
            WindowSession.Tab entry = capture(tab, remaining);
            if (entry == null) {
                skipped = true;
                continue;
            }
            tabs.put(i, entry);
            remaining -= entry.getState().length;
            if (tab.getIsPinned()) pinned++;
        }
        if (remaining == WindowSession.MAX_HISTORY) {
            // A fresh start or private-only use must leave an unaccepted offer intact.
            if (mOwnsCheckpoint && !skipped) clear();
            return;
        }
        int selected = tabs.containsKey(active) ? tabs.headMap(active).size() : 0;
        var snapshot = new WindowSession(new ArrayList<>(tabs.values()), selected, pinned);
        mAcceptRead = false;
        mOwnsCheckpoint = true;
        boolean offered = mPending != null;
        mPending = null;
        QUEUE.write(mStore, snapshot);
        if (offered) mRefresh.run();
    }

    void clear() {
        if (mClosed) return;
        mMain.removeCallbacks(mCheckpoint);
        mAcceptRead = false;
        mDirty = false;
        mOwnsCheckpoint = false;
        mPending = null;
        mFrozen.clear();
        QUEUE.write(mStore, null);
        mRefresh.run();
    }

    void close() {
        if (mClosed) return;
        save();
        mClosed = true;
        mPending = null;
        mFrozen.clear();
        mMain.removeCallbacksAndMessages(null);
    }
}
