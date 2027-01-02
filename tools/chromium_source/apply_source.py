"""Build Rainium's own window on the pinned Chromium checkout.

Device and portable targets use RainiumActivity. Only the comparison targets
mount the shell in the upstream tabbed activity.
"""
import hashlib
import importlib.util
import re
import os
from io import BytesIO
from pathlib import Path
import subprocess
import sys
from zipfile import ZipFile

ACTIVITY2 = "chrome/android/java/src/org/chromium/chrome/browser/ChromeTabbedActivity2.java"
WEBAPP_DIR = "components/webapps/browser/android/java/src/org/chromium/components/webapps/"
ADD_COORDINATOR = WEBAPP_DIR + "AddToHomescreenCoordinator.java"
WEBAPP_UTILS = WEBAPP_DIR + "WebappsUtils.java"
INSTALL_MENU = "chrome/android/java/src/org/chromium/chrome/browser/webapps/AppInstallMenuHandler.java"
SHORTCUT_HELPER = "chrome/android/java/src/org/chromium/chrome/browser/ShortcutHelper.java"
CHROME_LAUNCHER = "chrome/android/java/src/org/chromium/chrome/browser/document/ChromeLauncherActivity.java"
PRELOAD_APP = "chrome/android/java/src/org/chromium/chrome/browser/base/SplitChromeApplication.java"
INTENT_HANDLER = "chrome/android/java/src/org/chromium/chrome/browser/IntentHandler.java"
MEDIA_TAB = "chrome/android/java/src/org/chromium/chrome/browser/media/ui/MediaSessionTabHelper.java"
MEDIA_CARD = ("components/browser_ui/media/android/java/src/org/chromium/components/browser_ui/"
              "media/MediaNotificationController.java")
LIFECYCLE = "chrome/android/java/src/org/chromium/chrome/browser/init/ActivityLifecycleDispatcherImpl.java"
FIRST_RUN = "chrome/android/java/src/org/chromium/chrome/browser/firstrun/FirstRunFlowSequencer.java"
NATIVE_PAGE = "chrome/android/java/src/org/chromium/chrome/browser/native_page/NativePageFactory.java"
NOTIFICATIONS = "chrome/browser/notifications/android/java/src/org/chromium/chrome/browser/notifications/permissions/NotificationPermissionController.java"
WEB_THEME = "chrome/browser/ui/android/night_mode/java/src/org/chromium/chrome/browser/night_mode/WebContentsThemeClient.java"
STYLE_ENGINE = "third_party/blink/renderer/core/css/style_engine.cc"
DOM_ELEMENT = "third_party/blink/renderer/core/dom/element.cc"
SAVE_TARGET = "chrome/browser/download/android/java/src/org/chromium/chrome/browser/download/DownloadDialogBridge.java"
DUPLICATE_TARGET = "chrome/android/java/src/org/chromium/chrome/browser/download/DuplicateDownloadDialogBridge.java"
OPEN_TARGET = "chrome/android/java/src/org/chromium/chrome/browser/download/OpenDownloadDialogBridge.java"
DOWNLOAD_NOTICE = "chrome/android/java/src/org/chromium/chrome/browser/download/DownloadNotificationFactory.java"
DOWNLOAD_COLLECTION = "components/download/internal/common/android/java/src/org/chromium/components/download/DownloadCollectionBridge.java"
MEDIA_ROUTER = "components/media_router/browser/android/java/src/org/chromium/components/media_router/BrowserMediaRouter.java"
MEDIA_PARAMS = "third_party/android_provider/java/src/org/chromium/third_party/android/provider/MediaStoreUtils.java"
PERMISSION_RESULT = "components/permissions/permission_context_base.cc"
NETWORK_PARTITION = "content/browser/storage_partition_impl.cc"
NETWORK_OBSERVER = "content/public/browser/local_network_denial.h"
PERMISSION_EVENT_HEADER = "components/permissions/android/android_permission_util.h"
PERMISSION_EVENT = "components/permissions/android/android_permission_util.cc"
PERMISSION_HOST = "components/permissions/android/java/src/org/chromium/components/permissions/PermissionUtil.java"
PROMPT_FACTORY = "components/permissions/android/permission_prompt/permission_prompt_android_factory.cc"
PROMPT_MANAGER = "components/permissions/permission_request_manager.cc"
NOTIFICATION_CHANNELS = "chrome/browser/notifications/notification_channels_provider_android.cc"
CONTENT_SETTINGS_MAP = "components/content_settings/core/browser/host_content_settings_map.cc"
SITE_PROMPT = "components/permissions/android/java/src/org/chromium/components/permissions/PermissionDialogMediator.java"
ATTACHMENT_LOADER = "services/network/url_loader.cc"
THIN_OPTIONS = "components/thin_webview/java/src/org/chromium/components/thinwebview/ThinWebViewConstraints.java"
THIN_WINDOW = "components/thin_webview/internal/java/src/org/chromium/components/thinwebview/internal/ThinWebViewImpl.java"
DOWNLOAD_ITEM = "components/download/internal/common/download_item_impl.cc"
BASE_FILE = "components/download/internal/common/base_file.cc"
OFFLINE_PROVIDER = "chrome/browser/download/download_offline_content_provider.cc"
PROCESS_INIT = "chrome/android/java/src/org/chromium/chrome/browser/init/ProcessInitializationHandler.java"
PARALLEL_JOB = "components/download/internal/common/parallel_download_job.cc"
DOWNLOAD_TARGET = "chrome/browser/download/chrome_download_manager_delegate.cc"
FILE_TARGET = "chrome/browser/download/download_target_determiner.cc"
DOWNLOAD_PREFS = "chrome/browser/download/download_prefs.cc"
REVIEW_NATIVE = "chrome/browser/download/android/dangerous_download_dialog_bridge.cc"
REVIEW_JAVA = "chrome/browser/download/android/java/src/org/chromium/chrome/browser/download/DangerousDownloadDialogBridge.java"
DOWNLOAD_MESSAGE = "chrome/browser/download/internal/android/java/src/org/chromium/chrome/browser/download/DownloadMessageUiControllerImpl.java"
TOOLBAR = "chrome/android/java/src/org/chromium/chrome/browser/toolbar/ToolbarManager.java"
PROMO = "chrome/browser/ui/android/default_browser_promo/java/src/org/chromium/chrome/browser/ui/default_browser_promo/DefaultBrowserPromoUtils.java"
WINDOW_INPUTS = "ui/android/java/src/org/chromium/ui/base/WindowAndroid.java"
SELECT_INPUT = "content/public/android/java/src/org/chromium/content/browser/input/SelectPopup.java"
DATE_INPUT = "content/public/android/java/src/org/chromium/content/browser/picker/InputDialogContainer.java"
COLOR_INPUT = "components/embedder_support/android/java/src/org/chromium/components/embedder_support/delegate/HtmlColorPickerBridge.java"
SITE_LOGIN = "chrome/android/java/src/org/chromium/chrome/browser/login/ChromeHttpAuthHandler.java"
USB_PICKER = "chrome/android/java/src/org/chromium/chrome/browser/device_dialog/UsbChooserDialog.java"
APP_NAVIGATION = "components/external_intents/android/java/src/org/chromium/components/external_intents/ExternalNavigationHandler.java"
JS_DIALOG = "components/javascript_dialogs/android/java/src/org/chromium/components/javascript_dialogs/JavascriptModalDialog.java"
JS_TAB = "components/javascript_dialogs/android/java/src/org/chromium/components/javascript_dialogs/JavascriptTabModalDialog.java"
PHONE_LAYOUT = "chrome/android/java/src/org/chromium/chrome/browser/compositor/layouts/LayoutManagerChromePhone.java"
HUB_LAYOUT = "chrome/android/java/src/org/chromium/chrome/browser/compositor/layouts/LayoutManagerChrome.java"
MEDIA_SAVE = "components/download/content/internal/context_menu_download.cc"
PAGE_ACTIONS = "chrome/android/java/src/org/chromium/chrome/browser/contextmenu/ChromeContextMenuPopulator.java"
CONTEXT_MENU = "chrome/android/java/src/org/chromium/chrome/browser/contextmenu/ContextMenuCoordinator.java"
STATUS = "chrome/android/java/src/org/chromium/chrome/browser/ui/system/StatusBarColorController.java"
NAVIGATION = "chrome/android/java/src/org/chromium/chrome/browser/tabbed_mode/TabbedNavigationBarColorController.java"
EDGE_JAVA = "chrome/browser/tab_ui/android/java/src/org/chromium/chrome/browser/tab_ui/TabContentManager.java"
EDGE_NATIVE = "chrome/browser/android/compositor/tab_content_manager.cc"
ANDROID_DEPS = "third_party/android_deps/BUILD.gn"
IMPRESS = "cipd/libs/com_google_ar_impress/impress.aar"
SLIM_IMPRESS = "rainium/impress.aar"
CONTENT_VIEW = "content/browser/web_contents/web_contents_view_android.cc"
BUILD = "chrome/android/BUILD.gn"
HOST = "rainium/java/src/silverpoetry/rainium/source/ChromiumHost.java"
BROWSER = "chrome/android/java/src/org/chromium/chrome/browser/"
LAYOUT = BROWSER + "compositor/layouts/LayoutManagerImpl.java"
CONTROLS = BROWSER + "fullscreen/BrowserControlsManager.java"
BOTTOM = ("chrome/browser/ui/android/bottombar/java/src/org/chromium/chrome/browser/"
          "ui/bottombar/BottomBarConfigUtils.java")


def once(text, key, value):
    if text.count(key) != 1:
        raise ValueError(f"Expected a single match for {key}")
    return text.replace(key, value)


def patch_web_theme(text):
    # The shell exposes this setting independently of Chrome's experiments.
    start = text.index("        if (ChromeFeatureList.isEnabled(ChromeFeatureList.FORCE_WEB_CONTENTS_DARK_MODE))")
    end = text.index("        Profile profile = Profile.fromWebContents(webContents);", start)
    text = once(text[:start] + text[end:],
                "import org.chromium.chrome.browser.flags.ChromeFeatureList;\n", "")
    return once(text, "        return isNightModeEnabled(webContents)\n",
                "        return isNightModeEnabled(webContents)\n"
                "                && WebContentsDarkModeController.isGlobalUserSettingsEnabled(profile)\n")


def patch_dark_style(text):
    key = "  force_dark_mode_enabled_ = settings->GetForceDarkModeEnabled();"
    return once(text, key, key + """
  // Dynamic themes own only the document they have actually styled. Keep
  // prefers-color-scheme, the profile and exceptions for other sites intact.
  if (force_dark_mode_enabled_) {
    DEFINE_STATIC_LOCAL(const AtomicString, dark_reader_mode,
                        ("data-darkreader-mode"));
    Element* root = GetDocument().documentElement();
    if (root && root->getAttribute(dark_reader_mode) == "dynamic")
      force_dark_mode_enabled_ = false;
  }""")


def patch_dark_marker(text):
    key = """void Element::AttributeChanged(const AttributeModificationParams& params) {
  ParseAttribute(params);"""
    return once(text, key, key + """
  if (this == GetDocument().documentElement() &&
      params.name.LocalName() == "data-darkreader-mode" &&
      params.old_value != params.new_value && GetDocument().IsActive()) {
    GetDocument().ColorSchemeChanged();
  }""")


def patch_download_prefs(text):
    # SHOW_INITIAL is an unset Android preference, not an explicit Save As.
    # Leave managed and desktop branches above it untouched.
    return once(text, """  // Return the Android prompt for download status when not using the OS file
  // picker. As long as they haven't indicated in preferences they do not want
  // the dialog shown, show the dialog.
  return *prompt_for_download_android_ !=
         static_cast<int>(DownloadPromptStatus::DONT_SHOW);""",
                """  return *prompt_for_download_android_ ==
         static_cast<int>(DownloadPromptStatus::SHOW_PREFERENCE);""")


def patch_save_target(text):
    # Keep Chromium's reservation, conflict detection and security verdict. Only
    # the visible prompt and the single-directory default belong to the host.
    field = "    private long mNativeDownloadDialogBridge;"
    text = once(text, field, field + """
    private @Nullable Runnable mWithdrawTarget;

    public interface TargetHost {
        Runnable requestDownloadTarget(String kind, String filename, long bytes,
                java.util.List<String> locations, int selected, boolean incognito,
                java.util.function.BiConsumer<Integer, String> answer);
    }
""")
    text = once(text, "        mNativeDownloadDialogBridge = 0;", """        mNativeDownloadDialogBridge = 0;
        if (mWithdrawTarget != null) mWithdrawTarget.run();
        mWithdrawTarget = null;""")
    key = "                        (dirs) -> {"
    return once(text, key, key + """
                            if (mNativeDownloadDialogBridge == 0) return;
                            if (activity instanceof TargetHost host) {
                                mLocationDialogType = dialogType;
                                boolean managed = isLocationDialogManaged(profile);
                                boolean incognito = profile.isOffTheRecord();
                                if (dirs.size() == 1 && !managed && !incognito
                                        && dialogType == DownloadLocationDialogType.DEFAULT
                                        && getPromptForDownloadAndroid(profile) != DownloadPromptStatus.SHOW_PREFERENCE
                                        && dirs.get(0).type == DirectoryOption.DownloadLocationDirectoryType.DEFAULT
                                        && dirs.get(0).location != null) {
                                    setDownloadAndSaveFileDefaultDirectory(profile, dirs.get(0).location);
                                    onDownloadLocationDialogComplete(suggestedPath, false);
                                    return;
                                }
                                String kind = switch (dialogType) {
                                    case DownloadLocationDialogType.NAME_CONFLICT -> "conflict";
                                    case DownloadLocationDialogType.NAME_TOO_LONG -> "long";
                                    case DownloadLocationDialogType.LOCATION_FULL -> "full";
                                    case DownloadLocationDialogType.LOCATION_NOT_FOUND -> "missing";
                                    default -> "save";
                                };
                                java.util.ArrayList<String> labels = new java.util.ArrayList<>();
                                java.util.ArrayList<String> paths = new java.util.ArrayList<>();
                                String preferred = getDownloadDefaultDirectory(profile);
                                int selected = 0;
                                for (DirectoryOption dir : dirs) {
                                    String path = dir.location;
                                    if (path == null || !new java.io.File(path).isAbsolute()
                                            || dir.type == DirectoryOption.DownloadLocationDirectoryType.ERROR
                                            || (totalBytes > 0 && dir.availableSpace >= 0
                                                && dir.availableSpace < totalBytes)) continue;
                                    if (path.equals(preferred)) selected = paths.size();
                                    paths.add(path);
                                    labels.add(dir.type == DirectoryOption.DownloadLocationDirectoryType.DEFAULT
                                            ? "内部存储" : dir.name == null ? path : dir.name);
                                }
                                if (paths.isEmpty()) {
                                    android.widget.Toast.makeText(activity, "没有可用的下载位置，请检查存储空间",
                                            android.widget.Toast.LENGTH_LONG).show();
                                    onCancel();
                                    return;
                                }
                                String filename = new java.io.File(suggestedPath).getName();
                                mWithdrawTarget = host.requestDownloadTarget(managed ? "managed" : kind, filename, totalBytes,
                                        labels, selected, incognito, (index, name) -> {
                                            mWithdrawTarget = null;
                                            if (mNativeDownloadDialogBridge == 0) return;
                                            if (index == -2 && !managed && !isLocationDialogManaged(profile)) {
                                                android.net.Uri target = android.net.Uri.parse(name);
                                                if ("content".equals(target.getScheme()) &&
                                                        android.provider.DocumentsContract.isDocumentUri(activity, target)) {
                                                    onDownloadLocationDialogComplete(name, true);
                                                    return;
                                                }
                                            }
                                            if (index < 0 || index >= paths.size() || name.isEmpty()
                                                    || name.equals(".") || name.equals("..")
                                                    || !new java.io.File(name).getName().equals(name)) {
                                                onCancel();
                                                return;
                                            }
                                            String directory = paths.get(index);
                                            if (!managed && !incognito) {
                                                setDownloadAndSaveFileDefaultDirectory(profile, directory);
                                            }
                                            onDownloadLocationDialogComplete(
                                                    new java.io.File(directory, name).getAbsolutePath(), true);
                                        });
                                return;
                            }""")


def patch_duplicate_target(text):
    key = "public class DuplicateDownloadDialogBridge {"
    text = once(text, key, key + """
    private final java.util.Map<Long, Runnable> mWithdrawals = new java.util.HashMap<>();
""")
    key = "        new DuplicateDownloadDialog()"
    text = once(text, key, """        if (activity instanceof DownloadDialogBridge.TargetHost host) {
            Runnable withdraw = host.requestDownloadTarget(duplicateExists ? "running" : "duplicate",
                    new java.io.File(filePath).getName(), totalBytes, java.util.Collections.emptyList(),
                    0, otrProfileId != null, (index, name) -> {
                        mWithdrawals.remove(callbackId);
                        onConfirmed(callbackId, index >= 0);
                    });
            mWithdrawals.put(callbackId, withdraw);
            return;
        }
""" + key)
    key = "        mNativeDuplicateDownloadDialogBridge.release();"
    return once(text, key, """        for (Runnable withdraw : mWithdrawals.values()) withdraw.run();
        mWithdrawals.clear();
""" + key)


def patch_open_target(text):
    key = "    private long mNativeOpenDownloadDialogBridge;"
    text = once(text, key, key + """
    private final java.util.Map<String, Runnable> mWithdrawals = new java.util.HashMap<>();
""")
    key = "        new OpenDownloadDialog()"
    text = once(text, key, """        if (mNativeOpenDownloadDialogBridge == 0) return;
        if (activity instanceof DownloadDialogBridge.TargetHost host) {
            Runnable withdraw = host.requestDownloadTarget("open", appName == null ? "" : appName,
                    0, java.util.Collections.emptyList(), 0, profile.isOffTheRecord(), (index, name) -> {
                        mWithdrawals.remove(guid);
                        if (mNativeOpenDownloadDialogBridge == 0) return;
                        if (index < 0) onCancel(guid);
                        else onConfirmed(guid);
                    });
            mWithdrawals.put(guid, withdraw);
            return;
        }
""" + key)
    key = "        mNativeOpenDownloadDialogBridge = 0;"
    return once(text, key, key + """
        for (Runnable withdraw : mWithdrawals.values()) withdraw.run();
        mWithdrawals.clear();""")


def patch_download_notice(text):
    # The notification service also runs without an Activity. Observe its byte
    # updates independently and never retain an incognito or finished sample.
    key = "public final class DownloadNotificationFactory {"
    text = once(text, key, key + """
    private static final silverpoetry.rainium.browser.TransferRates<Integer> sRates =
            new silverpoetry.rainium.browser.TransferRates<>();
""")
    key = "        String contentText;"
    text = once(text, key, """        if (downloadStatus != DownloadNotificationService.DownloadStatus.IN_PROGRESS
                || downloadUpdate.getIsOffTheRecord() || downloadUpdate.getIsDownloadPending()) {
            synchronized (sRates) { sRates.reset(notificationId); }
        }
""" + key)
    key = "                    contentText = StringUtils.getProgressTextForUi(progress);"
    text = once(text, key, key + """
                    if (!downloadUpdate.getIsOffTheRecord() && notificationId != -1
                            && progress.unit == org.chromium.components.offline_items_collection.OfflineItemProgressUnit.BYTES) {
                        long now = android.os.SystemClock.elapsedRealtime();
                        Long speed;
                        synchronized (sRates) {
                            speed = sRates.observe(notificationId, progress.value, now).at(now);
                        }
                        if (speed != null) {
                            contentText = android.text.format.Formatter.formatShortFileSize(context, speed)
                                    + "/s  ·  " + contentText;
                        }
                    }""")
    # A click goes directly to Rainium. Do not replace pause/resume/cancel, the
    # transient notification owner or the incognito redaction above.
    key = "        return builder.build();"
    return once(text, key, """        if (!downloadUpdate.getIsTransient() && downloadUpdate.getNotificationId() != -1) {
            Intent show = new Intent(context, silverpoetry.rainium.source.RainiumActivity.class)
                    .setAction(context.getPackageName() + ".SHOW_DOWNLOADS")
                    .putExtra("private", downloadUpdate.getIsOffTheRecord())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            org.chromium.base.IntentUtils.addTrustedIntentExtras(show);
            builder.setContentIntent(PendingIntentProvider.getActivity(context,
                    downloadUpdate.getNotificationId(), show, PendingIntent.FLAG_UPDATE_CURRENT));
        }
""" + key)


def patch_download_collection(text):
    key = "public class DownloadCollectionBridge {"
    text = once(text, key, key + """
    public static volatile java.util.function.Supplier<String> downloadFolder = () -> "Download/";
""")
    key = "        PendingParams pendingParams = new PendingParams(downloadsUri, fileName, newMimeType);"
    return once(text, key, key + """
        String relative = downloadFolder.get();
        if (!"Download/".equals(relative)) pendingParams.setDownloadFolder(relative);""")


def patch_media_router(text):
    # Background sink discovery is optional. Leave the router empty when
    # Google Cast is unavailable, with no unsolicited system notification.
    return once(text, """        if (googleApiAvailabilityResult != ConnectionResult.SUCCESS) {
            GoogleApiAvailability.getInstance()
                    .showErrorNotification(
                            ContextUtils.getApplicationContext(), googleApiAvailabilityResult);
            return router;
        }""", """        if (googleApiAvailabilityResult != ConnectionResult.SUCCESS) {
            return router;
        }""")


def patch_media_params(text):
    key = "    public static class PendingParams {"
    return once(text, key, key + """
        public void setDownloadFolder(String relative) {
            mInsertValues.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, relative);
        }
""")


def patch_startup(text):
    key = "GURL homepageGurl = HomepageManager.getInstance().getHomepageGurlForZeroTabs(incognito);"
    return once(text, key, """GURL homepageGurl =
                org.chromium.chrome.browser.homepage.HomepagePolicyManager.isHomepageLocationManaged()
                        ? HomepageManager.getInstance().getHomepageGurlForZeroTabs(incognito)
                        : GURL.emptyGURL();""")


def patch_activity(text):
    text = once(text, "import java.util.function.Supplier;",
                "import java.util.function.Supplier;\n\nimport silverpoetry.rainium.source.ChromiumHost;")
    field = "    private @Nullable TabModelSelectorTabObserver mNavigationFinishedObserver;"
    text = once(text, field, field + "\n    private @Nullable ChromiumHost mRainiumHost;")
    anchor = "        super.onResumeWithNative();"
    text = once(text, anchor, anchor + """
        if (mRainiumHost == null) {
            mRainiumHost = new ChromiumHost(new silverpoetry.rainium.source.TabbedPort(this),
                    getChromeAndroidTaskSupplier().get());
        } else {
            mRainiumHost.visible(true);
        }""")
    pause = "    public void onPauseWithNative() {"
    text = once(text, pause, pause + "\n        if (mRainiumHost != null) mRainiumHost.visible(false);")
    destroy = "    public void onDestroyInternal() {"
    return once(text, destroy, destroy + """
        mRainiumLaunch.close();
        if (mRainiumHost != null) {
            mRainiumHost.destroy();
            mRainiumHost = null;
        }""")


def patch_first_run(text):
    # This independent product has no Google setup flow. Do not write consent,
    # telemetry or account preferences on the user's behalf.
    key = "public static boolean checkIfFirstRunIsNecessary(boolean preferLightweightFre, boolean isCct) {"
    return once(text, key, key + """
        if ("silverpoetry.rainium.source".equals(
                org.chromium.base.ContextUtils.getApplicationContext().getPackageName())) return false;""")


def patch_notifications(text):
    # Preserve user-triggered site permission requests and Android's own sheet.
    key = "public boolean requestPermissionIfNeeded(boolean contextual) {"
    return once(text, key, key + """
        if (!contextual && "silverpoetry.rainium.source".equals(
                org.chromium.base.ContextUtils.getApplicationContext().getPackageName())) return false;""")


def patch_native_page(text):
    # Keep a navigation entry for back/forward, with no Discover feed, fake search
    # field or competing view while a navigation away from LocalHome is pending.
    key = "protected NativePage buildNewTabPage(Tab tab, String url) {"
    return once(text, key, key + """
            if (mActivity instanceof org.chromium.chrome.browser.ChromeTabbedActivity) {
                return new NativePage() {
                    private final View mView = new View(mActivity);
                    private String mUrl = url;

                    @Override public View getView() { return mView; }
                    @Override public String getTitle() { return "Rainium"; }
                    @Override public String getUrl() { return mUrl; }
                    @Override public String getHost() { return UrlConstants.NTP_HOST; }
                    @Override public int getBackgroundColor() { return android.graphics.Color.TRANSPARENT; }
                    @Override public boolean needsToolbarShadow() { return false; }
                    @Override public void updateForUrl(String newUrl) { mUrl = newUrl; }
                    @Override public void destroy() {}
                };
            }""")


def patch_prompt_factory(text):
    # This window has neither Chrome's location-bar icon nor its message
    # dispatcher. A normal prompt must go through the tab's dialog presenter.
    # A quiet request stays quiet (the manager below resolves it as ignored).
    first = text.index("  if (base::FeatureList::IsEnabled(")
    end = text.index("  return PermissionDialog::Create(web_contents, delegate);", first)
    if "PermissionMessage::Create" not in text[first:end] or "PermissionClapperQuietIcon" not in text[first:end]:
        raise ValueError("Unexpected permission prompt factory")
    return text[:first] + "  if (delegate->ShouldCurrentRequestUseQuietUI()) return nullptr;\n" + text[end:]


def patch_channel_decision(text):
    # The channel provider consumes ALLOW/BLOCK, so a preceding per-site
    # ASK in the preference provider would otherwise outlive the decision.
    key = """    if (provider_pair.second->SetWebsiteSetting(primary_pattern,
                                                secondary_pattern, content_type,
                                                value, constraints)) {"""
    return once(text, key, key + """
#if BUILDFLAG(IS_ANDROID)
      if (content_type == ContentSettingsType::NOTIFICATIONS &&
          provider_pair.first == ProviderType::kNotificationAndroidProvider) {
        pref_provider_->SetWebsiteSetting(primary_pattern, secondary_pattern,
                                          content_type, base::Value(), {});
      }
      // A force-stop immediately after editing a durable permission can
      // otherwise discard the choice before the deferred pref write. Only
      // commit on mutations, never on a permission check or a private grant.
      if (!is_off_the_record_ && prefs_ &&
          constraints.session_model() == SessionModel::DURABLE) {
        switch (content_type) {
          case ContentSettingsType::GEOLOCATION:
          case ContentSettingsType::GEOLOCATION_WITH_OPTIONS:
          case ContentSettingsType::NOTIFICATIONS:
          case ContentSettingsType::MEDIASTREAM_CAMERA:
          case ContentSettingsType::MEDIASTREAM_MIC:
          case ContentSettingsType::CLIPBOARD_READ_WRITE:
          case ContentSettingsType::SENSORS:
          case ContentSettingsType::LOCAL_NETWORK:
          case ContentSettingsType::LOOPBACK_NETWORK:
          case ContentSettingsType::REQUEST_DESKTOP_SITE:
            prefs_->CommitPendingWrite();
            break;
          default:
            break;
        }
      }
#endif""")


def patch_notification_channel_migration(text):
    # Per-origin ASK overrides a blocked default. Android notification
    # channels can represent only ALLOW/BLOCK, so leave ASK in prefs, just
    # as SetWebsiteSetting does at runtime. Do not clear the rule below.
    key = "      CreateChannelForRule(*rule);"
    return once(text, key, """      if (content_settings::ValueToContentSetting(rule->value) ==
          CONTENT_SETTING_ASK) {
        continue;
      }
""" + key)


def patch_prompt_manager(text):
    key = "    if (ShouldDropCurrentRequestIfCannotShowQuietly()) {"
    return once(text, key, """    if (ShouldDropCurrentRequestIfCannotShowQuietly()
#if BUILDFLAG(IS_ANDROID)
        || ShouldCurrentRequestUseQuietUI()
#endif
    ) {""")


# Content can reject a connection without requesting permission. Observe that
# decision on the owning profile, without introducing a content -> permissions
# dependency, storing an origin or changing any network callback.
NETWORK_OBSERVER_API = """#ifndef CONTENT_PUBLIC_BROWSER_LOCAL_NETWORK_DENIAL_H_
#define CONTENT_PUBLIC_BROWSER_LOCAL_NETWORK_DENIAL_H_

#include "base/supports_user_data.h"

namespace content {
class RenderFrameHost;
class LocalNetworkDenial : public base::SupportsUserData::Data {
 public:
  inline static constexpr char kKey[] = "rainium.local_network_denial";
  using Notify = void (*)(RenderFrameHost*, bool);
  explicit LocalNetworkDenial(Notify callback) : notify(callback) {}
  const Notify notify;
};
}  // namespace content
#endif
"""


def patch_network_denial(text):
    # GetPermissionStatusForCurrentDocument is the .status accessor for
    # this same result. Preserve the source with no extra permission query.
    key = '#include "content/public/browser/permission_controller.h"'
    text = once(text, key, key + '\n#include "content/public/browser/local_network_denial.h"')
    start = text.index("void StoragePartitionImpl::OnLocalNetworkAccessPermissionRequired(")
    part = text[start:]
    part = once(part, """    auto status = permission_controller.GetPermissionStatusForCurrentDocument(
        content::PermissionDescriptorUtil::
            CreatePermissionDescriptorForPermissionType(permission_type),
        rfh);""", """    auto result = permission_controller.GetPermissionResultForCurrentDocument(
        content::PermissionDescriptorUtil::
            CreatePermissionDescriptorForPermissionType(permission_type),
        rfh);
    const auto status = result.status;""")
    key = """    } else if (status == blink::mojom::PermissionStatus::DENIED) {
      std::move(callback).Run(
          network::mojom::LocalNetworkAccessResult::kDenied);"""
    return text[:start] + once(part, key, """    } else if (status == blink::mojom::PermissionStatus::DENIED) {
#if BUILDFLAG(IS_ANDROID)
      if (result.source == PermissionStatusSource::UNSPECIFIED &&
          rfh->IsInPrimaryMainFrame()) {
        auto* observer = static_cast<LocalNetworkDenial*>(
            browser_context_->GetUserData(LocalNetworkDenial::kKey));
        if (observer) {
          observer->notify(rfh, permission_type == blink::PermissionType::LOOPBACK_NETWORK);
        }
      }
#endif
      std::move(callback).Run(
          network::mojom::LocalNetworkAccessResult::kDenied);""")


def patch_permission_result(text):
    key = '#include "components/permissions/android/android_permission_util.h"'
    text = once(text, key, key + """
#include "content/public/browser/browser_context.h"
#include "content/public/browser/local_network_denial.h" """.rstrip())
    key = "void LogPermissionBlockedMessage(content::RenderFrameHost* rfh,"
    text = once(text, key, """#if BUILDFLAG(IS_ANDROID)
void ReportDefaultBlock(content::RenderFrameHost* rfh, ContentSettingsType type) {
  auto* registry = content_settings::PermissionSettingsRegistry::GetInstance();
  auto* entry = registry->Get(type);
  if (!entry || rfh->GetLastCommittedOrigin().opaque()) {
    return;
  }
  const GURL origin = rfh->GetLastCommittedOrigin().GetURL();
  content_settings::SettingInfo scope;
  auto setting = PermissionsClient::Get()->GetSettingsMap(rfh->GetBrowserContext())
                     ->GetPermissionSetting(origin, origin, type, &scope);
  if (scope.primary_pattern == ContentSettingsPattern::Wildcard() &&
      scope.secondary_pattern == ContentSettingsPattern::Wildcard() &&
      entry->delegate().IsBlocked(setting)) {
    ReportSiteDenial(content::WebContents::FromRenderFrameHost(rfh), type);
  }
}
#endif

""" + key)
    key = "  CHECK(permissions::PermissionUtil::IsPermission(content_settings_type_))"
    text = once(text, key, """#if BUILDFLAG(IS_ANDROID)
  if ((content_settings_type == ContentSettingsType::LOOPBACK_NETWORK ||
       content_settings_type == ContentSettingsType::LOCAL_NETWORK) &&
      !browser_context->GetUserData(content::LocalNetworkDenial::kKey)) {
    browser_context->SetUserData(
        content::LocalNetworkDenial::kKey,
        std::make_unique<content::LocalNetworkDenial>(
            [](content::RenderFrameHost* frame, bool loopback) {
              ReportDefaultBlock(frame, loopback ? ContentSettingsType::LOOPBACK_NETWORK
                                                 : ContentSettingsType::LOCAL_NETWORK);
            }));
  }
#endif
""" + key)
    # A user response, an explicit origin rule and embargoes stay silent.
    key = "  if (decision.is_final) {\n    UpdateTabContext("
    return once(text, key, """  if (decision.is_final) {
#if BUILDFLAG(IS_ANDROID)
    if (!persist && permission_result && rfh && rfh->IsInPrimaryMainFrame() &&
        permission_result->status == PermissionStatus::DENIED &&
        permission_result->source == content::PermissionStatusSource::UNSPECIFIED &&
        rfh->GetLastCommittedOrigin().GetURL() == request_data.requesting_origin &&
        request_data.requesting_origin == request_data.embedding_origin) {
      ReportDefaultBlock(rfh, content_settings_type_);
    }
#endif
    UpdateTabContext(""")


def patch_permission_event_header(text):
    key = "namespace permissions {"
    return once(text, key, key + """

void ReportSiteDenial(content::WebContents* page, ContentSettingsType type);""")


def patch_permission_event(text):
    key = "void AppendRequiredAndroidPermissionsForContentSetting("
    return once(text, key, """void ReportSiteDenial(content::WebContents* page, ContentSettingsType type) {
  if (page && !page->IsBeingDestroyed()) {
    Java_PermissionUtil_reportSiteDenial(base::android::AttachCurrentThread(),
                                         page, static_cast<int>(type));
  }
}

""" + key)


def patch_permission_host(text):
    key = "public class PermissionUtil {"
    return once(text, key, key + """
    public interface SiteDenialListener {
        void onSiteDenied(WebContents page, int type);
    }

    @CalledByNative
    private static void reportSiteDenial(@JniType("content::WebContents*") WebContents page,
            int type) {
        WindowAndroid window = page.getTopLevelNativeWindow();
        if (window != null && window.getActivity().get() instanceof SiteDenialListener listener) {
            listener.onSiteDenied(page, type);
        }
    }
""")


def patch_site_prompt(text):
    # The existing controller still owns Android grants, embargoes, one-time
    # access and tab cancellation. Only simple prompts use the host presenter.
    anchor = "    private void onLocationAccuracyRadioButtonSelected("
    return once(text, anchor, """    public @Nullable PermissionDialogDelegate websiteRequest() {
        return mDialogDelegate != null && !mDialogDelegate.isEmbeddedPromptVariant()
                ? mDialogDelegate : null;
    }

    public int websiteLocationChoice() {
        if (mDialogDelegate == null || mLocationPrecisionChooserController == null) return -1;
        return mDialogDelegate.getInitialGeolocationAccuracySelection() == LocationAccuracy.PRECISE
                ? 1 : 0;
    }

    public void chooseWebsiteLocation(boolean precise) {
        if (mLocationPrecisionChooserController != null) {
            onLocationAccuracyRadioButtonSelected(
                    precise ? LocationAccuracy.PRECISE : LocationAccuracy.APPROXIMATE);
        }
    }

""" + anchor)


def patch_attachment_loader(text):
    # A stopped download reader alone leaves the network service free to fill
    # a large pipe and speculative buffers. Limit read-ahead for attachments
    # without changing page, image, streaming media, or extension responses.
    include = '#include "net/http/http_connection_info.h"'
    text = once(text, include, include + '\n#include "net/http/http_content_disposition.h"')
    anchor = "void URLLoader::ContinueOnResponseStarted() {"
    text = once(text, anchor, """namespace {
const int kAttachmentPipeKey = 0;
}

""" + anchor)
    anchor = """      options.capacity_num_bytes = GetDataPipeDefaultAllocationSize(
          DataPipeAllocationSize::kLargerSizeIfPossible);"""
    text = once(text, anchor, anchor + """
      if (response_->headers && response_->mime_type != "application/x-chrome-extension" &&
          ((response_->headers->HasHeader("Content-Disposition") &&
            net::HttpContentDisposition(*response_->headers, "").is_attachment()) ||
           (request_mode_ == mojom::RequestMode::kNavigate &&
            response_->mime_type == "application/octet-stream"))) {
        options.capacity_num_bytes = 64 * 1024;
        url_request_->SetUserData(&kAttachmentPipeKey,
            std::make_unique<base::SupportsUserData::Data>());
      }""")
    return once(text, "if (base::FeatureList::IsEnabled(kSlopBucket) && !slop_bucket_) {",
                """if (base::FeatureList::IsEnabled(kSlopBucket) && !slop_bucket_ &&
            !url_request_->GetUserData(&kAttachmentPipeKey)) {""")


def patch_thin_options(text):
    text = once(text, "    public boolean ignoreSizeChanges;", """    public boolean ignoreSizeChanges;
    public boolean enablePermissionRequests;""")
    return once(text, "        clone.ignoreSizeChanges = ignoreSizeChanges;", """        clone.ignoreSizeChanges = ignoreSizeChanges;
        clone.enablePermissionRequests = enablePermissionRequests;""")


def patch_thin_window(text):
    # The browser window has an Android permission delegate and modal presenter.
    # Other surfaces (in particular extension popups) keep the opt-out default.
    return once(text, "mEnablePermissionRequests = false;",
                "mEnablePermissionRequests = constraints.enablePermissionRequests;")


def patch_download_item(text):
    # Full restarts (including HTTP 200 responses with identical or empty validators)
    # must discard stale parallel slices and partial hash state before job creation.
    text = once(text, """  if (etag_ != new_create_info.etag ||
      last_modified_time_ != new_create_info.last_modified) {
    received_slices_.clear();
    destination_info_.received_bytes = 0;
  }""", """  if (new_create_info.offset == 0 ||
      etag_ != new_create_info.etag ||
      last_modified_time_ != new_create_info.last_modified) {
    received_slices_.clear();
    destination_info_.received_bytes = 0;
    destination_info_.hash.clear();
    hash_state_.reset();
  }""")
    # Reject captive-portal / gateway 200 OK HTML bodies before touching the existing
    # partial binary file, and update validators before DownloadJobFactory inspects them.
    text = once(text, "  download_file_ = std::move(file);", """  if (state_ == RESUMING_INTERNAL &&
      new_create_info.result == DOWNLOAD_INTERRUPT_REASON_NONE) {
    const bool had_partial_data =
        GetReceivedBytes() > 0 || !received_slices_.empty();
    const bool original_non_html =
        !mime_type_.empty() &&
        !base::EqualsCaseInsensitiveASCII(mime_type_, "text/html") &&
        !base::EqualsCaseInsensitiveASCII(mime_type_, "application/xhtml+xml");
    const bool response_is_html =
        base::EqualsCaseInsensitiveASCII(new_create_info.mime_type, "text/html") ||
        base::EqualsCaseInsensitiveASCII(new_create_info.mime_type,
                                         "application/xhtml+xml");
    if (had_partial_data && new_create_info.offset == 0 && original_non_html &&
        response_is_html && new_create_info.content_disposition.empty()) {
      if (file) {
        GetDownloadTaskRunner()->PostTask(
            FROM_HERE, base::BindOnce(base::IgnoreResult(&DownloadFileDetach),
                                      std::move(file)));
      }
      if (cancel_request_callback) {
        std::move(cancel_request_callback).Run(false);
      }
      deferred_interrupt_reason_ = DOWNLOAD_INTERRUPT_REASON_NETWORK_FAILED;
      TransitionTo(INTERRUPTED_TARGET_PENDING_INTERNAL);
      base::SequencedTaskRunner::GetCurrentDefault()->PostTask(
          FROM_HERE, base::BindOnce(&DownloadItemImpl::DetermineDownloadTarget,
                                    weak_ptr_factory_.GetWeakPtr()));
      return;
    }
    if (new_create_info.offset == 0) {
      total_bytes_ = new_create_info.total_bytes;
    } else if (total_bytes_ == 0 && new_create_info.total_bytes > 0 &&
               request_info_.range_request_from == kInvalidRange &&
               request_info_.range_request_to == kInvalidRange) {
      total_bytes_ = new_create_info.offset + new_create_info.total_bytes;
    }
    UpdateValidatorsOnResumption(new_create_info);
  }

  download_file_ = std::move(file);""")
    text = once(text, """  if (state_ == RESUMING_INTERNAL) {
    if (total_bytes_ == 0 && new_create_info.total_bytes > 0)
      total_bytes_ = new_create_info.total_bytes;
    UpdateValidatorsOnResumption(new_create_info);
  }\n\n""", "")
    # Validate a wider overlap window across network switches when strong validators
    # are absent, and clear partial hash/slice state cleanly on small-offset restarts.
    text = once(text, """    int64_t validation_length = GetDownloadValidationLengthConfig();
    if (download_params->offset() > validation_length) {
      // There is enough data for validation, set the file_offset so
      // DownloadFileImpl will validate the data between offset to
      // file_offset.
      download_params->set_use_if_range(false);
      download_params->set_file_offset(download_params->offset());
      download_params->set_offset(download_params->offset() -
                                  validation_length);
    } else {
      // There is not enough data for validation, simply overwrites the
      // existing data from the beginning.
      download_params->set_offset(0);
      download_params->set_hash_state(std::nullopt);
    }""", """    int64_t configured_length = GetDownloadValidationLengthConfig();
    int64_t validation_length =
        download_params->offset() > 64 * 1024
            ? std::max(configured_length, static_cast<int64_t>(64 * 1024))
            : configured_length;
    if (download_params->offset() > validation_length) {
      download_params->set_use_if_range(false);
      download_params->set_file_offset(download_params->offset());
      download_params->set_offset(download_params->offset() -
                                  validation_length);
    } else {
      download_params->set_offset(0);
      download_params->set_hash_of_partial_file(std::string());
      download_params->set_hash_state(std::nullopt);
      received_slices_.clear();
      destination_info_.received_bytes = 0;
      destination_info_.hash.clear();
    }""")
    # Pause the reader before file initialization on the same sequence. Headers
    # are available, but a pending picker cannot consume an unbounded response.
    # Keep the original loader, including POST, cookies and one-use URLs.
    start = "  TransitionTo(TARGET_PENDING_INTERNAL);\n\n  job_->Start(download_file_.get(),"
    text = once(text, start, """  if (state_ == INITIAL_INTERNAL && !transient_ && GetURL().SchemeIsHTTPOrHTTPS() &&
      !base::EqualsCaseInsensitiveASCII(mime_type_, "application/x-chrome-extension") &&
      !base::EndsWith(GetURL().path(), ".crx", base::CompareCase::INSENSITIVE_ASCII)) {
    job_->Pause();
  }
""" + start)
    # User pause/resume is distinct from waiting for the target.
    text = once(text, "      if (job_)\n        job_->Resume(true);",
                "      if (job_ && state_ != TARGET_PENDING_INTERNAL)\n        job_->Resume(true);")
    accept = "  destination_info_.target_path = target_info.target_path;"
    return once(text, accept, """  if (state_ == TARGET_PENDING_INTERNAL && job_ && job_->is_paused() &&
      !paused_) {
    job_->Resume(true);
  }
""" + accept)


def patch_base_file(text):
    anchor = """    // Truncate trailing unverified bytes past the target size
    if (file_.IsValid() && file_.GetLength() > target_size) {
      file_.SetLength(target_size);
    }
  }"""
    return once(text, anchor, anchor + """ else if (file_.IsValid()) {
    int64_t target_size = (expected_size > 0) ? expected_size : bytes_so_far_;
    if (target_size >= 0 && file_.GetLength() > target_size) {
      file_.SetLength(target_size);
    }
  }""")


def patch_offline_provider(text):
    return once(text, """  if (offline_item.state == OfflineItemState::COMPLETE ||
      offline_item.state == OfflineItemState::FAILED ||
      offline_item.state == OfflineItemState::CANCELLED) {
    // TODO(crbug.com/40616574): May be move this to DownloadItem.
    // Never call this for completed downloads from history.
    item->RemoveObserver(this);

    update_delta.state_changed = true;
    if (item->GetState() == DownloadItem::COMPLETE)
      AddCompletedDownload(item);
  }""", """  if (offline_item.state == OfflineItemState::COMPLETE ||
      offline_item.state == OfflineItemState::FAILED ||
      offline_item.state == OfflineItemState::CANCELLED) {
    if (offline_item.state != OfflineItemState::FAILED) {
      item->RemoveObserver(this);
    }

    update_delta.state_changed = true;
    if (item->GetState() == DownloadItem::COMPLETE)
      AddCompletedDownload(item);
  }""")


def patch_process_init(text):
    # Keep NetworkChangeNotifier live while the browser process runs so background
    # Wi-Fi <-> cellular transitions flush stale sockets before auto-resumption fires.
    text = once(text, "import org.chromium.net.RegistrationPolicyApplicationStatus;",
                "import org.chromium.net.RegistrationPolicyAlwaysRegister;")
    return once(text, "new RegistrationPolicyApplicationStatus()",
                "new RegistrationPolicyAlwaysRegister()")


def patch_parallel_job(text):
    return once(text, "  if (result == DOWNLOAD_INTERRUPT_REASON_NONE)\n    BuildParallelRequestAfterDelay();",
                "  if (result == DOWNLOAD_INTERRUPT_REASON_NONE && !is_paused())\n    BuildParallelRequestAfterDelay();")


def patch_download_offer(text):
    # This runs after the policy / offline interceptors, before creating a
    # transfer. Only new, user-initiated, repeatable links may leave this path.
    anchor = "    DropDownload();\n    return true;\n  }\n  return false;"
    return once(text, anchor, """    DropDownload();
    return true;
  }
  if (delegate_ && web_contents && info.is_new_download && !info.transient &&
      info.result == download::DOWNLOAD_INTERRUPT_REASON_NONE &&
      info.method == "GET" &&
      (info.has_user_gesture ||
       (info.download_source == download::DownloadSource::NAVIGATION &&
        !info.is_content_initiated && !info.request_initiator)) &&
      (info.download_source == download::DownloadSource::NAVIGATION ||
       info.download_source == download::DownloadSource::FROM_RENDERER) &&
      !info.url_chain.empty() && info.url_chain.front().SchemeIsHTTPOrHTTPS() &&
      !info.url_chain.front().has_username() && !info.url_chain.front().has_password() &&
      delegate_->OfferLinkDownload(web_contents, info.url_chain.front(),
                                   info.has_user_gesture)) {
    DropDownload();
    return true;
  }
  return false;""")


def patch_download_delegate(text):
    anchor = "  // Checks and hands off the downloading to be handled by another system based"
    return once(text, anchor, """  // The embedder must match gestureless navigations to a pending external open.
  virtual bool OfferLinkDownload(WebContents*, const GURL&, bool);

""" + anchor)


def patch_download_default(text):
    anchor = "bool DownloadManagerDelegate::InterceptDownloadIfApplicable("
    return once(text, anchor, """bool DownloadManagerDelegate::OfferLinkDownload(WebContents*, const GURL&, bool) {
  return false;
}

""" + anchor)


def patch_download_override(text):
    anchor = "  bool InterceptDownloadIfApplicable("
    return once(text, anchor, """  bool OfferLinkDownload(content::WebContents*, const GURL&, bool) override;
""" + anchor)


def patch_download_bridge(text):
    anchor = "  static DownloadController* GetInstance();"
    return once(text, anchor, anchor + """
  static bool IsUserFileRequest(download::DownloadItem* item);
  static bool UseDirectFileSave(download::DownloadItem* item, const base::FilePath& name);
  static bool ShouldRequestFileConfirmation(download::DownloadItem* item);
  static bool OfferLinkDownload(content::WebContents* contents, const GURL& url, bool gesture);""")


def patch_download_controller(text):
    # A download-only external tab has no document to return to. Keep the
    # upstream safety and last-tab checks, but never launch Chrome's download
    # activity behind the file picker (or leave a blank tab on tablets).
    first = text.index("  if (download->IsFromExternalApp()) {")
    end = text.index("\n  web_contents->Close();", first)
    if "DownloadOpenSource::kExternalApp" not in text[first:end]:
        raise ValueError("Unexpected external download route")
    text = text[:first] + text[end + 1:]
    anchor = "void DownloadController::OnDownloadStarted(DownloadItem* download_item) {"
    return once(text, anchor, """namespace {
// The optional file-type review belongs to completion, not path selection.
bool WarnForFileType(const base::FilePath& name) {
#if BUILDFLAG(SAFE_BROWSING_AVAILABLE)
  return safe_browsing::FileTypePolicies::GetInstance()->GetFileDangerLevel(
             name, GURL(), nullptr) != safe_browsing::DownloadFileType::NOT_DANGEROUS;
#else
  return false;
#endif
}

bool UserFileDownload(download::DownloadItem* item, const base::FilePath& name) {
  return DownloadController::IsUserFileRequest(item) &&
         !name.MatchesExtension(FILE_PATH_LITERAL(".crx")) &&
         !base::EqualsCaseInsensitiveASCII(item->GetMimeType(),
                                           "application/x-chrome-extension");
}

bool ConfirmFileTypes() {
  return Java_DownloadController_confirmFileTypes(base::android::AttachCurrentThread());
}
}  // namespace

// Do not synthesize a renderer gesture. An address or ACTION_VIEW can
// navigate straight to an attachment without ever committing a document.
// Compare the *original* URL: a server redirect may change the final host.
bool DownloadController::IsUserFileRequest(download::DownloadItem* item) {
  if (item->IsTransient() || !item->GetURL().SchemeIsHTTPOrHTTPS() ||
      !item->GetOriginalUrl().SchemeIsHTTPOrHTTPS()) {
    return false;
  }
  switch (item->GetDownloadSource()) {
    case download::DownloadSource::CONTEXT_MENU:
    case download::DownloadSource::TOOLBAR_MENU:
      // Native save-link and new-download commands are explicit actions.
      return true;
    case download::DownloadSource::NAVIGATION:
      if (!item->GetRequestInitiator() &&
          item->GetOriginalUrl().EqualsIgnoringRef(item->GetTabUrl())) {
        return true;
      }
      [[fallthrough]];
    case download::DownloadSource::FROM_RENDERER:
      // A committed page, including one opened by another app, must have
      // its own gesture. Never infer one from a missing Referer header.
      return item->HasUserGesture();
    default:
      return false;
  }
}

bool DownloadController::UseDirectFileSave(download::DownloadItem* item,
                                           const base::FilePath& name) {
  return UserFileDownload(item, name) && !ConfirmFileTypes();
}

bool DownloadController::ShouldRequestFileConfirmation(download::DownloadItem* item) {
  if (item->IsUserConfirmed() || item->IsDangerous() ||
      item->GetDangerType() != download::DOWNLOAD_DANGER_TYPE_NOT_DANGEROUS ||
      item->GetInsecureDownloadStatus() != download::DownloadItem::InsecureDownloadStatus::SAFE) {
    return false;
  }
  const auto name = item->GetFileNameToReportUser();
  return UserFileDownload(item, name) && ConfirmFileTypes() && WarnForFileType(name);
}

bool DownloadController::OfferLinkDownload(WebContents* contents, const GURL& url, bool gesture) {
  TabAndroid* tab = TabAndroid::FromWebContents(contents);
  if (!tab || contents->GetBrowserContext()->IsOffTheRecord()) {
    return false;
  }
  return Java_DownloadController_offerLinkDownload(
      base::android::AttachCurrentThread(), tab->GetJavaObject(), url.spec(), gesture);
}

""" + anchor)


def patch_download_controller_java(text):
    anchor = "public class DownloadController {"
    return once(text, anchor, anchor + """
    @CalledByNative
    private static boolean confirmFileTypes() {
        return new silverpoetry.rainium.platform.DownloadFolders(
                org.chromium.base.ContextUtils.getApplicationContext()).getConfirmFileTypes();
    }

    @CalledByNative
    private static boolean offerLinkDownload(
            @Nullable Tab tab, @JniType("std::string") String url, boolean gesture) {
        if (tab == null || tab.isOffTheRecord()) return false;
        WebContents page = tab.getWebContents();
        if (page == null || page.isDestroyed()) return false;
        var window = page.getTopLevelNativeWindow();
        if (window == null || !(window.getActivity().get()
                instanceof silverpoetry.rainium.source.RainiumActivity activity)) return false;
        var host = activity.rainiumHost();
        if (host == null) return false;
        return host.offerNavigationDownload(tab, page, url, gesture);
    }
""")


def patch_download_route(text):
    # Finishing an ordinary Android attachment must not consume the saved CRX in
    # a desktop off-store installer. Keep webstore and transient tasks untouched.
    anchor = "    scoped_refptr<CrxInstaller> installer("
    text = once(text, anchor, """    if (!item->IsTransient() && item->GetURL().SchemeIsHTTPOrHTTPS() &&
        item->GetFileNameToReportUser().MatchesExtension(FILE_PATH_LITERAL(".crx"))) {
      return true;
    }
""" + anchor)

    anchor = "bool ChromeDownloadManagerDelegate::InterceptDownloadIfApplicable("
    return once(text, anchor, """bool ChromeDownloadManagerDelegate::OfferLinkDownload(
    content::WebContents* contents, const GURL& url, bool gesture) {
  return !profile_->IsOffTheRecord() &&
         DownloadController::OfferLinkDownload(contents, url, gesture);
}

""" + anchor)


def patch_file_type_confirmation(text):
    # Apply the user's preference only where Chromium already accepts a user
    # gesture for this file type. A scan result is never a user confirmation.
    include = '#include "base/android/content_uri_utils.h"'
    text = once(text, include, include + '\n#include "chrome/browser/download/android/download_controller.h"')
    anchor = "  if (result == DownloadConfirmationResult::CONFIRMED_WITH_DIALOG) {"
    # A document provider already reserved the URI. Choosing a location says
    # nothing about the file type and must not create implicit consent.
    text = once(text, anchor, """  if (result == DownloadConfirmationResult::CONFIRMED_WITH_DIALOG &&
      !virtual_path_.IsContentUri()) {""")
    anchor = "  // A danger level of ALLOW_ON_USER_GESTURE is used to label potentially"
    return once(text, anchor, """#if BUILDFLAG(IS_ANDROID)
  if (danger_level == DownloadFileType::ALLOW_ON_USER_GESTURE &&
      insecure_download_status_ == download::DownloadItem::InsecureDownloadStatus::SAFE &&
      download_restriction == policy::DownloadRestriction::NONE &&
      DownloadController::UseDirectFileSave(download_, file_display_name)) {
    return DownloadFileType::NOT_DANGEROUS;
  }
#endif

""" + anchor)


def patch_download_target(text):
    # Android adds a generic APK warning for UNKNOWN even on a direct,
    # user-initiated download. Gate that fallback with the same preference
    # as other file types. Preserve actual verdicts, scans and restrictions.
    anchor = """            IsApkFile(item)) {
          danger_type = download::DOWNLOAD_DANGER_TYPE_DANGEROUS_FILE;"""
    text = once(text, anchor, """            IsApkFile(item)) {
          if ((item->GetDangerType() == download::DOWNLOAD_DANGER_TYPE_MAYBE_DANGEROUS_CONTENT ||
               item->GetDangerType() == download::DOWNLOAD_DANGER_TYPE_NOT_DANGEROUS) &&
              DownloadItemModel(item).GetDangerLevel() == DownloadFileType::NOT_DANGEROUS &&
              item->GetInsecureDownloadStatus() == download::DownloadItem::InsecureDownloadStatus::SAFE &&
              download_prefs_->download_restriction() == policy::DownloadRestriction::NONE &&
              DownloadController::UseDirectFileSave(item, item->GetFileNameToReportUser())) {
            break;
          }
          danger_type = download::DOWNLOAD_DANGER_TYPE_DANGEROUS_FILE;""")
    # Android can also prompt after an explicitly non-dangerous result.
    anchor = "  // Suppress the confirmation dialog when enterprise policy only restricts"
    text = once(text, anchor, """  if (item->GetDangerType() == download::DOWNLOAD_DANGER_TYPE_NOT_DANGEROUS &&
      item->GetInsecureDownloadStatus() == download::DownloadItem::InsecureDownloadStatus::SAFE &&
      download_prefs_->download_restriction() == policy::DownloadRestriction::NONE &&
      DownloadController::UseDirectFileSave(item, item->GetFileNameToReportUser())) {
    return false;
  }

""" + anchor)
    # Request a single opt-in file review only after pending checks and
    # the upstream APK path. No location dialog is required.
    anchor = """#endif  // BUILDFLAG(SAFE_BROWSING_DOWNLOAD_PROTECTION)
  return true;
}

#if BUILDFLAG(IS_ANDROID) && BUILDFLAG(SAFE_BROWSING_DOWNLOAD_PROTECTION)
bool ChromeDownloadManagerDelegate::
    ShouldShowNonDangerousApkSafeBrowsingWarning("""
    text = once(text, anchor, """#if BUILDFLAG(IS_ANDROID)
  if (download_prefs_->download_restriction() == policy::DownloadRestriction::NONE &&
      DownloadController::ShouldRequestFileConfirmation(item) &&
      DownloadController::GetInstance()->ShowDangerousDownloadDialog(item)) {
    return false;
  }
#endif
""" + anchor)
    # Reserve a distinct path up front. Never overwrite an existing file or
    # change an explicit picker, extension conflict action, or managed policy.
    anchor = """  if (base::android::device_info::is_desktop()) {
    action = DownloadPathReservationTracker::UNIQUIFY;
  }"""
    return once(text, anchor, """  if (base::android::device_info::is_desktop() ||
      ((download->HasUserGesture() || DownloadController::IsUserFileRequest(download)) &&
       !download_prefs_->PromptForDownload() &&
       download->GetTargetDisposition() != download::DownloadItem::TARGET_DISPOSITION_PROMPT)) {
    action = DownloadPathReservationTracker::UNIQUIFY;
  }""")


def patch_review_native(text):
    # The controller still owns the file and all verdicts. Only file-type
    # confirmation belongs to the download list. Never approve from a callback
    # for a different verdict, including an out-of-date click after a scan.
    anchor = '#include "components/url_formatter/elide_url.h"'
    text = once(text, anchor, anchor + """
#include "content/public/browser/browser_context.h"
#include "content/public/browser/download_item_utils.h"
""".rstrip())
    text = once(text, "namespace {", """namespace {
struct PendingFileReview : base::SupportsUserData::Data {
  static inline constexpr char kKey = 0;
  explicit PendingFileReview(download::DownloadDangerType type) : verdict(type) {}
  const download::DownloadDangerType verdict;
};

bool ReviewChanged(download::DownloadItem* item) {
  auto* request = static_cast<PendingFileReview*>(
      item->GetUserData(&PendingFileReview::kKey));
  return request &&
         (item->GetState() != download::DownloadItem::IN_PROGRESS ||
          item->IsUserConfirmed() || request->verdict != item->GetDangerType());
}
""")
    text = once(text, "  // Don't show download again if it is already showing or done.", """
  if (ReviewChanged(download_item)) {
    DismissDialog(download_item);
  }
  // Don't show download again if it is already showing or done.""")
    anchor = "  Java_DangerousDownloadDialogBridge_showDialog("
    text = once(text, anchor, """  const auto verdict = download_item->GetDangerType();
  auto* context = content::DownloadItemUtils::GetBrowserContext(download_item);
  if (context && download_item->GetState() == download::DownloadItem::IN_PROGRESS &&
      !download_item->IsUserConfirmed() &&
      (verdict == download::DOWNLOAD_DANGER_TYPE_DANGEROUS_FILE ||
       (verdict == download::DOWNLOAD_DANGER_TYPE_NOT_DANGEROUS &&
        !download_item->IsDangerous()))) {
    download_item->SetUserData(&PendingFileReview::kKey,
                               std::make_unique<PendingFileReview>(verdict));
    Java_DangerousDownloadDialogBridge_reviewFile(
        env, java_object_, download_item->GetGuid(),
        base::UTF8ToUTF16(download_item->GetFileNameToReportUser().value()),
        download_item->GetTotalBytes(), GetDownloadDomain(download_item),
        context->IsOffTheRecord());
    return;
  }
""" + anchor)
    text = once(text, "  if (download_item->IsDone()) {",
                "  if (download_item->IsDone() || ReviewChanged(download_item)) {")
    text = once(text, "    download_items_.erase(iter);", """    download_items_.erase(iter);
    download_item->RemoveUserData(&PendingFileReview::kKey);""")
    text = once(text, "    download_item->RemoveObserver(this);", """    download_item->RemoveObserver(this);
    download_item->RemoveUserData(&PendingFileReview::kKey);""")
    anchor = "  download->RemoveObserver(this);"
    if text.count(anchor) != 2:
        raise ValueError("Unexpected download decision paths")
    return text.replace(anchor, anchor + """
  const bool expired = ReviewChanged(download);
  download->RemoveUserData(&PendingFileReview::kKey);
  if (expired) {
    return;
  }""")


def patch_review_java(text):
    # Downloads are process-scoped. The registry never retains a window, tab,
    # URL, or user profile. Windows detach observers when they close.
    anchor = "public class DangerousDownloadDialogBridge {"
    text = once(text, anchor, anchor + """
    public interface FileObserver {
        void onReview(FileReview item);
        void onWithdraw(String guid);
    }

    private static final Map<String, FileReview> sFiles = new java.util.LinkedHashMap<>();
    private static final ArrayList<FileObserver> sObservers = new ArrayList<>();

    public static final class FileReview {
        private final DangerousDownloadDialogBridge mOwner;
        public final String guid;
        public final String name;
        public final long bytes;
        public final String origin;
        public final boolean privateMode;

        private FileReview(DangerousDownloadDialogBridge owner, String guid, String name,
                long bytes, String origin, boolean privateMode) {
            mOwner = owner;
            this.guid = guid;
            this.name = name;
            this.bytes = bytes;
            this.origin = origin;
            this.privateMode = privateMode;
        }

        public void decide(boolean keep) {
            if (sFiles.get(guid) != this) return;
            mOwner.withdrawFile(guid);
            if (keep) {
                mOwner.onAccepted(guid);
            } else {
                mOwner.onCancel(guid, null);
            }
        }
    }

    public static void attachFileObserver(FileObserver observer) {
        if (sObservers.contains(observer)) return;
        sObservers.add(observer);
        for (FileReview item : new ArrayList<>(sFiles.values())) observer.onReview(item);
    }

    public static void detachFileObserver(FileObserver observer) {
        sObservers.remove(observer);
    }

    @CalledByNative
    private void reviewFile(@JniType("std::string") String guid,
            @JniType("std::u16string") String name, long bytes,
            @JniType("std::u16string") String origin, boolean privateMode) {
        if (sFiles.containsKey(guid)) return;
        FileReview file = new FileReview(this, guid, name, bytes, origin, privateMode);
        sFiles.put(guid, file);
        for (FileObserver observer : new ArrayList<>(sObservers)) observer.onReview(file);
    }

    private void withdrawFile(String guid) {
        FileReview item = sFiles.get(guid);
        if (item == null || item.mOwner != this) return;
        sFiles.remove(guid);
        for (FileObserver observer : new ArrayList<>(sObservers)) observer.onWithdraw(guid);
    }
""")
    anchor = '    public void dismissDialog(@JniType("std::string") String guid) {'
    text = once(text, anchor, anchor + """
        withdrawFile(guid);""")
    anchor = "    private void destroy() {"
    return once(text, anchor, anchor + """
        for (String guid : new ArrayList<>(sFiles.keySet())) withdrawFile(guid);""")


def patch_download_message(text):
    # The window shows live progress and the checked MediaStore completion action.
    # Retain failure, intervention, policy and protection UI.
    key = "protected void showMessage(@UiState int state, DownloadProgressMessageUiData info) {"
    return once(text, key, key + """
        if ("silverpoetry.rainium.source".equals(ContextUtils.getApplicationContext().getPackageName())
                && (state == UiState.DOWNLOADING || info.resultState == ResultState.COMPLETE)) return;""")


def patch_toolbar(text):
    # A browser window has one native extensions view model. The tabbed activity
    # supplies its own task-scoped presenter, including on phone-width windows.
    key = "if (extensionsToolbarStub != null) {"
    return once(text, key, """if (extensionsToolbarStub != null
                && !(mActivity instanceof org.chromium.chrome.browser.ChromeTabbedActivity)) {""")


def patch_promo(text):
    key = "        if (source == DefaultBrowserPromoEntryPoint.FRE) {"
    text = once(text, key, """        if ("silverpoetry.rainium.source".equals(activity.getPackageName())) return false;
""" + key)
    key = "    public void maybeShowDefaultBrowserPromoMessages("
    start = text.index(key)
    end = text.index(" {", start) + 2
    return text[:end] + """
        if ("silverpoetry.rainium.source".equals(context.getPackageName())) return;""" + text[end:]


def patch_window_inputs(text):
    # Keep content and embedder_support independent of the product UI. Returning
    # null declines a request; the Runnable withdraws an accepted one without reply.
    key = '    private static final String TAG = "WindowAndroid";'
    return once(text, key, key + """
    public interface PageInputs {
        @Nullable Runnable chooseOptions(Object document, String[] labels, boolean[] headings,
                boolean[] enabled, boolean multiple, int[] selected,
                java.util.function.Consumer<int @Nullable []> reply);
        @Nullable Runnable chooseTime(String kind, double value, double min, double max, double step,
                double[] values, String[] labels, java.util.function.Consumer<@Nullable Double> reply);
        @Nullable Runnable chooseColor(int initial, int[] colors, String[] labels,
                java.util.function.IntConsumer reply);
    }
""")


def patch_select_input(text):
    key = "        if (DeviceFormFactor.isNonMultiDisplayContextOnTablet(context)"
    text = once(text, key, """        var window = mWebContents.getTopLevelNativeWindow();
        if (window != null && window.getActivity().get() instanceof WindowAndroid.PageInputs host) {
            boolean[] headings = new boolean[items.length];
            boolean[] selectable = new boolean[items.length];
            for (int i = 0; i < items.length; i++) {
                headings[i] = popupItems.get(i).isGroupHeader();
                selectable[i] = !headings[i] && popupItems.get(i).isEnabled();
            }
            mPopupView = new Ui() {
                private @Nullable Runnable mWithdraw;
                @Override public void show() {
                    mWithdraw = host.chooseOptions(mWebContents, items, headings, selectable,
                            multiple, selectedIndices, picked -> {
                                if (mPopupView == this) selectMenuItems(picked);
                            });
                    if (mWithdraw == null) selectMenuItems(null);
                }
                @Override public void hide(boolean notify) {
                    if (mWithdraw != null) mWithdraw.run();
                    mWithdraw = null;
                    if (notify && mPopupView == this) selectMenuItems(null);
                }
            };
        } else if (DeviceFormFactor.isNonMultiDisplayContextOnTablet(context)""")
    return once(text, "        mNativeSelectPopup = 0;", """        mNativeSelectPopup = 0;
        hideWithoutCancel();""")


def patch_date_input(text):
    key = "    private final InputActionDelegate mInputActionDelegate;"
    text = once(text, key, key + "\n    private @Nullable Runnable mWithdrawPicker;")
    key = "        dismissDialog();\n        if (suggestions == null) {"
    text = once(text, key, """        dismissDialog();
        if (org.chromium.base.ContextUtils.activityFromContext(mContext)
                instanceof org.chromium.ui.base.WindowAndroid.PageInputs host) {
            String kind = switch (type) {
                case TextInputType.DATE -> "DATE";
                case TextInputType.DATE_TIME, TextInputType.DATE_TIME_LOCAL -> "DATE_TIME";
                case TextInputType.TIME -> "TIME";
                case TextInputType.MONTH -> "MONTH";
                case TextInputType.WEEK -> "WEEK";
                default -> "";
            };
            int count = suggestions == null ? 0 : suggestions.length;
            double[] values = new double[count];
            String[] labels = new String[count];
            if (suggestions != null) {
                for (int i = 0; i < count; i++) {
                    var item = suggestions[i];
                    values[i] = item.value();
                    labels[i] = item.label().isEmpty() ? item.localizedValue() : item.label();
                }
            }
            mWithdrawPicker = host.chooseTime(kind, value, min, max, step, values, labels, picked -> {
                mWithdrawPicker = null;
                if (picked == null) mInputActionDelegate.cancelDateTimeDialog();
                else mInputActionDelegate.replaceDateTime(picked);
            });
            if (mWithdrawPicker == null) mInputActionDelegate.cancelDateTimeDialog();
            return;
        }
        if (suggestions == null) {""")
    key = "    public void dismissDialog() {"
    return once(text, key, key + """
        if (mWithdrawPicker != null) {
            mWithdrawPicker.run();
            mWithdrawPicker = null;
        }""")


def patch_color_input(text):
    key = "    private final HtmlColorPickerCoordinator mHtmlColorPickerCoordinator;"
    text = once(text, key, key + """
    private final WindowAndroid.@Nullable PageInputs mInputHost;
    private final java.util.ArrayList<Integer> mColors = new java.util.ArrayList<>();
    private final java.util.ArrayList<String> mLabels = new java.util.ArrayList<>();
    private @Nullable Runnable mWithdrawPicker;
    private void withdrawPicker() {
        if (mWithdrawPicker != null) mWithdrawPicker.run();
        mWithdrawPicker = null;
    }""")
    key = "        mNativeColorPicker = nativeColorPicker;"
    text = once(text, key, key + """
        mInputHost = ContextUtils.activityFromContext(context) instanceof WindowAndroid.PageInputs host
                ? host : null;""")
    key = "    private void detach() {"
    text = once(text, key, key + "\n        withdrawPicker();")
    key = "        mHtmlColorPickerCoordinator.show(initialColor);"
    text = once(text, key, """        if (mInputHost != null) {
            withdrawPicker();
            int[] colors = new int[mColors.size()];
            for (int i = 0; i < colors.length; i++) colors[i] = mColors.get(i);
            mWithdrawPicker = mInputHost.chooseColor(initialColor, colors, mLabels.toArray(new String[0]),
                    color -> {
                        mWithdrawPicker = null;
                        onDialogDismissed(color);
                    });
            if (mWithdrawPicker == null) onDialogDismissed(initialColor);
            return;
        }
""" + key)
    key = "        mHtmlColorPickerCoordinator.close();"
    text = once(text, key, """        if (mInputHost != null) {
            withdrawPicker();
            return;
        }
""" + key)
    key = "        if (mHtmlColorPickerCoordinator != null) {"
    return once(text, key, """        if (mInputHost != null) {
            mColors.add(color);
            mLabels.add(label);
            return;
        }
""" + key)


def patch_site_login(text):
    # The challenge, credential matching and response stay in ChromeHttpAuthHandler.
    key = "    private @Nullable LoginPrompt mLoginPrompt;"
    text = once(text, key, key + """
    private silverpoetry.rainium.source.@Nullable PageDialogs mPageLogin;
    private void withdrawPageLogin() {
        var dialog = mPageLogin;
        mPageLogin = null;
        if (dialog != null) dialog.withdraw();
    }""")
    key = "        GURL autofillUrl = null;"
    text = once(text, key, """        if (activity instanceof silverpoetry.rainium.source.RainiumActivity window) {
            var host = window.rainiumHost();
            var dialog = host == null ? null : host.pageDialogs();
            if (dialog == null || !dialog.authenticate(tab, messageBody, (user, secret) -> {
                mPageLogin = null;
                if (user == null || secret == null) cancel();
                else proceed(user, secret);
            })) {
                cancel();
                return;
            }
            mPageLogin = dialog;
            dialog.suggest(mAutofillUsername, mAutofillPassword);
            mAutofillUsername = null;
            mAutofillPassword = null;
            return;
        }
""" + key)
    text = once(text, "        return mLoginPrompt != null && mLoginPrompt.isShowing();",
                "        return mPageLogin != null || (mLoginPrompt != null && mLoginPrompt.isShowing());")
    for key in ("    private void closeDialog() {", "    private void onNativeDestroyed() {",
                "    public void cancel() {"):
        text = once(text, key, key + "\n        withdrawPageLogin();")
    key = "        mAutofillUsername = username;"
    return once(text, key, """        if (mPageLogin != null) {
            mPageLogin.suggest(username, password);
            return;
        }
""" + key)


def patch_usb_picker(text):
    key = "    ItemChooserDialog mItemChooserDialog;"
    text = once(text, key, key + "\n    private silverpoetry.rainium.source.@Nullable PageDialogs mPageUsb;")
    key = "        dialog.show(activity, origin, securityLevel);"
    text = once(text, key, """        if (activity instanceof silverpoetry.rainium.source.RainiumActivity window) {
            var host = window.rainiumHost();
            var presenter = host == null ? null : host.pageDialogs();
            if (presenter == null || !presenter.usb(origin, dialog::onItemSelected)) {
                nativeUsbChooserDialogPtr.release();
                dialog.mNativeUsbChooserDialogPtr = null;
                return null;
            }
            dialog.mPageUsb = presenter;
            return dialog;
        }
""" + key)
    for original, call in (("setIdleState()", "usbReady()"),
                           ("addOrUpdateItem(deviceId, deviceName)", "usbAdd(deviceId, deviceName)"),
                           ("removeItemFromList(deviceId)", "usbRemove(deviceId)"),
                           ("dismiss()", "withdraw()")):
        key = f"        mItemChooserDialog.{original};"
        text = once(text, key, f"        if (mPageUsb != null) mPageUsb.{call};\n        else mItemChooserDialog.{original};")
    return text


def patch_app_navigation(text):
    # The host gets only a sanitized candidate set after Chromium has validated
    # the navigation chain. It supplies the one async answer, including private
    # browsing and missing handlers. Other Chromium clients are unchanged.
    header = "public class ExternalNavigationHandler implements ExternalNavigationHelper {"
    text = once(text, header, header + """
    public interface AppLinkHandler {
        OverrideUrlLoadingResult offerAppLink(ExternalNavigationParams params, Intent intent,
                List<ResolveInfo> matches, GURL fallback);
    }
""")
    # Do not let an ignored or unresolvable intent invoke WebAPK / market as
    # a second external launch. Rainium offers a validated web alternative itself.
    text = once(text, "        if (browserFallbackUrl.isEmpty()) {",
                "        if (this instanceof AppLinkHandler || browserFallbackUrl.isEmpty()) {")
    key = "        if (resolvingInfos.get().isEmpty()) {\n            return handleUnresolvableIntent("
    text = once(text, key, """        if (this instanceof AppLinkHandler && isExternalProtocol) {
            if (navigationChainResult != NavigationChainResult.ALLOWED) {
                return OverrideUrlLoadingResult.forNoOverride();
            }
            if (resolvingInfos.get().isEmpty()) {
                return ((AppLinkHandler) this).offerAppLink(
                        params, targetIntent, resolvingInfos.get(), browserFallbackUrl);
            }
        }
""" + key)
    # Credential warnings are security interstitials. Preserve Chromium's own
    # handling, and never let a remembered ordinary grant skip them.
    key = "        boolean intentHasExtras =\n                targetIntent.getExtras() != null && !targetIntent.getExtras().isEmpty();"
    return once(text, key, """        if (this instanceof AppLinkHandler handler
                && !isDigitalCredentialsIntent(params.getUrl(), targetIntent)) {
            return handler.offerAppLink(params, targetIntent, resolvingInfos.get(), browserFallbackUrl);
        }
""" + key)


def patch_js_dialog(text):
    # Keep upstream dialog types, origin labels, native ownership and dismissal.
    # A missing presenter falls back to the upstream modal for non-tabbed windows.
    key = "    private final String mTitle;"
    text = once(text, key, """    public interface Presentation {
        String input();
        void withdraw();
    }

    public interface Response {
        void answer(@Nullable Boolean accepted, String input, boolean suppress);
    }

    public interface Presenter {
        @Nullable Presentation presentScriptDialog(String title, String message,
                @Nullable String input, String positive, String negative,
                boolean canSuppress, Response response);
    }

    protected @Nullable Presentation mPresentation;

""" + key)
    key = "        assert manager != null;"
    text = once(text, key, key + """
        if (context instanceof Presenter presenter) {
            mPresentation = presenter.presentScriptDialog(mTitle, mMessage, mDefaultPromptText,
                    context.getString(mPositiveButtonTextId),
                    mNegativeButtonTextId == 0 ? "" : context.getString(mNegativeButtonTextId),
                    mShouldShowSuppressCheckBox, (accepted, input, suppress) -> {
                        if (mPresentation == null) return;
                        mPresentation = null;
                        if (Boolean.TRUE.equals(accepted)) accept(input, suppress);
                        else cancel(accepted != null, suppress);
                    });
            if (mPresentation == null) cancel(false, false);
            return;
        }""")
    key = "    protected void dismiss(@DialogDismissalCause int dismissalCause) {"
    return once(text, key, key + """
        if (mPresentation != null) {
            mPresentation.withdraw();
            mPresentation = null;
            return;
        }""")


def patch_js_tab(text):
    key = "    private String getUserInput() {"
    return once(text, key, key + """
        if (mPresentation != null) return mPresentation.input();""")


# Use the Android extensions module that already owns the profile, JNI
# conversions and Chromium's install dialog. No web-exposed API is added.
EXTENSION_UTIL = "chrome/browser/ui/android/extensions/java/src/org/chromium/chrome/browser/ui/extensions/ExtensionUtilBridge.java"
EXTENSION_NATIVE = "chrome/browser/ui/android/extensions/extension_util_bridge.cc"
OVERRIDE_DIALOG = "chrome/browser/ui/extensions/settings_overridden_dialog.cc"
INSTALL_SUCCESS = "chrome/browser/extensions/extension_install_prompt.cc"
INSTALL_ANDROID = "chrome/browser/ui/android/extensions/extension_install_dialog_view_android.cc"
INSTALL_JAVA = EXTENSION_UTIL.replace("ExtensionUtilBridge", "ExtensionInstallDialogBridge")
EXTENSION_PREFS = "extensions/browser/extension_prefs.cc"
EXTENSION_UPDATER = "chrome/browser/extensions/updater/extension_updater.cc"


def patch_auto_updates(text):
    # The window checks installed store items without downloading CRXs. Keep the
    # native installer for explicit requests, policy, repair and component work.
    key = "    // Note: If an extension is both installed and pending, but can't use"
    return once(text, key, """    if (is_full_check && params.fetch_priority == DownloadFetchPriority::kBackground &&
        extension && !pending_info && !is_corrupt_reinstall &&
        extension->location() == mojom::ManifestLocation::kInternal &&
        extension->is_extension() &&
        !ExtensionManagementFactory::GetForBrowserContext(profile_)->IsUpdateUrlOverridden(id)) {
      continue;
    }

""" + key)




NTP_PROMPT = "chrome/browser/ui/extensions/settings_overridden_params_providers.cc"


def patch_ntp_prompt(text):
    # Rainium's default new tab is LocalHome, regardless of the native
    # search provider. Keep the localized confirmation and both choices.
    return once(text, "default_ntp_is_secondary && GoogleIsDefaultSearchProvider(profile);",
                "default_ntp_is_secondary && GoogleIsDefaultSearchProvider(profile) &&\n"
                "      !BUILDFLAG(IS_ANDROID);")


BUNDLE_CHECK = "chrome/browser/extensions/extension_safety_check_utils.cc"
BUNDLE_API = "chrome/browser/extensions/extension_safety_check_utils.h"
BUNDLE_LOCATION = "chrome/browser/extensions/api/developer_private/extension_info_generator.cc"


def patch_bundle_origin(text, identities):
    # Only the off-store origin test consumes the APK's own registry. No
    # changes to the warning priority, blocklist, policy or user preferences.
    key = "namespace ExtensionSafetyCheckUtils {"
    text = once(text, key, key + """

bool IsRainiumDefault(const Extension& extension) {
  if (!extension.was_installed_by_default() || extension.was_installed_by_oem() ||
      extension.location() != mojom::ManifestLocation::kInternal) {
    return false;
  }
  return """ + identities + """;
}
""")
    key = "  // Leave command-line extensions out for now"
    return once(text, key, """  // APK defaults have a known non-store source, including while disabled.
  if (ExtensionSafetyCheckUtils::IsRainiumDefault(extension)) {
    return false;
  }
""" + key)


def patch_bundle_location(text):
    key = "  } else if (extension.was_installed_by_default() &&"
    return once(text, key, """  } else if (ExtensionSafetyCheckUtils::IsRainiumDefault(extension)) {
    info.location = developer::Location::kInstalledByDefault;
""" + key)


HISTORY_TAB = "chrome/browser/history/history_tab_helper.cc"


def patch_history_tab(text):
    # The profile decision precedes history insertion and chrome.history.onVisited.
    key = "void HistoryTabHelper::DidFinishNavigation("
    text = once(text, key, """bool RainiumRecordNavigation(history::HistoryService*, const GURL&);

""" + key)
    key = "  UpdateHistoryForNavigation(add_page_args);"
    text = once(text, key, """  if (auto* service = GetHistoryService()) {
    if (!RainiumRecordNavigation(service, add_page_args.url)) {
      return;
    }
    for (const auto& redirect : add_page_args.redirects) {
      if (redirect != add_page_args.url && !RainiumRecordNavigation(service, redirect)) {
        add_page_args.redirects.clear();
        break;
      }
    }
  }
""" + key)
    return once(text, "    if (hs) {\n      hs->SetPageTitle(",
                "    if (hs && RainiumRecordNavigation(hs, entry->GetVirtualURL())) {\n      hs->SetPageTitle(")


def patch_extension_util(text):
    text = once(text, "import org.chromium.base.ContentUriUtils;",
                "import org.chromium.base.Callback;\nimport org.chromium.base.ContentUriUtils;")
    key = "    @NativeMethods\n    interface Natives {"
    return once(text, key, """    public static List<String> updateSources(Profile profile) {
        return ExtensionUtilBridgeJni.get().updateSources(profile);
    }

    public static boolean requestUpdate(Profile profile, String id, String version,
            String store, Callback<String> done) {
        return ExtensionUtilBridgeJni.get().requestUpdate(profile, id, version, store, done);
    }

    public interface LibraryObserver {
        boolean recordNavigation(String url);
        void added(String url, String title, long time);
        void removed(List<String> urls, long start, long end);
    }

    @CalledByNative
    private static boolean recordNavigation(LibraryObserver observer, @JniType("std::string") String url) {
        return observer.recordNavigation(url);
    }

    @CalledByNative
    private static void visitAdded(LibraryObserver observer, @JniType("std::string") String url,
            @JniType("std::u16string") String title, long time) {
        observer.added(url, title, time);
    }

    @CalledByNative
    private static void visitsRemoved(LibraryObserver observer,
            @JniType("std::vector<std::string>") List<String> urls, long start, long end) {
        observer.removed(urls, start, end);
    }

    public static long watchHistory(Profile profile, LibraryObserver observer) {
        return ExtensionUtilBridgeJni.get().watchHistory(profile, observer);
    }

    public static void stopWatching(long token) {
        ExtensionUtilBridgeJni.get().stopWatching(token);
    }

    public static void forgetVisits(long token, List<String> urls) {
        ExtensionUtilBridgeJni.get().forgetVisits(token, urls);
    }

    public static void importVisits(long token, List<String> urls, List<String> titles, long[] times,
            Runnable finished) {
        ExtensionUtilBridgeJni.get().importVisits(token, urls, titles, times, finished);
    }

    public static List<String> extensionInventory(Profile profile) {
        return ExtensionUtilBridgeJni.get().extensionInventory(profile);
    }

    public static String optionsUrl(Profile profile, String id, String version) {
        return ExtensionUtilBridgeJni.get().optionsUrl(profile, id, version);
    }

    public static boolean changeExtension(Profile profile, String id, String version, String command) {
        return ExtensionUtilBridgeJni.get().changeExtension(profile, id, version, command);
    }

    public static List<String> privateExtensions(Profile profile) {
        return ExtensionUtilBridgeJni.get().privateExtensions(profile);
    }

    public static boolean setPrivateAccess(Profile profile, String id, String version, boolean enable) {
        return ExtensionUtilBridgeJni.get().setPrivateAccess(profile, id, version, enable);
    }

    public static boolean privateActionAllowed(Profile profile, String id) {
        return ExtensionUtilBridgeJni.get().privateActionAllowed(profile, id);
    }

    public static void ensureBundledActions(Profile profile) {
        ExtensionUtilBridgeJni.get().ensureBundledActions(profile);
    }

    public static String newTabOverride(Profile profile) {
        return ExtensionUtilBridgeJni.get().newTabOverride(profile);
    }

    public static int installedState(Profile profile, String id) {
        return ExtensionUtilBridgeJni.get().installedState(profile, id);
    }

    public static void installPackage(
            WebContents page, String id, String path, boolean local, Callback<String> done) {
        ExtensionUtilBridgeJni.get().installPackage(page, id, path, local, done);
    }

""" + key + """
        @JniType("std::vector<std::string>") List<String> updateSources(
                @JniType("Profile*") Profile profile);
        boolean requestUpdate(@JniType("Profile*") Profile profile, @JniType("std::string") String id,
                @JniType("std::string") String version, @JniType("std::string") String store,
                @JniType("base::OnceCallback<void(const base::android::JavaRef<jobject>&)>")
                        Callback<String> done);
        long watchHistory(@JniType("Profile*") Profile profile, LibraryObserver observer);
        void stopWatching(long token);
        void forgetVisits(long token, @JniType("std::vector<std::string>") List<String> urls);
        void importVisits(long token, @JniType("std::vector<std::string>") List<String> urls,
                @JniType("std::vector<std::u16string>") List<String> titles,
                @JniType("std::vector<int64_t>") long[] times, @JniType("base::OnceClosure") Runnable finished);
        @JniType("std::vector<std::string>") List<String> extensionInventory(
                @JniType("Profile*") Profile profile);
        @JniType("std::string") String optionsUrl(@JniType("Profile*") Profile profile,
                @JniType("std::string") String id, @JniType("std::string") String version);
        boolean changeExtension(@JniType("Profile*") Profile profile, @JniType("std::string") String id,
                @JniType("std::string") String version, @JniType("std::string") String command);
        @JniType("std::vector<std::string>") List<String> privateExtensions(
                @JniType("Profile*") Profile profile);
        boolean setPrivateAccess(@JniType("Profile*") Profile profile,
                @JniType("std::string") String id, @JniType("std::string") String version, boolean enable);
        boolean privateActionAllowed(@JniType("Profile*") Profile profile, @JniType("std::string") String id);
        void ensureBundledActions(@JniType("Profile*") Profile profile);

        @JniType("std::string") String newTabOverride(@JniType("Profile*") Profile profile);

        int installedState(@JniType("Profile*") Profile profile, @JniType("std::string") String id);

        void installPackage(
                @JniType("content::WebContents*") WebContents page,
                @JniType("std::string") String id,
                @JniType("std::string") String path, boolean local,
                @JniType("base::OnceCallback<void(const base::android::JavaRef<jobject>&)>")
                        Callback<String> done);
""")


def patch_override(text):
    # Keep Chromium's controller, including all three distinct outcomes.
    key = "void ShowSettingsOverriddenDialog("
    text = once(text, key, """bool HasRainiumOverrideWindow(gfx::NativeWindow parent);
void ShowRainiumOverride(gfx::NativeWindow parent, const std::u16string& title,
                         const std::u16string& message, const std::u16string& restore,
                         const std::u16string& keep, base::OnceCallback<void(int)> done);

""" + key)
    key = "  auto dialog_delegate_unique ="
    return once(text, key, """  if (HasRainiumOverrideWindow(parent)) {
    ShowRainiumOverride(parent, show_params.dialog_title, show_params.message,
        l10n_util::GetStringUTF16(IDS_EXTENSION_SETTINGS_OVERRIDDEN_DIALOG_CHANGE_IT_BACK),
        l10n_util::GetStringUTF16(IDS_EXTENSION_SETTINGS_OVERRIDDEN_DIALOG_KEEP_IT),
        base::BindOnce([](std::unique_ptr<SettingsOverriddenDialogController> owner, int result) {
          owner->HandleDialogResult(result == 1 ? DialogResult::kChangeSettingsBack :
                                    result == 2 ? DialogResult::kKeepNewSettings :
                                                  DialogResult::kDialogDismissed);
        }, std::move(controller)));
    return;
  }

""" + key)


def patch_install_scope(text):
    key = '#include "ui/android/window_android.h"'
    text = once(text, key, '#include "base/android/callback_android.h"\n#include "base/android/jni_string.h"\n' + key)
    key = "DEFINE_JNI(ExtensionInstallDialogBridge)"
    text = once(text, key, """namespace extensions {
bool HasRainiumOverrideWindow(gfx::NativeWindow parent) {
  return parent && Java_ExtensionInstallDialogBridge_canPresentOverride(
      base::android::AttachCurrentThread(), parent);
}

void ShowRainiumOverride(gfx::NativeWindow parent, const std::u16string& title,
                         const std::u16string& message, const std::u16string& restore,
                         const std::u16string& keep, base::OnceCallback<void(int)> done) {
  JNIEnv* env = base::android::AttachCurrentThread();
  Java_ExtensionInstallDialogBridge_showOverride(env, parent, title, message, restore, keep,
      base::android::ToJniCallback(env, std::move(done)));
}
}  // namespace extensions

""" + key)
    key = '#include "extensions/common/extension.h"'
    text = once(text, key, key + """
#include "extensions/common/manifest_handlers/permissions_parser.h"
#include "extensions/common/permissions/permission_set.h"
#include "extensions/common/manifest_handlers/incognito_info.h" """.rstrip())
    key = "  Java_ExtensionInstallDialogBridge_buildDialog("
    return once(text, key, """  const auto* extension = prompt_->extension();
  if (extension && extension->is_extension() && !prompt_->requires_parent_permission() &&
      (prompt_->type() == InstallPromptData::INSTALL_PROMPT ||
       prompt_->type() == InstallPromptData::PERMISSIONS_PROMPT ||
       prompt_->type() == InstallPromptData::RE_ENABLE_PROMPT) &&
      !prompt_->GetAcceptButtonLabel().empty()) {
    const auto& required = PermissionsParser::GetRequiredPermissions(extension);
    const bool additional = prompt_->type() == InstallPromptData::PERMISSIONS_PROMPT;
    auto apis = required.GetAPIsAsStrings();
    std::vector<std::string> sites;
    if (additional) {
      // Only show Chromium's actual incremental warnings in a runtime prompt.
      apis.clear();
    } else {
      for (const auto& pattern : required.effective_hosts())
        sites.push_back(pattern.GetAsString());
    }
    Java_ExtensionInstallDialogBridge_installScope(
        env, java_object_, web_contents_ ? web_contents_->GetJavaWebContents()
                                        : base::android::ScopedJavaLocalRef<jobject>(),
        extension->id(), extension->VersionString(),
        std::vector<std::string>(apis.begin(), apis.end()), sites,
        !additional && IncognitoInfo::IsIncognitoAllowed(extension));
  }
""" + key)


def patch_install_dialog(text):
    # Reuse the original JNI response and site-withholding control. The
    # enterprise, re-enable and optional runtime permission flows stay intact.
    key = "import org.chromium.ui.UiUtils;"
    text = once(text, key, "import org.chromium.base.Callback;\nimport org.chromium.content_public.browser.WebContents;\n" + key)
    key = "    private final Context mContext;"
    text = once(text, key, key + """
    public interface Presenter {
        boolean presentOverride(String title, String message, String restore, String keep,
                org.chromium.base.Callback<Integer> reply);
        boolean presentInstall(org.chromium.content_public.browser.@Nullable WebContents source,
                String id, String version, Bitmap icon, String title, String positive, String negative,
                String[] apis, String[] sites, java.util.List<String> warnings, boolean withhold,
                boolean supportsPrivate, long guard, java.util.function.BiConsumer<Boolean, Boolean> respond);
    }
    @CalledByNative
    private static boolean canPresentOverride(@JniType("ui::WindowAndroid*") WindowAndroid window) {
        return window.getActivity().get() instanceof Presenter;
    }

    @CalledByNative
    private static void showOverride(@JniType("ui::WindowAndroid*") WindowAndroid window,
            @JniType("std::u16string") String title, @JniType("std::u16string") String message,
            @JniType("std::u16string") String restore, @JniType("std::u16string") String keep,
            Callback<Integer> reply) {
        if (!(window.getActivity().get() instanceof Presenter host)
                || !host.presentOverride(title, message, restore, keep, reply)) reply.onResult(0);
    }

    private org.chromium.content_public.browser.@Nullable WebContents mSource;
    private String mExtensionId = "";
    private String mExtensionVersion = "";
    private String[] mApis = new String[0];
    private String[] mSites = new String[0];
    private boolean mSupportsPrivate;
    private final java.util.List<String> mWarnings = new java.util.ArrayList<>();
    private @Nullable Bitmap mInstallIcon;
    private String mTitle = "";
    private String mPositive = "";
    private String mNegative = "";

    @CalledByNative
    private void installScope(@Nullable WebContents source,
            @JniType("std::string") String id, @JniType("std::string") String version,
            @JniType("std::vector<std::string>") String[] apis,
            @JniType("std::vector<std::string>") String[] sites, boolean supportsPrivate) {
        mSource = source;
        mExtensionId = id;
        mExtensionVersion = version;
        mApis = apis;
        mSites = sites;
        mSupportsPrivate = supportsPrivate;
    }
""")
    key = "        Drawable iconDrawable = new BitmapDrawable(mContext.getResources(), iconBitmap);"
    text = once(text, key, """        mInstallIcon = iconBitmap;
        mTitle = title;
        mPositive = acceptButtonLabel;
        mNegative = cancelButtonLabel;
""" + key)
    key = "        // Add the permissions heading."
    text = once(text, key, r"""        for (int i = 0; i < permissionsText.length; i++) {
            String warning = permissionsText[i];
            if (!permissionsVisibleDetails[i].isEmpty()) warning += "\n" + permissionsVisibleDetails[i];
            if (!permissionsDetails[i].isEmpty()) warning += "\n" + permissionsDetails[i];
            mWarnings.add(warning);
        }
""" + key)
    key = "        mModalDialogManager.showDialog(mDialogModel, ModalDialogManager.ModalDialogType.TAB);"
    return once(text, key, """        if (mContext instanceof Presenter presenter && !mExtensionId.isEmpty()
                && mJustificationInputText == null && mInstallIcon != null) {
            PropertyModel model = mDialogModel;
            boolean showing = presenter.presentInstall(mSource, mExtensionId, mExtensionVersion,
                    mInstallIcon, mTitle, mPositive, mNegative, mApis, mSites, mWarnings,
                    mOnClickRadioButton != null, mSupportsPrivate, UiUtils.PROMPT_INPUT_PROTECTION_SHORT_DELAY_MS,
                    (accepted, withhold) -> {
                        if (mNative == null) return;
                        if (mOnClickRadioButton != null) mOnClickRadioButton.setChecked(withhold);
                        onDismiss(model, accepted ? DialogDismissalCause.POSITIVE_BUTTON_CLICKED
                                                  : DialogDismissalCause.NEGATIVE_BUTTON_CLICKED);
                    });
            if (!showing) onDismiss(model, DialogDismissalCause.NEGATIVE_BUTTON_CLICKED);
            return;
        }
""" + key)


def patch_private_extensions(text):
    # The former master switch was never consent to run *all* extensions.
    # Start inheritance off. The explicit Chromium choice always wins.
    text = once(text, "  registry->RegisterDictionaryPref(pref_names::kExtensions);",
                '  registry->RegisterBooleanPref("rainium.private_extensions_default", false);\n'
                "  registry->RegisterDictionaryPref(pref_names::kExtensions);")
    text = once(text, "  return ReadPrefAsBooleanAndReturn(extension_id, kPrefIncognitoEnabled);",
                """  bool saved = false;
  if (ReadPrefAsBoolean(extension_id, kPrefIncognitoEnabled, &saved))
    return saved;
  return GetExtensionPref(extension_id) != nullptr &&
         prefs_->GetBoolean("rainium.private_extensions_default");""")
    return once(text, """  if (!IsolatedModeReplacesIncognito()) {
    extension_pref_value_map_->SetExtensionIncognitoState(extension_id,
                                                          enabled);""",
                """  if (!IsolatedModeReplacesIncognito()) {
    extension_pref_value_map_->SetExtensionIncognitoState(
        extension_id, IsIncognitoEnabled(extension_id));""")


def patch_extension_prefs(text):
    # The uninstaller deletes the files immediately. Do not let a killed
    # Android process leave a stale registry entry for a missing directory.
    anchor = "  DeleteExtensionPrefs(extension_id);\n}\n\nstd::string ExtensionPrefs::GetVersionString("
    return once(text, anchor, anchor.replace(
        "\n}", "\n  prefs_->CommitPendingWrite();\n}"))


def patch_extension_native(text):
    key = '#include "base/android/jni_android.h"'
    text = once(text, key, """#include "base/android/callback_android.h"
#include "base/functional/bind.h"
#include "chrome/browser/extensions/extension_install_prompt.h"
#include "chrome/browser/extensions/extension_url_overrides.h"
#include "base/android/path_utils.h"
#include "extensions/browser/crx_installer.h"
#include "extensions/browser/extension_prefs.h"
#include "extensions/browser/extension_registry.h"
#include "extensions/browser/install/crx_install_error.h"
#include "extensions/browser/install_prompt_data.h"
""" + key)
    key = "DEFINE_JNI(ExtensionUtilBridge)"
    return once(text, key, """static std::string JNI_ExtensionUtilBridge_NewTabOverride(
    JNIEnv* env, Profile* profile) {
  GURL destination("chrome://newtab/");
  if (!profile || profile->IsOffTheRecord() ||
      !ExtensionUrlOverrides::HandleChromeURLOverride(&destination, profile) ||
      !destination.SchemeIs("chrome-extension")) {
    return {};
  }
  return destination.spec();
}

static int32_t JNI_ExtensionUtilBridge_InstalledState(
    JNIEnv* env, Profile* profile, const std::string& id) {
  if (!profile || profile->IsOffTheRecord()) {
    return -1;
  }
  auto* registry = extensions::ExtensionRegistry::Get(profile);
  if (!registry) {
    return -1;
  }
  if (registry->enabled_extensions().Contains(id)) {
    return 1;
  }
  return registry->GetInstalledExtension(id) ? 2 : 0;
}

static void JNI_ExtensionUtilBridge_InstallPackage(
    JNIEnv* env, content::WebContents* page, const std::string& id,
    const std::string& path, bool local,
    base::OnceCallback<void(const base::android::JavaRef<jobject>&)> done) {
  using extensions::CrxInstaller;
  using extensions::CrxInstallError;
  using extensions::CrxInstallErrorDetail;
  using extensions::CrxInstallErrorType;
  using extensions::InstallPromptData;
  Profile* profile = page && !page->IsBeingDestroyed()
                         ? Profile::FromBrowserContext(page->GetBrowserContext())
                         : nullptr;
  const base::FilePath source(path);
  if (JNI_ExtensionUtilBridge_InstalledState(env, profile, id) != 0 ||
      !source.IsAbsolute() || source.ReferencesParent()) {
    std::move(done).Run(base::android::ConvertUTF8ToJavaString(env, "changed"));
    return;
  }
  base::FilePath cache;
  bool permitted = local
      ? (base::android::GetCacheDirectory(&cache) && source.DirName() == cache &&
         source.BaseName().value().starts_with("local-") && source.MatchesExtension(".crx"))
      : (page->GetLastCommittedURL().SchemeIs("https") &&
         page->GetLastCommittedURL().host() == "microsoftedge.microsoft.com");
  if (!permitted) {
    std::move(done).Run(base::android::ConvertUTF8ToJavaString(env, "changed"));
    return;
  }
  // The user explicitly chose the browser's extension manager. Use the same
  // signed-file installer and permission dialog as a CRX dropped on that page.
  auto prompt = std::make_unique<ExtensionInstallPrompt>(
      page, std::make_unique<InstallPromptData>(InstallPromptData::UNSET_PROMPT_TYPE));
  prompt->SetSkipPostInstallUI(true);
  auto installer = CrxInstaller::Create(profile, std::move(prompt));
  installer->set_expected_id(id);
  installer->set_delete_source(true);
  installer->set_error_on_unsupported_requirements(true);
  installer->set_off_store_install_allow_reason(
      CrxInstaller::OffStoreInstallAllowedFromSettingsPage);
  installer->set_install_immediately(true);
  installer->AddInstallerCallback(base::BindOnce(
      [](base::WeakPtr<Profile> owner, std::string key, bool from_file,
         base::OnceCallback<void(const base::android::JavaRef<jobject>&)> notify,
         const std::optional<CrxInstallError>& error) {
        if (!error && owner && extensions::ExtensionRegistry::Get(owner.get())->GetInstalledExtension(key)) {
          extensions::ExtensionPrefs::Get(owner.get())->UpdateExtensionPref(
              key, "rainium_install_source", base::Value(from_file ? "local" : "edge"));
        }
        std::u16string result;
        if (error) {
          if (error->type() == CrxInstallErrorType::OTHER &&
              (error->detail() == CrxInstallErrorDetail::USER_CANCELED ||
               error->detail() == CrxInstallErrorDetail::USER_ABORTED)) {
            result = u"cancel";
          } else {
            result = error->message().empty() ? u"failed" : error->message();
          }
        }
        std::move(notify).Run(base::android::ConvertUTF16ToJavaString(
            base::android::AttachCurrentThread(), result));
      }, profile->GetWeakPtr(), id, local, std::move(done)));
  installer->InstallCrx(source);
}

""" + key)


def patch_edge_java(text):
    key = "    @NativeMethods\n    interface Natives {"
    return once(text, key, """    public static void videoSurface(Tab tab, int videoId, boolean presenting, Callback<long @Nullable []> callback) {
        TabContentManagerJni.get().videoSurface(tab, videoId, presenting, callback);
    }

    public static boolean presentVideo(Object output, Object window, long[] id,
            int width, int height, boolean attach) {
        return TabContentManagerJni.get().presentVideo(output, window, id, width, height, attach);
    }

    public static void readVideoBackdrop(Object window, int width, int height,
            Callback<@Nullable Bitmap> callback) {
        TabContentManagerJni.get().readVideoBackdrop(window, width, height, callback);
    }

    public static void confirmDocumentScroll(Tab tab, Callback<Boolean> callback) {
        TabContentManagerJni.get().confirmDocumentScroll(tab, callback);
    }

    // One foreground request per appearance change. No pixel capture.
    public static void readViewportEdges(Tab tab, Callback<int @Nullable []> callback) {
        TabContentManagerJni.get().readViewportEdges(tab, callback);
    }

    // One foreground request. Zero depth means the visible viewport, never the full page.
    public static void readViewportBand(
            Tab tab, int depth, int width, int height, Callback<@Nullable Bitmap> callback) {
        TabContentManagerJni.get().readViewportPixels(tab, depth, width, height, callback);
    }

""" + key + """
        void videoSurface(@JniType("TabAndroid*") Tab tab, int videoId, boolean presenting,
                @JniType("base::OnceCallback<void(const base::android::JavaRef<jobject>&)>")
                        Callback<long @Nullable []> callback);

        boolean presentVideo(Object output, Object window,
                @JniType("std::vector<int64_t>") long[] id, int width, int height, boolean attach);

        void readVideoBackdrop(Object window, int width, int height,
                @JniType("base::OnceCallback<void(const base::android::JavaRef<jobject>&)>")
                        Callback<@Nullable Bitmap> callback);

        void confirmDocumentScroll(@JniType("TabAndroid*") Tab tab,
                @JniType("base::OnceCallback<void(bool)>") Callback<Boolean> callback);

        void readViewportEdges(
                @JniType("TabAndroid*") Tab tab,
                @JniType("base::OnceCallback<void(const base::android::JavaRef<jobject>&)>")
                        Callback<int @Nullable []> callback);

        void readViewportPixels(
                @JniType("TabAndroid*") Tab tab,
                int depth, int width, int height,
                @JniType("base::OnceCallback<void(const base::android::JavaRef<jobject>&)>")
                        Callback<@Nullable Bitmap> callback);
""")


def slim_impress(aar, strip):
    """Strip only the pinned arm64 debug symbol tables. Preserve the input AAR."""
    if hashlib.sha256(aar).hexdigest() != "77585ba0977c7cc90d23a91e1ae9c024f46f50999e0ea977ca10e97c6f3eb1ca":
        raise ValueError("Unexpected Impress SDK")
    output = BytesIO()
    member = "jni/arm64-v8a/libimpress_api_jni.so"
    with ZipFile(BytesIO(aar)) as original, ZipFile(output, "w") as archive:
        for info in original.infolist():
            data = original.read(info)
            if info.filename == member:
                data = strip(data)
                if hashlib.sha256(data).hexdigest() != "6f21d834feb22835e56ecf113fc7bb0c59b7cd2f4c4774c091c70f7a1419c041":
                    raise ValueError("Unexpected stripped Impress runtime")
            archive.writestr(info, data)
    return output.getvalue()


def patch_content_view(text):
    """Keep the original web surface until swap; no blurred outgoing layer."""
    return once(text, """bool WebContentsViewAndroid::ShouldShowBlurTransitionAnimation(
    NavigationHandle* navigation_handle) {
  if (delegate_) {
    return delegate_->ShouldShowBlurTransitionAnimation(navigation_handle);
  }
  return false;
}""", """bool WebContentsViewAndroid::ShouldShowBlurTransitionAnimation(
    NavigationHandle* /*navigation_handle*/) {
  // Rainium keeps the live page or its home until the next document paints.
  // Never layer a filtered copy of the previous document above that surface.
  return false;
}""")


def patch_touch_queue(text):
    return once(text, """          auto raw_event = std::make_unique<WebCoalescedInputEvent>(
              std::make_unique<WebPointerEvent>(touch_event, touch_point),
              event->latency_info());
          raw_event->EventPointer()->SetType(
              WebInputEvent::Type::kPointerRawUpdate);""",
                """          // The coalescing constructor immediately clones the first sample.
          auto pointer =
              std::make_unique<WebPointerEvent>(touch_event, touch_point);
          pointer->SetType(WebInputEvent::Type::kPointerRawUpdate);
          auto raw_event = std::make_unique<WebCoalescedInputEvent>(
              std::move(pointer), event->latency_info());""")


def patch_worker_watcher(text):
    return once(text, """  auto service_worker_node = std::move(it->second);

  // First, disconnect all current clients of this service worker.
  DisconnectAllServiceWorkerClients(service_worker_node.get(), version_id);""",
                """  // Disconnect can still need IsServiceWorkerNode() when a client
  // vanished before the service worker. Keep the node registered until then.
  DisconnectAllServiceWorkerClients(it->second.get(), version_id);
  auto service_worker_node = std::move(it->second);""")


def patch_thin_view(text):
    # A new thin host may not have had its first layout yet. Do not clear the
    # size already supplied to a navigating document during attachment.
    text = once(text, """  compositor_view_->SetRootLayer(web_contents_->GetNativeView()->GetLayer());
  ResizeWebContents(view_size_);""", """  compositor_view_->SetRootLayer(web_contents_->GetNativeView()->GetLayer());
  if (!view_size_.IsEmpty()) {
    ResizeWebContents(view_size_);
  }""")
    return once(text, "  web_contents_->GetNativeView()->OnPhysicalBackingSizeChanged(size);",
                """  // Layout and hit testing use the unobscured viewport. The compositor
  // must still cover the whole physical view above and below that viewport.
  gfx::Size backing = size;
  if (auto* delegate = web_contents_->GetDelegate();
      delegate && !size.IsEmpty()) {
    backing.Enlarge(0, delegate->GetTopControlsMinHeight() +
                           delegate->GetBottomControlsMinHeight());
  }
  web_contents_->GetNativeView()->OnPhysicalBackingSizeChanged(backing);""")


def patch_root_clip(text):
    include = '#include "third_party/blink/renderer/core/frame/local_frame.h"'
    text = once(text, include, """#include "third_party/blink/renderer/core/frame/browser_controls.h"
#include "third_party/blink/renderer/core/frame/page_scale_constraints_set.h"
""" + include)
    anchor = "            box_fragment.OverflowClipRect(FindPreviousBreakToken(box_fragment));"
    return once(text, anchor, anchor + """
        // Layout, descendant clips and hit testing retain their safe bounds.
        // Only the main scrolling paint can pass behind fixed browser controls.
        if (object_.IsLayoutView() && object_.GetFrame()->IsOutermostMainFrame() &&
            !object_.GetDocument().Printing()) {
          auto* page = object_.GetFrame()->GetPage();
          const auto& controls = page->GetBrowserControls();
          if (controls.ShrinkViewport() &&
              (controls.TopMinHeight() > 0 || controls.BottomMinHeight() > 0)) {
            const float scale = page->GetPageScaleConstraintsSet()
                                    .FinalConstraints().minimum_scale;
            if (scale > 0) {
              if (controls.TopMinHeight() == controls.TopHeight()) {
                const LayoutUnit top =
                    LayoutUnit::FromFloatCeil(controls.TopMinHeight() / scale);
                clip_rect.offset.top -= top;
                clip_rect.size.height += top;
              }
              if (controls.BottomMinHeight() == controls.BottomHeight()) {
                clip_rect.size.height +=
                    LayoutUnit::FromFloatCeil(controls.BottomMinHeight() / scale);
              }
            }
          }
        }""")


def patch_origin_change(text):
    # The Android backing grows by the top inset while innerHeight stays put.
    # Blink's ordinary resize invalidation cannot see a same-size opt-in/out.
    anchor = "  GetBrowserControls().SetParams(params);"
    return once(text, anchor, """  const float old_top = GetBrowserControls().TopMinHeight();
  const float old_bottom = GetBrowserControls().BottomMinHeight();
  GetBrowserControls().SetParams(params);
  const bool bottom_changed =
      old_bottom != GetBrowserControls().BottomMinHeight();
  const float new_top = GetBrowserControls().TopMinHeight();
  auto& visual = GetPage()->GetVisualViewport();
  if ((old_top != new_top || bottom_changed) && visual.IsActiveViewport()) {
    visual.SetNeedsPaintPropertyUpdate();
    if (auto* view = MainFrameImpl()->GetFrameView()) {
      view->SetNeedsPaintPropertyUpdate();
      // The canvas and paint clip can change without a layout resize.
      if (bottom_changed || (old_top > 0) != (new_top > 0)) {
        if (auto* layout = view->GetLayoutView()) {
          layout->SetSubtreeShouldDoFullPaintInvalidation();
        }
      }
    }
  }""")


def patch_visual_origin(text):
    # The thin host has no Chrome toolbar scene layer. Its content origin lives
    # above page scale so zoom, fixed-position boxes and scrolling agree.
    anchor = """    const auto& device_emulation_transform =
        GetChromeClient()->GetDeviceEmulationTransform();"""
    return once(text, anchor, """    auto device_emulation_transform =
        GetChromeClient()->GetDeviceEmulationTransform();
    const auto& controls = GetPage().GetBrowserControls();
    if (controls.ShrinkViewport() && controls.TopMinHeight() > 0 &&
        controls.TopMinHeight() == controls.TopHeight() &&
        LocalMainFrame().IsOutermostMainFrame()) {
      device_emulation_transform.Translate(0, controls.TopMinHeight());
    }""")


def patch_canvas_background(text):
    include = '#include "third_party/blink/renderer/core/frame/local_frame.h"'
    text = once(text, include, """#include "third_party/blink/renderer/core/frame/browser_controls.h"
#include "third_party/blink/renderer/core/frame/page_scale_constraints_set.h"
#include "third_party/blink/renderer/core/page/page.h"
""" + include)
    anchor = "  PhysicalRect background_rect(BackgroundRect());"
    return once(text, anchor, anchor + """
  // At scroll zero there is no preceding row. Continue the canvas itself.
  // Never synthesize a strip from a copy of the page or move DOM content.
  if (layout_view.GetFrame()->IsOutermostMainFrame() &&
      !layout_view.GetDocument().IsPrintingOrPaintingPreview()) {
    auto* page = layout_view.GetFrame()->GetPage();
    const auto& controls = page->GetBrowserControls();
    const float minimum = page->GetPageScaleConstraintsSet()
                              .FinalConstraints().minimum_scale;
    if (controls.ShrinkViewport() && controls.TopMinHeight() > 0 &&
        controls.TopMinHeight() == controls.TopHeight() && minimum > 0) {
      const LayoutUnit top =
          LayoutUnit::FromFloatCeil(controls.TopMinHeight() / minimum);
      background_rect.offset.top -= top;
      background_rect.size.height += top;
    }
    // A short document has no scrolling content beyond the layout viewport.
    // Include the exposed part of its canvas in the background display item
    // before uniting it with the document. Do not extend the scroll range.
    if (controls.ShrinkViewport() && controls.BottomMinHeight() > 0 &&
        controls.BottomMinHeight() == controls.BottomHeight() && minimum > 0) {
      background_rect.size.height +=
          LayoutUnit::FromFloatCeil(controls.BottomMinHeight() / minimum);
    }
  }""")


def patch_header_background(text):
    include = '#include "third_party/blink/renderer/core/frame/local_frame.h"'
    text = once(text, include, """#include "third_party/blink/renderer/core/frame/browser_controls.h"
#include "third_party/blink/renderer/core/frame/local_frame_view.h"
#include "third_party/blink/renderer/core/frame/page_scale_constraints_set.h"
""" + include)
    # This geometry is only for the CSS background. It cannot change a border,
    # selection, hit region, nested scroller or the size of an interactive box.
    anchor = "void BoxFragmentPainter::PaintBoxDecorationBackground("
    text = once(text, anchor, """// A continuous background may reach behind the window controls at the
// document origin. Do not expand borders, shadow bounds or hit-test data.
static LayoutUnit TopBackgroundOutset(const LayoutBox& box,
                                      const PhysicalRect& rect) {
  if (rect.offset.top != LayoutUnit() || rect.offset.left != LayoutUnit() ||
      !box.GetFrame()->IsOutermostMainFrame() ||
      rect.Width() < box.GetFrameView()->GetLayoutSize().width() ||
      rect.Height().ToFloat() < 24.f * box.GetFrame()->LayoutZoomFactor() ||
      box.GetDocument().IsPrintingOrPaintingPreview() ||
      !box.Style().HasBackground() || box.Style().HasBorderRadius()) {
    return LayoutUnit();
  }
  auto* page = box.GetFrame()->GetPage();
  const auto& controls = page->GetBrowserControls();
  if (!controls.ShrinkViewport() || controls.TopMinHeight() <= 0 ||
      controls.TopMinHeight() != controls.TopHeight()) {
    return LayoutUnit();
  }
  const auto bounds = box.LocalRectToAbsoluteQuad(
      box.PhysicalBorderBoxRect()).BoundingBox();
  const float minimum =
      page->GetPageScaleConstraintsSet().FinalConstraints().minimum_scale;
  if (bounds.y() != 0 || bounds.x() != 0 || minimum <= 0) {
    return LayoutUnit();
  }
  return LayoutUnit::FromFloatCeil(controls.TopMinHeight() / minimum);
}

""" + anchor)
    anchor = """    visual_rect = VisualRect(paint_offset);
  }

  if (!suppress_box_decoration_background &&"""
    text = once(text, anchor, """    visual_rect = VisualRect(paint_offset);
    if (!suppress_box_decoration_background && layout_object.IsBox()) {
      const auto top = TopBackgroundOutset(To<LayoutBox>(layout_object), paint_rect);
      if (top > 0) {
        visual_rect.Inset(gfx::Insets::TLBR(-top.Ceil(), 0, 0, 0));
      }
    }
  }

  if (!suppress_box_decoration_background &&""")
    return once(text, "      PaintBackground(paint_info, paint_rect,", """      PhysicalRect fill(paint_rect);
      if (!paint_info.IsPaintingBackgroundInContentsSpace()) {
        const auto top = TopBackgroundOutset(layout_box, paint_rect);
        fill.offset.top -= top;
        fill.size.height += top;
      }
      PaintBackground(paint_info, fill,""")


def patch_scroll_visibility(text):
    # A non-composited background shares the document scrolling layer. Its
    # paint bounds are independent of the scrolling range and scroll origin.
    return once(text, "    return gfx::RectF(scroll->ContentsRect());", """    gfx::RectF visible(scroll->ContentsRect());
    const auto* clip = scroll->OverflowClipNode();
    const auto* parent = scroll->Parent();
    if (clip && parent && parent->Parent() == &ScrollPaintPropertyNode::Root() &&
        scroll->ContainerRect().y() == 0 && visible.y() == 0) {
      const auto& paint_clip = clip->PaintClipRect().Rect();
      const float y = paint_clip.y();
      if (y < 0) {
        visible.set_y(y);
        visible.set_height(visible.height() - y);
      }
      // Preserve the main canvas extension on short pages. This is a
      // visual limit, not a change to the scroll node's contents.
      if (paint_clip.bottom() > scroll->ContainerRect().bottom() &&
          paint_clip.bottom() > visible.bottom()) {
        visible.set_height(paint_clip.bottom() - visible.y());
      }
    }
    return visible;""")


def patch_layer_tree(text):
    anchor = "    outer_clip_node->clip.set_height(adjusted_container_height);"
    return once(text, anchor, """    // Keep Blink's paint extension when the compositor adjusts the
    // viewport. Start from the unextended container on every update.
    if (browser_controls_shrink_blink_size() && top_controls_height() > 0 &&
        top_controls_height() == top_controls_min_height()) {
      const float top = top_controls_height() / min_page_scale_factor();
      outer_clip_node->clip.set_y(-top);
      adjusted_container_height += top;
    }
    if (browser_controls_shrink_blink_size() && bottom_controls_height() > 0 &&
        bottom_controls_height() == bottom_controls_min_height()) {
      adjusted_container_height += bottom_content_offset / min_page_scale_factor();
    }
""" + anchor)


BLINK_EDGE_IMPL = "third_party/blink/renderer/core/frame/web_local_frame_impl.cc"
BLINK_MEDIA = "third_party/blink/renderer/core/html/media/html_media_element.cc"
BLINK_EDGE_SHA256 = "39318ae80662920d7d41ce8ec266251e27db0520a2ebb54a91533fa3cf8f8516"
BLINK_EDGE_HEADER = "third_party/blink/public/web/web_rainium_edges.h"
BLINK_EDGE_API = """#ifndef THIRD_PARTY_BLINK_PUBLIC_WEB_WEB_RAINIUM_EDGES_H_
#define THIRD_PARTY_BLINK_PUBLIC_WEB_WEB_RAINIUM_EDGES_H_

#include <stdint.h>

#include <array>

#include "third_party/blink/public/platform/web_common.h"
#include "v8/include/v8-forward.h"

namespace blink {
class WebLocalFrame;

// Straight ARGB: document canvas, top, bottom, mask (attached top 1,
// attached bottom 2, complex cover 4 or constrained scrolled background 8,
// effective root scroller outside LayoutView 16).
// An unavailable document returns zero in every field.
BLINK_EXPORT std::array<uint32_t, 4> RainiumViewportEdges(WebLocalFrame* frame);
BLINK_EXPORT bool RainiumDocumentScroll(WebLocalFrame* frame);
BLINK_EXPORT void RainiumInstallMediaLookup(v8::Local<v8::Context> context);
BLINK_EXPORT std::array<uint64_t, 6> RainiumVideoSurface(
    WebLocalFrame* frame, int world, int video_id, bool presenting);

}  // namespace blink

#endif  // THIRD_PARTY_BLINK_PUBLIC_WEB_WEB_RAINIUM_EDGES_H_
"""


def patch_media_lookup(text):
    # Blink already maintains a weak media registry per Document. Only expose
    # connected author-shadow videos to the browser's own isolated context.
    header = '#include "third_party/blink/renderer/core/html/media/html_media_element.h"'
    text = once(text, header, header + """
#include "third_party/blink/public/web/web_rainium_edges.h"
#include "third_party/blink/renderer/bindings/core/v8/v8_binding_for_core.h"
#include "third_party/blink/renderer/platform/bindings/script_state.h"
#include "v8/include/v8-function.h"
""")
    anchor = "// static\nvoid HTMLMediaElement::OnMediaControlsEnabledChange(Document* document) {"
    return once(text, anchor, """void RainiumInstallMediaLookup(v8::Local<v8::Context> context) {
  auto* isolate = v8::Isolate::GetCurrent();
  v8::Context::Scope scope(context);
  auto lookup = [](const v8::FunctionCallbackInfo<v8::Value>& info) {
    auto* isolate = info.GetIsolate();
    auto* state = ScriptState::ForCurrentRealm(isolate);
    auto* window = ToLocalDOMWindow(state);
    auto* frame = window ? window->GetFrame() : nullptr;
    auto* document = frame ? frame->GetDocument() : nullptr;
    if (!state->World().IsIsolatedWorld() || !document || !frame->IsAttached() ||
        !frame->IsOutermostMainFrame() || frame->DomWindow() != window ||
        !document->IsActive() || document->IsPrerendering() ||
        !document->Url().ProtocolIsInHttpFamily()) {
      return;
    }
    auto& registry = DocumentToElementSetMap();
    auto found = registry.find(document);
    if (found == registry.end()) {
      return;
    }
    // Take a bounded snapshot before creating V8 wrappers (which may GC).
    HeapVector<Member<HTMLVideoElement>> videos;
    for (const auto& member : *found->value) {
      auto* video = DynamicTo<HTMLVideoElement>(member.Get());
      if (video && video->isConnected() && &video->GetDocument() == document &&
          video->IsInShadowTree() && !video->IsInUserAgentShadowRoot()) {
        videos.push_back(video);
        if (videos.size() == 96) {
          break;
        }
      }
    }
    if (videos.empty()) {
      return;
    }
    auto result = v8::Array::New(isolate, videos.size());
    for (wtf_size_t i = 0; i < videos.size(); ++i) {
      if (!result->CreateDataProperty(state->GetContext(), i,
                                      videos[i]->ToV8(state)).FromMaybe(false)) {
        return;
      }
    }
    info.GetReturnValue().Set(result);
  };
  v8::Local<v8::Function> function;
  if (v8::Function::New(context, lookup).ToLocal(&function)) {
    context->Global()->DefineOwnProperty(
        context, v8::String::NewFromUtf8Literal(isolate, "__rainiumShadowVideos"),
        function, static_cast<v8::PropertyAttribute>(
                      v8::ReadOnly | v8::DontEnum | v8::DontDelete)).IsJust();
  }
}

""" + anchor)


def patch_persistent_video(text):
    # Both the platform PiP path and a second Rainium compositor must receive
    # frames even while the original element is occluded. Move the original
    # submission toggle to their shared decoder lifetime, leaving the inline
    # layer, display type and document events alone.
    text = once(text, """    PostCrossThreadTask(
        *vfc_task_runner_, FROM_HERE,
        CrossThreadBindOnce(
            &VideoFrameCompositor::SetForceSubmit,
            CrossThreadUnretained(compositor_.get()),
            display_type ==
                WebMediaPlayer::DisplayType::kVideoPictureInPicture));

""", "")
    # OnPageHidden resets the ordinary gesture unlock. Only the decoder that
    # is still attached to a player output may keep playing. The browser
    # suspends private or opted-out media on stop, independently of this path.
    hook = "bool WebMediaPlayerImpl::ShouldPausePlaybackWhenHidden() const {"
    text = once(text, hook, hook + """
  if (overlay_info_.is_persistent_video && HasVideo()) {
    return false;
  }
""")
    hook = "void WebMediaPlayerImpl::SetPersistentState(bool value) {"
    return once(text, hook, hook + """
  if (surface_layer_for_video_enabled_) {
    PostCrossThreadTask(
        *vfc_task_runner_, FROM_HERE,
        CrossThreadBindOnce(&VideoFrameCompositor::SetForceSubmit,
                            CrossThreadUnretained(compositor_.get()), value));
  }""")


def patch_blink_edges(text):
    include = '#include "third_party/blink/renderer/core/frame/web_local_frame_impl.h"'
    text = once(text, include, include + """

#include "third_party/blink/public/web/web_rainium_edges.h"
#include "third_party/blink/renderer/core/frame/root_frame_viewport.h"
#include "third_party/blink/renderer/core/frame/browser_controls.h"
#include "third_party/blink/public/platform/web_media_player.h"
#include "third_party/blink/renderer/bindings/core/v8/v8_html_video_element.h"
#include "third_party/blink/renderer/core/html/media/html_video_element.h"
#include "third_party/blink/renderer/core/html/html_dialog_element.h"
#include "third_party/blink/renderer/core/frame/local_dom_window.h"
#include "third_party/blink/renderer/core/css/properties/css_property_instances.h"
#include "third_party/blink/renderer/core/css/properties/longhands.h"
#include "third_party/blink/renderer/core/dom/document_lifecycle.h"
#include "third_party/blink/renderer/core/html/html_element.h"
#include "third_party/blink/renderer/core/layout/hit_test_location.h"
#include "third_party/blink/renderer/core/layout/hit_test_request.h"
#include "third_party/blink/renderer/core/layout/layout_box.h"
#include "third_party/blink/renderer/core/style/computed_style.h"
""")
    end = "}  // namespace blink\n"
    return once(text, end, """std::array<uint64_t, 6> RainiumVideoSurface(
    WebLocalFrame* web_frame, int world, int video_id, bool presenting) {
  auto* frame = web_frame ? To<WebLocalFrameImpl>(web_frame)->GetFrame() : nullptr;
  if (!frame || !frame->IsAttached() || !frame->IsOutermostMainFrame() ||
      !frame->DomWindow() || !frame->GetDocument() || video_id <= 0 ||
      !frame->GetDocument()->IsActive() || frame->GetDocument()->IsPrerendering() ||
      !frame->GetDocument()->Url().ProtocolIsInHttpFamily()) {
    return {};
  }
  auto* isolate = frame->DomWindow()->GetIsolate();
  v8::HandleScope scope(isolate);
  auto context = web_frame->GetScriptContextFromWorldId(isolate, world);
  if (context.IsEmpty()) {
    return {};
  }
  v8::Context::Scope context_scope(context);
  v8::TryCatch guard(isolate);
  v8::Local<v8::Value> selected;
  v8::Local<v8::Value> key;
  if (!context->Global()->Get(context, v8::String::NewFromUtf8Literal(
          isolate, "__rainiumSelectedId")).ToLocal(&key) ||
      !key->IsInt32() || key.As<v8::Int32>()->Value() != video_id ||
      !context->Global()->Get(context, v8::String::NewFromUtf8Literal(
          isolate, "__rainiumSelectedVideo")).ToLocal(&selected)) {
    return {};
  }
  auto* element = V8HTMLVideoElement::ToWrappable(isolate, selected);
  if (!element || !element->isConnected() ||
      &element->GetDocument() != frame->GetDocument() || element->IsEncrypted()) {
    return {};
  }
  auto* player = element->GetWebMediaPlayer();
  if (!player || !player->HasVideo()) {
    return {};
  }
  if (!presenting) {
    player->SetPersistentState(element->GetDisplayType() ==
                               WebMediaPlayer::DisplayType::kVideoPictureInPicture);
    return {};
  }
  // Promote the decoder to a compositable surface only. Do not enter the
  // document's Fullscreen API or PictureInPictureController.
  if (!player->GetSurfaceId()) {
    player->OnRequestPictureInPicture();
  }
  auto surface = player->GetSurfaceId();
  if (!surface || !surface->is_valid()) {
    return {};
  }
  player->SetPersistentState(true);
  const auto& sink = surface->frame_sink_id();
  const auto& local = surface->local_surface_id();
  return {sink.client_id(), sink.sink_id(), local.parent_sequence_number(),
          local.child_sequence_number(), local.embed_token().GetHighForSerialization(),
          local.embed_token().GetLowForSerialization()};
}

// SetLayoutViewport can promote an inner scroller after the last edge
// sample. Only the document's own LayoutView has the extended paint clip.
static bool RainiumOwnsScrollClip(LocalFrameView& view) {
  auto* viewport = view.GetRootFrameViewport();
  return viewport && &viewport->LayoutViewport() == view.LayoutViewport();
}

bool RainiumDocumentScroll(WebLocalFrame* web_frame) {
  ScriptForbiddenScope no_script;
  auto* frame = web_frame ? To<WebLocalFrameImpl>(web_frame)->GetFrame() : nullptr;
  return frame && frame->IsAttached() && frame->IsOutermostMainFrame() &&
         frame->GetPage() && frame->GetPage()->IsPageVisible() &&
         frame->GetDocument() && frame->GetDocument()->IsActive() &&
         frame->View() && RainiumOwnsScrollClip(*frame->View());
}

std::array<uint32_t, 4> RainiumViewportEdges(WebLocalFrame* web_frame) {
  ScriptForbiddenScope no_script;
  auto* frame = web_frame ? To<WebLocalFrameImpl>(web_frame)->GetFrame() : nullptr;
  if (!frame || !frame->IsAttached() || !frame->IsOutermostMainFrame() ||
      !frame->GetPage() || !frame->GetPage()->IsPageVisible()) {
    return {};
  }
  Document* document = frame->GetDocument();
  LocalFrameView* view = frame->View();
  if (!document || !view || !document->IsActive() || document->IsPrerendering() ||
      !document->Url().ProtocolIsInHttpFamily() || document->IsInitialEmptyDocument() ||
      !document->IsHTMLDocument() || document->IsImageDocument() ||
      document->IsMediaDocument() || document->IsPluginDocument() ||
      document->IsTextDocument() || document->IsViewSource() ||
      document->IsPrintingOrPaintingPreview()) {
    return {};
  }

  // Never run lifecycle work to answer a UI query, including during navigation.
  const auto state = document->Lifecycle().GetState();
  LayoutView* root = document->GetLayoutView();
  if ((state != DocumentLifecycle::kPaintClean &&
       state != DocumentLifecycle::kPrePaintClean) ||
      view->IsUpdatingLifecycle() || view->ShouldThrottleRendering() ||
      document->NeedsLayoutTreeUpdate() || view->NeedsLayout() || !root ||
      !root->Layer() || !root->FirstFragment().HasLocalBorderBoxProperties()) {
    return {};
  }

  // Only inspect non-link background styles. Do not resolve text, currentColor,
  // visited-dependent values or descendants in embedded frames.
  const auto background = [](const LayoutObject& object) -> Color {
    const auto& style = object.Style();
    const auto& property = GetCSSPropertyBackgroundColor();
    if (style.IsLink() || style.InsideLink() != EInsideLink::kNotInsideLink ||
        property.IsAffectedByCurrentColor(style)) {
      return Color::kTransparent;
    }
    return property.ColorIncludingFallback(false, style);
  };
  Color canvas = view->BaseBackgroundColor();
  if (!canvas.IsOpaque()) {
    canvas = Color::kWhite.Blend(canvas);
  }
  for (Element* element : {document->documentElement(),
                           static_cast<Element*>(document->body())}) {
    if (element && element->GetLayoutObject()) {
      canvas = canvas.Blend(background(*element->GetLayoutObject()));
    }
  }
  // Blink has already applied its forced page darkening to the root canvas.
  const bool forced = root->Style().ColorSchemeForced();
  if (forced) {
    canvas = view->DocumentBackgroundColor();
  }
  std::array<uint32_t, 4> result = {canvas.MakeOpaque().Rgb(), 0, 0, 0};
  // A full-bleed hero may be in normal flow without a composited layer.
  // Never authorize a cover readback from a scrolled or zoomed document.
  // Only LayoutView gets the expanded paint clip in patch_root_clip.
  // Blink can promote a descendant to handle viewport scrolling. Its offset
  // then moves while LayoutView stays still and its own clip stays intact.
  auto* layout = view->LayoutViewport();
  auto* root_viewport = view->GetRootFrameViewport();
  if (!RainiumOwnsScrollClip(*view)) {
    result[3] |= 16;
  }
  const auto* scrolling = root_viewport ? &root_viewport->LayoutViewport() : layout;
  const bool at_origin = scrolling && scrolling->GetScrollOffset().y() == 0 &&
      frame->GetPage()->GetVisualViewport().VisibleRect().y() == 0;
  const bool has_layers = root->Layer()->HasSelfPaintingLayerDescendant();
  if (!has_layers && !at_origin) {
    return result;
  }

  // All coordinates are in the main frame's space, including pinch zoom.
  const auto viewport = frame->GetPage()->GetVisualViewport().VisibleRect();
  const float zoom = frame->LayoutZoomFactor();
  const float margin = 4.f * zoom;
  if (viewport.width() <= 2 * margin || viewport.height() <= 2 * margin) {
    return result;
  }
  // A modal lives in the document top layer, including inside closed shadow
  // trees. The root scroll paint below it does not belong to this surface.
  // Read its own fill even if an inner scroller wins both edge hit tests.
  if (auto* modal = document->ActiveModalDialog()) {
    const auto* layer = modal->GetLayoutObject();
    if (layer && layer->IsBox() && layer->IsFixedPositioned()) {
      const auto& box = To<LayoutBox>(*layer);
      const auto bounds = box.LocalRectToAbsoluteQuad(
          box.PhysicalBorderBoxRect()).BoundingBox();
      const auto& style = layer->Style();
      if (bounds.x() <= viewport.x() + margin &&
          bounds.right() >= viewport.right() - margin &&
          bounds.y() <= viewport.y() + margin &&
          bounds.bottom() >= viewport.bottom() - margin &&
          style.Visibility() == EVisibility::kVisible && style.Opacity() >= .99f) {
        const auto fill = background(*layer);
        if (!forced && fill.IsOpaque() && !style.HasBackgroundImage()) {
          return {result[0], fill.Rgb(), fill.Rgb(), 3u};
        }
        // Never allow text from underneath a full-screen dialog to bleed
        // through a reserved strip, even for an image or translucent fill.
        return {result[0], 0, 0, 2u};
      }
    }
  }

  const auto read_edge = [&](bool bottom, uint32_t& color) -> bool {
    const float y = bottom ? viewport.bottom() - margin : viewport.y() + margin;
    HitTestLocation point(gfx::PointF(viewport.CenterPoint().x(), y));
    HitTestRequest request(HitTestRequest::kReadOnly |
                           HitTestRequest::kIgnorePointerEventsNone |
                           HitTestRequest::kIgnoreZeroOpacityObjects);
    HitTestResult hit(request, point);
    if (!root->HitTestNoLifecycleUpdate(point, hit) || hit.GetScrollbar() ||
        !hit.InnerElement()) {
      return false;
    }

    // Distinguish a top-of-document cover from ordinary scrolling content.
    // Reuse the same hit. The host can resolve a composited background once,
    // after a visual state acknowledgement for this document.
    constexpr int kMaxDepth = 24;
    auto* leaf = hit.InnerElement()->GetLayoutObject();
    auto* bar = leaf;
    int depth = 0;
    for (; bar && bar != root && depth < kMaxDepth;
         bar = bar->Parent(), ++depth) {
      if (!bar->IsBox()) {
        continue;
      }
      const auto& style = bar->Style();
      if (!bottom && at_origin && !forced && !(result[3] & 4) &&
          !bar->IsBody() && !bar->IsDocumentElement() &&
          (style.HasBackgroundImage() || bar->IsLayoutImage() ||
           bar->IsAbsolutePositioned() || bar->IsFixedPositioned() ||
           bar->IsStickyPositioned() || style.HasBackdropFilter())) {
        const auto& box = To<LayoutBox>(*bar);
        const auto bounds = box.LocalRectToAbsoluteQuad(
            box.PhysicalBorderBoxRect()).BoundingBox();
        if (bounds.width() >= 0.9f * viewport.width() &&
            bounds.height() >= 24.f * zoom && bounds.y() <= y &&
            bounds.bottom() >= y && style.Opacity() >= 0.1f &&
            style.Visibility() == EVisibility::kVisible) {
          result[3] |= 4;
        }
      }
      if (!bar->HasLayer()) {
        continue;
      }
      if (bar->IsFixedPositioned() ||
          (bar->IsStickyPositioned() &&
           !(bottom ? style.Bottom() : style.Top()).IsAuto())) {
        break;
      }
    }
    if (!bar || bar == root || depth == kMaxDepth) {
      return false;
    }
    // A transform can anchor position:fixed to a moving ancestor.
    auto* ancestor = bar->Parent();
    for (; ancestor && ancestor != root && depth < kMaxDepth;
         ancestor = ancestor->Parent(), ++depth) {
      if ((bar->IsFixedPositioned() && ancestor->CanContainFixedPositionObjects()) ||
          ancestor->Style().Opacity() < 0.1f) {
        return false;
      }
    }
    if (ancestor != root) {
      return false;
    }

    const auto bounds = [](const LayoutObject& object) {
      const auto& box = To<LayoutBox>(object);
      return box.LocalRectToAbsoluteQuad(box.PhysicalBorderBoxRect()).BoundingBox();
    };
    const float min_width = 0.9f * (viewport.width() - 2 * margin);
    const auto rect = bounds(*bar);
    if (rect.width() < min_width || rect.height() <= 10 * zoom ||
        (rect.height() >= 0.9f * viewport.height() &&
         (!bar->IsFixedPositioned() || !background(*bar).IsOpaque() ||
          bar->Style().Opacity() < .99f || rect.y() > viewport.y() + margin ||
          rect.bottom() < viewport.bottom() - margin)) ||
        rect.y() > y || rect.bottom() < y ||
        bar->Style().Visibility() != EVisibility::kVisible ||
        bar->Style().Opacity() < 0.1f) {
      return false;
    }

    // A sticky/fixed element with its own image can paint a different
    // appearance away from the top (for example via a pseudo-element).
    // Only this constrained container can request the second color.
    if (!bottom && !at_origin && !forced && bar->Style().HasBackgroundImage()) {
      result[3] |= 8;
    }
    if (forced) {
      return true;
    }
    uint32_t solid = 0;
    for (auto* item = leaf; item; item = item->Parent()) {
      const auto& style = item->Style();
      if (style.HasBackdropFilter() || style.HasFilter() || style.HasBlendMode() ||
          style.HasMask() || style.HasCurrentBackgroundColorAnimation()) {
        return true;
      }
      if (item->IsBox() && style.Opacity() >= 0.1f) {
        Color fill = background(*item);
        if (!fill.IsFullyTransparent() || style.HasBackgroundImage()) {
          const auto box = item == bar ? rect : bounds(*item);
          if (box.width() >= min_width && box.height() > 10 * zoom) {
            if (style.HasBackgroundImage()) {
              return true;
            }
            fill.SetAlpha(fill.Alpha() * style.Opacity());
            if (solid && solid != fill.Rgb()) {
              return true;
            }
            solid = fill.Rgb();
          }
        }
      }
      if (item == bar) {
        break;
      }
    }
    color = solid;
    return true;
  };

  if (frame->GetPage()->GetBrowserControls().TopMinHeight() > 0 &&
      read_edge(false, result[1])) {
    result[3] |= 1;
  }
  // A known opaque strip needs no composited sample. A transparent
  // header over a photo or gradient must not inherit the body fill.
  if ((result[1] >> 24) == 255) {
    result[3] &= ~(4u | 8u);
  }
  if (has_layers && read_edge(true, result[2])) {
    result[3] |= 2;
  }
  return result;
}

""" + end)


def patch_frame_messages(text):
    anchor = "interface ChromeRenderFrame {"
    return once(text, anchor, anchor + """
  // Check the active layout viewport without a hit test or lifecycle update.
  RainiumDocumentScroll() => (bool owns_clip);
  // One asynchronous read of already-laid-out main frame edges.
  RainiumViewportEdges() => (uint32 page, uint32 top, uint32 bottom, uint32 flags);
  // Only for the selected video in the browser's isolated world. No frame pixels.
  RainiumVideoSurface(int32 video_id, bool presenting) => (uint32 client, uint32 sink, uint32 parent_seq,
      uint32 child_seq, uint64 high, uint64 low);
""")


def patch_frame_header(text):
    anchor = "  // chrome::mojom::ChromeRenderFrame:"
    return once(text, anchor, anchor + """
  void RainiumDocumentScroll(RainiumDocumentScrollCallback callback) override;
  void RainiumViewportEdges(RainiumViewportEdgesCallback callback) override;
  void RainiumVideoSurface(int32_t video_id, bool presenting, RainiumVideoSurfaceCallback callback) override;""")


def patch_frame_observer(text):
    hook = "  BenchmarkingBindings::InstallConditionally(context);"
    text = once(text, hook, """  if (world_id == ISOLATED_WORLD_ID_CHROME_INTERNAL &&
      render_frame()->IsMainFrame()) {
    blink::RainiumInstallMediaLookup(context);
  }
""" + hook)
    anchor = '#include "chrome/renderer/chrome_render_frame_observer.h"'
    text = once(text, anchor, anchor + '\n#include "chrome/common/chrome_isolated_world_ids.h"'
                '\n#include "third_party/blink/public/web/web_rainium_edges.h"')
    anchor = "ChromeRenderFrameObserver::~ChromeRenderFrameObserver() = default;"
    return once(text, anchor, anchor + """

void ChromeRenderFrameObserver::RainiumVideoSurface(
    int32_t video_id, bool presenting, RainiumVideoSurfaceCallback callback) {
  const auto surface = blink::RainiumVideoSurface(
      render_frame()->GetWebFrame(), ISOLATED_WORLD_ID_CHROME_INTERNAL, video_id, presenting);
  std::move(callback).Run(surface[0], surface[1], surface[2], surface[3],
                          surface[4], surface[5]);
}

void ChromeRenderFrameObserver::RainiumDocumentScroll(
    RainiumDocumentScrollCallback callback) {
  std::move(callback).Run(blink::RainiumDocumentScroll(render_frame()->GetWebFrame()));
}

void ChromeRenderFrameObserver::RainiumViewportEdges(
    RainiumViewportEdgesCallback callback) {
  const auto edges = blink::RainiumViewportEdges(render_frame()->GetWebFrame());
  std::move(callback).Run(edges[0], edges[1], edges[2], edges[3]);
}""")


def patch_edge_native(text):
    header = '#include "chrome/browser/android/compositor/tab_content_manager.h"'
    text = once(text, header, header + """
#include "base/android/jni_array.h"
#include "cc/slim/surface_layer.h"
#include "components/thin_webview/compositor_view.h"
#include "components/viz/common/frame_sinks/copy_output_request.h"
#include "components/viz/common/frame_sinks/copy_output_result.h"
#include "ui/android/window_android.h"
#include "ui/android/window_android_compositor.h"
#include "chrome/common/chrome_render_frame.mojom.h"
#include "mojo/public/cpp/bindings/associated_remote.h"
#include "mojo/public/cpp/bindings/callback_helpers.h"
#include "third_party/blink/public/common/associated_interfaces/associated_interface_provider.h"
""")
    key = "static jni_zero::JniUniquePtr<TabContentManager> JNI_TabContentManager_Init("
    return once(text, key, """static void JNI_TabContentManager_VideoSurface(
    JNIEnv* env,
    TabAndroid* tab,
    int32_t video_id,
    bool presenting,
    base::OnceCallback<void(const base::android::JavaRef<jobject>&)> callback) {
  auto* contents = tab ? tab->GetContents() : nullptr;
  auto* frame = contents && !contents->IsBeingDestroyed()
                    ? contents->GetPrimaryMainFrame() : nullptr;
  if (!frame || !frame->IsRenderFrameLive() || video_id <= 0) {
    std::move(callback).Run(nullptr);
    return;
  }
  mojo::AssociatedRemote<chrome::mojom::ChromeRenderFrame> remote;
  frame->GetRemoteAssociatedInterfaces()->GetInterface(&remote);
  auto* service = remote.get();
  auto reply = base::BindOnce(
      [](mojo::AssociatedRemote<chrome::mojom::ChromeRenderFrame> keep_alive,
         base::OnceCallback<void(const base::android::JavaRef<jobject>&)> done,
         uint32_t client, uint32_t sink, uint32_t parent, uint32_t child,
         uint64_t high, uint64_t low) {
        if (!high && !low) {
          std::move(done).Run(nullptr);
          return;
        }
        const int64_t values[] = {client, sink, parent, child,
                                  static_cast<int64_t>(high), static_cast<int64_t>(low)};
        std::move(done).Run(base::android::ToJavaLongArray(AttachCurrentThread(), values));
      }, std::move(remote), std::move(callback));
  service->RainiumVideoSurface(video_id, presenting,
      mojo::WrapCallbackWithDefaultInvokeIfNotRun(std::move(reply), 0u, 0u,
                                                  0u, 0u, uint64_t{0}, uint64_t{0}));
}

static bool JNI_TabContentManager_PresentVideo(
    JNIEnv* env, const JavaRef<jobject>& output, const JavaRef<jobject>& jwindow,
    const std::vector<int64_t>& id, int32_t width, int32_t height, bool attach) {
  if (id.size() != 6u) {
    return false;
  }
  auto token = base::UnguessableToken::Deserialize(id[4], id[5]);
  if (!token) {
    return false;
  }
  viz::SurfaceId surface(viz::FrameSinkId(id[0], id[1]),
                         viz::LocalSurfaceId(id[2], id[3], *token));
  auto* window = ui::WindowAndroid::FromJavaWindowAndroid(jwindow);
  auto* compositor = window ? window->GetCompositor() : nullptr;
  if (!compositor || !surface.is_valid()) {
    return false;
  }
  if (width <= 0 || height <= 0) {
    compositor->RemoveChildFrameSink(surface.frame_sink_id());
    return true;
  }
  auto* view = thin_webview::android::CompositorView::FromJavaObject(output);
  if (!view) {
    return false;
  }
  if (attach) {
    compositor->AddChildFrameSink(surface.frame_sink_id());
  }
  auto layer = cc::slim::SurfaceLayer::Create();
  layer->SetIsDrawable(true);
  layer->SetStretchContentToFillBounds(true);
  layer->SetBackgroundColor(SkColors::kBlack);
  layer->SetBounds(gfx::Size(width, height));
  layer->SetSurfaceId(surface, cc::DeadlinePolicy::UseDefaultDeadline());
  view->SetRootLayer(layer);
  return true;
}

// Scale before readback. Only the dedicated video compositor owns this window.
// Keep the request independent of the lifetime of the tab and its Java View.
static void JNI_TabContentManager_ReadVideoBackdrop(
    JNIEnv* env, const JavaRef<jobject>& jwindow, int32_t width, int32_t height,
    base::OnceCallback<void(const base::android::JavaRef<jobject>&)> callback) {
  auto* window = ui::WindowAndroid::FromJavaWindowAndroid(jwindow);
  auto* compositor = window ? window->GetCompositor() : nullptr;
  const int longest = std::max(width, height);
  if (!compositor || width <= 0 || height <= 0 || longest > 16384) {
    std::move(callback).Run(nullptr);
    return;
  }
  auto request = std::make_unique<viz::CopyOutputRequest>(
      viz::CopyOutputResult::Format::RGBA,
      viz::CopyOutputResult::Destination::kSystemMemory,
      base::BindOnce(
          [](base::OnceCallback<void(const base::android::JavaRef<jobject>&)> done,
             std::unique_ptr<viz::CopyOutputResult> result) {
            ScopedJavaLocalRef<jobject> image;
            if (result && !result->IsEmpty()) {
              auto pixels = result->ScopedAccessSkBitmap();
              const SkBitmap frame = pixels.bitmap();
              if (!frame.drawsNothing()) {
                image = gfx::ConvertToJavaBitmap(frame);
              }
            }
            std::move(done).Run(image);
          },
          std::move(callback)));
  request->set_area(gfx::Rect(width, height));
  request->SetUniformScaleRatio(longest, std::min(longest, 384));
  compositor->RequestCopyOfOutputOnRootLayer(std::move(request));
}

static void JNI_TabContentManager_ConfirmDocumentScroll(
    JNIEnv* env,
    TabAndroid* tab,
    base::OnceCallback<void(bool)> callback) {
  auto* page = tab ? tab->GetContents() : nullptr;
  auto* frame = page && !page->IsBeingDestroyed()
                    ? page->GetPrimaryMainFrame() : nullptr;
  if (!frame || !frame->IsRenderFrameLive()) {
    std::move(callback).Run(false);
    return;
  }
  mojo::AssociatedRemote<chrome::mojom::ChromeRenderFrame> remote;
  frame->GetRemoteAssociatedInterfaces()->GetInterface(&remote);
  auto* service = remote.get();
  auto reply = base::BindOnce(
      [](mojo::AssociatedRemote<chrome::mojom::ChromeRenderFrame> keep_alive,
         base::OnceCallback<void(bool)> done, bool owns_clip) {
        std::move(done).Run(owns_clip);
      }, std::move(remote), std::move(callback));
  service->RainiumDocumentScroll(mojo::WrapCallbackWithDefaultInvokeIfNotRun(
      std::move(reply), false));
}

static void JNI_TabContentManager_ReadViewportEdges(
    JNIEnv* env,
    TabAndroid* tab,
    base::OnceCallback<void(const base::android::JavaRef<jobject>&)> callback) {
  auto* page = tab ? tab->GetContents() : nullptr;
  auto* frame = page && !page->IsBeingDestroyed()
                    ? page->GetPrimaryMainFrame() : nullptr;
  if (!frame || !frame->IsRenderFrameLive()) {
    std::move(callback).Run(nullptr);
    return;
  }
  mojo::AssociatedRemote<chrome::mojom::ChromeRenderFrame> remote;
  frame->GetRemoteAssociatedInterfaces()->GetInterface(&remote);
  auto* service = remote.get();
  auto reply = base::BindOnce(
      [](mojo::AssociatedRemote<chrome::mojom::ChromeRenderFrame> keep_alive,
         base::OnceCallback<void(const base::android::JavaRef<jobject>&)> done,
         uint32_t page, uint32_t top, uint32_t bottom, uint32_t flags) {
        const int32_t values[] = {static_cast<int32_t>(page),
                                  static_cast<int32_t>(top),
                                  static_cast<int32_t>(bottom),
                                  static_cast<int32_t>(flags)};
        std::move(done).Run(base::android::ToJavaIntArray(AttachCurrentThread(),
                                                         values));
      }, std::move(remote), std::move(callback));
  service->RainiumViewportEdges(mojo::WrapCallbackWithDefaultInvokeIfNotRun(
      std::move(reply), 0u, 0u, 0u, 0u));
}

// Read the actual Blink surface, including when SurfaceControl composes the
// page as a child of the Java SurfaceView. No disk cache or capturer lease.
static void JNI_TabContentManager_ReadViewportPixels(
    JNIEnv* env,
    TabAndroid* tab,
    int32_t depth,
    int32_t width,
    int32_t height,
    base::OnceCallback<void(const base::android::JavaRef<jobject>&)> callback) {
  content::WebContents* contents = tab ? tab->GetContents() : nullptr;
  auto* view = contents && !contents->IsBeingDestroyed()
                   ? GetRwhv(contents)
                   : nullptr;
  if (!view || !view->IsSurfaceAvailableForCopy() || !view->GetNativeView()) {
    std::move(callback).Run(nullptr);
    return;
  }
  const gfx::Size size = view->GetNativeView()->GetPhysicalBackingSize();
  if (size.width() < 9 || size.height() < 16) {
    std::move(callback).Run(nullptr);
    return;
  }
  const bool cover = depth == -1 && width == 29 && height == 2;
  if (width <= 0 || height <= 0 || width > 4096 || height > 4096 ||
      width * height > 1610000 || depth < -8192 || (depth == -1 && !cover)) {
    std::move(callback).Run(nullptr);
    return;
  }
  const int band = cover ? 2 : depth == 0 ? size.height() :
      std::min(depth < 0 ? -depth : depth, size.height());
  const gfx::Rect strip(0, depth < 0 ? 0 : size.height() - band, size.width(), band);
  view->CopyFromSurface(
      strip, gfx::Size(width, height), base::Milliseconds(180),
      base::BindOnce(
          [](base::OnceCallback<void(const base::android::JavaRef<jobject>&)> done,
             const content::CopyFromSurfaceResult& result) {
            ScopedJavaLocalRef<jobject> row;
            if (result.has_value() && !result->bitmap.drawsNothing()) {
              row = gfx::ConvertToJavaBitmap(result->bitmap);
            }
            std::move(done).Run(row);
          },
          std::move(callback)));
}

""" + key)


def patch_status(text):
    key = "    public void updateStatusBarColor() {"
    return once(text, key, key + """
        if (mActivity instanceof org.chromium.chrome.browser.ChromeTabbedActivity) return;""")


def patch_navigation(text):
    key = "    private void updateNavigationBarColor(boolean forceShowDivider, boolean disableAnimation) {"
    return once(text, key, key + """
        if (mContext instanceof org.chromium.chrome.browser.ChromeTabbedActivity) return;""")


def patch_window(text):
    route = "                maybeHandleUrlIntent(intent);"
    text = once(text, route, """                if (mRainiumHost != null && Intent.ACTION_VIEW.equals(intent.getAction())
                        && ("http".equals(intent.getScheme()) || "https".equals(intent.getScheme()))) {
                    // Select the tab with a resumed window. Do not recreate the
                    // activity or replay a URL to recover a stale compositor.
                    getWindow().getDecorView().postOnAnimation(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (maybeHandleUrlIntent(intent)) getLayoutManager().resumeExternalBrowsing();
                    });
                } else {
                    maybeHandleUrlIntent(intent);
                }""")
    key = "    public void onStopWithNative() {"
    text = once(text, key, key + """
        if (mRainiumHost != null && !isChangingConfigurations() && !isInPictureInPictureMode()) {
            mRainiumHost.stopped();
        }""")
    fq = "org.chromium.components.javascript_dialogs.JavascriptModalDialog"
    key = "public class ChromeTabbedActivity extends ChromeActivity implements PreAttachIntentObserver {"
    return once(text, key, key[:-2] + ", " + fq + ".Presenter {" + """
    private final silverpoetry.rainium.SourceLaunch mRainiumLaunch =
            new silverpoetry.rainium.SourceLaunch();

    @Override
    protected void onInitialLayoutInflationComplete() {
        mRainiumLaunch.prepare(this, findViewById(R.id.control_container));
        super.onInitialLayoutInflationComplete();
    }

    public silverpoetry.rainium.SourceLaunch rainiumLaunch() {
        return mRainiumLaunch;
    }

    // Match ExclusiveAccessManagerBackPressHandler. The controller must see
    // the exit before its fullscreen delegate notifies WebContents observers.
    public boolean exitRainiumExclusiveAccess() {
        var access = mRootUiCoordinator.getExclusiveAccessManager();
        if (access == null || !access.hasExclusiveAccess()) return false;
        access.exitExclusiveAccess();
        return true;
    }

    public @Nullable ChromiumHost rainiumHost() {
        return mRainiumHost;
    }

    @Override
    public org.chromium.components.javascript_dialogs.JavascriptModalDialog.@Nullable Presentation
            presentScriptDialog(String title, String message, @Nullable String input, String positive,
                    String negative, boolean canSuppress,
                    org.chromium.components.javascript_dialogs.JavascriptModalDialog.Response response) {
        return mRainiumHost == null ? null : mRainiumHost.scriptDialog(
                title, message, input, positive, negative, canSuppress, response);
    }
""")


def patch_phone_layout(text):
    # A second compositor animation requires a visible native toolbar. The Rainium
    # switcher already performs the transition. Keep the browsing layout active.
    key = "    protected void tabCreating(int sourceId, boolean isIncognito) {"
    return once(text, key, key + """
        if (usesExternalControls()) {
            super.tabCreating(sourceId, isIncognito);
            return;
        }""")


def patch_hub_layout(text):
    key = "    public void showLayout(int layoutType, boolean animate) {"
    return once(text, key, key + """
        if (usesExternalControls() && layoutType == LayoutType.HUB) return;""")


def patch_media_save(text):
    # The image command already says Save. Leave explicit Save As on links
    # (including linked images), as well as policy and target selection, intact.
    header = '#include "net/traffic_annotation/network_traffic_annotation.h"'
    text = once(text, header, header +
                '\n#include "third_party/blink/public/mojom/context_menu/context_menu.mojom-shared.h"')
    key = """  dl_params->set_prompt(
      base::FeatureList::IsEnabled(
          download::features::kEnableDownloadSaveAsContextMenu) ||
      base::android::device_info::is_desktop());"""
    return once(text, key, """  const bool save_image =
      is_media && params.media_type == blink::mojom::ContextMenuDataMediaType::kImage;
  dl_params->set_prompt(
      !save_image &&
      (base::FeatureList::IsEnabled(
           download::features::kEnableDownloadSaveAsContextMenu) ||
       base::android::device_info::is_desktop()));""")


# The renderer owns hit testing and selection. Leave image links and CSS
# selection restrictions to Blink, including cancellable selectstart events.
LINK_SELECTION = "third_party/blink/renderer/core/editing/selection_controller.cc"
HANDLE_MENU = "third_party/blink/renderer/core/page/context_menu_controller.cc"
SELECTION_HEADER = "content/browser/android/selection/selection_popup_controller.h"
SELECTION_NATIVE = "content/browser/android/selection/selection_popup_controller.cc"
SELECTION_API = "content/public/android/java/src/org/chromium/content_public/browser/SelectionPopupController.java"
SELECTION_VIEW = "content/browser/renderer_host/render_widget_host_view_android.cc"
TOUCH_HANDLE = "ui/touch_selection/touch_handle.cc"
HANDLE_CHOICE = "ui/touch_selection/touch_selection_controller.cc"
SELECTION_IMPL = "content/public/android/java/src/org/chromium/content/browser/selection/SelectionPopupControllerImpl.java"
EXTENSION_MENU = "chrome/browser/extensions/extension_menu_model_android.cc"


def patch_link_selection(text):
    return once(text, """  if (!RuntimeEnabledFeatures::LongPressLinkSelectTextEnabled() &&
      hit_test_result.IsLiveLink()) {""", """  if (!RuntimeEnabledFeatures::LongPressLinkSelectTextEnabled() &&
      hit_test_result.IsLiveLink() &&
      (!hit_test_result.InnerNode() || !hit_test_result.InnerNode()->IsTextNode())) {""")


def patch_handle_menu(text):
    # The handle's contact point can land on the adjacent link, or in the gap
    # between two lines. Use the actual selection in this frame, not that point.
    key = "  if (result.IsSelected(location) ||"
    return once(text, key, key + """
      source_type == ui::mojom::blink::MenuSourceType::kTouchHandle ||""")


def patch_extension_menu(text):
    # Keep chrome.contextMenus registration compatible. Neither frame menus
    # (including the selection dropdown) nor the tab strip consume registrations.
    start = "void ExtensionMenuModel::PopulateModel() {"
    end = "bool ExtensionMenuModel::HasVisibleItems() const {"
    if text.count(start) != 1 or text.count(end) != 1 or text.index(start) >= text.index(end):
        raise ValueError("Unexpected Android extension menu model")
    return text[:text.index(start)] + start + """
  // Rainium owns long-press actions. Preserve items already supplied by the
  // browser, e.g. by ChromeSelectionDropdownMenuModel, without adding extensions.
}

""" + text[text.index(end):]


def patch_selection_header(text):
    text = once(text, '#include "base/memory/raw_ptr.h"',
                '#include "base/functional/callback.h"\n#include "base/memory/raw_ptr.h"')
    key = "  void SetTextHandlesTemporarilyHidden(JNIEnv* env, bool hidden);"
    text = once(text, key, key + "\n  bool HandleSelectionLink(JNIEnv* env, bool open);")
    key = "  std::unique_ptr<ui::MenuModel> extra_items_menu_model_;"
    return once(text, key, key + "\n  base::OnceClosure selection_link_;")


def patch_selection_native(text):
    key = '#include "content/public/browser/context_menu_params.h"'
    text = once(text, key, key + '\n#include "base/functional/bind.h"'
                '\n#include "content/public/browser/weak_document_ptr.h"')
    key = "  rwhva_ = new_rwhva;"
    text = once(text, key, "  selection_link_.Reset();\n" + key)
    key = """    ui::SelectionEventType event,
    const gfx::RectF& selection_rect) {"""
    text = once(text, key, key + """
  if (event == ui::SELECTION_HANDLES_CLEARED ||
      event == ui::SELECTION_HANDLE_DRAG_STARTED) {
    selection_link_.Reset();
  }""")
    key = "bool SelectionPopupController::ShowSelectionMenu("
    text = once(text, key, """bool SelectionPopupController::HandleSelectionLink(JNIEnv* env, bool open) {
  if (!selection_link_) {
    return false;
  }
  if (open) {
    std::move(selection_link_).Run();
  }
  return true;
}

""" + key)
    key = "  const bool from_touch ="
    text = once(text, key, """  selection_link_.Reset();
  const bool from_touch =
      params.source_type == ui::mojom::MenuSourceType::kLongTap ||""")
    key = """  if (!params.is_editable && params.selection_text.empty()) {
    return false;
  }"""
    return once(text, key, """  if (!params.is_editable && params.selection_text.empty()) {
    // Adjusting a handle must never fall through to a page/link sheet.
    return params.source_type == ui::mojom::MenuSourceType::kTouchHandle;
  }

  if (from_touch && params.source_type != ui::mojom::MenuSourceType::kTouchHandle &&
      !params.is_editable && params.link_url.is_valid() &&
      params.media_type == blink::mojom::ContextMenuDataMediaType::kNone) {
    // Reuse Chromium's validated link action path only on an explicit press
    // of the Link button. Do not retain selection text or repeat a hit test.
    ContextMenuParams link(params);
    link.selection_text.clear();
    selection_link_ = base::BindOnce(
        [](WeakDocumentPtr document, const ContextMenuParams& target) {
          auto* frame = document.AsRenderFrameHostIfValid();
          if (!frame || !frame->IsActive() || !frame->IsRenderFrameLive()) {
            return;
          }
          auto* contents = static_cast<WebContentsImpl*>(
              WebContents::FromRenderFrameHost(frame));
          if (contents && !contents->IsBeingDestroyed() &&
              !contents->IsShowingContextMenu() && contents->GetDelegateView()) {
            contents->GetDelegateView()->ShowContextMenu(*frame, target);
          }
        },
        render_frame_host->GetWeakDocumentPtr(), std::move(link));
  }""")


def patch_selection_api(text):
    key = "    default void setUseWindowReadbackView(boolean useWindow) {}"
    return once(text, key, key + """

    /** Query or consume the link under the initial touch, scoped to this selection. */
    default boolean handleSelectionLink(boolean open) { return false; }""")


def patch_selection_viewport(text):
    """ThinWebView covers the whole window. The receiver dispatches document-local input."""
    text = once(text, """  config.enable_adaptive_handle_orientation =
      base::CommandLine::ForCurrentProcess()->HasSwitch(
          switches::kEnableAdaptiveSelectionHandleOrientation);""",
                "  config.enable_adaptive_handle_orientation = true;")
    # ScreenSpaceTransform already includes the fixed top controls in Viz's
    # selection metadata. Do not mix that position with document input or
    # add the same offset a second time for the magnifier and action mode.
    text = once(text, """  if (ime_adapter_android_) {
    ime_adapter_android_->UpdateFrameInfo(metadata.selection.start, dip_scale,""",
                """  const float selection_top_dip = top_content_offset / dip_scale;
  auto selection = metadata.selection;
  if (selection_top_dip != 0.f) {
    const gfx::Vector2dF inset(0.f, selection_top_dip);
    for (auto* bound : {&selection.start, &selection.end}) {
      if (!bound->HasHandle()) {
        continue;
      }
      bound->SetEdge(bound->edge_start() - inset, bound->edge_end() - inset);
      bound->SetVisibleEdge(bound->visible_edge_start() - inset,
                            bound->visible_edge_end() - inset);
    }
  }

  if (ime_adapter_android_) {
    ime_adapter_android_->UpdateFrameInfo(selection.start, dip_scale,""")
    return once(text, """  UpdateTouchSelectionController(metadata.selection, metadata.page_scale_factor,
                                 top_content_offset,""", """  UpdateTouchSelectionController(selection, metadata.page_scale_factor,
                                 selection_top_dip,""")


def patch_touch_handle(text):
    # Only the drawable uses the compositor origin. The selection, event,
    # magnifier and Blink drag coordinates must stay document-local.
    text = once(text, "  drawable_->SetOrigin(ComputeHandleOrigin());",
                """  drawable_->SetOrigin(ComputeHandleOrigin() +
                       gfx::Vector2dF(0.f, viewport_rect_.y()));""")
    text = once(text, "  return drawable_->GetVisibleBounds();",
                """  auto bounds = drawable_->GetVisibleBounds();
  bounds.Offset(0.f, -viewport_rect_.y());
  return bounds;""")
    first = text.index("      const gfx::RectF drawable_bounds = drawable_->GetVisibleBounds();")
    last = text.index("        EndDrag();", first)
    return once(text, text[first:last], """      const gfx::RectF drawable_bounds = GetVisibleBounds();
      // Keep finger targets usable on devices reporting little or no touch
      // major. Protect the rest of the text line; reverse that edge when
      // the handle flips above the baseline near the bottom of the page.
      const bool finger = event.GetToolType() == MotionEvent::ToolType::FINGER;
      const float near_text = finger ? 6.f : 0.f;
      const float radius = finger ? std::max(touch_radius, 11.f) : touch_radius;
      const bool on_text = mirror_vertical_
          ? touch_point.y() > drawable_bounds.bottom() + near_text
          : touch_point.y() < drawable_bounds.y() - near_text;
      if (on_text ||
          !RectIntersectsCircle(drawable_bounds, touch_point, radius)) {
""")


def patch_handle_choice(text):
    # At screen edges or in RTL text the nearest character is not necessarily
    # the handle under the finger. Preserve capture after a successful down.
    return once(text, """    if ((event_pos - GetStartPosition()).LengthSquared() <=
        (event_pos - GetEndPosition()).LengthSquared()) {
      return start_selection_handle_->WillHandleTouchEvent(event);
    }
    return end_selection_handle_->WillHandleTouchEvent(event);""", """    const auto start = start_selection_handle_->GetVisibleBounds();
    const auto end = end_selection_handle_->GetVisibleBounds();
    if (end.IsEmpty() || (!start.IsEmpty() &&
        (event_pos - start.CenterPoint()).LengthSquared() <=
        (event_pos - end.CenterPoint()).LengthSquared())) {
      return start_selection_handle_->WillHandleTouchEvent(event) ||
             end_selection_handle_->WillHandleTouchEvent(event);
    }
    return end_selection_handle_->WillHandleTouchEvent(event) ||
           start_selection_handle_->WillHandleTouchEvent(event);""")


def patch_handle_menu_bounds(text):
    # ActionMode may be created from the initial word before the compositor
    # publishes the handles. Reposition when either kind first becomes visible.
    for event in ("SELECTION_HANDLES_SHOWN", "INSERTION_HANDLE_SHOWN"):
        shown = (f"            case SelectionEventType.{event}:\n"
                 "                mSelectionRect.set(left, top, right, bottom);")
        text = once(text, shown, shown + "\n                invalidateContentRect();")
    # Rebuilding an existing action mode can also replace its bounds with
    # just the word. Include the live, potentially mirrored handles as well.
    return once(text, "        outRect.set(getSelectionRectRelativeToContainingView());", """        outRect.set(getSelectionRectRelativeToContainingView());
        Object[] handles = getTouchHandleRects();
        if (handles == null) return;
        float scale = getDeviceScaleFactor();
        int offset = (int) mWebContents.getRenderCoordinates().getContentOffsetYPix();
        for (Object handle : handles) {
            if (!(handle instanceof Rect rect) || rect.isEmpty()) continue;
            Rect bounds = getScaledRect(rect, scale);
            bounds.offset(0, offset);
            outRect.union(bounds);
        }""")


def patch_selection_impl(text):
    key = "    @NativeMethods\n    interface Natives {"
    return once(text, key, """    @Override
    public boolean handleSelectionLink(boolean open) {
        return mNativeSelectionPopupController != 0 && hasSelection()
                && SelectionPopupControllerImplJni.get()
                        .handleSelectionLink(mNativeSelectionPopupController, open);
    }

""" + key + """
        boolean handleSelectionLink(long nativeSelectionPopupController, boolean open);
""")


def patch_page_actions(text):
    # The independent activity never runs the upstream onboarding screens.
    # Do not set first-run, consent, account, incognito or download preferences.
    key = "        return FirstRunStatus.getFirstRunFlowComplete()"
    return once(text, key, """        return (mContext instanceof silverpoetry.rainium.source.RainiumActivity
                        || FirstRunStatus.getFirstRunFlowComplete())""")


def patch_context_menu(text, embedded=False):
    activity = ("silverpoetry.rainium.source.RainiumActivity" if embedded
                else "org.chromium.chrome.browser.ChromeTabbedActivity")
    # The upstream controller still builds the allowed actions and handles the
    # selected command. No URL reconstruction, re-fetch or synthetic second tap.
    key = "    private boolean mUsePopupWindow;"
    text = once(text, key, key + """
    private @Nullable Runnable mDismissActions;

    private boolean presentActions(WebContents page, ContextMenuParams params, List<ModelList> items,
            Callback<Integer> click, Runnable shown, Runnable closed) {
        if (!(mActivity instanceof """ + activity + """ activity)) return false;
        var host = activity.rainiumHost();
        if (host == null) return false;
        var rows = new ArrayList<silverpoetry.rainium.browser.WebChoice.Row>();
        List<Runnable> commands = new ArrayList<>();
        for (ModelList group : items) {
            for (ListItem item : group) {
                if (item.type == org.chromium.ui.listmenu.ListItemType.DIVIDER) continue;
                if (item.type != org.chromium.ui.listmenu.ListItemType.MENU_ITEM
                        && item.type != ContextMenuItemType.CONTEXT_MENU_ITEM_WITH_ICON_BUTTON) return false;
                CharSequence label = item.model.get(org.chromium.ui.listmenu.ListMenuItemProperties.TITLE);
                if (label == null) return false;
                int id = item.model.get(MENU_ITEM_ID);
                if (id == R.id.contextmenu_save_image) label = "保存图片";
                rows.add(new silverpoetry.rainium.browser.WebChoice.Row(label.toString(), false,
                        item.model.get(org.chromium.ui.listmenu.ListMenuItemProperties.ENABLED), false));
                commands.add(click.bind(id));
            if (id == R.id.contextmenu_save_link_as
                    && item.model.get(org.chromium.ui.listmenu.ListMenuItemProperties.ENABLED)
                    && host.canChooseDownloader(page, params.getLinkUrl().getSpec())) {
                String address = params.getLinkUrl().getSpec();
                rows.add(new silverpoetry.rainium.browser.WebChoice.Row(
                        "选择下载器…", false, true, false));
                commands.add(() -> host.offerLinkDownload(page, address, true));
            }
            }
        }
        if (rows.isEmpty()) return false;
        String title = params.isImage() ? "图片" : params.isVideo() ? "视频"
                : params.isPage() ? "网页" : "链接";
        String domain = params.getUrl().getHost();
        if (!domain.isEmpty()) title += " · " + domain;
        mDismissActions = host.presentPageActions(page, title, rows, selected -> {
            mDismissActions = null;
            try {
                if (selected != null && !activity.isFinishing() && !activity.isDestroyed()) {
                    commands.get(selected).run();
                }
            } finally {
                closed.run();
            }
        });
        if (mDismissActions == null) return false;
        shown.run();
        return true;
    }""")
    # Keep Chromium's initializer contract on its native dialog path only.
    start = text.index("    @Initializer\n    void displayMenuWithChip(")
    end = text.index(" {", start) + 2
    declaration = text[start:end]
    wrapper = declaration.replace("    @Initializer\n", "") + """
        if (!presentActions(webContents, params, items, onItemClicked, onMenuShown, onMenuClosed)) {
            if (mActivity instanceof """ + activity + """) {
                onMenuClosed.run();
                return;
            }
            displayNativeMenuWithChip(window, webContents, params, items, onItemClicked,
                    onMenuShown, onMenuClosed, chipDelegate);
        }
    }

"""
    text = once(text, declaration, wrapper + declaration.replace("void displayMenuWithChip(",
                                                                  "private void displayNativeMenuWithChip("))
    key = "    private void dismissDialogs() {"
    return once(text, key, key + """
        if (mDismissActions != null) {
            mDismissActions.run();
            return;
        }""")


def patch_manifest(text):
    for key, value in (
        ("{% block application_label %}@string/app_name{% endblock %}",
         "{% block application_label %}Rainium{% endblock %}"),
        ('android:icon="@drawable/ic_launcher"', 'android:icon="@mipmap/rainium_launcher"'),
        ('android:roundIcon="@drawable/ic_launcher_round"', 'android:roundIcon="@mipmap/rainium_launcher"'),
        ('android:enableOnBackInvokedCallback="true"', 'android:enableOnBackInvokedCallback="false"'),
    ):
        text = once(text, key, value)
    return text


def patch_lifecycle(text):
    # Reuse the stock observer ordering, state machine and destruction semantics.
    # These entry points normally have package visibility for AsyncInitializationActivity.
    for event in ("dispatchPreInflationStartup", "dispatchOnInflationComplete",
                  "dispatchPostInflationStartup", "onCreateWithNative",
                  "dispatchNativeInitializationFinished", "dispatchOnStartWithNative",
                  "dispatchOnResumeWithNative", "dispatchOnPauseWithNative", "dispatchOnStopWithNative",
                  "dispatchOnActivityResultWithNative", "dispatchOnWindowFocusChanged",
                  "dispatchOnConfigurationChanged", "dispatchOnUserLeaveHint",
                  "dispatchOnTopResumedActivityChanged", "dispatchOnTopResumedActivityChangedWithNative",
                  "dispatchOnSaveInstanceState(Bundle outBundle)"):
        text = once(text, "    void " + event + ("" if "(" in event else "("),
                    "    public void " + event + ("" if "(" in event else "("))
    return text


APK_TEMPLATE = "chrome/android/chrome_public_apk_tmpl.gni"
LINT_CONFIG = "chrome/android/expectations/lint-suppressions.xml"
WINDOW_IDS = "chrome/android/java/res/values/ids.xml"
# Local distribution includes the Chinese variants and English fallbacks.
# This affects only UI strings and locale packs, not pages, fonts, ICU, codecs or extensions.
UI_LOCALES = '[ "zh-CN", "zh-HK", "zh-TW", "en-US", "en-GB" ]'


def patch_locale_targets(build, template):
    return (
        once(build, 'foreach(_locale, platform_pak_locales)', 'foreach(_locale, ' + UI_LOCALES + ')'),
        once(template, 'aapt_locale_allowlist = platform_pak_locales',
             'aapt_locale_allowlist = ' + UI_LOCALES),
    )


ENGINE_NATIVE = "base/version_info/version_info.cc"
ENGINE_JAVA = "base/version_info/android/java/src/org/chromium/base/version_info/VersionInfo.java"


def engine_version(text):
    # Android normally uses the host APK version even for base::Version, UA,
    # extension compatibility and field trials. Those require the engine milestone.
    values = dict(line.split("=", 1) for line in text.splitlines() if line)
    parts = [values[key] for key in ("MAJOR", "MINOR", "BUILD", "PATCH")]
    if not all(value.isascii() and value.isdigit() for value in parts):
        raise ValueError("Invalid Chromium version")
    return ".".join(parts)


def patch_delivery(text, extract=True, release=""):
    # GN signs the installable APK. Leave directly accessed resource packs alone.
    start = '  chrome_public_apk_or_module_tmpl("chrome_public_apk") {\n    target_type = "android_apk"'
    packaging = '\n    library_always_compress = [ ".so" ]' if extract else ""
    return once(text, start, start + release + packaging + '\n    uncompress_dex = false')


# The UI modules are shared with comparison targets. Drop the stock toolbar
# trees at final resource linking, while retaining shared strings and dimensions.
RETIRED_UI = {
    "layout": ("control_container", "glic_action_chip", "incognito_indicator",
               "optional_toolbar_button", "signin_button_view", "toolbar_phone", "toolbar_tablet"),
    "drawable": ("glic_action_chip_background", "ic_audio_spark_24dp",
                 "incognito_indicator_background", "modern_toolbar_tablet_text_box_background"),
    "string": ("signin_promo_sign_in", "open_in_new_tab_toast",
               "accessibility_toolbar_btn_ai_overlay_mic", "accessibility_toolbar_btn_forward"),
    "dimen": ("glic_divider_height", "glic_divider_width", "glic_divider_margin",
              "glic_action_chip_corner_radius", "glic_action_chip_vertical_inset",
              "glic_action_chip_horizontal_inset", "incognito_indicator_lateral_end_padding",
              "incognito_indicator_lateral_margin", "incognito_indicator_lateral_start_padding",
              "incognito_indicator_text_lateral_start_margin", "background_tab_toast_y_margin"),
}


def retain_window_ids(text):
    # Shared styles and Java resource contracts still refer to these IDs, originally
    # declared with @+id in the retired toolbars. An ID has no layout or artwork.
    names = """ai_overlay_microphone_button avatar_button back_button control_container
        download_button_stub extensions_toolbar_container extensions_toolbar_container_stub
        find_toolbar find_toolbar_stub find_toolbar_tablet_stub forward_button glic_action_chip
        glic_action_chip_stub glic_divider glic_icon glic_text home_button incognito_indicator
        incognito_indicator_stub location_bar location_bar_background_view location_bar_holder
        optional_button_stub optional_toolbar_button optional_toolbar_button_container
        refresh_button signin_button signin_button_stub signin_text_button tab_switcher_button
        toolbar toolbar_buttons toolbar_container toolbar_hairline toolbar_stub
        toolbar_tablet_fixed_height_bg toolbar_tablet_layout ttc_toolbar_button"""
    items = ''.join(f'    <item type="id" name="{name}" />\n'
                    for name in names.split() if f'name="{name}"' not in text)
    return once(text, '</resources>', items + '</resources>')


def retire_window_resources(template, lint):
    anchor = "    resource_exclusion_regex = common_resource_exclusion_regex"
    extra = ''.join('\n    resource_exclusion_regex += "|/' + kind + '(-[^/]*)?/(' +
                    '|'.join(RETIRED_UI[kind]) + ')[.]xml\\$"'
                    for kind in ("layout", "drawable"))
    # Lint inspects module sources before target-specific resource exclusions.
    # Limit its upstream exceptions to exact orphan names at this revision.
    tag = '  <issue id="UnusedResources">'
    rules = '\n    <!-- Rainium omits the stock tabbed window at APK link time. -->'
    for kind, names in RETIRED_UI.items():
        rules += ('\n    <ignore regexp="The resource ' + chr(96) + 'R[.]' + kind + '[.](' +
                  '|'.join(names) + ')' + chr(96) + ' appears to be unused"/>')
    return once(template, anchor, anchor + extra), once(lint, tag, tag + rules)


def window_contracts(tabbed, secondary, launcher, preload):
    """Compile the upstream type references without a second browser implementation."""
    # Chrome's multi-window code still uses these type tokens and constants.
    # No concrete tabbed activity, UI initialization, or launch dispatch is needed.
    def header(text):
        return text[:text.index(";", text.index("package org.chromium.")) + 1]

    constants = tabbed[tabbed.index("    public static final String MAIN_LAUNCHER_ACTIVITY_NAME"):
                       tabbed.index("    private static final String TAG =")]
    tabbed = header(tabbed) + """

import org.chromium.build.annotations.NullMarked;
import org.chromium.build.annotations.Nullable;
import org.chromium.chrome.browser.app.ChromeActivity;
import org.chromium.chrome.browser.compositor.layouts.LayoutManagerChrome;
import org.chromium.chrome.browser.incognito_window.PreAttachIntentObserver;
import org.chromium.chrome.browser.share.send_tab_to_self.SendTabToSelfBackPressHandler;
import org.chromium.chrome.browser.tabmodel.SupportedProfileType;

import java.util.Set;

@NullMarked
public abstract class ChromeTabbedActivity extends ChromeActivity implements PreAttachIntentObserver {
""" + constants + """    public abstract int getWindowId();
    public abstract boolean isIncognitoWindow();
    @Override public abstract @SupportedProfileType int getSupportedProfileType();
    public abstract void saveState();
    public abstract LayoutManagerChrome getLayoutManager();
    public abstract @Nullable SendTabToSelfBackPressHandler getSendTabToSelfBackPressHandler();
}
"""
    secondary = header(secondary) + """

public abstract class ChromeTabbedActivity2 extends ChromeTabbedActivity {}
"""
    launcher = header(launcher) + """

public abstract class ChromeLauncherActivity extends android.app.Activity {}
"""
    # Warm the real window's class without constructing a detached activity.
    preload = once(preload, '"org.chromium.chrome.browser.ChromeTabbedActivity$Preload"',
                   '"silverpoetry.rainium.source.RainiumActivity"')
    start = preload.index("                                // Create a throwaway instance of ChromeTabbedActivity.")
    end = preload.index("                            } catch (ReflectiveOperationException e)", start)
    preload = once(preload, preload[start:end],
                   "                                chromeContext.getClassLoader().loadClass(sChromePreloadName);\n")
    return tabbed, secondary, launcher, preload


def patch_resume_intents(text):
    """Web playback, projection, capture and device services share these builders."""
    for method in ("createTrustedBringTabToFrontIntent", "createTrustedBringTabGroupToFrontIntent"):
        start = text.index("public static Intent " + method + "(")
        end = text.index("\n    }", start)
        body = text[start:end]
        routed = once(body, "Intent intent = new Intent(context, ChromeLauncherActivity.class);",
                      """Intent intent = new Intent(context.getPackageName() + ".RESUME_TAB")
                .setClassName(context, "silverpoetry.rainium.source.RainiumActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);""")
        if "IntentUtils.addTrustedIntentExtras(intent);" not in routed:
            raise ValueError("Missing validation of notification origin")
        text = once(text, body, routed)
    if "ChromeLauncherActivity.class" not in text:
        text = text.replace("import org.chromium.chrome.browser.document.ChromeLauncherActivity;\n", "")
    return text


def patch_session_activity(text):
    # The lock screen may only consult the session. Rebind the same immutable
    # activity token when playback switches tabs, including service-less sessions.
    text = once(text, "    @VisibleForTesting public @Nullable MediaSessionCompat mMediaSession;",
                """    @VisibleForTesting public @Nullable MediaSessionCompat mMediaSession;
    private @Nullable PendingIntentProvider mResumeTab;""")
    text = once(text, "        mMediaNotificationInfo = mediaNotificationInfo;",
                """        mMediaNotificationInfo = mediaNotificationInfo;
        mResumeTab = mediaNotificationInfo.contentIntent == null ? null
                : PendingIntentProvider.getActivity(
                        getContext(), mediaNotificationInfo.instanceId,
                        mediaNotificationInfo.contentIntent, PendingIntent.FLAG_UPDATE_CURRENT
                                | IntentUtils.getPendingIntentMutabilityFlag(false));""")
    start = text.index("        if (mMediaNotificationInfo.contentIntent != null) {")
    end = text.index("\n        }", start) + len("\n        }")
    if "mNotificationBuilder.setContentIntent(" not in text[start:end]:
        raise ValueError("Unexpected media notification builder")
    text = once(text, text[start:end],
                "        if (mResumeTab != null) mNotificationBuilder.setContentIntent(mResumeTab);")
    text = once(text, "        if (mMediaSession == null) mMediaSession = createMediaSession();",
                """        if (mMediaSession == null) mMediaSession = createMediaSession();
        mMediaSession.setSessionActivity(
                mResumeTab == null ? null : mResumeTab.getPendingIntent());""")
    return once(text, "            mMediaSession.setCallback(null);",
                """            mMediaSession.setSessionActivity(null);
            mMediaSession.setCallback(null);""")


def patch_player_ownership(text):
    """Feed both decoders into the tab's one existing Android controller."""
    text = once(text, "    @VisibleForTesting\n    MediaSessionTabHelper(Tab tab) {", """    private @Nullable MediaNotificationInfo mPagePlayback;
    private @Nullable MediaNotificationInfo mNativePlayback;

    public void setRainiumPlayback(@Nullable MediaNotificationInfo info) {
        mNativePlayback = info;
        publishPlayback();
    }

    private void publishPlayback() {
        if (mTab == null || mTab.isOffTheRecord()) return;
        MediaNotificationInfo playback = mNativePlayback != null ? mNativePlayback : mPagePlayback;
        if (playback == null) {
            MediaNotificationManager.hide(mTab.getId(), R.id.media_playback_notification);
        } else {
            ChromeMediaNotificationManager.show(playback);
        }
    }

    @VisibleForTesting
    MediaSessionTabHelper(Tab tab) {""")
    text = once(text, "        ChromeMediaNotificationManager.show(notificationInfo);", """        mPagePlayback = notificationInfo;
        if (mNativePlayback == null) publishPlayback();""")
    return once(text, """    public void hideMediaNotification() {
        if (mTab == null) return; // Return early if onDestroy was already called.

        MediaNotificationManager.hide(mTab.getId(), R.id.media_playback_notification);""",
                """    public void hideMediaNotification() {
        mPagePlayback = null;
        if (mNativePlayback == null) publishPlayback();""")


def patch_window_entries(text):
    """Retire the upstream launchers from shipping manifests, including warm task aliases."""
    host = 'silverpoetry.rainium.source.RainiumActivity'
    def activity(name):
        start = text.index('<activity android:name="' + name + '"')
        end = text.index("</activity>", start) + len("</activity>")
        return text[start:end]

    def alias(name):
        return (f'<activity-alias android:name="{name}"\n'
                f'            android:targetActivity="{host}" android:exported="false" />')

    # An alias may only target an activity declared earlier in the file. Existing
    # system PendingIntents retain their component name across an app upgrade.
    launcher = 'org.chromium.chrome.browser.document.ChromeLauncherActivity'
    text = once(text, '        ' + activity(launcher) + '\n', '')
    start = text.index('<activity android:name="' + host + '"')
    owner = text[start:text.index('/>', start) + 2]
    text = once(text, owner, owner + '\n        ' + alias(launcher))
    text = once(text, f'android:targetActivity="{launcher}"', f'android:targetActivity="{host}"')
    tabs = "org.chromium.chrome.browser.ChromeTabbedActivity"
    tabbed = activity(tabs)
    # Jinja also references the shared attribute blocks from non-tab activities.
    blocks = re.findall(r'{% block \w+ %}.*?{% endblock %}', tabbed, re.S)
    if not any("block chrome_activity_common " in block for block in blocks):
        raise ValueError("Missing shared activity attributes")
    shared = "{% set _rainium_shared_blocks %}\n" + "\n".join(blocks) + "\n{% endset %}"
    text = once(text, tabbed, shared + "\n        " + alias(tabs))
    text = once(text, activity(tabs + "2"), alias(tabs + "2"))
    search = "org.chromium.chrome.browser.searchwidget.SearchActivity"
    text = once(text, activity(search), f'''<activity-alias android:name="{search}"
            android:targetActivity="{host}" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.PROCESS_TEXT" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:mimeType="text/plain" />
            </intent-filter>
            <intent-filter>
                <action android:name="android.intent.action.WEB_SEARCH" />
                <category android:name="android.intent.category.DEFAULT" />
            </intent-filter>
        </activity-alias>''')
    return text


def patch_web_install(text):
    # Use the same mediator and the same CAN_SUBMIT signal as the stock UI.
    # Posting avoids re-entering the JNI owner before it has finished attaching.
    key = "public class AddToHomescreenCoordinator {"
    text = once(text, key, key + '''
    public interface Presenter {
        boolean confirmWebInstall(WebContents page, String title, String origin,
                android.graphics.Bitmap image, boolean shortcut, boolean editable,
                java.util.function.Consumer<String> accept, Runnable cancel);
        boolean webInstallMessage(String message);
    }

    private boolean mRequested;
    private void presentWhenReady(Presenter presenter, AddToHomescreenMediator mediator,
            PropertyModel model, org.chromium.ui.modelutil.PropertyKey key) {
        if (!key.equals(AddToHomescreenProperties.CAN_SUBMIT) || mRequested
                || !model.get(AddToHomescreenProperties.CAN_SUBMIT)) return;
        mRequested = true;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            if (mFlowCompleted) return;
            int type = model.get(AddToHomescreenProperties.TYPE);
            if (type == AppType.NATIVE) {
                PropertyModelChangeProcessor.create(model, initView(mediator),
                        AddToHomescreenViewBinder::bind);
                return;
            }
            var icon = model.get(AddToHomescreenProperties.ICON);
            boolean shortcut = type == AppType.SHORTCUT;
            if (icon == null || mWebContents.isDestroyed() ||
                    !presenter.confirmWebInstall(mWebContents,
                        model.get(AddToHomescreenProperties.TITLE),
                        model.get(AddToHomescreenProperties.URL), icon.first, shortcut,
                        shortcut || type == AppType.WEBAPK_DIY,
                        mediator::onAddToHomescreen, mediator::onViewDismissed)) {
                mediator.onViewDismissed();
            }
        });
    }
''')
    return once(text, '''        PropertyModelChangeProcessor.create(
                mModel, initView(addToHomescreenMediator), AddToHomescreenViewBinder::bind);''',
                '''        if (mActivityContext instanceof Presenter presenter) {
            PropertyModelChangeProcessor.create(mModel, presenter,
                    (model, view, key) -> presentWhenReady(view, addToHomescreenMediator, model, key));
        } else {
            PropertyModelChangeProcessor.create(
                    mModel, initView(addToHomescreenMediator), AddToHomescreenViewBinder::bind);
        }''')


def patch_web_messages(text):
    key = "    public static void showToast(String text) {"
    return once(text, key, key + '''
        if (org.chromium.base.ApplicationStatus.getLastTrackedFocusedActivity()
                instanceof AddToHomescreenCoordinator.Presenter presenter
                && presenter.webInstallMessage(text)) return;''')


def patch_install_menu(text):
    text = once(text, '        if (menuItemType == AppMenuVerbiage.APP_MENU_OPTION_INSTALL) {',
                '''        if (menuItemType == AppMenuVerbiage.APP_MENU_OPTION_INSTALL
                && !(activity instanceof AddToHomescreenCoordinator.Presenter)) {''')
    return once(text, '        if (isPending) {', '''        if (isPending) {
            if (activity instanceof AddToHomescreenCoordinator.Presenter presenter
                    && presenter.webInstallMessage(activity.getString(
                        R.string.notification_webapk_install_in_progress, currentTab.getTitle()))) {
                return true;
            }''')


def patch_shortcut_requests(text):
    # Both URL links and standalone Webapps use this delegate, after confirmation.
    # Notify only about an actual launcher request. Keep Chromium's intents, MAC,
    # registry, icons and user confirmation unchanged.
    text = once(text, "    private static Delegate sDelegate = new Delegate();", '''    private static Delegate sDelegate = new Delegate();
    private static volatile java.util.function.@Nullable Consumer<String> sPinObserver;

    public static void observeNextPin(java.util.function.Consumer<String> observer) {
        sPinObserver = observer;
    }''')
    request = "            WebappsUtils.addShortcutToHomescreen(id, title, icon, isIconAdaptive, shortcutIntent);"
    return once(text, request, request + '''
            var observer = sPinObserver;
            sPinObserver = null;
            if (observer != null) observer.accept(id);''')


def patch_embedded_manifest(text, extract=True):
    # Android must extract the compressed native libraries at install time.
    native = "true" if extract else "false"
    text = once(text, "<application", f'<application android:extractNativeLibs="{native}"')
    # Both Android aliases point directly at the same activity, including on warm launch.
    # Limit the external contract to what this host handles. It does not import files
    # or accept privileged navigation extras from callers.
    main = '        <activity-alias android:name="com.google.android.apps.chrome.Main"'
    target = 'android:targetActivity="org.chromium.chrome.browser.ChromeTabbedActivity"'
    route = '        <activity-alias android:name="com.google.android.apps.chrome.IntentDispatcher"'
    start = text.index(route + '\n            android:targetActivity="org.chromium.chrome.browser.document.ChromeLauncherActivity"')
    end = text.index('        </activity-alias>', start) + len('        </activity-alias>')
    # GN consumes the UI bytecode and resources, not the Gradle feature manifests.
    # Mirror the private PDF worker declaration from feature/documents.
    entry = """        <provider android:name="silverpoetry.rainium.window.ShareCodeProvider"
            android:authorities="{{ manifest_package }}.sharecode"
            android:exported="false" android:grantUriPermissions="true" />
        <service android:name="silverpoetry.rainium.documents.DocumentService"
            android:exported="false" android:isolatedProcess="true" android:process=":document"/>
        <activity android:name="silverpoetry.rainium.source.RainiumActivity"
            android:theme="@style/Theme.RainiumWindow"
            android:windowSoftInputMode="adjustResize"
            android:launchMode="singleTop"
            android:exported="false"
            android:supportsPictureInPicture="true"
            android:resizeableActivity="true"
            android:configChanges="orientation|screenSize|smallestScreenSize|keyboard|keyboardHidden|screenLayout|uiMode|density" />
        <activity-alias android:name="com.google.android.apps.chrome.IntentDispatcher"
            android:targetActivity="silverpoetry.rainium.source.RainiumActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data android:scheme="http" />
                <data android:scheme="https" />
            </intent-filter>
            <intent-filter>
                <action android:name="android.intent.action.SEND" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:mimeType="text/plain" />
            </intent-filter>
        </activity-alias>"""
    text = once(text, text[start:end], entry)
    text = once(text, '            <meta-data android:name="android.app.shortcuts"\n'
                      '                android:resource="@xml/launchershortcuts" />', '')
    return once(text, main + "\n            " + target, main +
                '\n            android:targetActivity="silverpoetry.rainium.source.RainiumActivity"')


def patch_scene(text):
    # A toolbar may be drawn as a texture while its Android View is hidden. Retain all
    # page, permission and interstitial layers. Only the tabbed window opts into this.
    anchor = "    @Override\n    public void addSceneOverlay(SceneOverlay overlay) {"
    return once(text, anchor, """    private boolean mExternalTopControls;

    protected final boolean usesExternalControls() {
        return mExternalTopControls;
    }

    private static boolean isBrowserBar(SceneOverlay overlay) {
        return overlay instanceof StripLayoutHelperManager
                || overlay instanceof TopToolbarOverlayCoordinator;
    }

    public void resumeExternalBrowsing() {
        Layout active = getActiveLayout();
        if (mExternalTopControls && active != null
                && getActiveLayoutType() == LayoutType.BROWSING && !active.isStartingToHide()) {
            startShowing(active, false);
            requestUpdate();
        }
    }

    public void useExternalTopControls() {
        mExternalTopControls = true;
        mSceneOverlays.removeIf(LayoutManagerImpl::isBrowserBar);
    }

""" + anchor + """
        if (mExternalTopControls && isBrowserBar(overlay)) return;""")


def patch_bottom(text):
    # The optional Android bottom bar has a separate host, visual layer, preference
    # and education flow. Reject it at eligibility instead of hiding one of its views.
    anchor = "    public static boolean isBottomBarEligible(Context context) {"
    return once(text, anchor, anchor + """
        if ("silverpoetry.rainium.source".equals(context.getPackageName())) return false;""")


def patch_controls(text):
    # Consume toolbar ownership at the height source. Rewriting the height in a
    # tab callback races future tab strip measurements and rotation.
    anchor = "    @Override\n    public void setTopControlsHeight(int topControlsHeight, int topControlsMinHeight) {"
    text = once(text, anchor, """    private boolean mExternalTopControls;

    public void useExternalTopControls() {
        mExternalTopControls = true;
        setTopControlsHeight(0, 0);
        updateVisibility();
    }

""" + anchor + """
        if (mExternalTopControls) {
            topControlsHeight = 0;
            topControlsMinHeight = 0;
        }""")
    text = once(text, "    private boolean shouldShowAndroidControls() {",
                "    private boolean shouldShowAndroidControls() {\n        if (mExternalTopControls) return false;")
    return once(text, "        if (mControlsPosition == controlsPosition) return;",
                "        if (mExternalTopControls || mControlsPosition == controlsPosition) return;")


def move_renamed_drawables(folder, expected, changes):
    """Reuse an unchanged generated XML under its new name before GN enumerates resources."""
    drawable = folder / "ui/res/drawable"
    moves = []
    for old, digest in expected.items():
        if old.parent != drawable or old.suffix != ".xml" or old in changes or not old.exists():
            continue
        targets = [p for p, data in changes.items()
                   if p.parent == drawable and p.suffix == ".xml" and p not in expected
                   and hashlib.sha256(data).hexdigest() == digest]
        if len(targets) != 1:
            continue
        new = targets[0]
        if (old.resolve() != old.absolute() or not old.is_file() or old.read_bytes() != changes[new]
                or new.exists() or new.is_symlink() or new.resolve() != new.absolute()):
            raise RuntimeError(f"Unexpected drawable at {old} or {new}")
        moves.append((old, new))
    if len({new for _, new in moves}) != len(moves):
        raise RuntimeError("Ambiguous names for a generated drawable")
    for old, new in moves:
        old.rename(new)


def apply(shared, source, runtime, libraries, previous, variant="source"):
    if variant not in ("source", "review", "embedded", "embedded-source", "device", "portable", "device-review", "public"):
        raise ValueError("Unexpected product")
    embedded = variant not in ("source", "review")
    localized = variant in ("device", "portable", "device-review", "public")
    extract = variant not in ("device", "device-review")
    root = Path.cwd()
    if root != Path("/work/chromium/src") or os.getuid() == 0:
        raise RuntimeError("Run as the isolated builder from the mounted source directory")
    mounts = Path("/proc/self/mountinfo").read_text().splitlines()
    if not any(line.split()[4] == str(root) and " - overlay " in line for line in mounts):
        raise RuntimeError("An overlay checkout is required")
    spec = importlib.util.spec_from_file_location("shared", shared)
    lab = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(lab)
    if subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip() != lab.REVISION:
        raise RuntimeError("Base revision mismatch")
    lab.PINS[BUILD] = "24c416c06cecc21aadfac2ecd6228648f3e874cfbbe171d3dc2a2a48b4b45691"
    lab.PINS[LAYOUT] = "277e1d398e1bbf48bb1bd575b92766097d7f980c91f11aa69edda1dcb5e7dfd6"
    lab.PINS[CONTROLS] = "c1cba669fda8697ea367e83ad111e06c50fc3a20add1a3be39f307d8c2a69c1d"
    lab.PINS[BOTTOM] = "826bb8f4f1a056490b87f28f7bc1a44c19c3779f89d910f63e57999533944df8"
    lab.PINS[FIRST_RUN] = "9f5d0251930549988c2a7a10e20312dac16cfe26afbf598f1f6b62248b278fb6"
    lab.PINS[NATIVE_PAGE] = "e5c7330facacdf0cfdc71d9e6eaa39f7a2a22d81847518f2af63d3ceffeb9d70"
    lab.PINS[NOTIFICATIONS] = "59e5d7311873f33104017f9291b483336a4aea76b4878735cdaaadb8dcf1ef5b"
    lab.PINS[WEB_THEME] = "6c90a59d8d3237c24ce2c3eabba64ed3320da6b957b4192e7f8304a1a6d41eee"
    lab.PINS[STYLE_ENGINE] = "4ce41063f05092aad9fccb6a0614d7df23c75ea0ce80b65f0a705f0d9f3b104f"
    lab.PINS[DOM_ELEMENT] = "6b2114181ae9b487e06b66163fd5ce05701d7f9e789e681c6f3ffeead487ae6e"
    lab.PINS[SAVE_TARGET] = "2e7ccf09fc2350161c295dbb1cf57e0c1cfc342cbdaa059a087feb8dc92deba6"
    lab.PINS[DUPLICATE_TARGET] = "799ee55efea2908ea31eec90832c963470b9dc280800480fd4c0fe56d6527c6a"
    lab.PINS[OPEN_TARGET] = "8ddcc7e616959e8c26d23364aa20a532368092eba4fa8f9e304fb2d58b347808"
    lab.PINS[DOWNLOAD_NOTICE] = "2e20e4139d18a9f8f332eac822ed4798037dbede9db20a70f43cb838dfc87c51"
    lab.PINS[DOWNLOAD_COLLECTION] = "d507bf06e0b19f70661207e12353ff09f0d2046ba60e49ca181f1f0e65bdbe97"
    lab.PINS[MEDIA_ROUTER] = "794522334d07940d4ab70d2436018282c739821e2def6c26f7dd8e7b99362b71"
    lab.PINS[MEDIA_PARAMS] = "bb2a92f6180beded1172c8c2374f7eb83c7ec87560a6892f6b5a205432d8aadb"
    lab.PINS[NETWORK_PARTITION] = "80cfebf815e1b8e5498242a5a1c2d8f79afa9520367482c23f4e2270266c8e74"
    lab.PINS[PERMISSION_RESULT] = "caa9f873ca3b929f99ce0d19302ea5418a1c3467b62dafcec5bafc6f34136aa6"
    lab.PINS[PERMISSION_EVENT_HEADER] = "8258b4910ba0b1ae376c9f2208fdb22f04f923693c84eec3b8116746a036536c"
    lab.PINS[PERMISSION_EVENT] = "9a4dca6fc5b84e4c9fbdc63ddcfd3085c5d07f2487b0e997c4b136a2bab9ee6e"
    lab.PINS[PERMISSION_HOST] = "3529515efbae3ff8d20ab2f79a6981d3ad4d41b3aa3dabf2eaa80c7b8dabb99b"
    lab.PINS[PROMPT_FACTORY] = "0a68377e8c4db9f1f53222220e8f5903bbecfa89033fb3420e65dcd53a2ec350"
    lab.PINS[PROMPT_MANAGER] = "73fa886d21fb47527eef3c3e06cb2ac6e794e5b39c474afa4aea36777371f7fa"
    lab.PINS[NOTIFICATION_CHANNELS] = "8c70523050ba2082479f3009312f803c3e1130fd73fe3a6ce592f93fd1cc5c7b"
    lab.PINS[CONTENT_SETTINGS_MAP] = "dc23896b49a786089a9ed2c763f700454ffb393c2cd8817d5510c78627b51774"
    lab.PINS[SITE_PROMPT] = "99badfbb9fc4b28728caa339837f037a602e5e14fd9c215b416f3117edada7e1"
    lab.PINS[ATTACHMENT_LOADER] = "3c3c9a290729ae9858c8a5419044abdbb2183c8a55a0f26e12513f963335c790"
    lab.PINS[THIN_OPTIONS] = "6c7dc19715daf3fb3466de6d5a70d612e76000a9c0f94f1ef0f1769e888ed673"
    lab.PINS[THIN_WINDOW] = "113e31071af55d5fe14dc01e2275c3defc625465649d44a966f1a216f1bf5e7a"
    lab.PINS[DOWNLOAD_ITEM] = "64bfce0e2ca77ee46be9e247e8c9105bbe9aeba368381a645506e706e1c3df25"
    lab.PINS[BASE_FILE] = "3e2b659b830c9db430bdbd4005de8e08164d8c6ab1bcaeb987ab0affc2a86cfa"
    lab.PINS[OFFLINE_PROVIDER] = "92e1596534855af6b892f0795775a599ae38b5aa280aa72c058aef89b0d7afee"
    lab.PINS[PROCESS_INIT] = "0f6adb80126847a3cad7a4af2621bf2e376264bfa32f1f7d5b8917d2aa4a8224"
    lab.PINS[PARALLEL_JOB] = "5931b05df94c52850e7af72f22fbceb29b4797dcb13bd74b1aaa175c6a5c2c09"
    lab.PINS[DOWNLOAD_PREFS] = "90a7f8519795ad7fb5e75dcaea27b4d63f7f5b55413394336bacb69b18c0158d"
    lab.PINS[FILE_TARGET] = "1daa73a441aff3a9a4166c53ff5c33c843a461dac07e06e34da7878b44fd44d6"
    lab.PINS[DOWNLOAD_TARGET] = "e6b4201fb980d4bb5e35321fd8f4657c01e5434a022635cc39d93ddf7bf6d993"
    lab.PINS[REVIEW_NATIVE] = "a4449fff718a341d055e563896f287d16a8dd54d03141a28394812ba7d3dcbc3"
    lab.PINS[REVIEW_JAVA] = "f456154eb4764ebeaaca49cb468729286ad9791f790d6cb4bd44d3bb7051636e"
    lab.PINS[DOWNLOAD_MESSAGE] = "375a6f8cb708aa44b85e53b5a0e8e57b7ea4c157685c81d93dee9c6a1c35a818"
    lab.PINS[TOOLBAR] = "a62469bece0541498e3408ff9d3144c3a932dc311d42b670e2ac99423e80d45a"
    lab.PINS[PROMO] = "175d2794803b72e67997ba89a4208763faef98712c8c5356f6600396f340bc76"
    lab.PINS[WINDOW_INPUTS] = "bb02e328172b1dbb5eadc3bfd9f03341ce76e6e15f6bb967aa69a90d18957af5"
    lab.PINS[SELECT_INPUT] = "cb7ae8925f43b61b6559eae6d1af1f225302de7f2e34ecdec1bbba7b7cc11906"
    lab.PINS[DATE_INPUT] = "069177d15afb7b5ffb30598d60bf3776cf50141894fe6a1c8cc056ec7b9fa94a"
    lab.PINS[COLOR_INPUT] = "cedd434e8b017fcafddcf8e84550a93ccd85c2efa98d1e0662958f40b6491cf0"
    lab.PINS[SITE_LOGIN] = "8ddac2a0e6df0f372f802ef8c806a5964f03dbfc275d5b28b6cb7b2b5be38f53"
    lab.PINS[USB_PICKER] = "b9b02dd10c3be2d2cf565ec96a2a9700a22868f866ef5ba1a9cbd45fe33ec1b9"
    lab.PINS[APP_NAVIGATION] = "e0b04f234f3b64c4569ab82d96f8f4d34d198c91d440b2f51e231f761a108249"
    lab.PINS[JS_DIALOG] = "f36141512519edab50eb3f272f69833056445f79f9f0c5d2164994bb985d785b"
    lab.PINS[JS_TAB] = "393f79d8ecc06d1d8522ddb43e6d80c0b67d4380fc013d00ae85f1e978376855"
    lab.PINS[PHONE_LAYOUT] = "984f177246b4deffdd88d43a610fabeeddd5db3f5441ce2e098da06cb5eb8e9c"
    lab.PINS[HUB_LAYOUT] = "3e64ff2a855a1f9e9664d4918d3cd0e526239b4a7b4454a419d7345f1e5f0d07"
    lab.PINS[MEDIA_SAVE] = "cf91a6df7a5a443641236872f2cd208f082dc21dc104cd768b2bcdc87ed58095"
    lab.PINS[PAGE_ACTIONS] = "89c1a4c08cf5c5c3a2479505acde7c98ce4d2ddb82bd795d488911d8fa7a73d8"
    lab.PINS[LINK_SELECTION] = "2e0355c55cfa9f5710dd919d83b5fd7fd01b290f24c12bb087b6dcbd86b581c2"
    lab.PINS[HANDLE_MENU] = "1368871f2054299718075fa42c7f9e9773ad101939c9ac0475ca4cac0871bbe6"
    lab.PINS[SELECTION_HEADER] = "708e88cdc4b6d4a24d13427fe705ec783ac1c5552793769565c08f7edfc9b88f"
    lab.PINS[SELECTION_NATIVE] = "9d9d2963febb9b7cb3fd6004353ae741175122008a557e0821ac414f05fe91a6"
    lab.PINS[SELECTION_API] = "9d4662aeac03f87adf0d5bb6d920b9f0e25808dd580920fe7301966822beee48"
    lab.PINS[SELECTION_VIEW] = "66c65307e50cd8424e0b7e3c58429ea5d9b57c0013b37956f68a63e514fbcf4a"
    lab.PINS[TOUCH_HANDLE] = "cbea37bd59320754d69daf10ebbefbb89f3c737cc590cb4ace4fa1b6b698dccf"
    lab.PINS[HANDLE_CHOICE] = "a21df54766d4ae0d531365a6b43d31a95b0b04e5679b0af397becc8a310560b9"
    lab.PINS[SELECTION_IMPL] = "4a7e2c2fb895783efa3c0f93f5a094a01b6bd299a57c6abe7de4c9ddba1eb4d2"
    lab.PINS[EXTENSION_MENU] = "da3c3a409793edf15bf3af59b65ade6e86949a3382896ddb44a4aa208114b8f0"
    lab.PINS[CONTEXT_MENU] = "bc6c33c9676d2c521dc7f942144c0f61940f1aa512ee91e0fdae3edfefabab48"
    lab.PINS[STATUS] = "f7c4ecff260af3df9822f56bf9dcf8f1a4fa2c59fc6c417efb22dfda9d874620"
    lab.PINS[NAVIGATION] = "909a0a4fc9716a6e9c7c0761c238dfdc4604e1318491e80e003d766e587ce335"
    lab.PINS[EDGE_JAVA] = "e5778d3378b3f92e90fd1d6c9b2f6c07b756ef7b21a532bb409712d78d1fb93a"
    lab.PINS[ANDROID_DEPS] = "ccfd02c8c5e89d5d2f07e084a705fc979b36b386943bf4bc23d5bb46fcf863df"
    lab.PINS[CONTENT_VIEW] = "de8f9b051e615543de8b330878e10c249ffeaf82dcc0685af8af4566a4e73f50"
    lab.PINS[EDGE_NATIVE] = "3a31c4542a5398bde29f46738ec2ff3f8ae63287f1704bf3f41cf311371b290c"
    lab.PINS[LIFECYCLE] = "720be7fbde8517c0bda4c805320f958930954bdfe197c70dcfda291727e83f44"
    lab.PINS[WINDOW_IDS] = "857f612c00ba59d15d458b01770171737fef84474407577cb1fdfe83509903fb"
    lab.PINS[LINT_CONFIG] = "3d3a87fa1250783c9003fe8f070315d20644b7a5d89854d69d3af9ef4c3e51ba"
    lab.PINS[APK_TEMPLATE] = "b46ba22bb583fd7cb88c14f9b0ff4053cdf3e20cac56889f46024decab487d6b"
    lab.PINS.update({
        "third_party/blink/renderer/platform/widget/input/main_thread_event_queue.cc":
            "eb6bdf6befdd3cac26e84cfd66d53dd75ce5e4bc4a1d1d7adc5f409b0051712e",
        "components/performance_manager/worker_watcher.cc":
            "4715031b7f6b345613df67a5a20a26ff8cec958ec771f0344877460e9da94566",
        "content/browser/download/download_manager_impl.cc":
            "d2c756f581549fabcea324b08a6768e2ce30fe041b768bb70be7d0548a6619e3",
        "content/public/browser/download_manager_delegate.cc":
            "d9c0475e2a4570e6301555feb4cf2013b9a6224ae505004051ad9464652766dd",
        "content/public/browser/download_manager_delegate.h":
            "2d085bc4bebdbe9cf4e0ef6a22eb22c61b004ba2f1b575eabfb694532fd98820",
        "chrome/browser/download/chrome_download_manager_delegate.h":
            "b737530b01ea743997cbcc3baa4a18e9130aab28357f396af316f16cab8a50bc",
        "chrome/browser/download/android/download_controller.cc":
            "9d5a2cdf35848e3aa400379abfe3ebe19e571ce53cb8968c10b3437787c2ac87",
        "chrome/browser/download/android/download_controller.h":
            "2652e90c5edf8fdb107df4da3ddd700b70297711ce05644732727ac0d69e01fb",
        "chrome/android/java/src/org/chromium/chrome/browser/download/DownloadController.java":
            "e9604a363d97a7faed38c38bd7ea2b33b3c15fe7c5d2ab34c9fc15123d0da953",
        "components/thin_webview/internal/thin_webview.cc":
            "36ef3875d967d618d5f355ec5bbf5c0e81812c31cfe6bd06c98d8384231472d4",
        "third_party/blink/renderer/core/paint/paint_property_tree_builder.cc":
            "a1215f9b824144f7d6cb187507dbe4aff022a605cc21161fae900e567ff8b7aa",
        "third_party/blink/renderer/core/exported/web_view_impl.cc":
            "a0b4a135e111e1efbded17adc06d594862c9653eb1f68f9eed4694f7948a9287",
        "third_party/blink/renderer/core/frame/visual_viewport.cc":
            "7e8d9bb3170c864c8047d243ccb5eb2a8ab94f78cfa7fee01ca1c568a0e3b097",
        "third_party/blink/renderer/core/paint/view_painter.cc":
            "ef647e9b6cf23c8fa002fa9b97312f5037e0b07f1741b9cb874717eee5ba7d41",
        "third_party/blink/renderer/core/paint/box_fragment_painter.cc":
            "df3c0350cdb35d345461834342032630b1ba49b5fe9838976d3d8fd3a6696ba1",
        "third_party/blink/renderer/platform/graphics/paint/geometry_mapper.cc":
            "48b9ae08e63b5195e8e94b483e9e75c1a5df62461f88b3b0b0fc6d2d970b1636",
        "cc/trees/layer_tree_impl.cc":
            "ece554c434379df043e7ba95a5d502b9fda1613659f568ddaead49ce850c8d6c",
        "third_party/blink/renderer/platform/media/web_media_player_impl.cc":
            "349c76e6efefce6d6e3ee83c80fa4ef36631432a4f309c84161633467f37169a",
        "chrome/common/chrome_render_frame.mojom":
            "59cd286429ad99590a8fbbd9e5dda837716a5ad7c244e9cbfa141468760a714f",
        "chrome/renderer/chrome_render_frame_observer.h":
            "b3172f2b05944287a157906c16231ad457775525f314abad96d2d423af77d353",
        "chrome/renderer/chrome_render_frame_observer.cc":
            "193e6a0d88cd505eb683cba41d4509785e235310560d52b23c8bf394e0430972",
    })
    lab.PINS[HISTORY_TAB] = "f11b9146060c3aba25dcc893e61b10177f19e0fd2f9ed60a6c906596db094ad3"
    lab.PINS[OVERRIDE_DIALOG] = "d1abcdb9e070c9366b0e2fb27867b793325d31e22ed09e8b77eca4cff477c704"
    lab.PINS[INSTALL_SUCCESS] = "0fb04d8bc95c535ef3670214cbf55b16598378f665cf6d0b9bd0a496979a9fe6"
    lab.PINS[INSTALL_ANDROID] = "5b2ebe18fa3cde06bc225d4dccf3c3c6801ea5185e873d1c0010f8c72af4b4ec"
    lab.PINS[INSTALL_JAVA] = "a22171689a104bb321eb5b8e484edaa5e1eea9e60aa583b36f2383f28355e463"
    lab.PINS[EXTENSION_UTIL] = "d9da904d88ff7d780d3e7e0e9826ca4033c389129b61b859ac235c43e77f1d04"
    lab.PINS[EXTENSION_UPDATER] = "82c7e4aa919b689c8b3963a15a4406942b338d29fd86bf433ec929bc2564e512"
    lab.PINS[EXTENSION_PREFS] = "8d36e7cd00d6ca4770a47b83a8f2300f5d57d9dcc715379910c849d757877a25"
    lab.PINS[EXTENSION_NATIVE] = "eb5b7fdde2fdf4fbbdc1b484fa20d72c4c643a5cd649055d2437751e6141dbe9"
    lab.PINS[NTP_PROMPT] = "2276edadd1e0f7b16235d2a6702954aa688b30441e820253b4f28a9e1a09cbd9"
    lab.PINS[BUNDLE_CHECK] = "4cc046184ff67337d686095db2e5d1a3b2e329ac417a4487f5a253ba24a1344a"
    lab.PINS[BUNDLE_API] = "c051be4ab8f3859412b83b6fd5ac7af021933cbb5971c51a4d976b6c7c0c063f"
    lab.PINS[BUNDLE_LOCATION] = "f62a09358425989953b7121886dbc5418b99816104ce555a6bcb9dc0f23453d5"
    lab.PINS[BLINK_EDGE_IMPL] = BLINK_EDGE_SHA256
    lab.PINS[BLINK_MEDIA] = "d1e8384ec092ad03cc035a777707ca7d1b89bf16638c47a66a48572e51d5cb42"
    lab.PINS[ENGINE_NATIVE] = "bd67a7af2ccfd8a96eea631d143c743fa8ef9fa61e0441617242b03c4749cdf5"
    lab.PINS[ENGINE_JAVA] = "1e8b1832a06501c2a2cf3e709ca1ab96c0bf3473483663ed2440aa3c55bc167f"
    lab.PINS["chrome/VERSION"] = "6997f8b8c040ba10376f534d95ce9f7cad47c2abf4da75e7131df9a5d537db18"
    lab.PINS[ACTIVITY2] = "6152b6f505c3e817451a48c81f596641f498516984e20e8fd43f2e96ecaff295"
    lab.PINS[ADD_COORDINATOR] = "3b2ea5e82645780502d50c3f2b3a3b77a34cb1f80aa45bcab3277f9b8502ecad"
    lab.PINS[WEBAPP_UTILS] = "8f8a8e95dd804d8af482db42240dce8d7d4ae89141c0e34808047a88a1db1d9d"
    lab.PINS[INSTALL_MENU] = "39362143dbacdcd46b34719dc39daec4f79cbc190999600bd192624121369903"
    lab.PINS[SHORTCUT_HELPER] = "2167d367bf9170032c8d370987d73fb4de81874469a048f96d583db8be8feccd"
    lab.PINS[CHROME_LAUNCHER] = "d2b6812f5d5703b293fcc0d5c9ec5cffc2b8af8c655294d46832354934d42aab"
    lab.PINS[PRELOAD_APP] = "8e8e95624f119e3308d430fe825abee5393590a4e31bbf79bc7afcb5d44fc5a1"
    lab.PINS[INTENT_HANDLER] = "20a957483455db9a7f65f11ebce64463380c0eb30ac9fde39a1bde2a57c382ec"
    lab.PINS[MEDIA_TAB] = "0d96b8a5a3959c19eaff10bc2001b6d35a285a5746a28c9bbad54c95094ab595"
    lab.PINS[MEDIA_CARD] = "3e7ac4033b00855bb738f88387921d03b50ab15c5f7d5d998405ffc70a793e8e"
    base = {name: lab.upstream(name) for name in lab.PINS}
    expected = {}
    if previous:
        for line in Path(previous).read_text().splitlines():
            digest, path = line.split()
            expected[Path(path)] = digest
    folder = Path("chrome/android/rainium")
    with ZipFile(source) as z:
        changes = {}
        for file in z.namelist():
            if Path(file).is_absolute() or ".." in Path(file).parts:
                raise ValueError(file)
            target = folder / file
            if file.endswith(".java") and "/" not in file:
                target = Path("chrome/android") / Path(HOST).parent / file
            changes[target] = z.read(file)
    deps = base[ANDROID_DEPS]
    if localized:
        # Keep the original archive intact in CIPD, including symbols for diagnostics.
        objcopy = root / "third_party/llvm-build/Release+Asserts/bin/llvm-objcopy"
        deps_dir = Path(ANDROID_DEPS).parent
        changes[deps_dir / SLIM_IMPRESS] = slim_impress(
            (deps_dir / IMPRESS).read_bytes(),
            lambda data: subprocess.check_output([objcopy, "--strip-unneeded", "-", "-"], input=data))
        deps = once(deps, f'aar_path = "{IMPRESS}"', f'aar_path = "{SLIM_IMPRESS}"')
    changes[Path(ANDROID_DEPS)] = deps.encode()
    changes[folder / "runtime.jar"] = Path(runtime).read_bytes()
    changes[folder / "libraries.jar"] = Path(libraries).read_bytes()
    anchor = '  android_library("chrome_java") {\n    deps = ['
    gn = once(base[BUILD], anchor, changes[folder / "targets.gn"].decode() + "\n" + anchor +
              '\n      ":rainium_java",\n      ":rainium_icons_java",\n      "//third_party/android_deps:kotlin_stdlib_java",')
    release = changes.pop(folder / "release.gn").decode()
    if embedded:
        gn = patch_delivery(gn, extract, release)
    template = base[APK_TEMPLATE]
    lint = base[LINT_CONFIG]
    changes[Path(WINDOW_IDS)] = (
        retain_window_ids(base[WINDOW_IDS]) if embedded else base[WINDOW_IDS]).encode()
    if embedded:
        template, lint = retire_window_resources(template, lint)
    changes[Path(LINT_CONFIG)] = lint.encode()
    if localized:
        gn, template = patch_locale_targets(gn, template)
    android = Path("chrome/android")
    # Track all generated sources in the digest inventory when switching variants,
    # but compile only one implementation of the window contract.
    excluded = {"TabbedPort.java"} if embedded else {"RainiumActivity.java", "PageDelegates.java", "PageNavigation.java", "PageTouchPane.java"}
    java_sources = sorted(str(f.relative_to(android)) for f in changes
                          if f.parent == android / Path(HOST).parent and f.suffix == ".java"
                          and f.name not in excluded)
    if HOST not in java_sources:
        raise ValueError("Missing host")
    sources = lab.after(base[lab.SOURCES], '  "java/src/org/chromium/chrome/browser/ChromeTabbedActivity.java",',
                        ''.join(f'\n  "{file}",' for file in java_sources))
    changes.update({
        Path(FIRST_RUN): patch_first_run(base[FIRST_RUN]).encode(),
        Path(NATIVE_PAGE): patch_native_page(base[NATIVE_PAGE]).encode(),
        Path(NOTIFICATIONS): patch_notifications(base[NOTIFICATIONS]).encode(),
        Path(DOWNLOAD_TARGET): (patch_download_route(patch_download_target(base[DOWNLOAD_TARGET])) if embedded else base[DOWNLOAD_TARGET]).encode(),
        Path(REVIEW_JAVA): patch_review_java(base[REVIEW_JAVA]).encode(),
        Path(REVIEW_NATIVE): (patch_review_native(base[REVIEW_NATIVE]) if embedded else base[REVIEW_NATIVE]).encode(),
        Path(DOWNLOAD_MESSAGE): patch_download_message(base[DOWNLOAD_MESSAGE]).encode(),
        Path(TOOLBAR): patch_toolbar(base[TOOLBAR]).encode(),
        Path(PROMO): patch_promo(base[PROMO]).encode(),
        Path(WINDOW_INPUTS): (patch_window_inputs(base[WINDOW_INPUTS]) if embedded else base[WINDOW_INPUTS]).encode(),
        Path(SELECT_INPUT): (patch_select_input(base[SELECT_INPUT]) if embedded else base[SELECT_INPUT]).encode(),
        Path(DATE_INPUT): (patch_date_input(base[DATE_INPUT]) if embedded else base[DATE_INPUT]).encode(),
        Path(COLOR_INPUT): (patch_color_input(base[COLOR_INPUT]) if embedded else base[COLOR_INPUT]).encode(),
        Path(SITE_LOGIN): (patch_site_login(base[SITE_LOGIN]) if embedded else base[SITE_LOGIN]).encode(),
        Path(USB_PICKER): (patch_usb_picker(base[USB_PICKER]) if embedded else base[USB_PICKER]).encode(),
        Path(APP_NAVIGATION): (patch_app_navigation(base[APP_NAVIGATION]) if embedded
                               else base[APP_NAVIGATION]).encode(),
        Path(JS_DIALOG): patch_js_dialog(base[JS_DIALOG]).encode(),
        Path(JS_TAB): patch_js_tab(base[JS_TAB]).encode(),
        Path(PHONE_LAYOUT): patch_phone_layout(base[PHONE_LAYOUT]).encode(),
        Path(HUB_LAYOUT): patch_hub_layout(base[HUB_LAYOUT]).encode(),
        Path(MEDIA_SAVE): (patch_media_save(base[MEDIA_SAVE]) if embedded
                           else base[MEDIA_SAVE]).encode(),
        Path(PAGE_ACTIONS): (patch_page_actions(base[PAGE_ACTIONS]) if embedded
                             else base[PAGE_ACTIONS]).encode(),
        Path(LINK_SELECTION): patch_link_selection(base[LINK_SELECTION]).encode(),
        Path(HANDLE_MENU): patch_handle_menu(base[HANDLE_MENU]).encode(),
        Path(SELECTION_HEADER): patch_selection_header(base[SELECTION_HEADER]).encode(),
        Path(SELECTION_NATIVE): patch_selection_native(base[SELECTION_NATIVE]).encode(),
        Path(SELECTION_API): patch_selection_api(base[SELECTION_API]).encode(),
        Path(SELECTION_IMPL): patch_selection_impl(
            patch_handle_menu_bounds(base[SELECTION_IMPL]) if embedded else base[SELECTION_IMPL]).encode(),
        Path(EXTENSION_MENU): patch_extension_menu(base[EXTENSION_MENU]).encode(),
        Path(CONTEXT_MENU): patch_context_menu(base[CONTEXT_MENU], embedded).encode(),
        Path(STATUS): patch_status(base[STATUS]).encode(),
        Path(NAVIGATION): patch_navigation(base[NAVIGATION]).encode(),
        Path(EDGE_JAVA): patch_edge_java(base[EDGE_JAVA]).encode(),
        Path(EDGE_NATIVE): patch_edge_native(base[EDGE_NATIVE]).encode(),
        Path(BUNDLE_API): once(base[BUNDLE_API], "namespace ExtensionSafetyCheckUtils {",
            "namespace ExtensionSafetyCheckUtils {\n"
            "bool IsRainiumDefault(const Extension& extension);").encode(),
        Path(BUNDLE_CHECK): patch_bundle_origin(
            base[BUNDLE_CHECK], changes.pop(folder / "builtin_identity.inc").decode()).encode(),
        Path(BUNDLE_LOCATION): patch_bundle_location(base[BUNDLE_LOCATION]).encode(),
        Path(HISTORY_TAB): (patch_history_tab(base[HISTORY_TAB]) if embedded else base[HISTORY_TAB]).encode(),
        Path(INSTALL_SUCCESS): (once(base[INSTALL_SUCCESS],
            "  install_ui_->OnInstallSuccess(extension, &icon_);",
            "  if (extension && extension->is_extension()) SetSkipPostInstallUI(true);"
            "\n  install_ui_->OnInstallSuccess(extension, &icon_);")
            if embedded else base[INSTALL_SUCCESS]).encode(),
        Path(OVERRIDE_DIALOG): (patch_override(base[OVERRIDE_DIALOG]) if embedded else base[OVERRIDE_DIALOG]).encode(),
        Path(INSTALL_ANDROID): (patch_install_scope(base[INSTALL_ANDROID]) if embedded else base[INSTALL_ANDROID]).encode(),
        Path(INSTALL_JAVA): (patch_install_dialog(base[INSTALL_JAVA]) if embedded else base[INSTALL_JAVA]).encode(),
        Path(EXTENSION_UTIL): patch_extension_util(base[EXTENSION_UTIL]).encode(),
        Path(EXTENSION_PREFS): patch_private_extensions(patch_extension_prefs(base[EXTENSION_PREFS])).encode(),
        Path(EXTENSION_UPDATER): (patch_auto_updates(base[EXTENSION_UPDATER]) if embedded
                                  else base[EXTENSION_UPDATER]).encode(),
        Path(EXTENSION_NATIVE): once(
            patch_extension_native(base[EXTENSION_NATIVE]), "DEFINE_JNI(ExtensionUtilBridge)",
            changes.pop(folder / "builtins.inc").decode() + "\nDEFINE_JNI(ExtensionUtilBridge)").encode(),
        Path(NTP_PROMPT): (patch_ntp_prompt(base[NTP_PROMPT]) if embedded
                           else base[NTP_PROMPT]).encode(),
        Path(CONTENT_VIEW): (patch_content_view(base[CONTENT_VIEW]) if embedded
                             else base[CONTENT_VIEW]).encode(),
        Path(LIFECYCLE): (patch_lifecycle(base[LIFECYCLE]) if embedded
                          else base[LIFECYCLE]).encode(),
        Path(BUILD): gn.encode(),
        Path(APK_TEMPLATE): template.encode(),
        Path(LAYOUT): patch_scene(base[LAYOUT]).encode(),
        Path(BOTTOM): patch_bottom(base[BOTTOM]).encode(),
        Path(CONTROLS): patch_controls(base[CONTROLS]).encode(),
        Path(lab.SOURCES): sources.encode(),
        Path(lab.ACTIVITY): patch_window(patch_activity(patch_startup(base[lab.ACTIVITY]))).encode(),
        Path(lab.MANIFEST): patch_manifest(base[lab.MANIFEST]).encode(),
        Path(lab.RULES): lab.patch_rules(base[lab.RULES]).encode(),
    })
    manifest = Path(lab.MANIFEST)
    preview = variant in ("review", "embedded", "device-review")
    if preview or variant == "public":
        # Change only package checks. Java classes retain their source namespace.
        app_id = b'"silverpoetry.rainium.review"' if preview else b'"silverpoetry.rainium.browser"'
        for path in (FIRST_RUN, NOTIFICATIONS, BOTTOM, DOWNLOAD_MESSAGE, PROMO):
            file = Path(path)
            changes[file] = changes[file].replace(b'"silverpoetry.rainium.source"', app_id)
    if preview:
        changes[manifest] = once(changes[manifest].decode(),
            "{% block application_label %}Rainium{% endblock %}",
            "{% block application_label %}Rainium 预览{% endblock %}").encode()
    for path in (ACTIVITY2, CHROME_LAUNCHER, PRELOAD_APP, INTENT_HANDLER, MEDIA_TAB):
        changes[Path(path)] = base[path].encode()
    for path, patch in ((ADD_COORDINATOR, patch_web_install), (WEBAPP_UTILS, patch_web_messages),
                        (INSTALL_MENU, patch_install_menu)):
        changes[Path(path)] = (patch(base[path]) if embedded else base[path]).encode()
    changes[Path(SHORTCUT_HELPER)] = (patch_shortcut_requests(base[SHORTCUT_HELPER])
                                      if embedded else base[SHORTCUT_HELPER]).encode()
    changes[Path(MEDIA_CARD)] = base[MEDIA_CARD].encode()
    if embedded:
        changes[Path(INTENT_HANDLER)] = patch_resume_intents(base[INTENT_HANDLER]).encode()
        changes[Path(MEDIA_TAB)] = patch_player_ownership(base[MEDIA_TAB]).encode()
        changes[Path(MEDIA_CARD)] = patch_session_activity(base[MEDIA_CARD]).encode()
        window = patch_embedded_manifest(changes[manifest].decode(), extract)
        changes[manifest] = patch_window_entries(window).encode()
        # Limit package visibility to the two intents the downloader picker sends.
        queries = '''        <intent>
          <action android:name="android.intent.action.VIEW" />
          <data android:scheme="https" android:mimeType="application/octet-stream" />
        </intent>
        <intent>
          <action android:name="android.intent.action.VIEW" />
          <data android:scheme="http" android:mimeType="application/octet-stream" />
        </intent>
        <intent>
          <action android:name="android.intent.action.SEND" />
          <data android:mimeType="text/plain" />
        </intent>
'''
        changes[manifest] = once(changes[manifest].decode(), "      </queries>",
                                 queries + "      </queries>").encode()
        # No product window attached inside the upstream tabbed activity. Revert
        # the toolbar, strip, NTP, overview and system bar overrides as a group.
        for path in (NATIVE_PAGE, TOOLBAR, PHONE_LAYOUT, HUB_LAYOUT, STATUS,
                     NAVIGATION, LAYOUT, BOTTOM, CONTROLS):
            changes[Path(path)] = base[path].encode()
        entries = (lab.ACTIVITY, ACTIVITY2, CHROME_LAUNCHER, PRELOAD_APP)
        for path, source in zip(entries, window_contracts(*(base[p] for p in entries)), strict=True):
            changes[Path(path)] = source.encode()
    for path, patch in (
        (MEDIA_ROUTER, patch_media_router),
        (NETWORK_PARTITION, patch_network_denial),
        (PERMISSION_RESULT, patch_permission_result),
        (PERMISSION_EVENT_HEADER, patch_permission_event_header),
        (PERMISSION_EVENT, patch_permission_event),
        (PERMISSION_HOST, patch_permission_host),
        (PROMPT_FACTORY, patch_prompt_factory),
        (PROMPT_MANAGER, patch_prompt_manager),
        (NOTIFICATION_CHANNELS, patch_notification_channel_migration),
        (CONTENT_SETTINGS_MAP, patch_channel_decision),
        (SITE_PROMPT, patch_site_prompt),
        (ATTACHMENT_LOADER, patch_attachment_loader),
        (THIN_OPTIONS, patch_thin_options),
        (THIN_WINDOW, patch_thin_window),
        (DOWNLOAD_ITEM, patch_download_item),
        (BASE_FILE, patch_base_file),
        (OFFLINE_PROVIDER, patch_offline_provider),
        (PROCESS_INIT, patch_process_init),
        (DOWNLOAD_PREFS, patch_download_prefs),
        (FILE_TARGET, patch_file_type_confirmation),
        (PARALLEL_JOB, patch_parallel_job),
        (SAVE_TARGET, patch_save_target),
        (DUPLICATE_TARGET, patch_duplicate_target),
        (OPEN_TARGET, patch_open_target),
        (DOWNLOAD_NOTICE, patch_download_notice),
        (DOWNLOAD_COLLECTION, patch_download_collection),
        (MEDIA_PARAMS, patch_media_params),
    ):
        changes[Path(path)] = (patch(base[path]) if embedded else base[path]).encode()
    for path, patch in (
        (WEB_THEME, patch_web_theme),
        (STYLE_ENGINE, patch_dark_style),
        (DOM_ELEMENT, patch_dark_marker),
    ):
        changes[Path(path)] = (patch(base[path]) if embedded else base[path]).encode()
    for path, patch in (
        ("third_party/blink/renderer/platform/widget/input/main_thread_event_queue.cc",
         patch_touch_queue),
        ("components/performance_manager/worker_watcher.cc",
         patch_worker_watcher),
        ("content/browser/download/download_manager_impl.cc",
         patch_download_offer),
        ("content/public/browser/download_manager_delegate.h",
         patch_download_delegate),
        ("content/public/browser/download_manager_delegate.cc",
         patch_download_default),
        ("chrome/browser/download/chrome_download_manager_delegate.h",
         patch_download_override),
        ("chrome/browser/download/android/download_controller.cc",
         patch_download_controller),
        ("chrome/browser/download/android/download_controller.h",
         patch_download_bridge),
        ("chrome/android/java/src/org/chromium/chrome/browser/download/DownloadController.java",
         patch_download_controller_java),
        (SELECTION_VIEW, patch_selection_viewport),
        (TOUCH_HANDLE, patch_touch_handle),
        (HANDLE_CHOICE, patch_handle_choice),
        ("components/thin_webview/internal/thin_webview.cc",
         patch_thin_view),
        ("third_party/blink/renderer/core/paint/paint_property_tree_builder.cc",
         patch_root_clip),
        ("third_party/blink/renderer/core/exported/web_view_impl.cc",
         patch_origin_change),
        ("third_party/blink/renderer/core/frame/visual_viewport.cc",
         patch_visual_origin),
        ("third_party/blink/renderer/core/paint/view_painter.cc",
         patch_canvas_background),
        ("third_party/blink/renderer/core/paint/box_fragment_painter.cc",
         patch_header_background),
        ("third_party/blink/renderer/platform/graphics/paint/geometry_mapper.cc",
         patch_scroll_visibility),
        ("cc/trees/layer_tree_impl.cc",
         patch_layer_tree),
    ):
        changes[Path(path)] = (patch(base[path]) if embedded else base[path]).encode()
    engine = engine_version(base["chrome/VERSION"])
    native = once(base[ENGINE_NATIVE], "return base::android::apk_info::package_version_name();",
                  f'return "{engine}";')
    java = once(base[ENGINE_JAVA], "import org.chromium.base.ApkInfo;\n", "")
    java = once(java, "return ApkInfo.getPackageVersionName();", f'return "{engine}";')
    changes[Path(ENGINE_NATIVE)] = (native if embedded else base[ENGINE_NATIVE]).encode()
    changes[Path(ENGINE_JAVA)] = (java if embedded else base[ENGINE_JAVA]).encode()
    changes[Path(NETWORK_OBSERVER)] = NETWORK_OBSERVER_API.encode()
    changes[Path(BLINK_EDGE_HEADER)] = BLINK_EDGE_API.encode()
    for path, patch in (
        (BLINK_EDGE_IMPL, patch_blink_edges),
        (BLINK_MEDIA, patch_media_lookup),
        ("third_party/blink/renderer/platform/media/web_media_player_impl.cc", patch_persistent_video),
        ("chrome/common/chrome_render_frame.mojom",
         patch_frame_messages),
        ("chrome/renderer/chrome_render_frame_observer.h",
         patch_frame_header),
        ("chrome/renderer/chrome_render_frame_observer.cc",
         patch_frame_observer),
    ):
        changes[Path(path)] = patch(base[path]).encode()
    for path, data in changes.items():
        if path.is_symlink() or not path.resolve().is_relative_to(root):
            raise ValueError(path)
        if path.exists() and path.read_bytes() != data:
            digest = hashlib.sha256(path.read_bytes()).hexdigest()
            if digest not in (expected.get(path), lab.PINS.get(str(path))):
                raise RuntimeError(f"Unexpected local change at {path}")
    move_renamed_drawables(folder, expected, changes)
    for path, data in sorted(changes.items()):
        if not path.exists() or path.read_bytes() != data:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
        print(hashlib.sha256(data).hexdigest(), path)


if __name__ == "__main__":
    apply(*sys.argv[1:])
