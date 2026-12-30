package silverpoetry.rainium.source;

import android.graphics.Rect;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.textclassifier.TextClassifier;
import android.widget.PopupMenu;

import org.chromium.build.annotations.Nullable;
import org.chromium.chrome.R;
import org.chromium.chrome.browser.enterprise.util.DataProtectionBridge;
import org.chromium.chrome.browser.tab.Tab;
import org.chromium.content_public.browser.ActionModeCallback;
import org.chromium.content_public.browser.ActionModeCallbackHelper;
import org.chromium.content_public.browser.SelectionMenuItem;
import org.chromium.content_public.browser.SelectionPopupController;
import org.chromium.content_public.browser.WebContents;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import silverpoetry.rainium.browser.WebSelection;
import silverpoetry.rainium.browser.WebSelection.Action;
import silverpoetry.rainium.chromium.SourceViewport;

/** Chromium owns handles, edit capabilities and clipboard policy. Only Rainium draws the bar. */
final class PageSelection extends ActionModeCallback {
    private final Tab tab;
    private final WebContents page;
    private final SourceViewport viewport;
    private final SelectionPopupController controller;
    private final ActionModeCallbackHelper helper;
    private @Nullable Mode active;
    private boolean released;

    PageSelection(Tab tab, WebContents page, SourceViewport viewport) {
        this.tab = tab;
        this.page = page;
        this.viewport = viewport;
        controller = SelectionPopupController.fromWebContents(page);
        helper = controller.getActionModeCallbackHelper();
        controller.setTextClassifier(TextClassifier.NO_OP);
        controller.setSelectionActionMenuDelegate(null);
        controller.setActionModeCallback(this);
    }

    boolean matches(@Nullable Tab other, @Nullable WebContents document) {
        return !released && tab == other && page == document;
    }

    void release() {
        released = true;
        if (active != null) active.finish();
        if (!page.isDestroyed()) controller.setActionModeCallback(ActionModeCallbackHelper.EMPTY_CALLBACK);
    }

    private boolean live() {
        return !released && !page.isDestroyed() && tab.getWebContents() == page;
    }

    @Nullable ActionMode start(PageTouchPane pane) {
        if (!live()) return null;
        if (active != null) active.finish();
        Mode mode = new Mode(pane);
        active = mode;
        onCreateActionMode(mode, mode.menu);
        mode.invalidate();
        return active;
    }

    @Override public boolean onCreateActionMode(ActionMode mode, Menu menu) {
        if (!live() || mode != active) return false;
        int allowed = ActionModeCallbackHelper.MENU_ITEM_SHARE;
        if (DataProtectionBridge.isSearchWithAllowed(page)) {
            allowed |= ActionModeCallbackHelper.MENU_ITEM_WEB_SEARCH;
        }
        // Do not enumerate process-text activities or invoke the system translation classifier.
        helper.setAllowedMenuItems(allowed);
        helper.onCreateActionMode(mode, menu);
        return true;
    }

    @Override public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
        return live() && mode == active && helper.onPrepareActionMode(mode, menu);
    }
    @Override public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
        return live() && mode == active && helper.onActionItemClicked(mode, item);
    }
    @Override public boolean onDropdownItemClicked(SelectionMenuItem item, boolean close) {
        return live() && helper.onDropdownItemClicked(item, close);
    }
    @Override public void onGetContentRect(ActionMode mode, View view, Rect out) {
        if (live()) helper.onGetContentRect(mode, view, out);
    }
    @Override public void onDestroyActionMode(ActionMode mode) {
        if (!page.isDestroyed()) helper.onDestroyActionMode();
    }

    private final class Mode extends ActionMode {
        private final PageTouchPane pane;
        private final Menu menu;
        private final Map<Action, MenuItem> items = new LinkedHashMap<>();
        private @Nullable WebSelection shown;
        private final Runnable resume = this::invalidateContentRect;
        private boolean hidden;
        private boolean linkAvailable;
        private long generation;

        Mode(PageTouchPane pane) {
            this.pane = pane;
            // Menu as a capability list only. No PopupMenu is shown.
            menu = new PopupMenu(pane.getContext(), pane).getMenu();
        }

        private void allow(Action action, int id) {
            MenuItem item = menu.findItem(id);
            if (item != null && item.isVisible() && item.isEnabled()
                    && item.getGroupId() == R.id.select_action_menu_default_items) {
                items.put(action, item);
            }
        }

        @Override public void invalidate() {
            if (active != this || !live()) return;
            menu.clear();
            onPrepareActionMode(this, menu);
            items.clear();
            allow(Action.CUT, R.id.select_action_menu_cut);
            allow(Action.COPY, R.id.select_action_menu_copy);
            allow(Action.PASTE, android.R.id.paste);
            allow(Action.ALL, R.id.select_action_menu_select_all);
            allow(Action.SEARCH, R.id.select_action_menu_web_search);
            allow(Action.SHARE, R.id.select_action_menu_share);
            allow(Action.PASTE_PLAIN, android.R.id.pasteAsPlainText);
            linkAvailable = controller.handleSelectionLink(false);
            if (items.isEmpty() && !linkAvailable) { finish(); return; }
            invalidateContentRect();
        }

        private boolean perform(long token, Action action, Consumer<String> search) {
            if (active != this || token != generation || !live() || hidden) return false;
            if (action == Action.LINK_OPTIONS) {
                // A user action, never a side effect of moving a handle.
                return controller.handleSelectionLink(true);
            }
            MenuItem item = items.get(action);
            if (item == null || !item.isEnabled()) return false;
            if (action == Action.SEARCH) {
                if (!DataProtectionBridge.isSearchWithAllowed(page)) return false;
                String value = ActionModeCallbackHelper.sanitizeQuery(helper.getSelectedText(),
                        ActionModeCallbackHelper.MAX_SEARCH_QUERY_LENGTH);
                finish();
                if (value != null && !value.isBlank()) search.accept(value);
                return true;
            }
            return onActionItemClicked(this, item);
        }

        @Override public void invalidateContentRect() {
            if (active != this || !live() || hidden) return;
            Rect rect = new Rect();
            View content = tab.getContentView();
            if (content == null) { finish(); return; }
            onGetContentRect(this, content, rect);
            int[] a = new int[2];
            int[] b = new int[2];
            content.getLocationInWindow(a);
            pane.getLocationInWindow(b);
            // Android action bounds use the full surface. Compose places these
            // controls inside the safe document area, just like touch dispatch.
            rect.offset(a[0] - b[0], a[1] - b[1] - pane.contentTop());
            long token = ++generation;
            var actions = new java.util.LinkedHashSet<Action>();
            if (items.containsKey(Action.COPY)) actions.add(Action.COPY);
            if (linkAvailable) actions.add(Action.LINK_OPTIONS);
            actions.addAll(items.keySet());
            shown = new WebSelection(rect.centerX(), rect.top, rect.bottom, actions,
                    (action, search) -> perform(token, action, search),
                    () -> { if (token == generation) finish(); });
            if (!viewport.selection(tab.getId(), shown)) finish();
        }

        private void withdraw() {
            ++generation;
            if (shown != null) viewport.hideSelection(shown);
            shown = null;
        }
        private final Runnable restore = () -> { hidden = false; resume.run(); };
        @Override public void hide(long duration) {
            if (active != this) return;
            hidden = true;
            pane.removeCallbacks(restore);
            withdraw();
            pane.postDelayed(restore, Math.max(0, duration));
        }
        @Override public void finish() {
            if (active != this) return;
            active = null;
            pane.removeCallbacks(restore);
            withdraw();
            onDestroyActionMode(this);
        }

        @Override public int getType() { return TYPE_FLOATING; }
        @Override public Menu getMenu() { return menu; }
        @Override public MenuInflater getMenuInflater() { return new MenuInflater(pane.getContext()); }
        @Override public void setTitle(@Nullable CharSequence title) {}
        @Override public void setTitle(int title) {}
        @Override public void setSubtitle(@Nullable CharSequence subtitle) {}
        @Override public void setSubtitle(int subtitle) {}
        @Override public void setCustomView(@Nullable View view) {}
        @Override public @Nullable CharSequence getTitle() { return null; }
        @Override public @Nullable CharSequence getSubtitle() { return null; }
        @Override public @Nullable View getCustomView() { return null; }
    }
}
