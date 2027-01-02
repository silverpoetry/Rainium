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
import org.chromium.components.browser_ui.site_settings.GeolocationSetting;
import org.chromium.components.browser_ui.site_settings.PermissionInfo;
import org.chromium.components.permissions.PermissionUtil;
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
import silverpoetry.rainium.browser.PermissionDefault;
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
    private final Runnable mSyncDesktop;

    SourceSettings(Context context, Supplier<@Nullable Tab> current,
            Runnable refreshThemes, Runnable syncDesktop) {
        mRefreshThemes = refreshThemes;
        mSyncDesktop = syncDesktop;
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
        if (profile.isOffTheRecord()) return;
        ExtensionCatalog store = ExtensionCatalog.identify(address);
        if (store == null) return;
        String origin = "https://" + store.getDomain() + ":443";
        int type = ContentSettingsType.REQUEST_DESKTOP_SITE;
        GURL url = new GURL(address);
        if (!WebsitePreferenceBridge.isContentSettingManaged(profile, type)
                && WebsitePreferenceBridge.isContentSettingGlobal(profile, type, url, url)) {
            WebsitePreferenceBridge.setContentSettingCustomScope(
                    profile, type, origin, "*", ContentSetting.ALLOW);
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
            case DESKTOP -> ContentSettingsType.REQUEST_DESKTOP_SITE;
            case SCRIPT -> ContentSettingsType.JAVASCRIPT;
            case SOUND -> ContentSettingsType.SOUND;
            case IMAGES -> ContentSettingsType.IMAGES;
            case POPUPS -> ContentSettingsType.POPUPS;
            case AUTO_DARK -> ContentSettingsType.AUTO_DARK_WEB_CONTENT;
            case SENSORS -> ContentSettingsType.SENSORS;
            case LOCATION -> PermissionUtil.getGeolocationType();
            case CAMERA -> ContentSettingsType.MEDIASTREAM_CAMERA;
            case MICROPHONE -> ContentSettingsType.MEDIASTREAM_MIC;
            case CLIPBOARD -> ContentSettingsType.CLIPBOARD_READ_WRITE;
            case NOTIFICATIONS -> ContentSettingsType.NOTIFICATIONS;
            case LOCAL_NETWORK -> ContentSettingsType.LOCAL_NETWORK;
            case LOOPBACK_NETWORK -> ContentSettingsType.LOOPBACK_NETWORK;
        };
    }

    /** Only initialize new categories on upgrade. Choices and site exceptions stay in Chromium. */
    static void initializePermissions(Context context, Profile profile) {
        if (profile.isOffTheRecord()) return;
        var migration = context.getSharedPreferences("website_permissions", Context.MODE_PRIVATE);
        if (!migration.getBoolean("quiet_defaults_v1", false)) {
            blockIfAsking(profile, SiteFeature.LOCATION);
            blockIfAsking(profile, SiteFeature.NOTIFICATIONS);
            migration.edit().putBoolean("quiet_defaults_v1", true).apply();
        }
        // Access to services on this device is separate from devices on the LAN.
        if (!migration.getBoolean("quiet_loopback_v1", false)) {
            blockIfAsking(profile, SiteFeature.LOOPBACK_NETWORK);
            migration.edit().putBoolean("quiet_loopback_v1", true).apply();
        }
    }

    private static void blockIfAsking(Profile profile, SiteFeature feature) {
        int category = type(feature);
        if (!locked(profile, category) && defaultRule(profile, category) == SiteRule.ASK) {
            WebsitePreferenceBridge.setContentSettingEnabled(profile, category, false);
        }
    }

    static @Nullable SiteFeature permission(int category) {
        for (var feature : SiteFeature.values()) {
            if (feature.getPermission() && type(feature) == category) return feature;
        }
        return null;
    }

    private static boolean locked(Profile profile, int category) {
        return WebsitePreferenceBridge.isContentSettingManaged(profile, category)
                || !WebsitePreferenceBridge.isContentSettingUserModifiable(profile, category);
    }

    private static SiteRule defaultRule(Profile profile, int category) {
        return decision(WebsitePreferenceBridge.getDefaultContentSetting(profile, category));
    }

    @Override public @Nullable Map<SiteFeature, PermissionDefault> permissionDefaults() {
        Profile profile = regular();
        if (profile == null) return null;
        var defaults = new EnumMap<SiteFeature, PermissionDefault>(SiteFeature.class);
        for (var feature : SiteFeature.values()) {
            if (!feature.getPermission()) continue;
            int category = type(feature);
            defaults.put(feature, new PermissionDefault(defaultRule(profile, category), locked(profile, category)));
        }
        return defaults;
    }

    @Override public boolean changeDefault(SiteFeature feature, SiteRule rule) {
        Profile profile = regular();
        if (profile == null || !feature.getPermission() || locked(profile, type(feature))) return false;
        // The native Android bridge maps "enabled" to ASK for promptable
        // permissions, including both location accuracies, and ALLOW for sensors.
        SiteRule enabled = feature == SiteFeature.SENSORS ? SiteRule.ALLOW : SiteRule.ASK;
        if (rule != SiteRule.BLOCK && rule != enabled) return false;
        WebsitePreferenceBridge.setContentSettingEnabled(profile, type(feature), rule == enabled);
        return defaultRule(profile, type(feature)) == rule;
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
            case ContentSetting.ASK -> SiteRule.ASK;
            default -> SiteRule.INHERIT;
        };
    }

    // Chromium registers one geolocation type per field trial. The other
    // type is not a permission and must never reach the embargo lookup.
    private static void setPermission(Profile profile, int category, String origin,
            String embedder, int value) {
        if (category == ContentSettingsType.GEOLOCATION_WITH_OPTIONS) {
            var info = new PermissionInfo(category, origin, embedder, false);
            // An explicit grant in the settings panel only shares approximate
            // location. Precise access requires the website's native prompt.
            info.setGeolocationSetting(profile, value == ContentSetting.DEFAULT ? null :
                    new GeolocationSetting(value, value == ContentSetting.ALLOW ? ContentSetting.ASK : value));
        } else {
            // Android's per-site notification channel has higher precedence
            // than an ASK exception. Clear that channel only for this explicit edit.
            if (category == ContentSettingsType.NOTIFICATIONS && value == ContentSetting.ASK) {
                WebsitePreferenceBridge.setPermissionSettingForOrigin(
                        profile, category, origin, embedder, ContentSetting.DEFAULT);
            }
            WebsitePreferenceBridge.setPermissionSettingForOrigin(profile, category, origin, embedder, value);
        }
    }

    private List<WebsiteRule> exceptions(Profile profile, SiteFeature feature) {
        List<WebsiteRule> rows = new ArrayList<>();
        int category = type(feature);
        if (feature.getPermission()) {
            for (var item : mPrefs.getPermissionInfo(profile, category)) {
                Integer value = category == ContentSettingsType.GEOLOCATION_WITH_OPTIONS
                        ? Integer.valueOf(item.getGeolocationSetting(profile).mApproximate)
                        : item.getContentSetting(profile);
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

    static boolean matchesSitePattern(GURL url, String origin, String pattern) {
        if (origin.equals(pattern) || origin.equals(pattern + "/")) return true;
        String host = url.getHost();
        if (host.isEmpty()) return false;
        if (host.equalsIgnoreCase(pattern)) return true;
        if (pattern.startsWith("[*.]")) {
            String domain = pattern.substring(4);
            return !domain.isEmpty() && (host.equalsIgnoreCase(domain)
                    || (host.length() > domain.length()
                            && host.charAt(host.length() - domain.length() - 1) == '.'
                            && host.regionMatches(true, host.length() - domain.length(),
                                    domain, 0, domain.length())));
        }
        return false;
    }

    private SiteRule matchingRule(Profile profile, SiteFeature feature, GURL url, String origin) {
        for (WebsiteRule row : exceptions(profile, feature)) {
            boolean matched = feature == SiteFeature.DESKTOP
                    ? matchesSitePattern(url, origin, row.getOrigin())
                    : (origin.equals(row.getOrigin()) || origin.equals(row.getOrigin() + "/"));
            if (!matched) continue;
            String embedder = row.getSecondary();
            if (embedder.isEmpty() || embedder.equals("*") || embedder.equals(row.getOrigin())) {
                return row.getDecision();
            }
        }
        return SiteRule.INHERIT;
    }

    boolean setSiteDesktop(Profile profile, GURL url, SiteRule rule) {
        int category = ContentSettingsType.REQUEST_DESKTOP_SITE;
        String origin = url.getOrigin().getSpec();
        if (origin.isEmpty() || WebsitePreferenceBridge.isContentSettingManaged(profile, category)) {
            return false;
        }
        String pattern = WebsitePreferenceBridge.toDomainWildcardPattern(url.getSpec());
        if (pattern == null || pattern.isEmpty()) pattern = origin;
        for (WebsiteRule row : exceptions(profile, SiteFeature.DESKTOP)) {
            if (!matchesSitePattern(url, origin, row.getOrigin())) continue;
            String secondary = row.getSecondary().isEmpty() ? "*" : row.getSecondary();
            if (!row.getOrigin().equals(pattern) || !"*".equals(secondary)) {
                WebsitePreferenceBridge.setContentSettingCustomScope(
                        profile, category, row.getOrigin(), secondary, ContentSetting.DEFAULT);
            }
        }
        int value = switch (rule) {
            case ALLOW -> ContentSetting.ALLOW;
            case BLOCK -> ContentSetting.BLOCK;
            default -> ContentSetting.DEFAULT;
        };
        if (profile.isOffTheRecord() && value != ContentSetting.DEFAULT) {
            Profile original = profile.getOriginalProfile();
            boolean inheritedDesktop = org.chromium.chrome.browser.desktop_site.DesktopSiteUtils
                    .shouldOverrideDesktopSite(original, url, mContext);
            if (inheritedDesktop == (rule == SiteRule.ALLOW)) {
                value = ContentSetting.DEFAULT;
            }
        }
        WebsitePreferenceBridge.setContentSettingCustomScope(profile, category, pattern, "*", value);
        return true;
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
            if (change.getPermission() && locked(profile, type(change))) return null;
            if (profile.isOffTheRecord() && change == SiteFeature.NOTIFICATIONS
                    && rule != SiteRule.INHERIT && rule != SiteRule.BLOCK) return null;
            if (rule == SiteRule.ASK && (!change.getPermission() || change == SiteFeature.SENSORS)) return null;
            if (change.getPermission() && rule == SiteRule.ALLOW && !granted(change)) return null;
            if (change == SiteFeature.DESKTOP) {
                if (!setSiteDesktop(profile, url, rule)) return null;
            } else {
                int value = switch (rule) {
                    case INHERIT -> ContentSetting.DEFAULT;
                    case ALLOW -> ContentSetting.ALLOW;
                    case BLOCK -> ContentSetting.BLOCK;
                    case ASK -> ContentSetting.ASK;
                };
                if (change.getPermission()) {
                    setPermission(profile, type(change), origin, origin, value);
                } else {
                    WebsitePreferenceBridge.setContentSettingDefaultScope(profile, type(change), url, url, value);
                }
            }
        }
        if (change == SiteFeature.AUTO_DARK && rule != null) mRefreshThemes.run();
        if (change == SiteFeature.DESKTOP && rule != null) mSyncDesktop.run();
        var values = new EnumMap<SiteFeature, SiteValue>(SiteFeature.class);
        for (SiteFeature feature : SiteFeature.values()) {
            int category = type(feature);
            int effective = category == ContentSettingsType.GEOLOCATION_WITH_OPTIONS
                    ? WebsitePreferenceBridge.getGeolocationSettingForOrigin(profile, origin, origin).mApproximate
                    : WebsitePreferenceBridge.getContentSetting(profile, category, url, url);
            boolean enabled = feature == SiteFeature.DESKTOP
                    ? org.chromium.chrome.browser.desktop_site.DesktopSiteUtils
                            .shouldOverrideDesktopSite(profile, url, mContext)
                    : effective == ContentSetting.ALLOW;
            SiteRule chosen = matchingRule(profile, feature, url, origin);
            if (profile.isOffTheRecord() && !feature.getPermission() && chosen != SiteRule.INHERIT
                    && chosen == matchingRule(profile.getOriginalProfile(), feature, url, origin)) {
                chosen = SiteRule.INHERIT;
            }
            values.put(feature, new SiteValue(chosen, enabled,
                    effective == ContentSetting.ASK, granted(feature),
                    feature.getPermission() ? defaultRule(profile, category) : SiteRule.INHERIT));
        }
        return values;
    }

    @Override public @Nullable List<WebsiteRule> rules(SiteFeature feature) {
        Profile profile = regular();
        return profile == null ? null : exceptions(profile, feature);
    }

    @Override public boolean changeException(WebsiteRule row, SiteRule rule) {
        Profile profile = regular();
        var feature = row.getFeature();
        if (profile == null || !feature.getPermission() || locked(profile, type(feature))
                || row.getAutomatic() || !exceptions(profile, feature).contains(row)) return false;
        String secondary = row.getSecondary();
        if (!secondary.isEmpty() && !secondary.equals("*") && !secondary.equals(row.getOrigin())) return false;
        if (rule == SiteRule.INHERIT) return resetRule(row);
        if (rule != SiteRule.BLOCK && (rule != SiteRule.ASK || feature == SiteFeature.SENSORS)) return false;
        setPermission(profile, type(feature), row.getOrigin(), row.getOrigin(),
                rule == SiteRule.ASK ? ContentSetting.ASK : ContentSetting.BLOCK);
        for (var entry : exceptions(profile, feature)) {
            if (entry.getOrigin().equals(row.getOrigin()) && entry.getSecondary().equals(secondary)
                    && entry.getDecision() == rule && !entry.getAutomatic()) return true;
        }
        return false;
    }

    @Override public boolean resetRule(WebsiteRule row) {
        Profile profile = regular();
        SiteFeature feature = row.getFeature();
        if (profile == null || WebsitePreferenceBridge.isContentSettingManaged(profile, type(feature))
                || !exceptions(profile, feature).contains(row)) return false;
        if (feature.getPermission()) {
            setPermission(profile, type(feature), row.getOrigin(),
                    row.getSecondary().isEmpty() ? row.getOrigin() : row.getSecondary(), ContentSetting.DEFAULT);
        } else {
            WebsitePreferenceBridge.setContentSettingCustomScope(profile, type(feature), row.getOrigin(),
                    row.getSecondary(), ContentSetting.DEFAULT);
        }
        if (feature == SiteFeature.AUTO_DARK) mRefreshThemes.run();
        if (feature == SiteFeature.DESKTOP) mSyncDesktop.run();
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
