package silverpoetry.rainium.source;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import org.chromium.build.annotations.Nullable;
import org.chromium.chrome.browser.browsing_data.BrowsingDataBridge;
import org.chromium.chrome.browser.browsing_data.BrowsingDataCounterBridge;
import org.chromium.chrome.browser.browsing_data.BrowsingDataType;
import org.chromium.chrome.browser.browsing_data.TimePeriod;
import org.chromium.chrome.browser.profiles.Profile;
import org.chromium.chrome.browser.tab.Tab;
import org.chromium.components.browser_ui.site_settings.WebsitePreferenceBridge;
import org.chromium.components.browsing_data.content.BrowsingDataModel;
import org.chromium.components.content_settings.ContentSetting;
import org.chromium.components.content_settings.ContentSettingsType;
import org.chromium.components.content_settings.ProviderType;
import org.chromium.url.GURL;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import silverpoetry.rainium.browser.ClearingResult;
import silverpoetry.rainium.browser.DataCategory;
import silverpoetry.rainium.browser.DataPeriod;
import silverpoetry.rainium.browser.ExtensionCatalog;
import silverpoetry.rainium.browser.SiteFeature;
import silverpoetry.rainium.browser.SiteRule;
import silverpoetry.rainium.browser.SiteValue;
import silverpoetry.rainium.browser.StoredSite;
import silverpoetry.rainium.browser.WebsiteRule;
import silverpoetry.rainium.chromium.SourceProfile;

/** Each operation goes to the profile of the currently visible tab. No parallel preference file. */
final class SourceSettings implements SourceProfile {
    private final Context mContext;
    private final Supplier<@Nullable Tab> mCurrent;
    private final WebsitePreferenceBridge mPrefs = new WebsitePreferenceBridge();

    private final Runnable mRefreshThemes;

    SourceSettings(Context context, Supplier<@Nullable Tab> current, Runnable refreshThemes) {
        mRefreshThemes = refreshThemes;
        mContext = context;
        mCurrent = current;
    }

    private @Nullable Profile regular() {
        Tab tab = mCurrent.get();
        return tab == null || tab.isOffTheRecord() ? null : tab.getProfile();
    }

    // Mobile Edge Add-ons redirects to the Edge app installer before the catalog renders.
    // Use Chromium's exact-origin setting for both the initial page and in-store navigations.
    // Never change global mode, explicit per-site choices or a managed profile.
    static void prepareStore(Profile profile, String address) {
        if (profile.isOffTheRecord() || !address.startsWith("https://microsoftedge.microsoft.com/")
                || ExtensionCatalog.identify(address) != ExtensionCatalog.EDGE) return;
        int type = ContentSettingsType.REQUEST_DESKTOP_SITE;
        GURL url = new GURL(address);
        if (!WebsitePreferenceBridge.isContentSettingManaged(profile, type)
                && WebsitePreferenceBridge.isContentSettingGlobal(profile, type, url, url)) {
            WebsitePreferenceBridge.setContentSettingCustomScope(
                    profile, type, "https://microsoftedge.microsoft.com:443", "*", ContentSetting.ALLOW);
        }
    }

    void defaultDesktop(boolean enabled) {
        Profile profile = regular();
        int type = ContentSettingsType.REQUEST_DESKTOP_SITE;
        if (profile != null && !WebsitePreferenceBridge.isContentSettingManaged(profile, type)
                && WebsitePreferenceBridge.isContentSettingEnabled(profile, type) != enabled) {
            WebsitePreferenceBridge.setContentSettingEnabled(profile, type, enabled);
        }
    }

    void darkPages(boolean automatic) {
        // This is the app-wide preference, even when the visible tab is private.
        Tab tab = mCurrent.get();
        Profile profile = tab == null ? null : tab.getProfile().getOriginalProfile();
        int type = ContentSettingsType.AUTO_DARK_WEB_CONTENT;
        if (profile != null && !WebsitePreferenceBridge.isContentSettingManaged(profile, type)
                && WebsitePreferenceBridge.isContentSettingEnabled(profile, type) != automatic) {
            WebsitePreferenceBridge.setContentSettingEnabled(profile, type, automatic);
        }
    }

    private static int type(SiteFeature feature) {
        return switch (feature) {
            case SCRIPT -> ContentSettingsType.JAVASCRIPT;
            case SOUND -> ContentSettingsType.SOUND;
            case IMAGES -> ContentSettingsType.IMAGES;
            case POPUPS -> ContentSettingsType.POPUPS;
            case AUTO_DARK -> ContentSettingsType.AUTO_DARK_WEB_CONTENT;
            case SENSORS -> ContentSettingsType.SENSORS;
            case LOCATION -> ContentSettingsType.GEOLOCATION;
            case CAMERA -> ContentSettingsType.MEDIASTREAM_CAMERA;
            case MICROPHONE -> ContentSettingsType.MEDIASTREAM_MIC;
            case CLIPBOARD -> ContentSettingsType.CLIPBOARD_READ_WRITE;
            case NOTIFICATIONS -> ContentSettingsType.NOTIFICATIONS;
        };
    }

    private boolean granted(SiteFeature feature) {
        String permission = switch (feature) {
            case CAMERA -> Manifest.permission.CAMERA;
            case MICROPHONE -> Manifest.permission.RECORD_AUDIO;
            case LOCATION -> Manifest.permission.ACCESS_COARSE_LOCATION;
            case NOTIFICATIONS -> Build.VERSION.SDK_INT >= 33 ? Manifest.permission.POST_NOTIFICATIONS : null;
            default -> null;
        };
        return permission == null || mContext.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private static SiteRule decision(int setting) {
        return switch (setting) {
            case ContentSetting.ALLOW -> SiteRule.ALLOW;
            case ContentSetting.BLOCK -> SiteRule.BLOCK;
            default -> SiteRule.INHERIT;
        };
    }

    private List<WebsiteRule> exceptions(Profile profile, SiteFeature feature) {
        List<WebsiteRule> rows = new ArrayList<>();
        int category = type(feature);
        if (feature.getPermission()) {
            for (var item : mPrefs.getPermissionInfo(profile, category)) {
                Integer value = item.getContentSetting(profile);
                if (value == null || decision(value) == SiteRule.INHERIT) continue;
                String secondary = item.getEmbedder();
                rows.add(new WebsiteRule(item.getOrigin(), feature, decision(value),
                        secondary == null ? "" : secondary, item.isEmbargoed()));
            }
        } else {
            for (var item : mPrefs.getContentSettingsExceptions(profile, category)) {
                if (item.getSource() != ProviderType.PREF_PROVIDER) continue;
                String secondary = item.getSecondaryPattern();
                rows.add(new WebsiteRule(item.getPrimaryPattern(), feature, decision(item.getContentSetting()),
                        secondary == null ? "" : secondary, item.isEmbargoed()));
            }
        }
        return rows;
    }

    @Override public @Nullable Map<SiteFeature, SiteValue> settings(
            String address, @Nullable SiteFeature change, @Nullable SiteRule rule) {
        Tab tab = mCurrent.get();
        if (tab == null || !address.equals(tab.getUrl().getSpec()) || tab.getWebContents() == null
                || !address.equals(tab.getWebContents().getLastCommittedUrl().getSpec())) return null;
        Profile profile = tab.getProfile();
        GURL url = tab.getUrl();
        String origin = url.getOrigin().getSpec();
        if (origin.isEmpty()) return null;
        if (change != null && rule != null) {
            if (WebsitePreferenceBridge.isContentSettingManaged(profile, type(change))) return null;
            if (change.getPermission() && rule == SiteRule.ALLOW && !granted(change)) return null;
            int value = switch (rule) {
                case INHERIT -> ContentSetting.DEFAULT;
                case ALLOW -> ContentSetting.ALLOW;
                case BLOCK -> ContentSetting.BLOCK;
            };
            if (change.getPermission()) {
                WebsitePreferenceBridge.setPermissionSettingForOrigin(profile, type(change), origin, origin, value);
            } else {
                WebsitePreferenceBridge.setContentSettingDefaultScope(profile, type(change), url, url, value);
            }
        }
        if (change == SiteFeature.AUTO_DARK && rule != null) mRefreshThemes.run();
        var values = new EnumMap<SiteFeature, SiteValue>(SiteFeature.class);
        for (SiteFeature feature : SiteFeature.values()) {
            int category = type(feature);
            int effective = WebsitePreferenceBridge.getContentSetting(profile, category, url, url);
            SiteRule chosen = SiteRule.INHERIT;
            for (WebsiteRule row : exceptions(profile, feature)) {
                if (!(origin.equals(row.getOrigin()) || origin.equals(row.getOrigin() + "/"))) continue;
                String embedder = row.getSecondary();
                if (embedder.isEmpty() || embedder.equals("*") || embedder.equals(row.getOrigin())) {
                    chosen = row.getDecision();
                    break;
                }
            }
            values.put(feature, new SiteValue(chosen, effective == ContentSetting.ALLOW,
                    effective == ContentSetting.ASK, granted(feature)));
        }
        return values;
    }

    @Override public @Nullable List<WebsiteRule> rules(SiteFeature feature) {
        Profile profile = regular();
        return profile == null ? null : exceptions(profile, feature);
    }

    @Override public boolean resetRule(WebsiteRule row) {
        Profile profile = regular();
        SiteFeature feature = row.getFeature();
        if (profile == null || WebsitePreferenceBridge.isContentSettingManaged(profile, type(feature))
                || !exceptions(profile, feature).contains(row)) return false;
        if (feature.getPermission()) {
            WebsitePreferenceBridge.setPermissionSettingForOrigin(profile, type(feature), row.getOrigin(),
                    row.getSecondary().isEmpty() ? row.getOrigin() : row.getSecondary(), ContentSetting.DEFAULT);
        } else {
            WebsitePreferenceBridge.setContentSettingCustomScope(profile, type(feature), row.getOrigin(),
                    row.getSecondary(), ContentSetting.DEFAULT);
        }
        if (feature == SiteFeature.AUTO_DARK) mRefreshThemes.run();
        return !exceptions(profile, feature).contains(row);
    }

    private static int interval(DataPeriod value) {
        return switch (value) {
            case MINUTES_15 -> TimePeriod.LAST_15_MINUTES;
            case HOUR -> TimePeriod.LAST_HOUR;
            case DAY -> TimePeriod.LAST_DAY;
            case WEEK -> TimePeriod.LAST_WEEK;
            case FOUR_WEEKS -> TimePeriod.FOUR_WEEKS;
            case ALL -> TimePeriod.ALL_TIME;
        };
    }

    private static int category(DataCategory value) {
        return switch (value) {
            case HISTORY -> BrowsingDataType.HISTORY;
            case CACHE -> BrowsingDataType.CACHE;
            case SITES -> BrowsingDataType.SITE_DATA;
            case PERMISSIONS -> BrowsingDataType.SITE_SETTINGS;
        };
    }

    @Override public @Nullable AutoCloseable counter(DataPeriod period, DataCategory data, Consumer<String> result) {
        Profile profile = regular();
        if (profile == null) return null;
        var counter = new BrowsingDataCounterBridge(profile, result::accept, interval(period), category(data));
        return counter::destroy;
    }

    @Override public void erase(DataPeriod period, Set<? extends DataCategory> categories,
            Consumer<ClearingResult> finished) {
        Profile profile = regular();
        if (profile == null) {
            finished.accept(ClearingResult.STALE);
            return;
        }
        int[] types = new int[categories.size()];
        int index = 0;
        for (DataCategory type : categories) types[index++] = category(type);
        BrowsingDataBridge.getForProfile(profile).clearBrowsingData(
                () -> finished.accept(ClearingResult.FINISHED), types, interval(period));
    }

    private static Map<String, StoredSite> group(BrowsingDataModel model, Profile profile) {
        Map<String, StoredSite> rows = new HashMap<>();
        for (var entry : model.getBrowsingDataInfo(profile, false).entrySet()) {
            String host = entry.getKey().getHost();
            if (host.isEmpty()) continue;
            var info = entry.getValue();
            StoredSite before = rows.get(host);
            int cookies = Math.max(0, info.getCookieCount()) + (before == null ? 0 : before.getCookies());
            long bytes = Math.max(0L, info.getStorageSize()) + (before == null ? 0 : before.getBytes());
            rows.put(host, new StoredSite(host, cookies, bytes));
        }
        return rows;
    }

    @Override public void sites(Consumer<@Nullable List<StoredSite>> result) {
        Profile profile = regular();
        if (profile == null) {
            result.accept(null);
            return;
        }
        BrowsingDataBridge.buildBrowsingDataModelFromDisk(profile, model -> {
            try {
                result.accept(regular() == profile ? new ArrayList<>(group(model, profile).values()) : null);
            } finally {
                model.releaseModel();
            }
        });
    }

    @Override public void removeSite(StoredSite site, Consumer<ClearingResult> finished) {
        Profile profile = regular();
        if (profile == null) {
            finished.accept(ClearingResult.STALE);
            return;
        }
        BrowsingDataBridge.buildBrowsingDataModelFromDisk(profile, model -> {
            if (regular() != profile || !site.equals(group(model, profile).get(site.getHost()))) {
                model.releaseModel();
                finished.accept(ClearingResult.STALE);
                return;
            }
            model.removeBrowsingData(site.getHost(), () -> {
                model.releaseModel();
                finished.accept(ClearingResult.FINISHED);
            });
        });
    }
}
