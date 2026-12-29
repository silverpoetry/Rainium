package silverpoetry.rainium.source;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.chromium.chrome.R;
import org.chromium.chrome.browser.contextmenu.ChromeContextMenuPopulator;
import org.chromium.chrome.browser.contextmenu.ChromeContextMenuPopulatorFactory;
import org.chromium.chrome.browser.flags.ActivityType;
import org.chromium.chrome.browser.tab.TabContextMenuItemDelegate;
import org.chromium.chrome.browser.ui.messages.snackbar.SnackbarManagerProvider;
import org.chromium.components.embedder_support.contextmenu.ChipDelegate;
import org.chromium.components.embedder_support.contextmenu.ContextMenuNativeDelegate;
import org.chromium.components.embedder_support.contextmenu.ContextMenuParams;
import org.chromium.components.embedder_support.contextmenu.ContextMenuPopulator;
import org.chromium.ui.listmenu.ListMenuItemProperties;
import org.chromium.ui.modelutil.MVCListAdapter.ModelList;
import org.chromium.chrome.browser.tab.TabStateBrowserControlsVisibilityDelegate;

import org.chromium.build.annotations.Nullable;
import org.chromium.chrome.browser.pdf.PdfInfo;
import org.chromium.chrome.browser.tab.Tab;
import org.chromium.chrome.browser.tab.TabDelegateFactory;
import org.chromium.chrome.browser.tab.TabLaunchType;
import org.chromium.chrome.browser.tab.TabWebContentsDelegateAndroid;
import org.chromium.chrome.browser.tabmodel.TabModelType;
import org.chromium.chrome.browser.ui.native_page.NativePage;
import org.chromium.chrome.browser.util.PictureInPictureWindowOptions;
import org.chromium.chrome.browser.util.WindowFeatures;
import org.chromium.components.browser_ui.util.BrowserControlsVisibilityDelegate;
import org.chromium.components.embedder_support.contextmenu.ContextMenuPopulatorFactory;
import org.chromium.components.external_intents.ExternalNavigationHandler;
import org.chromium.content_public.browser.RenderFrameHost;
import org.chromium.content_public.browser.WebContents;
import org.chromium.ui.mojom.WindowOpenDisposition;
import org.chromium.url.GURL;

/** Tab hooks for the content-only window. No upstream activity or native new-tab page. */
final class PageDelegates implements TabDelegateFactory {
    private final RainiumActivity mOwner;
    PageDelegates(RainiumActivity owner) { mOwner = owner; }

    @Override public TabWebContentsDelegateAndroid createWebContentsDelegate(Tab tab) {
        return new TabWebContentsDelegateAndroid() {
            @Override public int getTopControlsHeight() { return mOwner.topHeight(); }
            @Override public int getTopControlsMinHeight() { return mOwner.topHeight(); }
            @Override public int getBottomControlsHeight() { return mOwner.dockHeight(); }
            @Override public int getBottomControlsMinHeight() { return mOwner.dockHeight(); }
            @Override public boolean controlsResizeView() { return mOwner.topHeight() != 0 || mOwner.dockHeight() != 0; }

            @Override public void destroy() { mOwner.fullscreen(tab, false); }
            @Override protected boolean shouldResumeRequestsForCreatedWindow() { return true; }
            @Override protected boolean addNewContents(@Nullable WebContents source,
                    WebContents page, GURL url, int disposition, WindowFeatures features,
                    boolean gesture, @Nullable PictureInPictureWindowOptions options) {
                if (!gesture || options != null || source == null || tab.isClosing() || tab.isDestroyed()
                        || tab != mOwner.tabs().getCurrentTab() || source != tab.getWebContents()) {
                    return false;
                }
                int launch = switch (disposition) {
                    case WindowOpenDisposition.NEW_BACKGROUND_TAB -> TabLaunchType.FROM_LONGPRESS_BACKGROUND;
                    case WindowOpenDisposition.NEW_FOREGROUND_TAB,
                            WindowOpenDisposition.NEW_WINDOW,
                            WindowOpenDisposition.NEW_POPUP -> TabLaunchType.FROM_LINK;
                    default -> -1;
                };
                if (launch == -1) return false;
                // This window owns the child immediately. An unresolved decision leaves
                // Chromium loading the page outside the tab model. Adopt the supplied
                // WebContents once to preserve its opener, redirects and POST body.
                return mOwner.creator(tab.isOffTheRecord()).createTabWithWebContents(
                        tab, false, page, launch, CompletableFuture.completedFuture(true)) != null;
            }
            @Override public void showRepostFormWarningDialog() {
                WebContents page = tab.getWebContents();
                if (page == null || page.isDestroyed()) return;
                var host = mOwner.rainiumHost();
                var dialogs = host == null ? null : host.pageDialogs();
                if (dialogs == null || !dialogs.repost(tab)) {
                    page.getNavigationController().cancelPendingReload();
                }
            }
            @Override public void closeContents() { mOwner.closePage(tab); }
            @Override public boolean canEnterFullscreenModeForTab(RenderFrameHost frame) {
                return tab == mOwner.tabs().getCurrentTab();
            }
            @Override public void enterFullscreenModeForTab(
                    RenderFrameHost frame, boolean nav, boolean status, long display) {
                mOwner.fullscreen(tab, true);
            }
            @Override public void exitFullscreenModeForTab() { mOwner.fullscreen(tab, false); }
            @Override public boolean isFullscreenForTabOrPending() {
                return tab == mOwner.tabs().getCurrentTab() && mOwner.fullscreen();
            }
            @Override protected void setOverlayMode(boolean overlay) {
                // The content compositor owns its own surface. No separate video overlay.
            }
        };
    }

    @Override public ExternalNavigationHandler createExternalNavigationHandler(Tab tab) {
        return new PageNavigation(mOwner, tab);
    }
    @Override public ContextMenuPopulatorFactory createContextMenuPopulatorFactory(Tab tab) {
        var itemDelegate = new TabContextMenuItemDelegate(mOwner, ActivityType.TABBED,
                tab, mOwner.tabs(), () -> null, () -> {}, () -> SnackbarManagerProvider.from(mOwner.window()),
                () -> null, null);
        return new ChromeContextMenuPopulatorFactory(itemDelegate, () -> null,
                ChromeContextMenuPopulator.ContextMenuMode.NORMAL, List.of()) {
            @Override public ContextMenuPopulator createContextMenuPopulator(
                    Context context, ContextMenuParams params, ContextMenuNativeDelegate delegate) {
                return new PageMenu(super.createContextMenuPopulator(context, params, delegate));
            }
        };
    }

    /** Retain the native allow-list and callbacks, minus commands requiring a second window UI. */
    private static final class PageMenu implements ContextMenuPopulator {
        private final ContextMenuPopulator mOriginal;
        PageMenu(ContextMenuPopulator original) {
            mOriginal = original;
        }

        private boolean supported(int id) {
            return id == R.id.contextmenu_open_in_new_tab
                    || id == R.id.contextmenu_open_in_incognito_tab
                    || id == R.id.contextmenu_open_image || id == R.id.contextmenu_open_image_in_new_tab
                    || id == R.id.contextmenu_copy_link_address || id == R.id.contextmenu_copy_link_text
                    || id == R.id.contextmenu_copy_image || id == R.id.contextmenu_save_image
                    || id == R.id.contextmenu_save_video || id == R.id.contextmenu_save_link_as;
        }

        @Override public List<ModelList> buildContextMenu() {
            List<ModelList> rows = new ArrayList<>();
            for (var section : mOriginal.buildContextMenu()) {
                var kept = new ModelList();
                for (var item : section) {
                    if (item.type == org.chromium.ui.listmenu.ListItemType.MENU_ITEM
                            && supported(item.model.get(ListMenuItemProperties.MENU_ITEM_ID))) {
                        kept.add(item);
                    }
                }
                if (!kept.isEmpty()) rows.add(kept);
            }
            return rows;
        }

        @Override public boolean onItemSelected(int id) {
            return supported(id) && mOriginal.onItemSelected(id);
        }
        @Override public void onMenuClosed() { mOriginal.onMenuClosed(); }
        @Override public boolean isIncognito() { return mOriginal.isIncognito(); }
        @Override public String getPageTitle() { return mOriginal.getPageTitle(); }
        @Override public @Nullable ChipDelegate getChipDelegate() { return null; }
    }
    @Override public BrowserControlsVisibilityDelegate createBrowserControlsVisibilityDelegate(Tab tab) {
        return new TabStateBrowserControlsVisibilityDelegate(tab);
    }
    @Override public @Nullable NativePage createNativePage(
            String url, @Nullable NativePage candidate, Tab tab, @Nullable PdfInfo info) {
        return null;
    }
    @Override public int getTabModelType() { return TabModelType.STANDARD; }
    @Override public boolean isCustomTab() { return false; }
    @Override public boolean isTabInPwa() { return false; }
    @Override public boolean isTabInBrowser() { return true; }
    @Override public boolean isTabInPopup() { return false; }
}
