package silverpoetry.rainium.source;

import org.chromium.chrome.browser.download.DownloadDialogBridge;
import org.chromium.chrome.browser.download.DownloadPromptStatus;
import org.chromium.components.download.DownloadCollectionBridge;
import silverpoetry.rainium.platform.DownloadFolders;
import silverpoetry.rainium.platform.DownloadPromptHost;
import android.widget.FrameLayout;
import silverpoetry.rainium.window.PlayerTransitionHost;
import silverpoetry.rainium.window.WindowPicture;
import androidx.activity.ComponentActivity;
import androidx.activity.ComponentDialog;
import org.chromium.components.permissions.PermissionDialogMediator;
import org.chromium.ui.modelutil.PropertyModel;
import org.chromium.ui.modaldialog.DialogDismissalCause;
import org.chromium.ui.modaldialog.ModalDialogProperties;

import org.chromium.base.Callback;
import org.chromium.build.annotations.Nullable;
import org.chromium.chrome.browser.tab.Tab;
import org.chromium.chrome.browser.tabmodel.TabModelSelector;
import org.chromium.content_public.browser.Visibility;
import org.chromium.content_public.browser.WebContents;
import org.chromium.content_public.browser.WebContentsObserver;
import org.chromium.content_public.browser.SelectionPopupController;
import org.chromium.ui.base.ActivityWindowAndroid;

import silverpoetry.rainium.SourceLaunch;
import silverpoetry.rainium.SourceWindow;
import silverpoetry.rainium.chromium.SourceLaunchTabs;
import org.chromium.chrome.browser.init.EmptyBrowserParts;
import org.chromium.chrome.browser.init.AsyncInitTaskRunner;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import org.chromium.chrome.browser.init.ActivityLifecycleDispatcherImpl;
import org.chromium.chrome.browser.lifecycle.ActivityLifecycleDispatcherProvider;
import org.chromium.chrome.browser.lifecycle.ActivityLifecycleDispatcher;
import org.chromium.components.javascript_dialogs.JavascriptModalDialog;
import android.view.View;
import android.view.ViewGroup;
import org.chromium.base.supplier.OneshotSupplierImpl;
import org.chromium.chrome.browser.app.download.DownloadMessageUiDelegate;
import org.chromium.chrome.browser.download.DownloadManagerService;
import org.chromium.chrome.browser.download.items.OfflineContentAggregatorNotificationBridgeUiFactory;
import org.chromium.chrome.browser.app.tabmodel.AsyncTabParamsManagerSingleton;
import org.chromium.chrome.browser.app.tabmodel.HeadlessBrowserControlsStateProvider;
import org.chromium.chrome.browser.app.tabwindow.TabWindowManagerSingleton;
import org.chromium.chrome.browser.IntentHandler;
import org.chromium.chrome.browser.flags.ActivityType;
import org.chromium.chrome.browser.init.ChromeBrowserInitializer;
import org.chromium.chrome.browser.printing.TabPrinter;
import org.chromium.chrome.browser.profiles.Profile;
import org.chromium.chrome.browser.profiles.ProfileManager;
import org.chromium.chrome.browser.profiles.ProfileProvider;
import org.chromium.chrome.browser.tab.TabLaunchType;
import org.chromium.chrome.browser.tab_ui.TabContentManager;
import org.chromium.chrome.browser.tabmodel.ChromeTabCreator;
import org.chromium.chrome.browser.tabmodel.NextTabPolicy;
import org.chromium.chrome.browser.tabmodel.SupportedProfileType;
import org.chromium.chrome.browser.tabmodel.TabModelSelectorImpl;
import org.chromium.chrome.browser.tabmodel.TabModelType;
import org.chromium.chrome.browser.ui.browser_window.BrowserWindowType;
import org.chromium.chrome.browser.ui.browser_window.ChromeAndroidTask;
import org.chromium.chrome.browser.ui.browser_window.ChromeAndroidTaskTrackerFactory;
import org.chromium.components.browser_ui.modaldialog.AppModalPresenter;
import org.chromium.components.thinwebview.ThinWebView;
import org.chromium.components.thinwebview.ThinWebViewAttachParams;
import org.chromium.components.thinwebview.ThinWebViewConstraints;
import org.chromium.components.thinwebview.ThinWebViewFactory;
import org.chromium.content_public.browser.LoadUrlParams;
import org.chromium.printing.PrintManagerDelegateImpl;
import org.chromium.printing.PrintingControllerImpl;
import org.chromium.ui.base.IntentRequestTracker;
import org.chromium.ui.modaldialog.ModalDialogManager;
import org.chromium.ui.modaldialog.ModalDialogManagerHolder;
import org.chromium.url.GURL;

/** Rainium owns the window. Chromium supplies the profile, tabs and a content-only compositor. */
public final class RainiumActivity extends ComponentActivity implements WindowPort,
        org.chromium.components.webapps.AddToHomescreenCoordinator.Presenter,
        org.chromium.components.permissions.PermissionUtil.SiteDenialListener,
        org.chromium.chrome.browser.ui.extensions.ExtensionInstallDialogBridge.Presenter,
        JavascriptModalDialog.Presenter, ActivityLifecycleDispatcherProvider, ModalDialogManagerHolder,
        DownloadDialogBridge.TargetHost, DownloadPromptHost, silverpoetry.rainium.platform.ExtensionFileHost,
        PlayerTransitionHost, org.chromium.ui.base.WindowAndroid.PageInputs {

    @Override public void onSiteDenied(WebContents page, int type) {
        if (mResumed && !isFinishing() && !isDestroyed() && mHost != null) {
            mHost.siteDenied(page, type);
        }
    }

    @Override public boolean installLocalPackage(String id, String path, java.util.function.Consumer<String> done) {
        return mResumed && !isFinishing() && !isDestroyed() && mHost != null
                && mHost.installLocalPackage(id, path, done);
    }

    @Override public boolean confirmWebInstall(org.chromium.content_public.browser.WebContents page,
            String title, String origin, android.graphics.Bitmap icon, boolean shortcut, boolean editable,
            java.util.function.Consumer<String> accept, Runnable cancel) {
        return mResumed && !isFinishing() && !isDestroyed() && mHost != null
                && mHost.presentWebInstall(page, title, origin, icon, shortcut, editable, accept, cancel);
    }

    @Override public boolean webInstallMessage(String text) {
        if (mResumed && mHost != null && !isFinishing() && !isDestroyed()) {
            mHost.shell().showInstallMessage(text);
        }
        return true;
    }

    /** Preserve Chromium's modal queue, lifecycle, click handling and OS permission sequence. */
    private final class WindowDialogs extends AppModalPresenter {
        private @Nullable ComponentDialog mPermission;
        private @Nullable PropertyModel mRequest;

        WindowDialogs() { super(RainiumActivity.this); }

        @Override protected void addDialogView(PropertyModel model, @Nullable Callback<ComponentDialog> created,
                @Nullable Callback<View> shown) {
            var controller = model.get(ModalDialogProperties.CONTROLLER);
            if (mHost == null || !(controller instanceof PermissionDialogMediator mediator)
                    || mediator.websiteRequest() == null) {
                super.addDialogView(model, created, shown);
                return;
            }
            var request = mediator.websiteRequest();
            mRequest = model;
            int[] types = request.getContentSettingsTypes();
            var feature = types.length == 1 ? SourceSettings.permission(types[0]) : null;
            var ranges = request.getBoldedRanges();
            int originEnd = ranges.size() == 1 && ranges.get(0).first == 0 ? ranges.get(0).second : 0;
            var dialog = mHost.shell().websitePermission(request.getMessageText(), originEnd, feature,
                    request.getNegativeButtonText(), request.getPositiveEphemeralButtonText(),
                    request.getPositiveButtonText(), mediator.websiteLocationChoice(),
                    model.get(ModalDialogProperties.BUTTON_TAP_PROTECTION_PERIOD_MS), () -> {
                        Runnable filtered = model.get(ModalDialogProperties.TOUCH_FILTERED_CALLBACK);
                        if (mRequest == model && filtered != null) filtered.run();
                    }, (choice, precise) -> {
                        if (mRequest != model || !mResumed || isFinishing() || isDestroyed()
                                || mediator.websiteRequest() != request) return;
                        if (choice != 0) mediator.chooseWebsiteLocation(precise);
                        if (choice == 1 && request.canShowEphemeralOption()) {
                            mediator.onClick(model, ModalDialogProperties.ButtonType.POSITIVE_EPHEMERAL);
                        } else if (choice == 2) {
                            mediator.onClick(model, ModalDialogProperties.ButtonType.POSITIVE);
                        } else {
                            mediator.onClick(model, ModalDialogProperties.ButtonType.NEGATIVE);
                        }
                    });
            mPermission = dialog;
            dialog.setCanceledOnTouchOutside(model.get(ModalDialogProperties.CANCEL_ON_TOUCH_OUTSIDE));
            dialog.setOnCancelListener(ignored -> {
                if (mRequest == model) dismissCurrentDialog(DialogDismissalCause.NAVIGATE_BACK_OR_TOUCH_OUTSIDE);
            });
            if (created != null) created.onResult(dialog);
            if (mRequest != model) return;
            dialog.show();
            if (shown != null) shown.onResult(dialog.getWindow().getDecorView());
        }

        @Override protected void removeDialogView(@Nullable PropertyModel model) {
            if (mPermission == null) {
                super.removeDialogView(model);
                return;
            }
            var dialog = mPermission;
            mRequest = null;
            mPermission = null;
            dialog.dismiss();
        }
    }

    @Override public Runnable requestDownloadTarget(String kind, String filename, long bytes,
            java.util.List<String> locations, int selected, boolean incognito,
            java.util.function.BiConsumer<Integer, String> answer) {
        if (mHost == null || isFinishing() || isDestroyed()) {
            answer.accept(-1, "");
            return () -> {};
        }
        return mHost.shell().requestDownloadTarget(kind, filename, bytes, locations, selected,
                incognito, answer);
    }

    @Override public @Nullable Boolean askBeforeSaving(boolean external) {
        if (mHost == null) return null;
        Profile profile = ProfileManager.getLastUsedRegularProfile();
        if (DownloadDialogBridge.isLocationDialogManaged(profile)) return null;
        int status = DownloadDialogBridge.getPromptForDownloadAndroid(profile);
        // Existing users who never chose a preference must not start sending
        // links to another app silently when direct local saving becomes default.
        return external ? status != DownloadPromptStatus.DONT_SHOW
                        : status == DownloadPromptStatus.SHOW_PREFERENCE;
    }

    @Override public void setAskBeforeSaving(boolean enabled) {
        setDownloadPrompt(enabled ? DownloadPromptStatus.SHOW_PREFERENCE : DownloadPromptStatus.DONT_SHOW);
    }

    @Override public void resetDownloadPrompt() {
        setDownloadPrompt(DownloadPromptStatus.SHOW_INITIAL);
    }

    private void setDownloadPrompt(@DownloadPromptStatus int status) {
        if (askBeforeSaving(false) == null) return;
        DownloadDialogBridge.setPromptForDownloadAndroid(ProfileManager.getLastUsedRegularProfile(), status);
    }

    private final WindowPicture mPicture = new WindowPicture(this);
    @Override public WindowPicture getWindowPicture() { return mPicture; }

    @androidx.annotation.RequiresApi(35)
    @Override public void onPictureInPictureUiStateChanged(android.app.PictureInPictureUiState state) {
        super.onPictureInPictureUiStateChanged(state);
        mPicture.setEntering(state.isTransitioningToPip());
    }

    private final ActivityLifecycleDispatcherImpl mLifecycle = new ActivityLifecycleDispatcherImpl(this);
    @Override public ActivityLifecycleDispatcher getLifecycleDispatcher() { return mLifecycle; }

    private final SourceLaunch mLaunch = new SourceLaunch();
    private PageTouchPane mPane;
    private IntentRequestTracker mRequests;
    private ModalDialogManager mDialogs;
    private ActivityWindowAndroid mWindow;
    private TabModelSelectorImpl mSelector;
    private TabContentManager mContent;
    private ChromeTabCreator mRegular;
    private ChromeTabCreator mPrivate;
    private ChromiumHost mHost;
    private SourceWindow mHome;
    private SourceLaunchTabs mLaunchTabs;
    private boolean mLaidOut;
    private boolean mReceivedFocus;
    private final Runnable mNativeStart = this::startBrowser;
    private boolean mLibraryReady;
    private boolean mStartupRequested;
    private boolean mStarted;
    private boolean mResumed;
    private boolean mTop;
    private final java.util.ArrayDeque<Intent> mIncoming = new java.util.ArrayDeque<>();
    private @Nullable ThinWebView mView;
    private int mViewportTop;
    private int mViewportBottom;
    private int mDockHeight;
    private int mContentWidth;
    private int mContentHeight;
    private @Nullable WebContents mAttached;
    // The activity can stop while this exact document still supplies a
    // playing external output. Visibility.HIDDEN also tears down some MSE
    // players. End the exception on stop/navigation, without a polling loop.
    private final WebContentsObserver mPlayingDocument = new WebContentsObserver(null) {
        private void finishPlayback() {
            WebContents page = getWebContents();
            observe(null);
            if (!mStarted && page != null && page == mAttached && !page.isDestroyed()
                    && !isInPictureInPictureMode()) {
                page.updateWebContentsVisibility(Visibility.HIDDEN);
            }
        }

        @Override public void mediaStoppedPlaying(int id) { finishPlayback(); }
        @Override public void primaryPageChanged(org.chromium.content_public.browser.Page page) {
            finishPlayback();
        }
        @Override public void webContentsDestroyed() { observe(null); }
    };
    private @Nullable WebContents mFullscreen;
    private @Nullable Callback<Boolean> mListener;

    @Override protected void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        // The launcher already draws the real home. An extra splash exit
        // overlay would consume the first tap while native startup is active.
        if (!Intent.ACTION_MAIN.equals(getIntent().getAction())) mLaunch.prepare(this, null);
        mLifecycle.dispatchPreInflationStartup();
        mPane = new PageTouchPane(this, event -> mResumed && mHost != null
                && mAttached != null && mHost.extensionShortcut(mAttached, event));
        mPane.addOnLayoutChangeListener((v, l, t, r, b, pl, pt, pr, pb) -> sizeContent());
        var initializer = ChromeBrowserInitializer.getInstance();
        if (Intent.ACTION_MAIN.equals(getIntent().getAction())) {
            // The very first layout is the existing editable home, with its own
            // stores. No handler or blocking library load in front of this frame.
            mLaunchTabs = new SourceLaunchTabs(SourceWindow.Companion.shouldStartPrivate(this));
            mLaunch.afterLayout(() -> {
                mLaidOut = true;
                // Give focus and the first input frame priority. A visible
                // but unfocused split window must still finish initialization.
                if (mReceivedFocus) startBrowser();
                else getWindow().getDecorView().postDelayed(mNativeStart, 350);
            });
            if (initializer.isFullBrowserInitialized()) {
                mLibraryReady = true;
            } else {
                // Use the same loader and process barrier as AsyncInitializationActivity.
                // Do not wait for LibraryLoader on the UI thread after the first draw.
                initializer.handlePreNativeStartupAndLoadLibraries(new EmptyBrowserParts());
                new AsyncInitTaskRunner() {
                    @Override protected void onSuccess() {
                        mLibraryReady = true;
                        if (mReceivedFocus) startBrowser();
                        else if (mLaidOut) getWindow().getDecorView().postOnAnimation(mNativeStart);
                    }
                    @Override protected void onFailure(Exception failure) {
                        if (!isDestroyed()) finish();
                    }
                }.startBackgroundTasks(true, false);
            }
            mHome = new SourceWindow(this, mLaunchTabs, mPane, mLaunch,
                    silverpoetry.rainium.resources.Icons.notices,
                        org.chromium.base.version_info.VersionInfo.getProductVersion());
        } else {
            // External links go straight to their destination without showing home.
            if (!initializer.isFullBrowserInitialized()) initializer.handleSynchronousStartupWithGpuWarmUp();
            attachBrowser(saved == null ? getIntent() : null);
        }
    }

    private void startBrowser() {
        if (!mLaidOut || !mLibraryReady || mStartupRequested || isFinishing() || isDestroyed()) return;
        mStartupRequested = true;
        getWindow().getDecorView().removeCallbacks(mNativeStart);
        var initializer = ChromeBrowserInitializer.getInstance();
        if (initializer.isFullBrowserInitialized()) {
            attachBrowser(null);
            return;
        }
        var parts = new EmptyBrowserParts() {
            @Override public boolean shouldStartGpuProcess() { return true; }
            @Override public void onStartupFailure(@Nullable Exception failure) {
                if (!isDestroyed()) finish();
            }
        };
        initializer.handlePostNativeStartup(true, parts);
        initializer.runNowOrAfterFullBrowserStarted(() -> attachBrowser(null));
    }

    private void attachBrowser(@Nullable Intent intent) {
        if (isFinishing() || isDestroyed() || mHost != null) return;
        mLifecycle.dispatchOnInflationComplete();
        mLifecycle.dispatchPostInflationStartup();
        mLifecycle.onCreateWithNative();
        mRequests = IntentRequestTracker.createFromActivity(this);
        mDialogs = new ModalDialogManager(
                new WindowDialogs(), ModalDialogManager.ModalDialogType.APP);
        // The text handles live on a transparent ContentView. Read the actual web
        // surface, including when Android has to supply the magnifier itself.
        SelectionPopupController.setAllowSurfaceControlMagnifier();
        mWindow = new ActivityWindowAndroid(this, true, mRequests, null, true) {
            @Override public @Nullable View getReadbackView() {
                return mHost == null || mAttached == null ? null : mHost.surface();
            }
            @Override public ModalDialogManager getModalDialogManager() { return mDialogs; }
        };
        Profile original = ProfileManager.getLastUsedRegularProfile();
        SourceSettings.initializePermissions(this, original);
        refreshLauncherShortcuts(original);
        // Keep Chromium's automatic translate message and language prompt out of this window.
        // This preference is independent of explicitly installed translation extensions.
        var prefs = org.chromium.components.user_prefs.UserPrefs.get(original);
        String offer = org.chromium.chrome.browser.preferences.Pref.OFFER_TRANSLATE_ENABLED;
        if (!prefs.isManagedPreference(offer) && prefs.getBoolean(offer)) prefs.setBoolean(offer, false);
        var profiles = new OneshotSupplierImpl<ProfileProvider>();
        profiles.set(new ProfileProvider() {
            @Override public Profile getOriginalProfile() { return original; }
            @Override public @Nullable Profile getOffTheRecordProfile(boolean create) {
                return original.getPrimaryOtrProfile(create);
            }
        });
        var delegates = new PageDelegates(this);
        var async = AsyncTabParamsManagerSingleton.getInstance();
        mRegular = new ChromeTabCreator(this, mWindow, () -> delegates, profiles, false,
                async, () -> mSelector, () -> null);
        mPrivate = new ChromeTabCreator(this, mWindow, () -> delegates, profiles, true,
                async, () -> mSelector, () -> null);
        mSelector = new TabModelSelectorImpl(this, mDialogs, profiles, this::creator,
                () -> NextTabPolicy.LOCATIONAL, async, true, ActivityType.TABBED,
                null, TabModelType.STANDARD, false, SupportedProfileType.MIXED);
        mContent = new TabContentManager(this, new HeadlessBrowserControlsStateProvider(),
                false, mSelector::getTabById, TabWindowManagerSingleton.getInstance());
        mContent.initWithNative();
        mSelector.onNativeLibraryReady(mContent);
        mSelector.markTabStateInitialized();
        var task = ChromeAndroidTaskTrackerFactory.getInstance().obtainTask(
                BrowserWindowType.NORMAL, new ChromeAndroidTask.ActivityScopedObjects(
                        mWindow, mSelector, BrowserWindowType.NORMAL, SupportedProfileType.MIXED, null),
                null);
        SourceExtensions.registerWindow(task, original, mWindow);
        var app = getApplicationContext();
        DownloadCollectionBridge.downloadFolder = () -> DownloadFolders.current(app).getRelative();
        OfflineContentAggregatorNotificationBridgeUiFactory.instance();
        DownloadManagerService.getDownloadManagerService().onActivityLaunched(new DownloadMessageUiDelegate());
        mHost = new ChromiumHost(this, task, mHome);
        if (mLaunchTabs != null) mLaunchTabs.bind(mHost);
        Tab initial = intent == null ? null : receive(intent);
        // A supplied intent already owns its target. Never navigate that tab twice.
        if (initial == null) {
            boolean startPrivate = mLaunchTabs != null && mLaunchTabs.getInitialPrivate();
            if (startPrivate && !org.chromium.chrome.browser.incognito.IncognitoUtils
                    .isIncognitoModeEnabled(original)) {
                SourceWindow.Companion.clearPrivateStart(this);
                startPrivate = false;
            }
            if (startPrivate) {
                createTab(true, homeUrl());
            } else {
                String start = mHost.shell().regularStartPage();
                createTab(false, start.isEmpty() ? homeUrl() : start);
            }
        } else if (Intent.ACTION_VIEW.equals(intent.getAction()) && !isTabShortcut(intent)) {
            mLaunch.expectDocument(initial.getId());
        }
        mLifecycle.dispatchNativeInitializationFinished();
        if (mStarted) mLifecycle.dispatchOnStartWithNative();
        if (mResumed) mLifecycle.dispatchOnResumeWithNative();
        if (mTop) mLifecycle.dispatchOnTopResumedActivityChangedWithNative(true);
        mHost.publishInitialTab();
        if (mLaunchTabs != null) mLaunchTabs.ready();
        while (!mIncoming.isEmpty()) {
            Intent pending = mIncoming.removeFirst();
            if (receive(pending) != null) setIntent(pending);
        }
    }

    ChromeTabCreator creator(boolean incognito) { return incognito ? mPrivate : mRegular; }

    private static boolean isTabShortcut(Intent intent) {
        return Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getComponent() != null
                && "org.chromium.chrome.browser.document.ChromeLauncherActivity"
                        .equals(intent.getComponent().getClassName())
                && IntentHandler.wasIntentSenderChrome(intent)
                && intent.getBooleanExtra(IntentHandler.EXTRA_INVOKED_FROM_SHORTCUT, false);
    }

    private static final String PRIVATE_SHORTCUT = "dynamic-new-incognito-tab-shortcut";
    private static final String REGULAR_SHORTCUT = "dynamic-new-tab-shortcut";
    private static @Nullable Boolean sShortcutPolicy;

    // ChromeTabbedActivity does not own this window. Update the existing ids so that
    // pinned actions survive upgrades. Keep icon drawing and binder calls off the UI thread.
    private void refreshLauncherShortcuts(Profile profile) {
        boolean allowed = org.chromium.chrome.browser.incognito.IncognitoUtils.isIncognitoModeEnabled(profile);
        if (Boolean.valueOf(allowed).equals(sShortcutPolicy)) return;
        sShortcutPolicy = allowed;
        var app = getApplicationContext();
        org.chromium.base.task.PostTask.postTask(org.chromium.base.task.TaskTraits.USER_VISIBLE_MAY_BLOCK, () -> {
            var service = app.getSystemService(android.content.pm.ShortcutManager.class);
            if (service == null) return;
            try {
                var entries = new java.util.ArrayList<android.content.pm.ShortcutInfo>();
                int size = Math.max(48, Math.min(256, service.getIconMaxWidth()));
                entries.add(tabShortcut(app, size, false));
                if (allowed) {
                    entries.add(tabShortcut(app, size, true));
                } else {
                    service.removeDynamicShortcuts(java.util.List.of(PRIVATE_SHORTCUT));
                }
                service.addDynamicShortcuts(entries);
            } catch (IllegalArgumentException | IllegalStateException | SecurityException ignored) {
                // Some launchers do not provide shortcuts while the profile is locked.
            }
        });
    }

    private static android.content.pm.ShortcutInfo tabShortcut(
            android.content.Context app, int size, boolean incognito) {
        // Some launchers cannot resolve the themed Chromium resource outside the app.
        var bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
        var canvas = new android.graphics.Canvas(bitmap);
        var glyph = app.getDrawable(silverpoetry.rainium.window.BrowserIconsKt.tabShortcutGlyph(incognito));
        if (glyph == null) throw new IllegalStateException("Missing tab shortcut glyph");
        glyph = glyph.mutate();
        // Keep the 24-unit menu artwork on a transparent ground. Launcher theme
        // changes independently of the browser. A single blue works on both.
        glyph.setTint(0xff3478ed);
        glyph.setBounds(0, 0, size, size);
        glyph.draw(canvas);
        var intent = new Intent(app, org.chromium.chrome.browser.LauncherShortcutActivity.class);
        intent.setAction(incognito
                ? org.chromium.chrome.browser.LauncherShortcutActivity.ACTION_OPEN_NEW_INCOGNITO_TAB
                : org.chromium.chrome.browser.LauncherShortcutActivity.ACTION_OPEN_NEW_TAB);
        return new android.content.pm.ShortcutInfo.Builder(app, incognito ? PRIVATE_SHORTCUT : REGULAR_SHORTCUT)
                .setActivity(new android.content.ComponentName(app.getPackageName(), "com.google.android.apps.chrome.Main"))
                .setShortLabel(incognito ? "新建无痕标签页" : "新建标签页")
                .setIcon(android.graphics.drawable.Icon.createWithBitmap(bitmap))
                .setRank(incognito ? 1 : 0).setIntent(intent).build();
    }

    private @Nullable Tab receive(Intent intent) {
        if ((intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return null;
        if (isTabShortcut(intent)) {
            boolean incognito = intent.getBooleanExtra(IntentHandler.EXTRA_OPEN_NEW_INCOGNITO_TAB, false);
            if (incognito && !org.chromium.chrome.browser.incognito.IncognitoUtils
                    .isIncognitoModeEnabled(ProfileManager.getLastUsedRegularProfile())) return null;
            Tab tab = creator(incognito).createNewTab(new LoadUrlParams(newTabUrl(incognito, true)),
                    TabLaunchType.FROM_CHROME_UI, null);
            if (tab != null) mSelector.selectModel(incognito);
            return tab;
        }
        if ((getPackageName() + ".SHOW_DOWNLOADS").equals(intent.getAction())) {
            if (IntentHandler.wasIntentSenderChrome(intent)) {
                boolean incognito = intent.getBooleanExtra("private", false);
                mPane.post(() -> {
                    if (mHost != null && !isDestroyed() && !isFinishing()) {
                        mHost.shell().showDownloads(incognito);
                    }
                });
            }
            return null;
        }
        // Old notifications may still name the internal launcher alias. Never accept
        // a tab id from the public VIEW/SEND contract or replay a URL on a missing tab.
        if ((getPackageName() + ".RESUME_TAB").equals(intent.getAction())
                || intent.getAction() == null) {
            if (intent.getComponent() != null
                    && (RainiumActivity.class.getName().equals(intent.getComponent().getClassName())
                            || "org.chromium.chrome.browser.document.ChromeLauncherActivity"
                                    .equals(intent.getComponent().getClassName()))
                    && IntentHandler.wasIntentSenderChrome(intent)) {
                int id = IntentHandler.getBringTabToFrontId(intent);
                if (id != Tab.INVALID_TAB_ID) mHost.resumeFromSystem(id);
            }
            return null;
        }
        boolean search = Intent.ACTION_WEB_SEARCH.equals(intent.getAction());
        boolean selectedText = Intent.ACTION_PROCESS_TEXT.equals(intent.getAction());
        if (search || ((selectedText || Intent.ACTION_SEND.equals(intent.getAction()))
                && "text/plain".equals(intent.getType()))) {
            String text;
            try {
                var value = intent.getCharSequenceExtra(
                        search ? android.app.SearchManager.QUERY : selectedText ? Intent.EXTRA_PROCESS_TEXT : Intent.EXTRA_TEXT);
                if (value == null || value.length() > 8192) return null;
                text = silverpoetry.rainium.SourceWindow.Companion.sharedText(value.toString());
            } catch (android.os.BadParcelableException | ClassCastException e) {
                return null;
            }
            if (text == null) return null;
            Tab tab = mRegular.createNewTab(new LoadUrlParams(homeUrl()), TabLaunchType.FROM_EXTERNAL_APP, null);
            if (tab != null) {
                mSelector.selectModel(false);
                mHost.deliver(tab, text, null);
            }
            return tab;
        }
        if (!Intent.ACTION_VIEW.equals(intent.getAction())) return null;
        String link = intent.getDataString();
        if (link == null) return null;
        GURL url = new GURL(link);
        if (!url.isValid() || url.getHost().isEmpty()
                || !("http".equals(url.getScheme()) || "https".equals(url.getScheme()))) return null;
        SourceSettings.prepareStore(ProfileManager.getLastUsedRegularProfile(), url.getSpec());
        Tab tab = mRegular.createNewTab(new LoadUrlParams(url.getSpec()),
                TabLaunchType.FROM_EXTERNAL_APP, null);
        if (tab != null) {
            mSelector.selectModel(false);
            prepareViewport(tab.getWebContents());
            mHost.deliver(tab, null, url.getSpec());
        }
        return tab;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (mHost == null) mIncoming.addLast(intent);
        else if (receive(intent) != null) setIntent(intent);
    }
    private String newTabUrl(boolean privateMode, boolean start) {
        if (privateMode || !start) return homeUrl();
        String selected = mHost.shell().regularStartPage();
        if (!selected.isEmpty()) return selected;
        String override = org.chromium.chrome.browser.ui.extensions.ExtensionUtilBridge
                .newTabOverride(ProfileManager.getLastUsedRegularProfile());
        return override.isEmpty() ? homeUrl() : override;
    }

    @Override public void newTab(boolean privateMode, boolean start) {
        createTab(privateMode, newTabUrl(privateMode, start));
    }

    private void createTab(boolean privateMode, String url) {
        Tab tab = creator(privateMode).createNewTab(new LoadUrlParams(url),
                TabLaunchType.FROM_CHROME_UI, null);
        if (tab != null) mSelector.selectModel(privateMode);
    }
    @Override public boolean managesSessions() { return true; }
    @Override public String homeUrl() { return "about:blank"; }
    @Override public ModalDialogManager getModalDialogManager() { return mDialogs; }
    @Override public ComponentActivity activity() { return this; }
    @Override public ActivityWindowAndroid window() { return mWindow; }
    @Override public TabModelSelector tabs() { return mSelector; }
    @Override public FrameLayout viewport() { return mPane; }
    int topHeight() { return mViewportTop; }
    int dockHeight() { return mDockHeight; }

    @Override public void insetViewport(int top, int bottom, int dock) {
        mViewportBottom = Math.max(0, bottom);
        int height = Math.min(mViewportBottom, Math.max(0, dock));
        boolean changed = mDockHeight != height || mViewportTop != top;
        mViewportTop = Math.max(0, top);
        mPane.contentTop(mViewportTop);
        mDockHeight = height;
        if (changed) mContentHeight = 0;
        sizeContent();
        if (changed && mAttached != null && !mAttached.isDestroyed()) {
            mAttached.notifyBrowserControlsHeightChanged();
        }
    }

    private int documentHeight() {
        return mPane.getHeight() - mViewportTop - mViewportBottom;
    }

    // A home tab has WebContents but no ThinWebView. Give its renderer the
    // window geometry before the first inline script can measure the page.
    @Override public void prepareViewport(@Nullable WebContents page) {
        if (page == null || page == mAttached || page.isDestroyed()) return;
        int width = mPane.getWidth();
        int height = documentHeight();
        if (width > 0 && height > 0 && (page.getWidth() == 0 || page.getHeight() == 0)) {
            page.setSize(width, height);
        }
    }

    // Only the document viewport has insets. Keep the compositor SurfaceView
    // at its parent size through toolbar, keyboard and safe-area transitions.
    private void sizeContent() {
        int width = mPane.getWidth();
        int height = documentHeight();
        if (mView == null || width <= 0 || height <= 0
                || (mContentWidth == width && mContentHeight == height)) return;
        boolean shrank = height < mContentHeight || mContentHeight == 0;
        mView.resizeWebContents(width, height);
        mContentWidth = width;
        mContentHeight = height;
        // ThinWebView keeps its Android bounds, so its usual focus reveal on
        // View.onSizeChanged does not run. Let Blink scroll the active editor.
        if (shrank && mViewportBottom > 0 && android.os.Build.VERSION.SDK_INT >= 30) {
            WebContents page = mAttached;
            if (page == null || !mPane.hasFocus()) return;
            mPane.postOnAnimation(() -> {
                android.view.WindowInsets insets = mPane.getRootWindowInsets();
                if (page == mAttached && !page.isDestroyed() && mPane.hasFocus()
                        && height == mContentHeight && insets != null
                        && insets.isVisible(android.view.WindowInsets.Type.ime())) {
                    page.scrollFocusedEditableNodeIntoView();
                }
            });
        }
    }
    @Override public SourceLaunch launch() { return mLaunch; }
    public @Nullable ChromiumHost rainiumHost() { return mHost; }

    @Override public void present(@Nullable Tab tab) {
        WebContents page = tab == null ? null : tab.getWebContents();
        View content = tab == null ? null : tab.getContentView();
        if (mFullscreen != null && page != mFullscreen) exitExclusiveAccess();
        if (page == null || page.isDestroyed() || content == null) {
            releaseView();
            return;
        }
        if (page == mAttached && content.getParent() != null) return;
        if (mView == null) {
            var constraints = new ThinWebViewConstraints();
            constraints.ignoreSizeChanges = true;
            constraints.enablePermissionRequests = true;
            mView = ThinWebViewFactory.create(this, constraints, mWindow);
            mPane.addView(mView.getView(), ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
        }
        mPane.cancelStream();
        mView.attachWebContents(page, content, new ThinWebViewAttachParams.Builder().build());
        // ThinWebView resets this per document on every attach.
        SelectionPopupController.fromWebContents(page).setUseWindowReadbackView(true);
        mAttached = page;
        mContentWidth = mContentHeight = 0;
        sizeContent();
    }

    private void releaseView() {
        mPlayingDocument.observe(null);
        mAttached = null;
        if (mView == null) return;
        mPane.cancelStream();
        mPane.removeView(mView.getView());
        mView.destroy();
        mView = null;
    }

    @Override public void presentFrame(WebContents page) {
        if (page != mAttached || !mPane.isShown() || page.isDestroyed()) return;
        // A retained ThinWebView does not re-run attachWebContents on return.
        // Restore the document as well as the Android compositor window.
        if (page.getVisibility() != Visibility.VISIBLE) {
            page.updateWebContentsVisibility(Visibility.VISIBLE);
        }
        mWindow.onVisibilityChanged(true);
    }

    @Override public @Nullable Runnable chooseOptions(Object document, String[] labels, boolean[] headings,
            boolean[] enabled, boolean multiple, int[] selected, java.util.function.Consumer<int @Nullable []> reply) {
        var dialogs = mHost == null ? null : mHost.pageDialogs();
        return dialogs == null || document != mAttached ? null
                : dialogs.options(labels, headings, enabled, multiple, selected, reply);
    }

    @Override public @Nullable Runnable chooseTime(String kind, double value, double min, double max,
            double step, double[] values, String[] labels, java.util.function.Consumer<@Nullable Double> reply) {
        var dialogs = mHost == null ? null : mHost.pageDialogs();
        return dialogs == null ? null : dialogs.time(kind, value, min, max, step, values, labels, reply);
    }

    @Override public @Nullable Runnable chooseColor(int initial, int[] colors, String[] labels,
            java.util.function.IntConsumer reply) {
        var dialogs = mHost == null ? null : mHost.pageDialogs();
        return dialogs == null ? null : dialogs.color(initial, colors, labels, reply);
    }

    @Override public boolean presentOverride(String title, String message, String restore,
            String keep, Callback<Integer> reply) {
        return mHost != null && !isFinishing() && !isDestroyed()
                && mHost.presentOverride(title, message, restore, keep, reply);
    }

    @Override public boolean presentInstall(
            org.chromium.content_public.browser.@Nullable WebContents source, String id, String version,
            android.graphics.Bitmap icon, String title, String positive, String negative, String[] apis,
            String[] sites, java.util.List<String> warnings, boolean withhold,
            boolean supportsPrivate, long guard, java.util.function.BiConsumer<Boolean, Boolean> respond) {
        return mHost != null && !isFinishing() && !isDestroyed() && mHost.presentInstall(source, id,
                version, icon, title, positive, negative, apis, sites, warnings, withhold,
                supportsPrivate, guard, respond);
    }

    @Override public JavascriptModalDialog.@Nullable Presentation presentScriptDialog(
            String title, String message, @Nullable String input, String positive,
            String negative, boolean canSuppress, JavascriptModalDialog.Response response) {
        return mHost == null ? null : mHost.scriptDialog(
                title, message, input, positive, negative, canSuppress, response);
    }

    void closePage(Tab tab) {
        if (!tab.isDestroyed() && !tab.isClosing()) mHost.remove(tab.getId());
    }

    void fullscreen(Tab tab, boolean active) {
        WebContents page = tab.getWebContents();
        if (page == null || (active ? page != mAttached : page != mFullscreen)) return;
        mFullscreen = active ? page : null;
        if (mListener != null) mListener.onResult(active);
    }
    @Override public void fullscreenObserver(Callback<Boolean> listener, boolean add) {
        mListener = add ? listener : null;
    }
    @Override public boolean fullscreen() { return mFullscreen != null; }
    @Override public boolean exitExclusiveAccess() {
        WebContents page = mFullscreen;
        if (page == null) return false;
        mFullscreen = null;
        if (!page.isDestroyed()) page.exitFullscreen();
        if (mListener != null) mListener.onResult(false);
        return true;
    }
    @Override public boolean printPage() {
        var controller = PrintingControllerImpl.getInstance(mWindow);
        Tab current = mSelector.getCurrentTab();
        if (current == null || controller == null || controller.isBusy()) return false;
        controller.startPrint(new TabPrinter(current), new PrintManagerDelegateImpl(this));
        return true;
    }

    @Override public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (mHost == null) {
            super.onActivityResult(requestCode, resultCode, data);
            return;
        }
        mLifecycle.dispatchOnActivityResultWithNative(requestCode, resultCode, data);
        if (!mRequests.onActivityResult(requestCode, resultCode, data)) {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (mWindow == null || !mWindow.handlePermissionResult(code, permissions, results)) {
            super.onRequestPermissionsResult(code, permissions, results);
        }
    }

    @Override public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        mLifecycle.dispatchOnSaveInstanceState(outState);
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        mLifecycle.dispatchOnWindowFocusChanged(focused);
        if (focused && !mReceivedFocus && mLaunchTabs != null) {
            mReceivedFocus = true;
            getWindow().getDecorView().postOnAnimation(mNativeStart);
        }
    }
    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        mLifecycle.dispatchOnConfigurationChanged(config);
    }
    @Override public void onTopResumedActivityChanged(boolean top) {
        super.onTopResumedActivityChanged(top);
        mLifecycle.dispatchOnTopResumedActivityChanged(top);
        mTop = top;
        if (mHost != null) mLifecycle.dispatchOnTopResumedActivityChangedWithNative(top);
    }
    @Override public void onUserLeaveHint() {
        super.onUserLeaveHint();
        mLifecycle.dispatchOnUserLeaveHint();
    }
    @Override protected void onStart() {
        super.onStart();
        mPlayingDocument.observe(null);
        mStarted = true;
        if (mHost != null) {
            mLifecycle.dispatchOnStartWithNative();
            if (isInPictureInPictureMode()) mHost.visible(true);
        }
    }
    @Override protected void onResume() {
        super.onResume();
        mResumed = true;
        if (mHost != null) {
            mLifecycle.dispatchOnResumeWithNative();
            mHost.visible(true);
        } else if (mHome != null) mHome.setVisible(true);
    }
    @Override protected void onPause() {
        mResumed = false;
        if (mHost != null) {
            // The player remains visible and its decoder still needs the
            // document between onPause and the system PiP callback.
            if (!mPicture.getPresenting() && !isInPictureInPictureMode()) mHost.visible(false);
            mLifecycle.dispatchOnPauseWithNative();
        } else if (mHome != null) mHome.setVisible(false);
        super.onPause();
    }
    @Override protected void onStop() {
        mStarted = false;
        if (mHost != null) {
            mHost.visible(false);
            if (!isChangingConfigurations() && !isInPictureInPictureMode()) mHost.stopped();
            // onPause alone can leave a split-screen pane or PiP visible.
            if (!isInPictureInPictureMode() && mAttached != null && !mAttached.isDestroyed()
                    && mAttached.getVisibility() == Visibility.VISIBLE) {
                if (!isChangingConfigurations() && mHost.presentsVideo(mAttached)) {
                    mPlayingDocument.observe(mAttached);
                } else {
                    mAttached.updateWebContentsVisibility(Visibility.HIDDEN);
                }
            }
            mLifecycle.dispatchOnStopWithNative();
        }
        super.onStop();
    }
    @Override protected void onDestroy() {
        getWindow().getDecorView().removeCallbacks(mNativeStart);
        mLaunch.close();
        mIncoming.clear();
        if (mHost == null) {
            if (mHome != null) mHome.close();
            mLifecycle.dispatchOnDestroy();
            super.onDestroy();
            return;
        }
        mHost.destroy();
        releaseView();
        var tracker = ChromeAndroidTaskTrackerFactory.getInstance();
        tracker.onActivityDestroyStarted(mWindow);
        mSelector.destroy();
        mContent.destroy();
        mDialogs.destroy();
        tracker.onActivityWindowAndroidDestroy(mWindow);
        mWindow.destroy();
        mLifecycle.dispatchOnDestroy();
        super.onDestroy();
    }
}
