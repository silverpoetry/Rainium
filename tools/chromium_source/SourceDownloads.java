package silverpoetry.rainium.source;

import android.net.Uri;

import org.chromium.build.annotations.Nullable;
import org.chromium.chrome.browser.download.DangerousDownloadDialogBridge;
import org.chromium.chrome.browser.download.items.OfflineContentAggregatorFactory;
import org.chromium.components.offline_items_collection.ContentId;
import org.chromium.components.offline_items_collection.OfflineContentProvider;
import org.chromium.components.offline_items_collection.OfflineItem;
import org.chromium.components.offline_items_collection.OfflineItemState;
import org.chromium.components.offline_items_collection.UpdateDelta;
import org.chromium.url.GURL;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import silverpoetry.rainium.browser.DownloadCommand;
import silverpoetry.rainium.browser.DownloadLinks;
import silverpoetry.rainium.browser.DownloadPhase;
import silverpoetry.rainium.chromium.SourceTransfers;

/** Observe the existing download service. An initial snapshot cannot overwrite newer callbacks. */
final class SourceDownloads implements OfflineContentProvider.Observer,
        DangerousDownloadDialogBridge.FileObserver {
    private final Map<String, ContentId> mLive = new HashMap<>();
    private final Set<String> mChanged = new HashSet<>();
    private final OfflineContentProvider mProvider = OfflineContentAggregatorFactory.get();
    private @Nullable SourceTransfers mTarget;
    private boolean mLoading;

    void attach(SourceTransfers target) {
        mTarget = target;
        mLoading = true;
        DangerousDownloadDialogBridge.attachFileObserver(this);
        mProvider.addObserver(this);
        mProvider.getAllItems(items -> {
            if (mTarget != target) return;
            for (OfflineItem item : items) update(item, true);
            mLoading = false;
            mChanged.clear();
        });
    }

    void detach() {
        mTarget = null;
        DangerousDownloadDialogBridge.detachFileObserver(this);
        mProvider.removeObserver(this);
        mLive.clear();
        mChanged.clear();
    }

    @Override public void onReview(DangerousDownloadDialogBridge.FileReview file) {
        if (mTarget == null) return;
        mTarget.requestReview(file.guid, file.name, file.bytes, file.origin, file.privateMode,
                file::decide);
    }

    @Override public void onWithdraw(String guid) {
        if (mTarget != null) mTarget.withdrawReview(guid);
    }

    boolean control(String key, DownloadCommand command) {
        ContentId id = mLive.get(key);
        if (id == null) return false;
        switch (command) {
            case PAUSE -> mProvider.pauseDownload(id);
            case RESUME -> mProvider.resumeDownload(id);
            case CANCEL -> mProvider.cancelDownload(id);
            case FORGET -> mProvider.removeItem(id);
        }
        return true;
    }

    private static String key(ContentId id) {
        return id.namespace + ":" + id.id;
    }

    @Override public void onItemsAdded(List<OfflineItem> items) {
        for (OfflineItem item : items) update(item, false);
    }

    @Override public void onItemUpdated(OfflineItem item, @Nullable UpdateDelta delta) {
        update(item, false);
    }

    @Override public void onItemRemoved(@Nullable ContentId id) {
        if (id == null || mTarget == null) return;
        String token = key(id);
        if (mLoading) mChanged.add(token);
        mLive.remove(token);
        mTarget.removed(token);
    }

    private static @Nullable String spec(@Nullable GURL url) {
        return url == null ? null : url.getSpec();
    }

    private static long publishedId(@Nullable String path) {
        if (path == null || !path.startsWith("content://media/")) return 0;
        List<String> segments = Uri.parse(path).getPathSegments();
        if (segments.size() != 3 || !"downloads".equals(segments.get(1))) return 0;
        try {
            return Long.parseLong(segments.get(2));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private void update(OfflineItem item, boolean initial) {
        if (mTarget == null || item.id == null || item.id.id == null || item.isTransient
                || item.isSuggested) return;
        String token = key(item.id);
        if (initial && mChanged.contains(token)) return;
        if (!initial && mLoading) mChanged.add(token);
        if (item.externallyRemoved || item.isDangerous || item.state == OfflineItemState.CANCELLED) {
            onItemRemoved(item.id);
            return;
        }
        DownloadPhase phase = switch (item.state) {
            case OfflineItemState.IN_PROGRESS, OfflineItemState.PENDING -> DownloadPhase.RUNNING;
            case OfflineItemState.PAUSED -> DownloadPhase.PAUSED;
            case OfflineItemState.FAILED, OfflineItemState.INTERRUPTED -> DownloadPhase.INTERRUPTED;
            default -> null;
        };
        if (phase != null) mLive.put(token, item.id);
        else mLive.remove(token);
        long media = !item.isOffTheRecord && (item.state == OfflineItemState.COMPLETE
                || item.state == OfflineItemState.IN_PROGRESS) ? publishedId(item.filePath) : 0;
        if (initial && phase == null && (media <= 0 || item.isOffTheRecord)) return;
        mTarget.update(token, item.title, item.receivedBytes, item.totalSizeBytes,
                item.creationTimeMs, item.isOffTheRecord, phase, item.isResumable,
                DownloadLinks.resolve(spec(item.originalUrl), spec(item.url), spec(item.referrerUrl)),
                media, item.completionTimeMs, initial, android.os.SystemClock.elapsedRealtime());
    }
}
