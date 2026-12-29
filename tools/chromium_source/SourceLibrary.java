package silverpoetry.rainium.source;

import org.chromium.build.annotations.Nullable;
import org.chromium.chrome.browser.bookmarks.BookmarkModel;
import org.chromium.chrome.browser.bookmarks.BookmarkModelObserver;
import org.chromium.chrome.browser.profiles.Profile;
import org.chromium.chrome.browser.ui.extensions.ExtensionUtilBridge;
import org.chromium.components.bookmarks.BookmarkId;
import org.chromium.components.bookmarks.BookmarkItem;
import org.chromium.components.bookmarks.BookmarkType;
import org.chromium.url.GURL;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import silverpoetry.rainium.LibraryEngine;
import silverpoetry.rainium.LibraryEvents;
import silverpoetry.rainium.browser.Bookmark;
import silverpoetry.rainium.browser.TreeBookmark;
import silverpoetry.rainium.browser.TreeWrite;
import silverpoetry.rainium.browser.Visit;
import silverpoetry.rainium.browser.StoreVersion;
import org.chromium.base.version_info.VersionInfo;
import java.util.function.Consumer;

/** Profile-owned Chromium models provide extension events, permissions and native node identity. */
final class SourceLibrary extends BookmarkModelObserver
        implements LibraryEngine, ExtensionUtilBridge.LibraryObserver {
    private final Profile profile;
    private final BookmarkModel model;
    private @Nullable LibraryEvents events;
    private long history;
    private boolean writing;
    private final ArrayDeque<Folder> work = new ArrayDeque<>();
    private final Map<String, BookmarkId> folders = new HashMap<>();

    private static final class Folder {
        final BookmarkId id;
        final String path;
        int offset;
        Folder(BookmarkId id, String path) {
            this.id = id;
            this.path = path;
        }
    }

    SourceLibrary(Profile original) {
        if (original.isOffTheRecord()) throw new IllegalArgumentException();
        profile = original;
        model = BookmarkModel.getForProfile(profile);
    }

    @Override public void start(LibraryEvents listener) {
        events = listener;
        history = ExtensionUtilBridge.watchHistory(profile, this);
        model.addObserver(this);
        if (model.isBookmarkModelLoaded()) listener.treeChanged();
        else model.finishLoadingBookmarkModel(this::bookmarkModelChanged);
    }

    @Override public void bookmarkModelChanged() {
        if (!writing && events != null) events.treeChanged();
    }

    @Override public boolean begin() {
        work.clear();
        folders.clear();
        if (!model.isBookmarkModelLoaded() || !model.isEditBookmarksEnabled()) return false;
        BookmarkId mobile = model.getMobileFolderId();
        BookmarkId bar = model.getDesktopFolderId();
        BookmarkId other = model.getOtherFolderId();
        if (mobile == null || bar == null || other == null) return false;
        folders.put("", mobile);
        work.add(new Folder(mobile, ""));
        work.add(new Folder(bar, ""));
        work.add(new Folder(other, ""));
        return true;
    }

    @Override public int scan(List<TreeBookmark> into, Set<Long> unavailable) {
        // Yield regularly even for a single folder containing thousands of nodes.
        for (int count = 0; count < 64 && !work.isEmpty(); count++) {
            Folder entry = work.element();
            if (entry.offset >= model.getChildCount(entry.id)) {
                work.remove();
                continue;
            }
            BookmarkId id = model.getChildAt(entry.id, entry.offset++);
            if (id == null) return -1;
            if (id.getType() != BookmarkType.NORMAL) continue;
            BookmarkItem child = model.getBookmarkById(id);
            if (child == null) return -1;
            if (child.isManaged()) {
                unavailable.add(id.getId());
                continue;
            }
            String name = child.getTitle().trim();
            if (child.isFolder()) {
                String path = entry.path.isEmpty() ? name : entry.path + " / " + name;
                if (path.length() > Bookmark.MAX_FOLDER) path = path.substring(0, Bookmark.MAX_FOLDER);
                folders.putIfAbsent(path, id);
                work.add(new Folder(id, path));
            } else {
                String url = child.getUrl().getSpec();
                if (name.isBlank()) name = child.getUrl().getHost();
                if (name.length() > Bookmark.MAX_TITLE) name = name.substring(0, Bookmark.MAX_TITLE);
                if (Bookmark.Companion.valid(url, name, entry.path)) {
                    into.add(new TreeBookmark(id.getId(), new Bookmark(url, name, entry.path)));
                } else {
                    unavailable.add(id.getId());
                }
            }
        }
        return work.isEmpty() ? 0 : 1;
    }

    private @Nullable BookmarkId destination(String path) {
        BookmarkId target = folders.get(path);
        if (target != null) return target;
        BookmarkId root = model.getMobileFolderId();
        if (root == null) return null;
        target = model.addFolder(root, model.getChildCount(root), path);
        if (target != null) folders.put(path, target);
        return target;
    }

    @Override public long apply(TreeWrite edit) {
        if (events == null || !model.isEditBookmarksEnabled()) return 0;
        TreeBookmark current = edit.getCurrent();
        Bookmark value = edit.getValue();
        writing = true;
        try {
            if (current == null && value != null) {
                GURL url = new GURL(value.getUrl());
                if (!url.isValid()) return 0;
                BookmarkId folder = destination(value.getFolder());
                if (folder == null) return 0;
                BookmarkId added = model.addBookmark(folder, model.getChildCount(folder),
                        value.getTitle(), url);
                return added == null ? 0 : added.getId();
            }
            if (current == null) return 0;
            BookmarkId id = new BookmarkId(current.getNode(), BookmarkType.NORMAL);
            BookmarkItem item = model.getBookmarkById(id);
            if (item == null || !item.isEditable() || item.isManaged() || item.isFolder()
                    || !item.getUrl().getSpec().equals(current.getValue().getUrl())) return 0;
            if (value == null) {
                model.deleteBookmark(id);
                return id.getId();
            }
            GURL url = new GURL(value.getUrl());
            if (!url.isValid()) return 0;
            if (!current.getValue().getFolder().equals(value.getFolder())) {
                BookmarkId folder = destination(value.getFolder());
                if (folder == null) return 0;
                model.moveBookmark(id, folder, model.getChildCount(folder));
            }
            if (!item.getTitle().equals(value.getTitle())) model.setBookmarkTitle(id, value.getTitle());
            if (!url.equals(item.getUrl()) && item.isUrlEditable()) model.setBookmarkUrl(id, url);
            return id.getId();
        } finally {
            writing = false;
        }
    }

    @Override public boolean recordNavigation(String url) {
        return events != null && events.recordNavigation(url);
    }
    @Override public void added(String url, String title, long time) {
        if (events != null) events.added(url, title, time);
    }
    @Override public void removed(List<String> urls, long start, long end) {
        if (events != null) events.removed(urls, start, end);
    }
    @Override public void removeVisits(List<String> urls) {
        if (history != 0) ExtensionUtilBridge.forgetVisits(history, urls);
    }
    @Override public boolean importVisits(List<Visit> rows, Runnable finished) {
        if (history == 0) return false;
        List<String> urls = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        long[] times = new long[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            Visit visit = rows.get(i);
            urls.add(visit.getUrl());
            titles.add(visit.getTitle());
            times[i] = visit.getTime();
        }
        ExtensionUtilBridge.importVisits(history, urls, titles, times, finished);
        return true;
    }

    @Override public String productVersion() { return VersionInfo.getProductVersion(); }

    @Override public List<StoreVersion> installed() {
        List<StoreVersion> result = new ArrayList<>();
        if (events == null) return result;
        List<String> rows = ExtensionUtilBridge.updateSources(profile);
        for (int i = 0; i + 3 < rows.size(); i += 4) {
            result.add(new StoreVersion(rows.get(i), rows.get(i + 1), rows.get(i + 2), rows.get(i + 3)));
        }
        return result;
    }

    @Override public boolean update(StoreVersion item, Consumer<String> done) {
        return events != null && ExtensionUtilBridge.requestUpdate(profile, item.getId(),
                item.getVersion(), item.getStore(), done::accept);
    }

    @Override public void close() {
        events = null;
        model.removeObserver(this);
        work.clear();
        folders.clear();
        if (history != 0) ExtensionUtilBridge.stopWatching(history);
        history = 0;
    }
}
